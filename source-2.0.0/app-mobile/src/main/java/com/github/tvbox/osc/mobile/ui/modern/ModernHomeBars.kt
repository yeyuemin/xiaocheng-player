package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.ui.home.centerLazyItem
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel
import com.github.tvbox.osc.mobile.ui.player.CinemaIcons
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import kotlinx.coroutines.flow.first

/** 首页头部：接口 logo + 站源名 + 历史/搜索/样式常驻，筛选/推送/收藏收进下拉菜单 */
@Composable
internal fun ModernHomeHeader(
    sourceName: String,
    logoUrl: String,
    onLogoClick: () -> Unit,
    onLogoLongClick: () -> Unit,
    onTitleClick: () -> Unit,
    onSearch: () -> Unit,
    onPush: () -> Unit,
    onHistory: () -> Unit,
    onFavorite: () -> Unit,
    showCategoryActions: Boolean,
    showFilters: Boolean = false,
    hasFilters: Boolean = false,
    onToggleFilters: () -> Unit = {},
    displayStyle: ListDisplayStyle,
    onCycleStyle: () -> Unit,
    height: Dp,
) {
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val floatingPush by com.github.tvbox.osc.mobile.ui.home.HomePushPreferences.floating.collectAsStateWithLifecycle()
    // 单行：logo · 站源名 ⌄ ……… 历史 ⌄。右侧按钮无底色，34 点按区里 22 的图标，
    // 外层右边距 10 → 最后一个图标右缘落在 16 的页面边距上，和下面分类栏工具钮同一条竖线
    Row(
        Modifier.fillMaxWidth().height(height).padding(start = ModernTokens.PagePadding, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hasLogo = logoUrl.isNotBlank()
        Box(
            Modifier
                .size(30.dp)
                .modernClick(
                    pressed = 0.88f,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLogoLongClick()
                    },
                    onClick = onLogoClick,
                )
                .clip(CircleShape)
                .then(if (hasLogo) Modifier else Modifier.background(palette.accentSoft)),
            contentAlignment = Alignment.Center,
        ) {
            val fallback: @Composable () -> Unit = {
                Icon(ModernIcons.Tv, contentDescription = "接口配置", tint = palette.accent, modifier = Modifier.size(17.dp))
            }
            if (hasLogo) {
                SubcomposeAsyncImage(
                    // 30dp 的容器很小，动图 logo 按 120px 解码，避免被降采样成静态单帧
                    model = rememberPicModel(logoUrl, sizePx = 120),
                    contentDescription = "接口配置",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { },
                    error = { fallback() },
                )
            } else {
                fallback()
            }
        }
        Spacer(Modifier.width(10.dp))
        // 外层吃掉全部剩余宽度；里面的「站源名 ⌄」只按内容宽，过长时省略，右边空白不误触换源
        Box(Modifier.weight(1f).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
            Row(
                Modifier.modernClick(pressed = 0.97f, onClick = onTitleClick).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    sourceName.ifBlank { "T4" },
                    color = palette.label,
                    // 20 太抢眼，压过了下面的分类和内容；17 和右侧 20 的图标视觉重量相当
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(3.dp))
                Icon(ModernIcons.ChevronDown, contentDescription = "切换站源", tint = palette.secondary, modifier = Modifier.size(16.dp))
            }
        }
        // 右上常驻历史+搜索+样式+展开箭头，筛选等收进下拉菜单，点击箭头展开、再点或点外部收起
        ModernIconButton(ModernIcons.History, "播放历史", onClick = onHistory, size = 34.dp, iconSize = 21.dp, filled = true, bordered = true)
        Spacer(Modifier.width(2.dp))
        ModernIconButton(ModernIcons.Search, "搜索", onClick = onSearch, size = 34.dp, iconSize = 21.dp, filled = true, bordered = true)
        if (showCategoryActions) {
            Spacer(Modifier.width(2.dp))
            ModernIconButton(modernStyleIcon(displayStyle), displayStyle.label, onClick = onCycleStyle, size = 34.dp, iconSize = 21.dp, filled = true, bordered = true)
        }
        Spacer(Modifier.width(2.dp))
        var menuExpanded by remember { mutableStateOf(false) }
        Box {
            ModernIconButton(
                ModernIcons.ChevronDown, "更多",
                onClick = { menuExpanded = !menuExpanded },
                size = 28.dp, iconSize = 20.dp,
                tint = palette.accent, filled = false,
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.width(142.dp).border(1.dp, palette.separator, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                containerColor = palette.card.copy(alpha = 0.97f),
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
            ) {
                // 筛选始终显示：无筛选数据时置灰，点击提示，不消失
                DropdownMenuItem(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    text = { Text("筛选", modifier = Modifier.offset(x = (-6).dp), color = if (hasFilters) Color.Unspecified else palette.secondary.copy(alpha = 0.45f)) },
                    leadingIcon = {
                        Icon(
                            ModernIcons.Filter,
                            contentDescription = null,
                            tint = when {
                                !hasFilters -> palette.secondary.copy(alpha = 0.45f)
                                showFilters -> palette.accent
                                else -> palette.secondary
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
                    leadingIcon = { Icon(ModernIcons.Heart, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { menuExpanded = false; onFavorite() },
                )
            }
        }
    }
}

/** 分类栏：反色胶囊页签（选中的滚到中间）；筛选收进头部下拉菜单 */
@Composable
internal fun ModernCategoryBar(
    classes: List<CategoryItem>,
    selectedTypeId: String,
    canGoBack: Boolean,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
) {
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var firstLayout by remember { mutableStateOf(true) }
    LaunchedEffect(selectedTypeId, classes.size) {
        val index = classes.indexOfFirst { it.id == selectedTypeId }
        if (index < 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        if (firstLayout) {
            firstLayout = false
            listState.scrollToItem(index)
        } else {
            centerLazyItem(listState, index, animate = true)
        }
    }
    // 右侧工具是 34 的点按区、22 的图标：外层留 10，图标右缘正好落在 16 的页面边距上，和头部右上按钮对齐
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(start = if (canGoBack) 8.dp else 0.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            ModernIconButton(ModernIcons.Back, "返回上一级", onClick = onBack, size = 20.dp, iconSize = 18.dp, filled = false)
        }
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxHeight().horizontalFadingEdges(start = if (canGoBack) 10.dp else 0.dp, end = 24.dp),
            contentPadding = PaddingValues(start = if (canGoBack) 4.dp else ModernTokens.PagePadding, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(LocalThemeConfig.current.homeCategorySpacingDp.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 站源分类 id 可能重复，key 附索引防崩溃
            itemsIndexed(classes, key = { index, item -> "${item.id}#$index" }) { _, item ->
                val selected = item.id == selectedTypeId
                CategoryTab(item.name, selected) {
                    if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(item.id)
                }
            }
        }
    }
}

/** 分类页签：选中是强调色胶囊（跟主题走），未选中只有文字 */
@Composable
private fun CategoryTab(name: String, selected: Boolean, onClick: () -> Unit) {
    val palette = modernPalette()
    val bg by animateColorAsState(if (selected) palette.accent else palette.accent.copy(alpha = 0f), tween(220), label = "tabBg")
    val fg by animateColorAsState(if (selected) palette.onAccent else palette.secondary, tween(220), label = "tabFg")
    Box(
        Modifier
            .height(28.dp)
            .modernClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            // 未选中项没有背景，不能再叠加固定左右留白，否则设置为 0 时视觉间距仍很大。
            // 选中胶囊保留内边距，保证选中态的点击和视觉尺寸。
            .padding(horizontal = if (selected) 7.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

internal fun modernStyleIcon(style: ListDisplayStyle): ImageVector = when (style) {
    // 图标与当前页面格式对应：网格(三列)小格/大网格(两列)大格、列表/列表二互换
    ListDisplayStyle.Grid -> ModernIcons.GridDense
    ListDisplayStyle.LargeGrid -> ModernIcons.Grid
    ListDisplayStyle.Banner, ListDisplayStyle.Card -> CinemaIcons.Aspect
    ListDisplayStyle.List -> ModernIcons.ListBlocks
    ListDisplayStyle.List2, ListDisplayStyle.TextList -> ModernIcons.ListRows
}
