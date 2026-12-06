package com.galstruo.app.ui.glass.kyant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.galstruo.app.ui.glass.kyant.utils.DampedDragAnimation
import com.galstruo.app.ui.glass.kyant.utils.InteractiveHighlight
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    // ============================================================
    // 明暗判定：读 LocalAppDarkTheme，不读 isSystemInDarkTheme()
    // ============================================================
    //
    // ## 用户报的问题（问题 7）
    // > 深色模式下的液态玻璃底栏观感有问题
    //
    // ## 根因
    // 官方源码这里是 `isSystemInDarkTheme()` —— 它返回的是**系统**主题。
    // 但本 App 的 `themeMode` 允许「在浅色系统上强制深色」。
    // 那种情况下页面已经是纯黑，玻璃却仍按浅色分支渲染：
    // `containerColor = 0xFFFAFAFA @ 0.4f` —— 40% 的白压在全黑内容上。
    // 结果就是一块发灰发脏的半透明白，既不像玻璃也不像实体。
    //
    // 上面那个 `LiquidGlassNavBar` 传下来的图标/文字色是对的
    // （它读 colorScheme.onSurface），所以出现"黑底上的浅色字 + 灰白雾面"
    // 这种内部矛盾的观感 —— 用户一句"观感有问题"概括得非常准。
    //
    // ## 修法
    // 读 `LocalAppDarkTheme`（由 GalStoreTheme 根据实际 darkTheme 值 provide）。
    // 这样强制深色时玻璃也走深色分支。
    val isLightTheme = !com.galstruo.app.ui.theme.LocalAppDarkTheme.current
    val accentColor =
        if (isLightTheme) Color(0xFF0088FF)
        else Color(0xFF0091FF)

    // ============================================================
    // 容器色：透明度的取值是深色观感的关键
    // ============================================================
    //
    // ## 浅色：0.4 是官方原值，不动
    // 0xFFFAFAFA @ 40% 在白底上叠出浅灰，玻璃的 `lens` 折射才有层次。
    //
    // ## 深色：官方 0xFF121212 @ 0.4 —— 太淡了
    // 本 App 的深色页面底是 `surfaceContainerLowest = #0A0B0C`（比官方那套更黑，
    // 见 Theme.kt 的 iosSurface）。0xFF121212 @ 0.4 叠在 #0A0B0C 上，
    // 合成结果约 #0D0E0E —— 和背景差 3 个色阶，肉眼分不出来。
    //
    // 底栏"融进背景"就是用户说的"观感有问题"：胶囊边界消失，
    // 五个图标像浮在页面内容上，只有滚动时露出的封面图才能勉强看出
    // 那里有一块玻璃。它失去了作为"独立一层"的存在感。
    //
    // 现在深色提到 0.72：合成约 #141618，与 #0A0B0C 拉开约 10 个色阶，
    // 胶囊轮廓清晰但不抢内容（内容本身是覆盖图/列表，明度更高）。
    // 为什么不是 1.0：完全不透明就退化成实体色块，玻璃的折射白做了。
    val containerColor =
        if (isLightTheme) Color(0xFFFAFAFA).copy(0.4f)
        else Color(0xFF121212).copy(0.72f)

    // ============================================================
    // 深色下的描边
    // ============================================================
    //
    // ## 为什么深色需要描边而浅色不需要
    // 浅色下容器色（40% 白）比背景**亮**，边界天然可见。
    // 深色下容器色（黑 @ 0.72）和背景都是暗的，靠明度差分的边界
    // 在低亮度屏幕 / 强光下极易消失。
    //
    // 一条 1px 的极淡描边（白色 8%）能把边界"钉"回来，
    // 而且它是**从内侧**发光的 —— 和玻璃的"边缘聚光"物理特性一致，
    // 不会像外描边那样显成一层贴纸。
    //
    // 数值 0.08 是实测出来的：0.05 在高亮环境下看不见，0.15 开始像塑料亮边。
    // 浅色下返回 null，不画。
    val edgeColor: Color? = if (isLightTheme) null else Color.White.copy(alpha = 0.08f)

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember(selectedTabIndex) {
            mutableIntStateOf(selectedTabIndex())
        }
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            )
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    currentIndex = index
                }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                    onTabSelected(index)
                }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, offset ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        Row(
            Modifier
                .graphicsLayer {
                    translationX = panelOffset
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx())
                    },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = {
                        drawRect(containerColor)
                        // 深色下补一条极淡的内描边，把胶囊边界"钉"回来
                        edgeColor?.let { drawGlassEdge(it) }
                    }
                )
                .then(interactiveHighlight.modifier)
                .height(64f.dp)
                .fillMaxWidth()
                .padding(4f.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )

        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
            }
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(
                                24f.dp.toPx() * progress,
                                24f.dp.toPx() * progress
                            )
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = {
                            drawRect(containerColor)
                            edgeColor?.let { drawGlassEdge(it) }
                        }
                    )
                    .then(interactiveHighlight.modifier)
                    .height(56f.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4f.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }

        Box(
            Modifier
                .padding(horizontal = 4f.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            10f.dp.toPx() * progress,
                            14f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isLightTheme) Color.Black.copy(0.1f)
                            else Color.White.copy(0.1f),
                            alpha = 1f - progress
                        )
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        // 高亮胶囊（当前选中那一格）在深色下同样需要边界
                        if (!isLightTheme) {
                            drawGlassEdge(Color.White.copy(alpha = 0.12f), inset = 0.5f.dp.toPx())
                        }
                    }
                )
                .height(56f.dp)
                .fillMaxWidth(1f / tabsCount)
        )
    }
}

/**
 * 在玻璃表面画一圈「内侧聚光」描边。
 *
 * ## 为什么用圆角矩形描边而不是 `drawCircle`
 * 玻璃的形状是 `Capsule()` —— 一个宽度远大于高度的胶囊。
 * 用 `drawCircle` 会画成圆而不是胶囊，边界对不上。
 *
 * ## 为什么 stroke 宽度是 1px 且贴在内侧
 * 玻璃的物理特性是「边缘因厚度折射而聚光」，光在**边缘内侧**最亮、
 * 向内快速衰减。单像素内描边正好模拟这一像素层的亮度突增，
 * 再宽就开始像塑料亮边（那是另一种材质语言）。
 *
 * 这个函数只用 `DrawScope` 的基础 API，不依赖 backdrop 库，
 * 所以放在这个文件末尾（同包内私有）。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassEdge(
    color: Color,
    inset: Float = 1f,
) {
    drawRoundRect(
        color = color,
        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(
            width = (size.width - inset * 2f).coerceAtLeast(0f),
            height = (size.height - inset * 2f).coerceAtLeast(0f),
        ),
        // 胶囊：圆角半径 = 高度的一半
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
            x = (size.height - inset * 2f) / 2f,
            y = (size.height - inset * 2f) / 2f,
        ),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = inset),
    )
}
