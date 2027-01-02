package com.github.tvbox.osc.mobile

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.view.View
import android.widget.TextView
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

    /**
     * 第三款 · 极简高级：纯白大字排版、右侧大号 build 号、当前/最新版本左右对齐、
     * 取消浅灰 + 立即下载橙色按钮。流程同计算器三步同框：
     * ①后台检测弹框显示新旧版本 ②点下载同框显示进度条/百分比/大小（下载中不可取消）
     * ③下载完成按钮变「立即安装」；失败同框可重新下载。
     */
    private fun promptDownload(activity: Activity, scope: CoroutineScope, info: Info) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun roundBg(color: String, radiusDp: Int) = GradientDrawable().apply {
            setColor(Color.parseColor(color)); cornerRadius = dp(radiusDp).toFloat()
        }
        fun text(t: String, size: Float, color: String, bold: Boolean = false) = TextView(activity).apply {
            text = t; textSize = size; setTextColor(Color.parseColor(color))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        val latestLabel = "V" + info.tag.removePrefix("v")
        val badgeLabel = Regex("""-b(\d+)""").find(info.tag)?.let { "b" + it.groupValues[1] }
            ?: info.tag.removePrefix("v")
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#FFFFFF", 24); setPadding(dp(26), dp(24), dp(26), dp(22))
        }
        // 顶部：橙点 + UPDATE
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Color.parseColor("#F26A2E"))
            }
        }, LinearLayout.LayoutParams(dp(10), dp(10)))
        topRow.addView(text("UPDATE", 12f, "#9A958E").apply { letterSpacing = 0.18f },
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        card.addView(topRow)
        // 标题左 + 大号 build 号右
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val title = text("发现\n新版本", 30f, "#161616", true).apply { setLineSpacing(dp(4).toFloat(), 1f) }
        val badge = text(badgeLabel, 32f, "#F26A2E", true).apply { gravity = Gravity.END }
        titleRow.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(badge, LinearLayout.LayoutParams(-2, -2))
        card.addView(titleRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        // 发丝线
        card.addView(View(activity).apply { setBackgroundColor(Color.parseColor("#ECE7E0")) },
            LinearLayout.LayoutParams(-1, dp(1).coerceAtLeast(1)).apply { topMargin = dp(18); bottomMargin = dp(16) })
        // 当前 / 最新版本左右对齐
        fun versionRow(label: String, value: String, valueColor: String, bold: Boolean): LinearLayout {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(text(label, 14f, "#8A857E"), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text(value, 14f, valueColor, bold))
            return row
        }
        card.addView(versionRow("当前版本", "V" + info.currentLabel, "#333333", false))
        card.addView(versionRow("最新版本", latestLabel, "#F26A2E", true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val question = text("现在下载更新吗？", 15f, "#555555")
        card.addView(question, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        // 同框下载进度：细线进度条 + 百分比/大小
        val progressBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
        }
        val barRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val barFill = View(activity).apply { background = roundBg("#F26A2E", 999) }
        val barRest = View(activity).apply { background = roundBg("#F0E9E2", 999) }
        barRow.addView(barFill, LinearLayout.LayoutParams(0, dp(4), 0f))
        barRow.addView(barRest, LinearLayout.LayoutParams(0, dp(4), 100f))
        progressBox.addView(barRow, LinearLayout.LayoutParams(-1, dp(4)))
        val progressText = text("", 13f, "#8A857E")
        progressBox.addView(progressText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        card.addView(progressBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        // 按钮：取消浅灰 / 主按钮橙色
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = text("取消", 16f, "#666666").apply {
            gravity = Gravity.CENTER; background = roundBg("#F4F2EF", 14); setPadding(0, dp(14), 0, dp(14))
        }
        val ok = text("立即下载", 16f, "#FFFFFF", true).apply {
            gravity = Gravity.CENTER; background = roundBg("#F26A2E", 14); setPadding(0, dp(14), 0, dp(14))
        }
        row.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
        row.addView(ok, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })

        var stage = 1 // 1 待下载 2 下载中 3 待安装 4 失败
        var downloaded: File? = null
        fun setProgress(pct: Int, done: Long, total: Long) {
            val p = pct.coerceIn(0, 100)
            (barFill.layoutParams as LinearLayout.LayoutParams).weight = p.toFloat()
            (barRest.layoutParams as LinearLayout.LayoutParams).weight = (100 - p).toFloat()
            barRow.requestLayout()
            badge.text = "$p%"
            progressText.text = if (total > 0) {
                "下载中 $p% · ${"%.1f".format(done / 1048576.0)} MB / ${"%.1f".format(total / 1048576.0)} MB"
            } else "下载中 $p%"
        }
        fun startDownload() {
            stage = 2
            dialog.setCancelable(false)
            title.text = "正在\n下载"
            question.visibility = View.GONE
            progressBox.visibility = View.VISIBLE
            setProgress(0, 0, info.apkSize)
            cancel.isEnabled = false; cancel.alpha = 0.45f
            ok.isEnabled = false; ok.text = "下载中…"; ok.background = roundBg("#F5A97E", 14)
            scope.launch {
                var lastPct = -1
                val file = try {
                    withContext(Dispatchers.IO) {
                        val dir = File(activity.cacheDir, "app_update").apply { mkdirs() }
                        val out = File(dir, "xiaocheng-player-update.apk")
                        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 20000
                            readTimeout = 60000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "XiaochengPlayer")
                        }
                        val total = if (info.apkSize > 0) info.apkSize else conn.contentLengthLong
                        conn.inputStream.use { input ->
                            out.outputStream().use { output ->
                                val buf = ByteArray(64 * 1024)
                                var done = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    output.write(buf, 0, n)
                                    done += n
                                    val pct = if (total > 0) (done * 100 / total).toInt() else 0
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        withContext(Dispatchers.Main) {
                                            if (!activity.isFinishing && !activity.isDestroyed) setProgress(pct, done, total)
                                        }
                                    }
                                }
                            }
                        }
                        if (verify(activity, out, info)) out else null
                    }
                } catch (e: Exception) {
                    null
                }
                if (activity.isFinishing || activity.isDestroyed) return@launch
                cancel.isEnabled = true; cancel.alpha = 1f
                ok.isEnabled = true; ok.background = roundBg("#F26A2E", 14)
                dialog.setCancelable(true)
                if (file == null) {
                    stage = 4
                    title.text = "下载\n失败"
                    badge.text = "!"
                    question.text = "下载或校验未通过，重新下载吗？"
                    question.visibility = View.VISIBLE
                    progressBox.visibility = View.GONE
                    ok.text = "重新下载"
                } else {
                    stage = 3
                    downloaded = file
                    title.text = "下载\n完成"
                    badge.text = "✓"
                    setProgress(100, info.apkSize, info.apkSize)
                    progressText.text = "下载完成 · ${"%.1f".format(info.apkSize / 1048576.0)} MB"
                    question.text = "新版本已下载，现在安装吗？"
                    question.visibility = View.VISIBLE
                    ok.text = "立即安装"
                }
            }
        }
        cancel.setOnClickListener { if (stage != 2) dialog.dismiss() }
        ok.setOnClickListener {
            when (stage) {
                1, 4 -> startDownload()
                3 -> downloaded?.let { dialog.dismiss(); install(activity, it) }
            }
        }
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((activity.resources.displayMetrics.widthPixels * 0.86).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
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
