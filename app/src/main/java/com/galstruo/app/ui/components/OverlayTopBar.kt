package com.galstruo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.offset
import com.galstruo.app.ui.components.pageBackground
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 悬浮顶栏 —— 内容从它底下滚过去。
 *
 * ## BUG-1 的根因与修法(必读)
 *
 * 旧实现用了 [androidx.compose.material3.TopAppBar],它**默认带状态栏 windowInsets**,
 * 实际渲染高度 = 64dp + 状态栏高度(约 90~114dp);
 * 而内容预留的 `contentPadding.top` 是硬编码 `TopAppBarExpandedHeight + 4.dp = 68dp`。
 * 于是"实际遮住的高度"比"预留的空白"多出一个状态栏高度,第一个 item(筛选 chips)
 * 正好落在多出来的那一段里 —— 这就是用户看到的"白条盖住筛选按钮"。
 *
 * 修法(三件事必须同时成立):
 * 1. **不用 TopAppBar**,自己搭一个固定 [Sp.topBarHeight]=56dp 的 Box,高度完全确定;
 * 2. 状态栏高度由这里**显式**补上(页面内 y=0 已在状态栏下方时 `statusBars` 自动为 0,
 *    天然幂等,不会重复计算);
 * 3. [overlayTopBarHeight] 返回 `状态栏 + 56 + 8`,与这里渲染的总高**由同一套常量推出**。
 *
 * 教训:**"栏实际占多高"和"内容要留多少空"必须同源**,不能一处默认 inset、一处硬编码。
 */

/** 内容需要预留的顶部内边距:状态栏 + 顶栏 56 + 8dp 净空 */
@Composable
fun overlayTopBarHeight(): Dp {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return statusBar + Sp.topBarHeight + Sp.base
}

/** 不随状态栏变化的固定部分(页面内已消费 inset 时用它做 contentPadding) */
val OverlayTopBarPadding: Dp get() = Sp.topBarHeight + Sp.base

/**
 * 悬浮顶栏。
 *
 * @param scrollOffset 已滚动距离(dp)。用于两条直驱曲线:
 *   - `titleAlpha = offset / 24`(大字标题滚出 24dp 后小标题完全出现)
 *   - `scrimAlpha = 0.92 * offset / 56`(顶部时完全透明,滚到 56dp 达 0.92)
 *   传 0 表示页面没有滚动折叠行为(二级页面)。
 * @param showTitle 是否显示标题。配合 [scrollOffset] 一起用;二级页面直接 true。
 *
 * 刻意**不加 blur**:`Modifier.blur` 需要 API 31,minSdk 26 上静默无效,
 * 会造成"两台机器两种观感"。也**不加阴影**:边界靠 1dp hairline,
 * 阴影会和悬浮胶囊底栏叠成"浮起两片",正是要消除的松散感。
 */
@Composable
fun OverlayTopBar(
    title: String,
    modifier: Modifier = Modifier,
    scrollOffset: Float = 0f,
    showTitle: Boolean = true,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val titleAlpha = if (showTitle) (scrollOffset / 24f).coerceIn(0f, 1f) else 0f
    // 滚动进度:0 = 顶部完全透明,1 = 完全实心
    val progress = (scrollOffset / 56f).coerceIn(0f, 1f)
    // 顶栏总高 = 状态栏 + 56。整体从屏幕 y=0 开始画,
    // 所以状态栏那一段也在顶栏的绘制范围内 —— 内容永远不会从状态栏区域透出来。
    val totalHeight = statusBar + Sp.topBarHeight

    Box(
        modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        // ---- 背景层 ----
        //
        // ## 之前为什么会出"白条"
        // 旧实现有三层实色：
        //   1. 底层 `background(pageBackground)` —— 状态栏区域**任何时候**都是不透明的；
        //   2. 叠一层 `surfaceContainer.copy(alpha = progress)` —— 比页面底色深一档；
        //   3. 底部 hairline —— 滚动后出现的 1px 线。
        // 加起来就是一条从头到尾都存在的色带。用户说的"顶部白条"就是它。
        //
        // ## 现在的做法
        // **未滚动时完全透明**（progress = 0 → 什么都不画），
        // 只有内容真的滚到顶栏下面时才渐显半透明底 + 阴影。
        // 这样页面初始状态是"标题直接长在页面上"，没有任何色块边界。
        //
        // 用 `surfaceContainerLowest` 而不是 `pageBackground`：
        // 它和页面底色同明度，渐显时不会突然变深，视觉上像"内容被一层薄雾盖住"
        // 而不是"出现了一条横杠"。
        Box(
            Modifier
                .fillMaxWidth()
                .height(totalHeight)
                .shadow(elevation = 2.dp * progress, shape = RectangleShape, clip = false)
                .background(
                    MaterialTheme.colorScheme.surfaceContainerLowest
                        // 上限 0.92：留一点透，让下面的封面颜色还能透出来一点，
                        // 完全实心会在滚动时显得很闷
                        .copy(alpha = 0.92f * progress)
                ),
        )
        // ---- 底部 hairline:只在真正滚动后出现 ----
        // 阈值从 0.02 起：progress 刚离开 0 时不要立刻画线，
        // 否则手指一动就出现一条线，很跳。
        if (progress > 0.02f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(Sp.hairline)
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = ((progress - 0.02f) / 0.98f).coerceIn(0f, 1f) }
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            )
        }
        // ---- 内容行:对齐到底部 56dp 区域(上方是状态栏占位) ----
        Row(
            Modifier
                .fillMaxWidth()
                .height(Sp.topBarHeight)
                .align(Alignment.BottomCenter)
                .padding(start = Sp.gutter, end = Sp.base),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon()
            Text(
                title,
                style = AppText.barTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = if (showTitle) 1f else titleAlpha },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                content = actions,
            )
        }
    }
}

/** 带返回键的悬浮顶栏(二级页面) */
@Composable
fun OverlayTopBarWithBack(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    OverlayTopBar(
        title = title,
        modifier = modifier,
        showTitle = true,
        navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        actions = actions,
    )
}

/** 顶栏里的操作按钮(视觉 40dp / 触摸 48dp / 图标 20dp) */
@Composable
fun TopBarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription, modifier = Modifier.size(20.dp), tint = tint)
    }
}

/**
 * 供 [OverlayTopBar] 的 `navigationIcon` 参数使用的返回按钮。
 *
 * 单独暴露而不是让调用方写 IconButton,是为了保证**全 App 返回键的视觉一致**
 * (40dp 触摸区 / 20dp 图标 / onSurfaceVariant 色)。
 */
@Composable
fun OverlayTopBarWithBackNav(onBack: () -> Unit) {
    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
