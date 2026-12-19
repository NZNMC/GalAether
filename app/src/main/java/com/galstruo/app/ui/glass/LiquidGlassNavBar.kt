package com.galstruo.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.glass.kyant.LiquidBottomTab
import com.galstruo.app.ui.glass.kyant.LiquidBottomTabs
import com.galstruo.app.ui.kit.NavItem
import com.galstruo.app.ui.theme.AppText
import com.kyant.backdrop.backdrops.LayerBackdrop

/**
 * 将导航路由映射到 LiquidBottomTabs。选中项由路由派生，避免点击和拖动维护两份状态。
 * [backdrop] 由 NavHost 提供，包含主题底色、环境光和当前页的真实滚动内容。
 */
@Composable
fun LiquidGlassNavBar(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    // 选中下标 —— 从路由单向派生，不另外存一份
    val routeIndex = remember(currentRoute, items) {
        items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    }

    // ============================================================
    // 稳定的 lambda（这是修 bug 的关键）
    // ============================================================
    //
    // 官方的 `remember(selectedTabIndex)` 和 `LaunchedEffect(selectedTabIndex)`
    // 都以 lambda 为 key。如果每次重组都传新 lambda，它们会反复重启：
    // - remember 重启 → currentIndex 被重置
    // - LaunchedEffect 重启 → snapshotFlow 重新发射，drop(1) 丢掉首值
    //
    // 用 remember 让 lambda 实例跨重组保持同一个 —— 内部状态就不会被重置。
    // 通过 rememberUpdatedState 把最新的 routeIndex 送进去，
    // 所以 lambda 虽然稳定，读到的值始终是最新的。
    val latestRouteIndex by rememberUpdatedState(routeIndex)
    val selectedTabIndexLambda = remember { { latestRouteIndex } }

    // onNavigate 同理：闭包捕获旧值的经典坑
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    // 当前路由也要最新（用于"已经在这一页就不重复导航"的判断）
    val latestRoute by rememberUpdatedState(currentRoute)

    // 外层定位：逐项对齐原版 FloatingNavBar 的规格
    //
    // 原版（FloatingNavBar.kt L63-68）：
    //   fillMaxWidth + navigationBarsPadding + padding(start=14, end=14, bottom=16)
    //
    // 用户报"底栏位置有问题"就是这个 —— 我上一版只写了个裸 Box，
    // 胶囊左右贴边、被手势导航条压住一截。
    //
    // 外层同样**不画任何背景**：胶囊两侧必须透出内容，
    // 这是「悬浮胶囊」而不是「底部白条」的关键。
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidBottomTabs(
            selectedTabIndex = selectedTabIndexLambda,
            onTabSelected = { idx ->
                // 只导航，不改状态。
                // 状态由 route 单向派生：navigate → currentRoute 变 →
                // routeIndex 变 → lambda 返回新值 → 官方内部 currentIndex 跟上
                val target = items.getOrNull(idx)
                if (target != null && target.route != latestRoute) {
                    latestOnNavigate(target.route)
                }
            },
            backdrop = backdrop,
            tabsCount = items.size,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items.forEachIndexed { i, item ->
                // 选中判定用 routeIndex（派生值），不是自己存的状态
                val selected = i == routeIndex

                // onClick 里必须直接导航 —— 不能只靠内部 snapshotFlow。
                //
                // 官方 demo 写 `onClick = { selectedTabIndex = index }` 是因为
                // 它外部状态一变，内部 currentIndex 就跟上，然后 snapshotFlow
                // 发出 onTabSelected。
                //
                // 这条链路中间有两次 lambda-key 重启，不够可靠。
                // 我们这里**双保险**：点击直接导航（主路径），
                // 内部 snapshotFlow 也会走一遍 onTabSelected（幂等，因为
                // target.route != latestRoute 才导航，重复调用无副作用）。
                LiquidBottomTab(
                    onClick = {
                        if (item.route != latestRoute) {
                            latestOnNavigate(item.route)
                        }
                    },
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        item.label,
                        style = AppText.metaTiny,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
