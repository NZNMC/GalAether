package com.galstruo.app.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 平板模式下的左侧导航栏。
 *
 * ## 为什么是"侧边栏"而不是"更宽的底部栏"
 * 用户选了「左侧导航栏 + 右侧内容」。这个选择在大屏上是对的，理由：
 *
 * 1. **拇指热区**：手机竖屏时拇指在屏幕下半部，底部导航好按；
 *    平板横屏时用户双手持机，拇指在**左右两侧**，底部反而最远。
 * 2. **高度浪费**：平板高度有 1000+ dp，底部栏吃掉 ~80dp 是纯浪费；
 *    而宽度有 1280+ dp，左侧 88dp 占比很小。
 * 3. **同一套认知**：M3 规范里 ≥ 600dp 就用 NavigationRail，
 *    这是 Android 用户已经习惯的形态。
 *
 * ## 和底部胶囊的视觉延续
 * 底部 nav 是个悬浮胶囊（圆角、无全宽背景）。这里保持同样的语言：
 * 侧栏**没有全宽背景色**，只有选中项自己有一个圆角填充块 ——
 * 这样页面底色（`pageBackground`）能一路透到左边，不会有"两个色块拼接"的割裂感。
 * 这条和「游戏库白底」那个 bug 是同一个审美约束：
 * **不要用另一块颜色去切分屏幕，只用形状和留白**。
 *
 * ## 参数
 * @param items 导航项（和底部栏共用同一份数据，避免两处维护）
 * @param currentRoute 当前路由，用于高亮
 * @param onNavigate 点击回调
 * @param expanded 是否展开成「图标 + 文字」的宽侧栏。
 *        窄侧栏（88dp）只有图标，适合 600–840dp；
 *        宽侧栏（200dp）带文字，适合 ≥ 840dp。由调用方按屏宽决定。
 */
@Composable
fun TabletNavRail(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
) {
    val railWidth = if (expanded) 200.dp else 88.dp

    Column(
        modifier
            .width(railWidth)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = Sp.item, horizontal = Sp.snug),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Sp.tight),
    ) {
        items.forEach { item ->
            val selected = item.route == currentRoute
            NavRailItem(
                item = item,
                selected = selected,
                expanded = expanded,
                onClick = { onNavigate(item.route) },
            )
        }
    }
}

/**
 * 一个导航项。
 *
 * 选中态用 `secondaryContainer` 填充 + `onSecondaryContainer` 图标色，
 * 这是 M3 里表达"当前所在位置"的标准做法 ——
 * 比加一条左侧竖线或放大字号更克制，也不引入新颜色。
 */
@Composable
private fun NavRailItem(
    item: NavItem,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        Modifier
            .fillMaxWidth()
            .height(if (expanded) 52.dp else 56.dp)
            .clip(com.galstruo.app.ui.theme.Radius.continuous(Radius.poster))
            .background(bg)
            .springClickable(pressScale = 0.94f, onClick = onClick)
            .padding(horizontal = if (expanded) Sp.item else 0.dp),
        contentAlignment = if (expanded) Alignment.CenterStart else Alignment.Center,
    ) {
        if (expanded) {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    item.icon,
                    contentDescription = item.label,
                    tint = fg,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(Sp.item))
                Text(
                    item.label,
                    style = AppText.rowTitle,
                    color = fg,
                    maxLines = 1,
                )
            }
        } else {
            // 窄栏：只有图标。label 仍传给它做无障碍朗读
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    item.icon,
                    contentDescription = item.label,
                    tint = fg,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}


