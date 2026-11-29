package com.galstruo.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 可折叠区块 —— 「更多」里的每一项。
 *
 * ## 为什么需要"摘要"
 * 用户要求「简介的页面里藏特别多功能」。但折叠有个致命问题：
 * **一个只有标题的折叠行，用户不知道里面有没有东西，所以不会点。**
 *
 * 加了摘要就完全不同：
 * ```
 * 内容雷达                                   ›
 * 12 个标签 · 3 个雷点
 * ```
 * 这行字的作用不是"展示信息"，而是**证明里面确实有东西**。
 * 有摘要的折叠 = 藏起来的功能；没有摘要的折叠 = 看起来是空的。
 *
 * 这是「藏」和「缺」的唯一区别。
 *
 * ## 为什么用 Row 而不是 M3 的 ListItem
 * `ListItem` 自带 56dp 最小高度 + 16dp 内边距，在"更多"这种密集区
 * 会显得松散。这里要的是紧凑的折叠条目，自己拼 Row 更可控。
 * 但间距、字号、箭头位置全部按 M3 list item 的规格来。
 *
 * @param summary 一句话说明里面有什么。**必填**，不要传 null 或空串
 */
@Composable
fun CollapsibleRow(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }

    // 箭头旋转：0° = 收起，180° = 展开。
    // 用 spring 而不是 tween，和项目里其他按钮的手感统一
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = com.galstruo.app.ui.theme.Motion.slide(),
        label = "arrow_rotation",
    )

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .springClickable(pressScale = 0.985f) { expanded = !expanded }
                // ============================================================
                // ★ 水平 padding（用户报「内容雷达和同会社作品这两行字出屏幕了」）
                // ============================================================
                //
                // 之前只有 `.padding(vertical = 11.dp)` —— **没有水平 padding**。
                // 而调用方（详情页）也没给这个 Row 加左右边距：
                // ```
                // item(key = "more_radar") {
                //     CollapsibleRow(title = "内容雷达", ...)   ← 直接 fillMaxWidth
                // }
                // ```
                // 于是标题文字从屏幕 x=0 开始画，右边也顶到屏幕边缘 ——
                // 视觉上就是"字出屏幕了"。
                //
                // 用 Sp.gutter（和其他所有区块的左右边距同一个常量），
                // 保证「更多」里的每一行和上面的简介/资源区左右对齐。
                .padding(horizontal = Sp.gutter, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = AppText.rowTitle,
                    // 标题不着色 —— 用户要求
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (summary.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        summary,
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = com.galstruo.app.ui.theme.Motion.enter(),
            ) + fadeIn(animationSpec = com.galstruo.app.ui.theme.Motion.fade()),
            exit = shrinkVertically(
                animationSpec = com.galstruo.app.ui.theme.Motion.exit(),
            ) + fadeOut(animationSpec = com.galstruo.app.ui.theme.Motion.fade()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    // 内容区同样要水平边距 —— 否则展开后的文字也会贴到屏幕边。
                    // 注意这里是**额外**的 gutter：折叠行的标题已经吃掉一层，
                    // 内容区再吃一层会让内容比标题更缩进，形成层级感
                    // （标题在 gutter，内容在 gutter + item）。
                    .padding(start = Sp.item, end = Sp.gutter)
                    .padding(bottom = Sp.item),
            ) {
                content()
            }
        }
    }
}

/**
 * 「更多」区块的小标题。
 *
 * 用全大写 + 字距 + outline 色，是 M3 里表达"这是一个分区"的最轻方式：
 * 不需要卡片、不需要分隔线、不需要背景，只有一行字。
 */
@Composable
fun MoreSectionHeader(modifier: Modifier = Modifier) {
    Text(
        "更多",
        style = AppText.metaTiny,
        color = MaterialTheme.colorScheme.outline,
        // ============================================================
        // ★ 水平 padding（用户报「更多两个字有三分之一露在屏幕外面」）
        // ============================================================
        //
        // 之前只有 `.padding(top = Sp.chunk, bottom = 2.dp)` —— 没有左右边距。
        // 调用方 `item(key = "more_header") { MoreSectionHeader() }` 也没给，
        // 于是文字的起笔位置就在屏幕 x=0，字被屏幕边缘切掉一部分。
        //
        // 加 Sp.gutter 后和下面的折叠行、上面的资源区左边缘完全对齐。
        modifier = modifier.padding(
            start = Sp.gutter,
            end = Sp.gutter,
            top = Sp.chunk,
            bottom = 2.dp,
        ),
    )
}
