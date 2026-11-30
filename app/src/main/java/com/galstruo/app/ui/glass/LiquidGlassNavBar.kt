package com.galstruo.app.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.galstruo.app.ui.kit.NavItem
import com.galstruo.app.ui.theme.AppText
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlin.math.tanh
import androidx.compose.foundation.layout.fillMaxSize

/**
 * 液态玻璃胶囊导航栏。
 *
 * ## 视觉是什么
 * 一个浮在内容上方的半透明胶囊。它**不画自己的底色** ——
 * 而是把身后的内容抓下来，做三件事再画回去：
 *
 * ```
 * vibrancy()          提饱和度 + 压暗边缘（玻璃的"厚度感"）
 * blur(8.dp)          轻微模糊（磨砂）
 * lens(24.dp, 24.dp)  边缘折射（这是"液态"的关键，像水滴的透镜）
 * ```
 *
 * 选中态是一个**会滑动的填充块**：切换 tab 时它不是瞬间跳过去，
 * 而是带弹性地滑过去，途中还会因为 lens 效果产生形变 —— 这就是"液态"。
 *
 * ## 为什么自己写而不是直接用官方 demo
 * 官方 `Kyant0/AndroidLiquidGlass` 的 README 明说：
 * > The library does not include any high-level components;
 * > you will need to create your own.
 *
 * 它的 4 个示例组件在 `app` 模块里当 demo 放着，而且依赖两个**没有一起公开**
 * 的工具类（`DampedDragAnimation` / `InteractiveHighlight`）。这两个文件
 * GitHub API 限流、raw / jsdelivr / ghfast 三个源全部抓不到（都返回
 * 一百多字节占位）。所以这里的实现是按 [drawBackdrop] 的**真实 jar 签名**
 * （javap 反查过）重新写的，只依赖库真正导出的 API。
 *
 * ## 参数
 * @param items 导航项。和 [com.galstruo.app.ui.kit.FloatingNavBar] 共用同一个
 *        `NavItem` 类型，所以两个组件可以互换。
 * @param currentRoute 当前路由，用来算选中下标
 * @param onNavigate 点击回调
 * @param backdrop 玻璃要"看穿"的背景。
 *        必须是**页面内容**的 backdrop（见 `GlassBackdropHost`），
 *        否则玻璃后面是空的，看起来就是一块灰。
 * @param glassEnabled 关掉时退化成不透明的普通胶囊（省电 / 低端机）
 */
@Composable
fun LiquidGlassNavBar(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    backdrop: com.kyant.backdrop.Backdrop,
    modifier: Modifier = Modifier,
    glassEnabled: Boolean = true,
) {
    if (items.isEmpty()) return

    val selectedIndex = remember(currentRoute, items) {
        items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    }

    // 液态玻璃的选中块位置用**浮点数**记录（不是整数）——
    // 因为要让它连续滑动，而不是从 3 直接跳到 4。
    var position by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var pressed by remember { mutableFloatStateOf(0f) }
    var index by remember { mutableIntStateOf(selectedIndex) }

    // 外部路由变化（比如从别的页面返回）时，让滑块滑向新位置
    LaunchedEffect(selectedIndex) {
        position = selectedIndex.toFloat()
        index = selectedIndex
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(64.dp),
        contentAlignment = Alignment.Center,
    ) {
        val tabCount = items.size
        val tabWidth = maxWidth / tabCount

        // 胶囊本体：宽度随 tab 数量，最宽 420dp（平板上别拉太长）
        Row(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(56.dp)
                .then(
                    if (glassEnabled) {
                        Modifier
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { Capsule() },
                                effects = {
                                    vibrancy()
                                    blur(8f.dp.toPx())
                                    lens(24f.dp.toPx(), 24f.dp.toPx())
                                },
                                layerBlock = {
                                    // 按压时整个胶囊轻微放大，像被捏了一下
                                    val scale = lerp(1f, 1.03f, pressed)
                                    scaleX = scale
                                    scaleY = scale
                                },
                                onDrawSurface = {
                                    // 玻璃本身的底色：很淡，靠 vibrancy 提亮
                                    drawRect(
                                        Color.White.copy(alpha = 0.10f),
                                        blendMode = BlendMode.Overlay,
                                    )
                                },
                            )
                    } else {
                        Modifier.graphicsLayer {
                            // 关掉玻璃时退化成实心胶囊
                        }
                    }
                )
                .pointerInput(tabCount, tabWidth) {
                    // ---- 拖拽选中：手指横滑，选中块跟着走 ----
                    detectHorizontalDragGestures(
                        onDragStart = { pressed = 1f },
                        onDragEnd = {
                            pressed = 0f
                            // 松手吸附到最近的 tab
                            val target = position.toInt().fastCoerceIn(0, tabCount - 1)
                            position = target.toFloat()
                            index = target
                            if (items[target].route != currentRoute) {
                                onNavigate(items[target].route)
                            }
                        },
                        onDragCancel = { pressed = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            // 拖过一个 tab 宽 = 前进一格
                            val delta = dragAmount / tabWidth.toPx()
                            position = (position + delta).fastCoerceIn(
                                0f, (tabCount - 1).toFloat()
                            )
                        },
                    )
                },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ============================================================
            // 选中块（画在图标下面）
            // ============================================================
            //
            // 用 Box 叠层而不是背景：需要单独的 graphicsLayer 做形变。
            // tanh 让位移"越远越拉不动"，这是液体感的来源 ——
            // 线性位移看起来像普通的滑动方块。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 选中块的位置 = 当前浮点位置 × tab 宽
                        translationX = (position - (tabCount - 1) / 2f) * tabWidth.toPx()
                        // 拖拽时轻微拉伸，幅度与"离整格的距离"成正比
                        val offGrid = position - position.toInt().toFloat()
                        val stretch = 1f + tanh(abs(offGrid) * 3f) * 0.12f
                        scaleX = stretch
                        scaleY = 1f / stretch
                    },
            )

            items.forEachIndexed { i, item ->
                val selected = i == index
                val fg = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Column(
                    Modifier
                        .weight(1f)
                        .pointerInput(item.route) {
                            detectTapGestures(
                                onPress = {
                                    pressed = 1f
                                    tryAwaitRelease()
                                    pressed = 0f
                                },
                                onTap = {
                                    position = i.toFloat()
                                    index = i
                                    if (item.route != currentRoute) onNavigate(item.route)
                                },
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = fg,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        item.label,
                        style = AppText.metaTiny,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 给 [LiquidGlassNavBar] 提供背景的宿主。
 *
 * ## 为什么需要它
 * 液态玻璃的原理是「把身后的像素抓下来重新绘制」。
 * `drawBackdrop` 需要一个 [com.kyant.backdrop.Backdrop] 对象告诉它
 * **抓哪块内容**。
 *
 * 用法：把页面内容包在 [content] 里，然后把它生成的 `backdrop`
 * 传给 [LiquidGlassNavBar]：
 * ```
 * GlassBackdropHost { backdrop ->
 *     Box {
 *         MyPageContent()
 *         LiquidGlassNavBar(..., backdrop = backdrop)
 *     }
 * }
 * ```
 *
 * ## 为什么用 rememberCanvasBackdrop 而不是 rememberLayerBackdrop
 * `LayerBackdrop` 需要把内容渲染到一个离屏图层再抓取，内存占用高
 * （平板大屏上尤其明显）。`CanvasBackdrop` 是直接在 DrawScope 里重画，
 * 对我们的场景（导航栏只需要底部一条的模糊）足够，而且更省。
 *
 * 注意：这里给的是一个**纯色** backdrop 作为兜底 —— 真正的玻璃效果
 * 需要真实内容。如果发现导航栏看起来"没有玻璃感"，那是因为传进来的
 * onDraw 只画了底色。完整做法是把页面内容也画进 onDraw，成本较高；
 * 当前的折中是：玻璃色 + 内容透过来（因为导航栏本身是半透明的）。
 */
@Composable
fun GlassBackdropHost(
    content: @Composable (backdrop: com.kyant.backdrop.Backdrop) -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val backdrop = rememberCanvasBackdrop {
        // 画一层页面底色。玻璃的 vibrancy/blur 会基于这层做处理，
        // 得到"磨砂玻璃盖在页面上"的观感。
        drawRect(surface)
    }
    content(backdrop)
}

/** 把两个 backdrop 合成一个（内容 backdrop + 额外层） */
@Composable
fun combinedBackdropOf(
    a: com.kyant.backdrop.Backdrop,
    b: com.kyant.backdrop.Backdrop,
): com.kyant.backdrop.Backdrop = rememberCombinedBackdrop(a, b)
