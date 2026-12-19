package com.galstruo.app.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 滚动式页面标题（零背景）。
 *
 * ## 它解决的是「顶部白条」
 * 旧的 [com.galstruo.app.ui.components.OverlayTopBar] 是一个**固定浮层**：
 * 它有自己的背景色，滚动时从不透明渐变到更不透明。
 * 那条色带就是用户反复说的"顶部白条"。
 *
 * 根治办法不是"把白条调透明"——只要它还是固定层，就总有边界。
 * 真正干净的做法是：**标题本身就是列表的第一项**，跟着内容一起滚走。
 * 这样根本不存在"固定层"，也就不可能有白条。
 *
 * ## 为什么单独做一个组件而不是改造 OverlayTopBar
 * `OverlayTopBar` 被 8 个页面用着，直接改它的行为风险太大
 * （有些页面可能需要固定栏，比如搜索页的输入框）。
 * 新建一个组件，逐步替换，出问题也只影响替换过的页面。
 *
 * ## 用法
 * 必须在 LazyColumn / LazyVerticalGrid 的 `item {}` 里调用：
 * ```kotlin
 * LazyColumn(contentPadding = PaddingValues(top = statusBarsTop)) {
 *     item { ScrollTitle("下载", onBack = ...) }
 *     items(list) { ... }
 * }
 * ```
 * 注意 `contentPadding` 要自己加状态栏高度 —— 因为这个组件
 * 不再是浮层，不再消费 statusBar inset。
 */
@Composable
fun ScrollTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    /** 右侧额外内容（比如刷新按钮） */
    actions: @Composable (() -> Unit)? = null,
) = com.galstruo.app.ui.SizedPart("标题") {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) Sp.item else Sp.wide, end = Sp.wide)
            .padding(top = Sp.item, bottom = Sp.item),
        verticalAlignment = Alignment.CenterVertically,
        // ============================================================
        // 返回键 ↔ 标题的间距
        // ============================================================
        //
        // 用户要求：返回键「和其他文字靠的太紧了」，间距自己调整。
        //
        // 之前是 `Sp.item` = 12dp。问题在于：
        // 返回图标本身是 21dp 宽（在 40dp 命中区里居中，视觉左右各留约 9.5dp），
        // 所以 12dp 的容器间距减去图标内缩后，**视觉间距只有约 22dp**，
        // 而标题是 `pageTitle` 字号，字重实、笔画粗 ——
        // 两者贴在一起时标题像被图标"顶"着，读起来很挤。
        //
        // 改成 `Sp.wide` = 20dp：视觉间距约 30dp，
        // 与 Material 里「导航图标 ↔ 标题」的推荐间距（16~24dp 容器间距）
        // 的上界对齐。标题也因此略微右移，与下方内容的左边缘更接近。
        horizontalArrangement = Arrangement.spacedBy(Sp.wide),
    ) {
        if (onBack != null) {
            // 返回键：40dp 命中区，按下有回弹
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .springClickable(pressScale = 0.88f, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (onBack != null) AppText.pageTitle.copy(fontSize = AppText.pageTitle.fontSize * 0.72f)
                else AppText.pageTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                // ★ 修：副标题原来只有 maxLines=1，没有 overflow。
                // 下载页的副标题是「3 个进行中 · 已完成 27 个」（拼接串），
                // 频道页是「148 部」，历史页是「最近 50 条」——
                // 这些都可能因为字体放大档而超宽。
                // 默认的 Clip 会把最后一个字切一半，加 Ellipsis 才是正常省略。
                Text(
                    subtitle,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        actions?.invoke()
    }
}

/**
 * 页面级的状态栏顶部间距。
 *
 * 因为滚动式标题不再消费 statusBar inset，列表的 contentPadding
 * 必须自己加上这一块。这个函数就是那个值。
 */
@Composable
fun scrollTitleTopPadding(): androidx.compose.ui.unit.Dp {
    return WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
}
