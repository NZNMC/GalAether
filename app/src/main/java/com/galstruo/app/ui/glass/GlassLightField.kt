package com.galstruo.app.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.galstruo.app.ui.theme.LocalAppDarkTheme

/** 放在 layerBackdrop 内侧，让底纸、环境光和可滚动内容一起参与折射。 */
@Composable
fun Modifier.glassLightField(): Modifier {
    val colors = MaterialTheme.colorScheme
    val paper = colors.surfaceContainerLowest
    val primary = colors.primaryContainer
    val secondary = colors.secondaryContainer
    val tertiary = colors.tertiaryContainer
    val strength = if (LocalAppDarkTheme.current) 0.16f else 0.28f
    return drawWithCache {
        val radius = size.minDimension.coerceAtLeast(1f)
        fun glow(color: Color, x: Float, y: Float, scale: Float) = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = 0f)),
            center = Offset(size.width * x, size.height * y),
            radius = radius * scale,
        )
        val top = glow(primary, 0.22f, 0.18f, 1.15f)
        val side = glow(secondary, 0.92f, 0.46f, 1.05f)
        val bottom = glow(tertiary, 0.30f, 0.88f, 0.85f)
        onDrawBehind {
            drawRect(paper)
            drawRect(top, alpha = strength)
            drawRect(side, alpha = strength * 0.75f)
            drawRect(bottom, alpha = strength * 0.7f)
        }
    }
}
