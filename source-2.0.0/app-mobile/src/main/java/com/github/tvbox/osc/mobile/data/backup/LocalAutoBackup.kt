package com.github.tvbox.osc.mobile.data.backup

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PersistableBundle
import android.provider.MediaStore
import androidx.annotation.Keep
import com.github.tvbox.osc.mobile.bootstrap.WebDavBackupJobService
import com.github.tvbox.osc.mobile.ui.settings.BackupSyncStatus
import com.orhanobut.hawk.Hawk
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * 本机每日自动备份：开关打开后每天自动备份一份到本机（下载/XiaochengBackup，保留最近 7 份），
 * 关闭则取消调度、不再自动备份。调度走 JobScheduler 持久任务，重启后仍在。
 */
internal object LocalAutoBackup {
    private const val JOB_ID = 0x4b504202
    private const val KEY_ENABLED = "local_auto_backup_enabled"
    private const val KEY_GENERATION = "local_auto_backup_generation"
    private const val KEY_SUCCESS = "local_auto_backup_last_success_at"
    private const val KEY_ERROR = "local_auto_backup_last_error"
    private const val KEEP_COPIES = 7
    private const val FOLDER = "XiaochengBackup"
    private val configurationLock = Any()

    val enabled: Boolean get() = Hawk.get(KEY_ENABLED, false)

    private val _enabledState = MutableStateFlow(enabled)
    val enabledState: StateFlow<Boolean> = _enabledState.asStateFlow()

    private val _status = MutableStateFlow(readStatus())
    val status: StateFlow<AutoBackupStatus> = _status.asStateFlow()

    fun configure(context: Context, enabled: Boolean) = synchronized(configurationLock) {
        val scheduler = scheduler(context)
        if (!enabled) {
            Hawk.put(KEY_ENABLED, false)
            Hawk.put(KEY_GENERATION, UUID.randomUUID().toString())
            scheduler.cancel(JOB_ID)
            _enabledState.value = false
            return@synchronized
        }
        val generation = UUID.randomUUID().toString()
        check(scheduler.schedule(jobInfo(context, generation)) == JobScheduler.RESULT_SUCCESS) {
            "系统未能安排自动备份，请稍后重试"
        }
        check(Hawk.put(KEY_GENERATION, generation) && Hawk.put(KEY_ENABLED, true)) {
            scheduler.cancel(JOB_ID)
            "无法保存自动备份设置"
        }
        _enabledState.value = true
        // 打开后先立即备份一份，之后每天一份
        Thread {
            runCatching { backupNow(context.applicationContext, generation) }
        }.apply { isDaemon = true; name = "local-auto-backup-first" }.start()
    }

    /** Called through the host bridge after preferences and the database are initialized. */
    @Keep
    @JvmStatic
    fun reschedule(context: Context) = synchronized(configurationLock) {
        _enabledState.value = enabled
        if (!enabled) {
            scheduler(context).cancel(JOB_ID)
            return@synchronized
        }
        val generation = Hawk.get(KEY_GENERATION, "").ifEmpty { UUID.randomUUID().toString() }
        Hawk.put(KEY_GENERATION, generation)
        scheduler(context).schedule(jobInfo(context, generation))
    }

    /** A restored snapshot must not silently opt this device into daily backups. */
    fun onBackupRestored(context: Context) = synchronized(configurationLock) {
        Hawk.put(KEY_ENABLED, false)
        Hawk.put(KEY_GENERATION, UUID.randomUUID().toString())
        Hawk.delete(KEY_SUCCESS)
        Hawk.delete(KEY_ERROR)
        _enabledState.value = false
        _status.value = readStatus()
        scheduler(context).cancel(JOB_ID)
    }

    @Keep
    @JvmStatic
    suspend fun runScheduled(context: Context, generation: String): Boolean {
        if (!isCurrent(generation)) return false
        return try {
            withContext(Dispatchers.IO) { backupNow(context, generation) }
            false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (isCurrent(generation)) {
                synchronized(configurationLock) {
                    Hawk.put(KEY_ERROR, "自动备份到本机失败，系统将稍后重试")
                    _status.value = readStatus()
                }
                true
            } else false
        }
    }

    private fun backupNow(context: Context, generation: String) {
        if (!isCurrent(generation)) return
        val name = "Xiaocheng_auto_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".korebackup"
        if (Build.VERSION.SDK_INT >= 29) {
            backupToDownloads(context, name)
        } else {
            backupToFile(context, name)
        }
        if (!isCurrent(generation)) return
        synchronized(configurationLock) {
            Hawk.put(KEY_SUCCESS, System.currentTimeMillis())
            Hawk.delete(KEY_ERROR)
            _status.value = readStatus()
        }
        BackupSyncStatus.recordLocalBackup()
    }

    private fun backupToDownloads(context: Context, name: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法在本机创建备份文件")
        try {
            LocalBackupManager.export(context, uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (failure: Exception) {
            resolver.delete(uri, null, null)
            throw failure
        }
        pruneDownloads(context, collection)
    }

    private fun pruneDownloads(context: Context, collection: Uri) {
        runCatching {
            val rows = mutableListOf<Pair<Long, Long>>()
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DATE_ADDED),
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf("Xiaocheng_auto_%.korebackup", "%$FOLDER%"),
                "${MediaStore.Downloads.DATE_ADDED} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext()) rows += cursor.getLong(0) to cursor.getLong(1)
            }
            rows.drop(KEEP_COPIES).forEach { (id, _) ->
                context.contentResolver.delete(
                    android.content.ContentUris.withAppendedId(collection, id), null, null,
                )
            }
        }
    }

    private fun backupToFile(context: Context, name: String) {
        @Suppress("DEPRECATION")
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val folder = File(downloads, FOLDER)
        val target = if (folder.isDirectory || folder.mkdirs()) {
            File(folder, name)
        } else {
            val fallback = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), FOLDER)
            fallback.mkdirs()
            File(fallback, name)
        }
        try {
            LocalBackupManager.export(context, Uri.fromFile(target))
        } catch (failure: Exception) {
            target.delete()
            throw failure
        }
        target.parentFile?.listFiles { file ->
            file.isFile && file.name.startsWith("Xiaocheng_auto_") && file.name.endsWith(".korebackup")
        }?.sortedByDescending { it.lastModified() }?.drop(KEEP_COPIES)?.forEach { it.delete() }
    }

    private fun isCurrent(generation: String): Boolean = enabled &&
        generation.isNotEmpty() && Hawk.get(KEY_GENERATION, "") == generation

    private fun readStatus() = AutoBackupStatus(
        lastSuccessAt = Hawk.get(KEY_SUCCESS, 0L).takeIf { it > 0 },
        lastError = Hawk.get(KEY_ERROR, "").takeIf { it.isNotBlank() },
    )

    private fun scheduler(context: Context): JobScheduler =
        context.getSystemService(JobScheduler::class.java) ?: throw IOException("此设备无法安排后台备份")

    private fun jobInfo(context: Context, generation: String): JobInfo {
        val interval = TimeUnit.DAYS.toMillis(1)
        return JobInfo.Builder(JOB_ID, ComponentName(context, WebDavBackupJobService::class.java))
            .setPersisted(true)
            .setPeriodic(interval, TimeUnit.HOURS.toMillis(2))
            .setBackoffCriteria(TimeUnit.MINUTES.toMillis(15), JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setExtras(PersistableBundle().apply {
                putString("kind", "local")
                putString("generation", generation)
            })
            .build()
    }
}
