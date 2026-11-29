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
 *   - 下滑收起:`translateY = -offset`(见下面的 [hideOnScroll])
 *   传 0 表示页面没有滚动折叠行为(二级页面)。
 * @param showTitle 是否显示标题。配合 [scrollOffset] 一起用;二级页面直接 true。
 * @param hideOnScroll 滚动时是否让整条顶栏向上收起。
 *   用户要求:「gal 详情的返回 分享 收藏键应该和首页一样做下滑收回」。
 *
 * 刻意**不加 blur**:`Modifier.blur` 需要 API 31,minSdk 26 上静默无效,
 * 会造成"两台机器两种观感"。也**不加阴影**:顶栏已经没有底色,
 * 阴影只会和悬浮胶囊底栏叠成"浮起两片"。
 */
@Composable
fun OverlayTopBar(
    title: String,
    modifier: Modifier = Modifier,
    scrollOffset: Float = 0f,
    showTitle: Boolean = true,
    /**
     * 滚动时整条顶栏向上收起。
     *
     * 用户要求：「gal 详情的返回 分享 收藏键应该和首页一样做下滑收回」。
     *
     * 实现：位移 = -scrollOffset，封顶收起到自身高度。
     * 不透明度同时从 1 淡到 0.6 —— 只位移不淡出的话，
     * 收起一半时那几个圆钮会半挂在那里，比直接消失更难看。
     */
    hideOnScroll: Boolean = false,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val titleAlpha = if (showTitle) (scrollOffset / 24f).coerceIn(0f, 1f) else 0f
    // 顶栏总高 = 状态栏 + 56。整体从屏幕 y=0 开始画,
    // 所以状态栏那一段也在顶栏的绘制范围内 —— 内容永远不会从状态栏区域透出来。
    val totalHeight = statusBar + Sp.topBarHeight

    // 收起位移：滚动多少收多少，最多收到整条高度
    val hideDistance = if (hideOnScroll) {
        scrollOffset.coerceIn(0f, with(androidx.compose.ui.platform.LocalDensity.current) {
            totalHeight.toPx()
        })
    } else 0f
    val barAlpha = if (hideOnScroll) {
        (1f - (hideDistance / 240f)).coerceIn(0.35f, 1f)
    } else 1f

    Box(
        modifier
            .fillMaxWidth()
            .height(totalHeight)
            .graphicsLayer {
                translationY = -hideDistance
                alpha = barAlpha
            },
    ) {
        // ============================================================
        // ★ 顶栏不垫任何底色（用户明确要求）
        // ============================================================
        //
        // 用户原话：
        // > 作品详情页的最上方的标题和返回下面不要垫白底
        //
        // 之前这里有两层：
        //   1. `background(surfaceContainerLowest.copy(alpha = 0.92 * progress))` —— 一层白
        //   2. `shadow(elevation = 2.dp * progress)` —— 滚动时的浮起阴影
        // 滚一下那层白就压上来，看起来像页面顶部贴了一条白色横杠。
        //
        // 现在两层都删掉。依靠：
        // - **按钮自身的毛玻璃底**（见下面的 IconButton 包裹）——
        //   返回键、收藏键都带自己的半透明圆底，压在任何封面图上都看得清
        // - **标题文字自带柔和投影** —— 压在浅色封面上也不会糊
        //
        // 于是整个顶栏区域是"透明"的：一张图 / 一段文字直接延伸到状态栏下面，
        // 没有任何色块边界。这才是类原生的做法。
        //
        // ---- 底部 hairline 也删掉了 ----
        // 既然连底色都没有，一条分隔线就更没有存在的理由。

        // ---- 内容行：对齐到底部 56dp 区域（上方是状态栏占位） ----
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
                    .graphicsLayer {
                        alpha = if (showTitle) 1f else titleAlpha
                        // 顶栏没有底色了，标题压在封面图上会糊。
                        // 加一点点柔和投影，让文字在任何背景上都读得出来 ——
                        // 这比"垫一条白底"轻得多，也不会切出色块边界。
                        shadowElevation = 6f
                        shape = RectangleShape
                        clip = false
                    },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                content = actions,
            )
        }
    }
}

/** 带返回键的悬浮顶栏（二级页面） */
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
            // 顶栏不再垫白底，所以按钮必须有**自己的**半透明圆底，
            // 否则压在浅色封面图上会看不清（白图标配白背景）。
            //
            // 用 primaryContainer 的低透明度而不是纯白：
            // 纯白在浅色页面上「消失」，primaryContainer 带一点色调，
            // 无论封面是深是浅都能看出这是一个可点的圆。
            GhostIconButton(onClick = onBack, contentDescription = "返回") {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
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
