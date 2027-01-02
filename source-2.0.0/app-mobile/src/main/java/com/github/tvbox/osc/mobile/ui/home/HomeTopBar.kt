@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import coil3.compose.SubcomposeAsyncImage
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.modern.ModernIcons
import com.github.tvbox.osc.mobile.ui.wallpaper.wallpaperSurface

/** 顶栏高度，不含状态栏 */
val TopBarHeight = 50.dp

/** 顶栏：接口入口 + 站源名 + 历史/搜索/样式常驻，筛选/推送/收藏收进下拉菜单。 */
@Composable
fun HomeTopBar(
    sourceName: String,
    logoUrl: String,
    onLogoClick: () -> Unit,
    onLogoLongClick: () -> Unit,
    onTitleClick: () -> Unit,
    onSearch: () -> Unit,
    onPush: () -> Unit,
    onHistory: () -> Unit = {},
    onFavorite: () -> Unit = {},
    showFilters: Boolean = false,
    hasFilters: Boolean = false,
    onToggleFilters: () -> Unit = {},
    trailingActions: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val floatingPush by HomePushPreferences.floating.collectAsStateWithLifecycle()
    Row(
        Modifier
            .fillMaxWidth()
            .background(wallpaperSurface(scheme.surface))
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .height(TopBarHeight)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hasLogo = logoUrl.isNotBlank()
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .then(if (hasLogo) Modifier else Modifier.background(scheme.primaryContainer))
                .combinedClickable(
                    onClick = onLogoClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLogoLongClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (hasLogo) {
                SubcomposeAsyncImage(
                    // 32dp 的容器很小，动图 logo 按 120px 解码，避免被降采样成静态单帧
                    model = rememberPicModel(logoUrl, sizePx = 120),
                    contentDescription = "接口配置",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { },
                    error = {
                        Icon(
                            Icons.Rounded.LiveTv,
                            contentDescription = "接口配置",
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
            } else {
                Icon(
                    Icons.Rounded.LiveTv,
                    contentDescription = "接口配置",
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .clickable(onClick = onTitleClick),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = sourceName.ifBlank { "T4" },
                style = MaterialTheme.typography.titleMedium,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(velocity = 30.dp),
            )
        }
        // 右上常驻历史+搜索+样式+展开箭头，筛选等收进下拉菜单，点击箭头展开、再点或点外部收起
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            BarIcon(Icons.Outlined.History, "播放历史", scheme.onSurfaceVariant, onHistory)
            BarIcon(Icons.Rounded.Search, "搜索", scheme.onSurfaceVariant, onSearch)
            trailingActions()
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                BarIcon(
                    Icons.Rounded.KeyboardArrowDown,
                    "更多",
                    scheme.primary,
                    { menuExpanded = !menuExpanded },
                    size = 20.dp,
                    glass = false,
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.width(142.dp).border(1.dp, scheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = scheme.surfaceContainerHigh.copy(alpha = 0.97f),
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp,
                ) {
                    // 筛选始终显示：无筛选数据时置灰，点击提示，不消失
                    DropdownMenuItem(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        text = { Text("筛选", modifier = Modifier.offset(x = (-6).dp), color = if (hasFilters) Color.Unspecified else scheme.onSurfaceVariant.copy(alpha = 0.45f)) },
                        leadingIcon = {
                            Icon(
                                if (showFilters && hasFilters) Icons.Rounded.FilterAlt else Icons.Rounded.FilterAltOff,
                                contentDescription = null,
                                tint = when {
                                    !hasFilters -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    showFilters -> scheme.primary
                                    else -> scheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            if (hasFilters) onToggleFilters()
                            else Toast.makeText(context, "当前分类暂无筛选", Toast.LENGTH_SHORT).show()
                        },
                    )
                    if (!floatingPush) {
                        DropdownMenuItem(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            text = { Text("推送", modifier = Modifier.offset(x = (-6).dp)) },
                            leadingIcon = { Icon(ModernIcons.Push, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { menuExpanded = false; onPush() },
                        )
                    }
                    DropdownMenuItem(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        text = { Text("我的收藏", modifier = Modifier.offset(x = (-6).dp)) },
                        leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { menuExpanded = false; onFavorite() },
                    )
                }
            }
        }
        Spacer(Modifier.width(0.dp))
    }
}

/** 顶栏/分类栏图标按钮统一规格：34x40 点击区 + 32dp 玻璃圆形底衬 + 21dp 图标；展开箭头无底衬 */
@Composable
fun BarIcon(
    icon: ImageVector,
    contentDescription: String?,
    tint: Color,
    onClick: () -> Unit,
    size: Dp = 21.dp,
    glass: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.4f
    Box(
        Modifier
            .size(width = 34.dp, height = 40.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .then(
                    if (glass) {
                        Modifier
                            .clip(CircleShape)
                            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f))
                            .border(1.dp, if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f), CircleShape)
                    } else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size))
        }
    }
}
