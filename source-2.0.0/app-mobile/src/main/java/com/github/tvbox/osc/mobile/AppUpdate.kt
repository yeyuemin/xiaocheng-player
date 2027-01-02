package com.github.tvbox.osc.mobile

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 小橙播放器在线更新（宿主侧，不依赖 ui 插件）。
 *
 * 数据源：公开仓 yeyuemin/xiaocheng-player 的 GitHub Release。
 * 约定：tag 形如 v2.0.0-b46；Release 说明里写一行 `versionCode: 2000026`；
 * 附件为 APK（GitHub 会去掉中文名，显示如 2.0.0.apk，不依赖附件名比对）。
 * 比对以 versionCode 为准；说明里没写时退回比 build 号（b46）。
 * 打开自动检测（无新版静默）+ 关于页手动版本检测（有反馈）；
 * 查到新版先弹窗，用户确认才下载，下载后校验包名/版本/签名再弹安装。
 */
internal object AppUpdate {
    private const val API = "https://api.github.com/repos/yeyuemin/xiaocheng-player/releases/latest"
    private var checking = false
    private var autoChecked = false

    fun checkAuto(activity: Activity, scope: CoroutineScope) {
        if (autoChecked) return
        autoChecked = true
        check(activity, scope, manual = false)
    }

    fun checkManual(activity: Activity, scope: CoroutineScope) = check(activity, scope, manual = true)

    private fun check(activity: Activity, scope: CoroutineScope, manual: Boolean) {
        if (checking) {
            if (manual) Toast.makeText(activity, "正在检测更新…", Toast.LENGTH_SHORT).show()
            return
        }
        checking = true
        if (manual) Toast.makeText(activity, "正在检测更新…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetchLatest(activity) } }
            checking = false
            if (activity.isFinishing || activity.isDestroyed) return@launch
            result.onFailure {
                if (manual) Toast.makeText(activity, "检测失败，请检查网络后重试", Toast.LENGTH_LONG).show()
            }.onSuccess { info ->
                when {
                    info == null -> if (manual) Toast.makeText(activity, "暂无可用更新", Toast.LENGTH_SHORT).show()
                    info.newer -> promptDownload(activity, scope, info)
                    manual -> Toast.makeText(activity, "已是最新版本 ${info.currentLabel}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private data class Info(
        val tag: String,
        val notes: String,
        val apkUrl: String,
        val apkSize: Long,
        val remoteCode: Long,
        val currentCode: Long,
        val currentLabel: String,
        val newer: Boolean,
    )

    private fun fetchLatest(activity: Activity): Info? {
        val conn = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "XiaochengPlayer")
        }
        if (conn.responseCode != 200) return null
        val json = conn.inputStream.bufferedReader().use { it.readText() }
        val root = JsonParser.parseString(json).asJsonObject
        val tag = root.get("tag_name")?.asString ?: return null
        val body = root.get("body")?.takeIf { !it.isJsonNull }?.asString ?: ""
        var apkUrl = ""
        var apkSize = 0L
        root.getAsJsonArray("assets")?.forEach { el ->
            val a = el.asJsonObject
            val name = a.get("name")?.asString ?: ""
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = a.get("browser_download_url")?.asString ?: ""
                apkSize = a.get("size")?.asLong ?: 0L
            }
        }
        if (apkUrl.isBlank()) return null
        val pkg = activity.packageManager.getPackageInfo(activity.packageName, 0)
        val currentCode = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()
        val remoteCode = Regex("""versionCode\s*[:：]\s*(\d+)""").find(body)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val newer = when {
            remoteCode > 0 -> remoteCode > currentCode
            else -> {
                // 说明没写 versionCode 时退回比 build 号：当前 build 无法从 versionName 得知，
                // 用 versionCode 末段近似（2000026 对应 b46 起逐版递增），仅作兜底。
                val build = Regex("""-b(\d+)""").find(tag)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                build > 0 && (2000000L + build - 20) > currentCode
            }
        }
        return Info(tag, body, apkUrl, apkSize, remoteCode, currentCode, pkg.versionName ?: "", newer)
    }

    private fun promptDownload(activity: Activity, scope: CoroutineScope, info: Info) {
        val sizeText = if (info.apkSize > 0) "（约 ${info.apkSize / 1024 / 1024} MB）" else ""
        AlertDialog.Builder(activity)
            .setTitle("发现新版本 ${info.tag.removePrefix("v")}")
            .setMessage("有新版本可更新$sizeText，是否下载？\n下载完成后会提示安装。")
            .setPositiveButton("下载") { _, _ -> download(activity, scope, info) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun download(activity: Activity, scope: CoroutineScope, info: Info) {
        Toast.makeText(activity, "正在下载更新…", Toast.LENGTH_LONG).show()
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(activity.cacheDir, "app_update").apply { mkdirs() }
                    val out = File(dir, "xiaocheng-player-update.apk")
                    val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 20000
                        readTimeout = 60000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "XiaochengPlayer")
                    }
                    conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
                    out
                }.getOrNull()
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch
            if (file == null || !verify(activity, file, info)) {
                Toast.makeText(activity, "下载失败或校验不通过，已取消更新", Toast.LENGTH_LONG).show()
                return@launch
            }
            AlertDialog.Builder(activity)
                .setTitle("下载完成")
                .setMessage("新版本 ${info.tag.removePrefix("v")} 已下载，是否安装？")
                .setPositiveButton("安装") { _, _ -> install(activity, file) }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    /** 校验包名、versionCode 大于当前、签名与当前应用一致。 */
    private fun verify(activity: Activity, file: File, info: Info): Boolean {
        val pm = activity.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        if (archive.packageName != activity.packageName) return false
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode
        else @Suppress("DEPRECATION") archive.versionCode.toLong()
        if (archiveCode <= info.currentCode) return false
        if (info.remoteCode > 0 && archiveCode != info.remoteCode) return false
        val current = pm.getPackageInfo(activity.packageName, flags)
        return certDigests(current) == certDigests(archive) && certDigests(current).isNotEmpty()
    }

    private fun certDigests(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners?.toList() ?: emptyList()
        } else {
            @Suppress("DEPRECATION") info.signatures?.toList() ?: emptyList()
        }
        return sigs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun install(activity: Activity, file: File) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activity.startActivity(intent) }
            .onFailure { Toast.makeText(activity, "无法打开安装界面", Toast.LENGTH_LONG).show() }
    }
}
