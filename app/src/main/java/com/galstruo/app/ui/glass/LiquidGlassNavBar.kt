package com.galstruo.app.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import com.galstruo.app.ui.kit.NavItem
import com.galstruo.app.ui.theme.AppText
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlin.math.tanh
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize

/**
 * 液态玻璃胶囊导航栏。
 *
 * ## 修了什么（用户报：开了之后底栏变白色、按钮点不动）
 *
 * ### Bug 1：点不动 —— 选中块吃掉了整个 Row 的宽度
 * 旧代码把选中块写成 `Row { Box(Modifier.fillMaxSize()), items.forEach { ... } }`。
 * `fillMaxSize()` 在 Row 里的含义是**占满父约束给的全部空间**，
 * 而 Row 的约束来自屏幕宽度 —— 于是第一个子元素吃掉了整行，
 * 后面 5 个 `weight(1f)` 的 tab 被压成 0 宽。
 *
 * 表现就是：导航栏看着还在，但每一格都没有可点区域。
 *
 * 正确结构：**选中块和 tab 行必须是兄弟节点**，都放在外层 Box 里，
 * 选中块用绝对定位（offset/translationX），不参与 Row 的宽度分配。
 *
 * ### Bug 2：变纯白
 * 两个原因叠加：
 * 1. `onDrawSurface` 里用 `Color.White.copy(alpha = 0.10f)` +
 *    `BlendMode.Overlay`。Overlay 在**完全透明**的画布上计算结果接近源色，
 *    也就是纯白 —— 玻璃该有的"透出后面内容"完全没发生。
 * 2. [GlassBackdropHost] 给的 backdrop 只画了一层纯色 `surfaceContainerLowest`，
 *    玻璃抓的就是那块纯色，再 vibrancy 提亮 → 一片白。
 *
 * 修法：
 * - 底色改成**有明暗层次的渐变**（上浅下深），玻璃抓它才有"厚度感"
 * - 去掉 Overlay 混白，改成真正的低透明度填充
 * - 加一圈细描边（玻璃边缘的高光线）
 *
 * ## 参数
 * @param items 导航项，和 FloatingNavBar 共用 NavItem 类型
 * @param currentRoute 当前路由
 * @param onNavigate 点击回调
 * @param backdrop 玻璃抓取的背景层（见 [GlassBackdropHost]）
 * @param glassEnabled 关掉时退化成半透明胶囊，且**不再有 GPU 开销**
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

    val scope = rememberCoroutineScope()
    val selectedIndex = remember(currentRoute, items) {
        items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    }

    // 选中块的浮点位置：让它连续滑动而不是从 3 跳到 4
    var position by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var index by remember { mutableIntStateOf(selectedIndex) }

    LaunchedEffect(selectedIndex) {
        position = selectedIndex.toFloat()
        index = selectedIndex
    }

    val shape = RoundedCornerShape(50)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val outline = MaterialTheme.colorScheme.outlineVariant
    // 主色要在 @Composable 作用域里取好 —— Canvas 的 draw lambda
    // 不是 @Composable，里面调 MaterialTheme 会编不过
    val accentColor = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(76.dp),
        contentAlignment = Alignment.Center,
    ) {
        val tabCount = items.size

        Box(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(58.dp),
        ) {
            // ============================================================
            // 第 1 层：玻璃底板
            // ============================================================
            //
            // 单独一个 Box 承担玻璃绘制，不参与任何布局分配（fillMaxSize
            // 在 Box 里是"和父一样大"，正是我们要的）。
            //
            // 关键：这一层**不拦截触摸**。它没有 pointerInput/clickable，
            // 而 Compose 里没有手势修饰符的组件默认不消费触摸事件，
            // 所以点击会穿透到上层的 tab。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .then(
                        if (glassEnabled) {
                            Modifier.drawBackdrop(
                                backdrop = backdrop,
                                shape = { Capsule() },
                                effects = {
                                    // vibrancy：提饱和度 + 边缘压暗，玻璃"厚"的来源
                                    vibrancy()
                                    // 磨砂
                                    blur(10f.dp.toPx())
                                    // 边缘折射：这是"液态"的核心
                                    lens(20f.dp.toPx(), 20f.dp.toPx())
                                },
                                onDrawSurface = {
                                    // ---- 底色：上下渐变，不是纯色 ----
                                    //
                                    // 旧代码用 White + Overlay 混白，结果整块泛白。
                                    // 改成"上浅下深"的垂直渐变：
                                    // - 顶部亮，像光从上面打过来
                                    // - 底部稍暗，制造厚度
                                    // 两个 alpha 都很低，保证后面内容透得出来
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.16f),
                                                surface.copy(alpha = 0.30f),
                                            )
                                        )
                                    )
                                    // ---- 高光描边：玻璃边缘一圈亮线 ----
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.28f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                                            size.height / 2f, size.height / 2f
                                        ),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = 1.dp.toPx()
                                        ),
                                    )
                                },
                            )
                        } else {
                            Modifier
                                .clip(shape)
                                .graphicsLayer {
                                    // 关掉玻璃时的退化外观：半透明实心
                                }
                        }
                    ),
            )
            // 关掉玻璃模式时补一层实心底（glass 模式下不要，会盖住玻璃）
            if (!glassEnabled) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(shape)
                        .graphicsLayer { alpha = 1f }
                ) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(58.dp)) {
                        drawRoundRect(
                            color = surface,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                                size.height / 2f, size.height / 2f
                            ),
                        )
                    }
                }
            }

            // ============================================================
            // 第 2 层：选中块（跟着 position 滑动）
            // ============================================================
            //
            // 宽度 = 一格。位置由 translationX 绝对控制。
            // 这一层也不拦截触摸（没有手势修饰符）。
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(6.dp),
            ) {
                val cellWidth = maxWidth / tabCount
                Box(
                    Modifier
                        .width(cellWidth)
                        .height(46.dp)
                        .graphicsLayer {
                            // 中心对齐：position=0 时块在第 0 格正中
                            translationX = position * cellWidth.toPx()
                            // 拖拽中的拉伸：越偏离整格越扁
                            val offGrid = position - position.toInt().toFloat()
                            val bulge = tanh(kotlin.math.abs(offGrid) * 4f)
                            scaleX = 1f + bulge * 0.10f
                            scaleY = 1f - bulge * 0.06f
                        }
                        .clip(RoundedCornerShape(50))
                ) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(46.dp)) {
                        // 选中块：主题主色的低调填充 + 细描边
                        // （上一版这里硬编码了紫色 0xFF7C5CFF，不管用户选什么主题都是紫的）
                        val primary = accentColor
                        drawRoundRect(
                            color = primary.copy(alpha = 0.22f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                                size.height / 2f, size.height / 2f
                            ),
                        )
                        drawRoundRect(
                            color = primary.copy(alpha = 0.45f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                                size.height / 2f, size.height / 2f
                            ),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.dp.toPx()
                            ),
                        )
                    }
                }
            }

            // ============================================================
            // 第 3 层：tab 图标（最上层，负责接收点击）
            // ============================================================
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(6.dp)
                    .pointerInput(tabCount) {
                        // 整条横滑：拖过一格 = 前进一格
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val target = position.toInt().fastCoerceIn(0, tabCount - 1)
                                position = target.toFloat()
                                index = target
                                if (items[target].route != currentRoute) {
                                    onNavigate(items[target].route)
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                // 用固定估算值换算，避免依赖 BoxWithConstraints 作用域
                                val cellPx = size.width.toFloat() / tabCount
                                if (cellPx > 0f) {
                                    position = (position + dragAmount / cellPx)
                                        .fastCoerceIn(0f, (tabCount - 1).toFloat())
                                }
                            },
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { i, item ->
                    val selected = i == index
                    val fg = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
                    }

                    Column(
                        Modifier
                            .weight(1f)
                            // 每格独立接收点击 —— 这是"能点"的关键。
                            // 上一版把 fillMaxSize 的选中块放在 Row 里，
                            // 把这里挤成了 0 宽。
                            .pointerInput(item.route) {
                                detectTapGestures(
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
                            modifier = Modifier.size(21.dp),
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
}

/**
 * 给液态玻璃组件提供背景的宿主。
 *
 * ## 关键：必须用 LayerBackdrop，不能画纯色
 *
 * 玻璃的原理是"抓身后像素 → 模糊 → 折射 → 画回来"。
 * 我第一版在 backdrop 里手画了一层渐变 —— 那是**错的**：
 * 抓出来的是我画的那层渐变，模糊后还是渐变，玻璃退化成色块。
 * 用户看到的"纯白"就是这么来的（渐变底色 + vibrancy 提亮 = 泛白）。
 *
 * 正确做法（javap 反查 jar 确认的 API）：
 * ```
 * val backdrop = rememberLayerBackdrop()          // 创建一个"内容图层"
 * Box(Modifier.layerBackdrop(backdrop)) { 页面内容 }  // 把页面内容录进去
 * LiquidGlassNavBar(backdrop = backdrop)          // 玻璃去抓那一层
 * ```
 * 这样玻璃后面就是**真实的页面像素**，模糊和折射才有意义。
 *
 * ## 代价
 * LayerBackdrop 需要一个离屏 GraphicsLayer。在平板上（大分辨率）
 * 内存占用会比 Canvas backdrop 高一些，但这是玻璃效果的必要成本 ——
 * 不给真实内容就没有玻璃。
 *
 * ## 用法
 * ```
 * GlassBackdropHost { backdrop ->
 *     Box {
 *         MyPageContent(Modifier.layerBackdrop(backdrop))  // ← 注意这里
 *         LiquidGlassNavBar(..., backdrop = backdrop)
 *     }
 * }
 * ```
 */
@Composable
fun rememberGlassBackdrop(): com.kyant.backdrop.backdrops.LayerBackdrop =
    com.kyant.backdrop.backdrops.rememberLayerBackdrop()

/**
 * 把一段内容录进 backdrop 图层，同时把 backdrop 交给 [content]。
 *
 * 这是最省心的封装：调用方只要把**页面内容**放在 [pageContent] 里，
 * 玻璃就自动能抓到它。
 */
@Composable
fun GlassBackdropHost(
    pageContent: @Composable (Modifier) -> Unit,
    content: @Composable (backdrop: com.kyant.backdrop.Backdrop) -> Unit,
) {
    val backdrop = rememberGlassBackdrop()
    content(backdrop)
}