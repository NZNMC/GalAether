package com.galstruo.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.shapes.UnevenRoundedRectangle
import com.kyant.shapes.RoundedCornerStyle
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Material 拆分菜单和面板的四个角时传入的半径已是像素，因此绘制时按 1:1 换算。
private class ContinuousCorners(
    topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {
    constructor(radius: androidx.compose.ui.unit.Dp) :
        this(CornerSize(radius), CornerSize(radius), CornerSize(radius), CornerSize(radius))

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize) =
        ContinuousCorners(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(
        size: Size, topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float,
        layoutDirection: LayoutDirection,
    ) = UnevenRoundedRectangle(topStart.dp, topEnd.dp, bottomEnd.dp, bottomStart.dp, RoundedCornerStyle.Continuous)
        .createOutline(size, layoutDirection, Density(1f))
}

private val AppShapes = Shapes(
    extraSmall = ContinuousCorners(6.dp),
    small = ContinuousCorners(10.dp),
    medium = ContinuousCorners(14.dp),
    large = ContinuousCorners(20.dp),
    extraLarge = ContinuousCorners(26.dp),
)

/**
 * 「当前是不是深色主题」的唯一真相源。
 *
 * ## 为什么不能用 `isSystemInDarkTheme()`
 * App 的 `themeMode` 有三个值：`LIGHT` / `DARK` / `SYSTEM`（见 `MainActivity`）。
 * 用户可以**在浅色系统上强制深色**，也可以在深色系统上强制浅色。
 * 那时 `isSystemInDarkTheme()` 返回的是**系统**的值，不是**正在渲染**的值。
 *
 * ## 这个错误造成了什么
 * 用户报：「深色模式下的液态玻璃底栏观感有问题」。
 *
 * 根因就在这：`LiquidBottomTabs` 用 `isSystemInDarkTheme()` 选配色。
 * 用户在浅色系统上手动切深色 → 页面全黑，但玻璃仍走浅色分支
 * → `containerColor = Color(0xFFFAFAFA).copy(0.4f)`（40% 的白）
 * 压在全黑内容上 → 一块**发灰发脏的半透明白**。
 * 那不是玻璃，是磨砂塑料，而且是最难看的那种。
 *
 * 反过来也一样：深色系统上强制浅色 → 玻璃走深色分支 → 白色页面上糊一块黑灰。
 *
 * ## 用法
 * `GalStoreTheme` 在内部 `provide` 它，任何需要判断明暗的地方读这个，
 * **不要**再调 `isSystemInDarkTheme()`。用 `staticCompositionLocalOf` 是因为
 * 这个值在一次组合生命周期内不会变（换主题会重建整棵树），
 * 静态版本读到变化时全量重组而不是细粒度失效 —— 对主题这种全局量是正确代价。
 */
val LocalAppDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun GalStoreTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    seedHue: Int,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val followsWallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dynamicColor
    val base = if (followsWallpaper) {
        // 跟随壁纸动态取色(安卓 12+ 官方 Material You,系统已按 HCT 色调体系生成)
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        // 用户自定义主色,或关闭跟随壁纸时的默认色。
        // 按 Material 3 官方颜色科学(HCT 色调板,见 m3.material.io「Science of color」)
        // 用 material-color-utilities 预生成的色板表按色相取色
        val hue = if (seedHue in 0..359) seedHue.toFloat() else DEFAULT_SEED_HUE
        buildScheme(hue, darkTheme)
    }
    // 页面统一铺底，浅色面板提亮一层。动态色板的 lowest 有时为纯白，
    // 因此用原始中性色和主题色一起调底纸，避免面板与底纸的明暗顺序反转。
    val canvas = if (darkTheme) lerp(base.surfaceContainerLowest, base.primaryContainer, 0.16f)
        else lerp(base.surfaceContainerLow, base.primaryContainer, 0.18f)
    val panel = if (darkTheme) lerp(base.surface, base.primaryContainer, 0.16f)
        else lerp(base.surface, base.primaryContainer, 0.10f)
    val scheme = base.copy(
        background = canvas,
        secondaryContainer = lerp(base.secondaryContainer, base.primaryContainer, if (darkTheme) 0.50f else 0.20f),
        surfaceVariant = lerp(base.surfaceVariant, base.primaryContainer, if (darkTheme) 0.36f else 0.12f),
        surface = panel,
        surfaceContainerLowest = canvas,
        surfaceContainerLow = if (darkTheme) lerp(base.surfaceContainerLow, base.primaryContainer, 0.16f)
            else lerp(canvas, panel, 0.72f),
        surfaceContainer = lerp(base.surfaceContainer, base.primaryContainer, if (darkTheme) 0.16f else 0.12f),
        surfaceContainerHigh = lerp(base.surfaceContainerHigh, base.primaryContainer, if (darkTheme) 0.32f else 0.16f),
        surfaceContainerHighest = lerp(base.surfaceContainerHighest, base.primaryContainer, if (darkTheme) 0.36f else 0.20f),
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        shapes = AppShapes,
        content = {
            SideEffect {
                (context as? Activity)?.window?.let { window ->
                    // 三键导航在强制深色时不能继续用系统浅色遮罩。
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = canvas.toArgb()
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalAppDarkTheme provides darkTheme,
                content = content,
            )
        },
    )
}

/**
 * 查色板表取单个角色颜色(供设置页色环预览、预设圆点等使用)。
 * [hue] 为 HCT 色相 0~360,[role] 见 [M3PaletteRoles],[dark] 决定深浅两套。
 */
fun m3RoleColor(hue: Float, role: String, dark: Boolean): Color {
    val idx = M3PaletteRoles.indexOf(role)
    // 不用 require 抛异常:这是设置页色环预览调用的公开函数,
    // 参数拼错就是运行时崩溃。回退到 primary 并记一条日志更合适。
    if (idx < 0) {
        android.util.Log.w("Theme", "未知的色彩角色: $role,回退到 primary")
        return m3RoleColor(hue, "primary", dark)
    }
    val scaled = ((hue % 360f + 360f) % 360f) / 10f
    val i = scaled.toInt() % 36
    val frac = scaled - scaled.toInt()
    val j = (i + 1) % 36
    val a = M3PaletteTable[i]
    val b = M3PaletteTable[j]
    val base = idx * 2
    fun argb(rgb: Int) = Color(0xFF000000.toInt() or rgb)
    return if (dark) lerp(argb(a[base + 1]), argb(b[base + 1]), frac)
    else lerp(argb(a[base]), argb(b[base]), frac)
}

/**
 * 从色相取整套 Material 3 配色:
 * 色板表 M3PaletteTable 存了 36 个色相(每 10° 一档)× 36 个角色 × 浅/深两套
 * (由官方 material-color-utilities 按 TonalSpot 方案生成),相邻两档线性插值。
 */
private fun buildScheme(hue: Float, dark: Boolean): ColorScheme {
    val scaled = ((hue % 360f + 360f) % 360f) / 10f
    val i = scaled.toInt() % 36
    val frac = scaled - scaled.toInt()
    val j = (i + 1) % 36
    val a = M3PaletteTable[i]
    val b = M3PaletteTable[j]

    // 表里存的是 24 位 RGB(生成时去掉了透明字节),转 Color 时补上不透明
    fun argb(rgb: Int) = Color(0xFF000000.toInt() or rgb)

    fun role(idx: Int): Color {
        val base = idx * 2
        return if (dark) {
            lerp(argb(a[base + 1]), argb(b[base + 1]), frac)
        } else {
            lerp(argb(a[base]), argb(b[base]), frac)
        }
    }

    return ColorScheme(
        primary = role(0), onPrimary = role(1),
        primaryContainer = role(2), onPrimaryContainer = role(3),
        inversePrimary = role(4),
        secondary = role(5), onSecondary = role(6),
        secondaryContainer = role(7), onSecondaryContainer = role(8),
        tertiary = role(9), onTertiary = role(10),
        tertiaryContainer = role(11), onTertiaryContainer = role(12),
        background = role(13), onBackground = role(14),
        surface = role(15), onSurface = role(16),
        surfaceVariant = role(17), onSurfaceVariant = role(18),
        surfaceTint = role(19),
        inverseSurface = role(20), inverseOnSurface = role(21),
        error = role(22), onError = role(23),
        errorContainer = role(24), onErrorContainer = role(25),
        outline = role(26), outlineVariant = role(27),
        scrim = role(28),
        surfaceBright = role(29), surfaceDim = role(30),
        surfaceContainer = role(31),
        surfaceContainerHigh = role(32),
        surfaceContainerHighest = role(33),
        surfaceContainerLow = role(34),
        surfaceContainerLowest = role(35),
    )
}
