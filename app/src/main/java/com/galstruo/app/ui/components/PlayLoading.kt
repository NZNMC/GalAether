package com.galstruo.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.components.LocalMotionEnabled
import com.galstruo.app.ui.theme.Sp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Google Play 风格的三点弹跳加载指示器。
 *
 * ## 为什么用它而不是转圈
 * 用户明确要求「用谷歌 Play 的加载图标」。Play 商店的加载态是**三个圆点依次弹跳**,
 * 而不是 Material 默认的 `CircularProgressIndicator` 转圈:
 *
 * - 转圈暗示"进度可量化",但它只是在转,不告诉你还有多久;
 * - 三点弹跳明确传达"正在拿数据,马上就有",心理等待感更短;
 * - 三个点的相位错开,不需要读秒就能看出"还在动",不会让人以为卡死。
 *
 * ## 实现
 * 用一条无限循环的 `infiniteRepeatable` 动画驱动一个 0→1 的相位 `t`,
 * 每个点的时间偏移 = `(t + i * 0.16) % 1`,再套一个正弦包络得到"起伏"。
 * 这不是近似 —— `sin` 的半个周期正好是弹起再落下,天然平滑,不需要手调关键帧。
 *
 * @param dotColor 圆点颜色,默认主色
 * @param dotSize 每个点的直径,默认 8dp
 * @param gap 点间距,默认 6dp
 */
/**
 * 统一加载指示器 —— **M3 Expressive 多边形**。
 *
 * ## 为什么换掉原来的三点动画
 * 用户要求：「加载动画换成 M3E 的多边形加载动画，放在屏幕最中央加载」。
 *
 * 原来的三点跳动是十年前的做法 —— 它的问题不只是"旧"：
 * 三个点跳动表达的是"排队处理中"，而多边形形变表达的是
 * "系统正在变形/重组"，和"内容即将出现"更贴。
 *
 * 而且三点动画在小尺寸（14dp）时几乎看不出在动，
 * 多边形在任何尺寸下都有明显的轮廓变化。
 *
 * ## 为什么保留这个函数名
 * 全项目有 20+ 处调用 `PlayLoadingIndicator`。
 * 换实现而不换名字，所有调用点自动获得新动画，不用逐个改。
 *
 * @param dotSize 保留兼容旧签名。新实现用它推断整体尺寸
 *   （三个点时期的总宽 ≈ 3×dotSize+2×gap，这里取 3.4 倍作直径）
 */
@Composable
fun PlayLoadingIndicator(
    modifier: Modifier = Modifier,
    dotColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
    dotSize: Dp = 8.dp,
    @Suppress("UNUSED_PARAMETER") gap: Dp = Sp.snug,
) {
    // 关闭动画时（无障碍设置）退化成静态多边形轮廓：
    // 保留"正在加载"的语义，但不做任何运动
    val motion = LocalMotionEnabled.current

    if (!motion) {
        androidx.compose.foundation.Canvas(
            modifier = modifier.size(dotSize * 3.4f)
        ) {
            val r = size.minDimension / 2f
            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
            val path = androidx.compose.ui.graphics.Path()
            val sides = 5
            for (i in 0 until sides) {
                val a = (2 * kotlin.math.PI * i / sides) - kotlin.math.PI / 2
                val x = c.x + r * kotlin.math.cos(a).toFloat()
                val y = c.y + r * kotlin.math.sin(a).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(
                path = path,
                color = dotColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
            )
        }
    } else {
        PolygonLoadingIndicator(
            modifier = modifier,
            size = (dotSize * 3.4f).coerceIn(18.dp, 56.dp),
            color = dotColor,
        )
    }
}

/**
 * Google Play 风格的内容骨架屏条。
 *
 * 与 [ShimmerBox] 的区别:这个用**整块渐变扫过**的做法(Play 商店的 list skeleton
 * 就是一整块灰色占位,没有独立闪光),更安静,不会让人盯着看。
 *
 * @param height 占位高度
 */
@Composable
fun PlaySkeletonBlock(
    modifier: Modifier = Modifier,
    height: Dp = 12.dp,
    cornerRadius: Dp = 4.dp,
    baseColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val motion = LocalMotionEnabled.current
    if (!motion) {
        Box(
            modifier
                .height(height)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius))
                .background(baseColor),
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "skeleton")
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer",
    )

    Canvas(
        modifier
            .height(height)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius))
    ) {
        // 底层
        drawRect(baseColor)
        // 扫光带:一段比背景亮的高光,从左往右滑过
        val bandWidth = size.width * 0.45f
        val x = -bandWidth + (size.width + bandWidth * 2) * shimmer
        drawRect(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(x, 0f),
            size = androidx.compose.ui.geometry.Size(bandWidth, size.height),
        )
    }
}

/**
 * 圆形进度环(替代 M3 转圈):细环 + 主色,不带中间空隙装饰。
 * 用于"必须显示确定进度"的场合(下载)。
 */
@Composable
fun ThinRingProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Dp = 2.dp,
    color: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
    trackColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant,
) {
    Canvas(modifier.size(size)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        val inset = strokeWidth.toPx() / 2f
        drawArc(
            color = trackColor.copy(alpha = 0.5f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
                this.size.width - inset * 2,
                this.size.height - inset * 2,
            ),
            style = stroke,
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * progress().coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
                this.size.width - inset * 2,
                this.size.height - inset * 2,
            ),
            style = stroke,
        )
    }
}
