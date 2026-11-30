package com.galstruo.app.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

/**
 * 液态玻璃开关。
 *
 * ## 效果
 * 轨道是液态玻璃，滑块（knob）是实心圆。切换时：
 * - 滑块带弹性滑过去（spring 有轻微过冲）
 * - 轨道整体轻微放大（按压反馈）
 * - 打开时轨道 tint 成主色
 *
 * ## 尺寸
 * 52 × 32 dp，滑块 26dp。这个比例参考 M3 的 Switch（52×32 / 24），
 * 略大一点让玻璃的 lens 效果有空间表现。
 *
 * ## 参数
 * @param backdrop 提供背景的 backdrop（见 [GlassBackdropHost]）
 * @param enabled 关掉时轨道变灰、点击无效
 */
@Composable
fun LiquidGlassToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    backdrop: com.kyant.backdrop.Backdrop,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }

    // 滑块位置：0=左，1=右。弹簧让它带过冲地滑过去
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "glassToggleProgress",
    )

    val trackWidth = 52.dp
    val trackHeight = 32.dp
    val knobSize = 26.dp
    val padding = 3.dp
    // 滑块可移动的距离 = 轨道宽 - 滑块 - 两侧内边距
    val travel = trackWidth - knobSize - padding * 2

    val primary = MaterialTheme.colorScheme.primary
    val offColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier
            .width(trackWidth)
            .height(trackHeight)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(8f.dp.toPx(), (16f.dp.toPx()) * lerp(1f, 1.06f, progress))
                },
                layerBlock = {
                    val s = lerp(1f, 1.05f, progress)
                    scaleX = s
                    scaleY = s
                },
                onDrawSurface = {
                    // 轨道底色：关=中性灰，开=主色
                    drawRect(
                        Color(lerp(offColor.red, primary.red, progress),
                              lerp(offColor.green, primary.green, progress),
                              lerp(offColor.blue, primary.blue, progress)),
                    )
                    // 一层很淡的 Overlay 让玻璃感更强
                    drawRect(Color.White.copy(alpha = 0.10f), blendMode = BlendMode.Overlay)
                },
            )
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        // 滑块
        Box(
            Modifier
                .padding(start = padding)
                .offset(x = travel * progress)
                .size(knobSize)
                .graphicsLayer {
                    // 移动时轻微压扁，像液体被推向一侧
                    // 用 sin(π·progress) 让它在两端为 0、中间最大
                    val bulge = kotlin.math.sin(progress * Math.PI).toFloat()
                    scaleX = 1f + bulge * 0.06f
                    scaleY = 1f - bulge * 0.04f
                }
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50)),
        ) {
            // 滑块用实心白（深色模式下用浅灰），不透明 ——
            // 玻璃是轨道的事，滑块要清晰可辨
            Box(
                Modifier
                    .size(knobSize)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .graphicsLayer {
                        // 用 graphicsLayer 画纯色，避免再嵌一层 background
                    },
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(knobSize)) {
                    drawCircle(Color.White)
                }
            }
        }
    }
}
