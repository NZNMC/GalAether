package com.galstruo.app.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

/**
 * 液态玻璃按钮。
 *
 * ## 效果
 * 胶囊形玻璃。按下时整体轻微放大（玻璃"鼓起来"），边缘的 lens 折射
 * 跟着变化，看起来像液体被挤压。
 *
 * ## 为什么用 interactionSource 而不是手动 pointerInput
 * 第一版用手写 `awaitPointerEventScope` 追踪按下/拖动，结果：
 * - 需要和 `clickable` 抢事件，容易吞掉点击
 * - `awaitPointerEvent` / `awaitPointerEventScope` 是 `AwaitPointerEventScope`
 *   的**成员函数**，不是顶层函数，直接 import 编不过
 * - 手指移出控件边界后状态会卡住
 *
 * `collectIsPressedAsState()` 把这一切都做好了：按下 true、抬起 false、
 * 移出边界自动复位、和 `clickable` 天然共存。
 *
 * **放弃的是**"朝手指方向拉伸"那一层（需要真实位移数据）。留的是
 * 缩放 + lens 变化 —— 日常按一下的观感差别不大，而稳定性高得多。
 *
 * ## 参数
 * @param tint 给玻璃染色。留 [Color.Unspecified] 就是无色玻璃。
 * @param surfaceColor 玻璃底色，比 tint 更实。
 * @param interactive 关掉后没有缩放（省电）
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    backdrop: com.kyant.backdrop.Backdrop,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    // 按压缩放：弹簧有轻微过冲，比线性更像"有弹性的玻璃"
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && interactive) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "glassButtonPress",
    )

    Row(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    // lens 的第二个参数随按压缩放：按下去时折射更强，
                    // 观感上像玻璃被压薄了一点
                    lens(12f.dp.toPx(), (24f.dp.toPx()) * pressScale)
                },
                layerBlock = if (interactive) {
                    {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                } else {
                    null
                },
                onDrawSurface = {
                    if (tint.isSpecified) {
                        // Hue 混合：给玻璃染色但不破坏明暗层次
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.75f))
                    }
                    if (surfaceColor.isSpecified) {
                        drawRect(surfaceColor)
                    }
                    // 无色玻璃也要一点底色 —— 否则在浅色页面上几乎看不见
                    if (!tint.isSpecified && !surfaceColor.isSpecified) {
                        drawRect(Color.White.copy(alpha = 0.12f), blendMode = BlendMode.Overlay)
                    }
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .height(48.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
