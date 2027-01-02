package com.github.tvbox.osc.mobile.ui.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val ProjectUrl = "https://github.com/yeyuemin/xiaocheng-player"
private const val SiteUrl = "https://github.com/yeyuemin/xiaocheng-player/releases"
private const val TelegramUrl = "https://t.me/+XkWuQVOTD2VkNDA1"

/*
 * 关于：应用图标 + 名字 + 版本做头图，下面是一组链接卡片（官网、源码）、开源协议卡片和两条提醒，
 * 和新增接口同一套弹窗外观。
 */
@Composable
internal fun AboutDialog(
    version: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val openLink: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, "无法打开链接，请使用浏览器访问项目地址", Toast.LENGTH_SHORT).show()
        }
    }

    SettingsFormDialog(
        icon = Icons.Rounded.Info,
        iconColor = SettingsTint.Blue,
        title = "关于小橙播放器",
        confirmText = "我知道了",
        dismissText = null,
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        header = { AboutHero(version) },
    ) {
        // 链接
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            AboutLinkRow(Icons.Rounded.VerifiedUser, SettingsTint.Green, "版本检测", "当前版本 $version，点此检查更新") {
                // 更新逻辑在宿主 MainActivity，ui 插件经反射调用，避免类加载器耦合
                val act = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                    .firstOrNull { it is android.app.Activity } as? android.app.Activity
                val ok = act != null && runCatching {
                    act.javaClass.getMethod("checkAppUpdateManual").invoke(act)
                }.isSuccess
                if (!ok) Toast.makeText(context, "暂时无法检测更新", Toast.LENGTH_SHORT).show()
            }
            SettingsDivider(start = 50.dp)
            AboutLinkRow(Icons.Rounded.Public, SettingsTint.Teal, "发布页", SiteUrl.removePrefix("https://")) { openLink(SiteUrl) }
            SettingsDivider(start = 50.dp)
            AboutLinkRow(Icons.Rounded.Code, SettingsTint.Indigo, "项目主页", "源码、下载与更新日志") { openLink(ProjectUrl) }
            SettingsDivider(start = 50.dp)
            AboutLinkRow(Icons.Rounded.Send, SettingsTint.Blue, "官方 TG 频道", TelegramUrl.removePrefix("https://")) { openLink(TelegramUrl) }
        }

        // 开源协议
        AboutLicenseCard(
            onLicense = { openLink("$ProjectUrl/blob/main/LICENSE") },
            onNotice = { openLink("$ProjectUrl/blob/main/NOTICE") },
        )

        Text(
            "（鲸落影视二改）\n© 2027 by 小橙",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}

/** 头图：应用图标、名字、版本胶囊和一句介绍，居中 */
@Composable
private fun AboutHero(version: String) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val icon = remember(context) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(context.packageName)
            val bitmap = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            drawable.setBounds(0, 0, 192, 192)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
    Column(Modifier.fillMaxWidth().padding(start = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(72.dp)
                .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = scheme.primary.copy(alpha = 0.25f), spotColor = scheme.primary.copy(alpha = 0.35f))
                .clip(RoundedCornerShape(22.dp))
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(72.dp))
            } else {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("小橙播放器", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(
            if (version.isBlank()) "开发版" else "版本 $version",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.primary,
            modifier = Modifier
                .clip(CircleShape)
                .background(scheme.primary.copy(alpha = 0.10f))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "自娱自乐，侵权则删",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AboutLinkRow(icon: ImageVector, color: Color, title: String, detail: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconTile(icon, color, 28.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(detail, fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "打开$title", tint = scheme.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun AboutLicenseCard(onLicense: () -> Unit, onNotice: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.onSurface.copy(alpha = 0.035f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("开源协议", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, modifier = Modifier.weight(1f))
            SettingsBadge("AGPL-3.0", color = SettingsTint.Green)
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "收起开源协议" else "展开开源协议",
                tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
          Column {
        Spacer(Modifier.height(6.dp))
        Text(
            "本项目采用 AGPL-3.0 开源协议。上游代码与第三方组件遵循各自许可，详见「版权与来源声明」。",
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = scheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsFormChip(Icons.Rounded.Description, "协议全文", onClick = onLicense, modifier = Modifier.weight(1f).height(36.dp))
            SettingsFormChip(Icons.Rounded.VerifiedUser, "版权与来源声明", onClick = onNotice, modifier = Modifier.weight(1f).height(36.dp))
        }
          }
        }
    }
}
