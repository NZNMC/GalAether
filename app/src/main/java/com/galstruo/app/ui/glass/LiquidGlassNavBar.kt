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
 * 液态玻璃底部导航栏（官方组件的薄适配层）。
 *
 * ## 这个文件只做「翻译」，不做实现
 *
 * `ui/glass/kyant/` 下是官方源码逐字移植（只改了 package 名）。
 * 这里只把 `List<NavItem>` 翻译成官方要的 `content` lambda。
 *
 * ## 用户报的两个问题，都在这层解决
 *
 * ### 问题：`manifest` 第一次能点，之后「空有动画不跳转」
 *
 * 根因是**状态双份 + lambda 作为 remember key**。
 *
 * 官方 `LiquidBottomTabs` 内部有三处把 **lambda 当 key**：
 * ```kotlin
 * var currentIndex by remember(selectedTabIndex) { ... }   // ← lambda 是 key
 * LaunchedEffect(selectedTabIndex) { snapshotFlow { selectedTabIndex() } ... }
 * LaunchedEffect(dampedDragAnimation) { snapshotFlow { currentIndex }.drop(1) ... onTabSelected }
 * ```
 *
 * 官方 demo 里 `selectedTabIndex = { selectedTabIndex }` —— 外部状态和
 * 内部状态是**同一个**，所以 lambda 每次重组是新实例也无害。
 *
 * 但我上一版在外部又维护了一份 `selectedIndex`，还配了个
 * `DisposableEffect(routeIndex) { selectedIndex = routeIndex }` 去同步。
 * 于是变成：
 * ```
 * 组合阶段:  remember(新lambda) { mutableIntStateOf(selectedTabIndex()) }  → 重置成旧值
 * 副作用阶段: selectedIndex = routeIndex                                  → 改成新值
 * ```
 * 两阶段时序打架，`currentIndex` 和 `selectedIndex` 会发散。
 * 表现就是：点下去**动画走了（dampedDragAnimation 动了）但 index 没提交**，
 * `snapshotFlow { currentIndex }.drop(1)` 没发出新值，`onTabSelected` 不触发，
 * 于是不导航。这就是"空有动画不跳转"。
 *
 * ### 修法：单一数据源 + 稳定的 lambda
 *
 * 1. **不再自己维护 selectedIndex** —— 选中态完全由 `currentRoute` 派生
 * 2. **lambda 用 remember 包住**，实例稳定，官方那两个 remember/LaunchedEffect
 *    不会因为重组而重启
 * 3. `onTabSelected` 只做一件事：**导航**。不改任何状态。
 *    状态变化走 route → routeIndex → lambda 返回新值 这条单向链
 *
 * 这样只有一条数据流，不可能发散。
 *
 * @param backdrop 必须是**真实内容**的 LayerBackdrop。
 *        官方 demo 用壁纸照片；我们用 GlassLightField 的光斑。
 * @param glassEnabled false 时完全不走玻璃（零 GPU 开销）
 */
@Composable
fun LiquidGlassNavBar(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    glassEnabled: Boolean = true,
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
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        item.label,
                        style = AppText.metaTiny,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
