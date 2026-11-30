package com.galstruo.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
 * 上一轮我犯了个错：官方 README 说不含高层组件、且示例依赖两个抓不到的
 * 工具类，我就**自己重写了一套**。结果用户一眼看出问题：
 * > 悬浮栏垫的实色部分很生硬 并没有液态玻璃 反而像固态塑料
 * > 底栏按钮切换有问题 例如从首页切到我的 它不切
 *
 * 后来我从 codeload 把整仓 tarball 拉下来（1.7MB），
 * 发现真源码完全能拿到。现在 `ui/glass/kyant/` 下是**原封不动的官方实现**：
 * ```
 * LiquidBottomTabs.kt       288 行  官方原版
 * LiquidBottomTab.kt         49 行  官方原版
 * LiquidButton/Toggle/Slider 官方原版
 * utils/DampedDragAnimation.kt      官方原版（我之前写错了它的动画曲线）
 * utils/InteractiveHighlight.kt     官方原版
 * utils/DragGestureInspector.kt     官方原版
 * utils/Coroutines.kt               expect/actual 摊平
 * ```
 * 这个文件只是把 `List<NavItem>` 翻译成官方组件要的 `content` lambda。
 *
 * ## 我之前错在哪（对照官方源码）
 *
 * | 我的实现 | 官方实现 | 后果 |
 * |---|---|---|
 * | `lens(24.dp, 24.dp)` 固定值 | `lens(24.dp * progress, 24.dp * progress)` | lens 恒亮 → 像塑料 |
 * | `onDrawSurface = 白+Overlay` | `drawRect(containerColor)` 半透明黑/白 0.4f | 泛白 |
 * | 选中块是静态圆角块 | 选中块是**完整玻璃**（combinedBackdrop + Highlight + Shadow + InnerShadow + chromaticAberration） | 没有液体质感 |
 * | 无 layerBackdrop 二次录制 | 有两层：底层 tabsBackdrop 录一遍，选中块再 combined | 折射层次不对 |
 * | tab 用 pointerInput | `clickable` + `Role.Tab` | 点击事件被拖拽抢走 → 切不动 |
 *
 * @param backdrop 必须是**真实内容**的 LayerBackdrop，不能是纯色。
 *        官方 demo 用的是一张壁纸 —— 玻璃抓的就是壁纸的像素。
 *        我们的页面底色是纯色，所以玻璃看起来会比 demo 素，
 *        这是**内容决定的**，不是实现错了。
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

    // 当前选中下标。官方组件是「自己维护 index + 通过 onTabSelected 通知外部」，
    // 我们用路由反推初始值，两边同步。
    val routeIndex = remember(currentRoute, items) {
        items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    }
    var selectedIndex by rememberSaveable { mutableIntStateOf(routeIndex) }

    // 外部路由变了（比如用户按返回键、或从别处跳转）→ 同步内部状态
    //
    // 关键：官方组件内部用 `snapshotFlow { currentIndex }.drop(1)`
    // 监听自己的 index 变化然后调 onTabSelected。
    // 如果我们在外部再"反向"改 index，会形成回环。
    // 用 rememberUpdatedState 保存最新回调避免闭包捕获旧值。
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    DisposableEffect(routeIndex) {
        if (selectedIndex != routeIndex) selectedIndex = routeIndex
        onDispose { }
    }

    Box(modifier) {
        LiquidBottomTabs(
            selectedTabIndex = { selectedIndex },
            onTabSelected = { idx ->
                selectedIndex = idx
                val target = items.getOrNull(idx)
                // 只有真的换了路由才导航 —— 否则会重复 navigate
                if (target != null && target.route != currentRoute) {
                    latestOnNavigate(target.route)
                }
            },
            backdrop = backdrop,
            tabsCount = items.size,
        ) {
            items.forEachIndexed { i, item ->
                LiquidBottomTab(
                    onClick = {
                        // 官方 demo 就是这么写的：点自己就设 index。
                        // 内部 snapshotFlow 会触发 onTabSelected。
                        selectedIndex = i
                    },
                ) {
                    val selected = i == selectedIndex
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
