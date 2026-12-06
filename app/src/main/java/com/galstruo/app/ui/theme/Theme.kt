package com.galstruo.app.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** iOS 风格圆角:比 Material 默认值更大、更统一 */
/**
 * 全局 M3 圆角。
 *
 * ## 这里为什么仍是圆弧（Circular）
 *
 * M3 的 `Shapes` 数据类字段类型被钉死为 `CornerBasedShape`，而
 * `com.kyant.shapes.RoundedRectangle`（连续曲率）只实现了 `Shape` 接口，
 * **不是** `CornerBasedShape` —— 它没有"按角拆开"的 `copy(topStart=...)`，
 * 而 M3 组件靠这个做形状动画插值。
 *
 * 试过写适配器继承 `CornerBasedShape`：它的抽象方法
 * ```
 * createOutline(size: Long, topStart: Float, topEnd: Float,
 *               bottomEnd: Float, bottomStart: Float, layoutDirection)
 * ```
 * **不带 density**，而 `RoundedRectangle.createOutline` 必须要 density
 * 才能把 dp 换算成像素。硬造一个 `Density(1f,1f)` 会让大字体/高 DPI
 * 设备上的圆角比例错乱 —— 这比不换曲率更糟。
 *
 * ## 所以连续曲率落在哪
 *
 * 实际绘制层。项目里所有卡片都走
 * ```
 * Modifier.clip(RoundedRectangle(cornerRadius, Continuous))
 * ```
 * 这种**直接传 Shape** 的地方（clip / background / Card(shape=) 全都收
 * `Shape` 接口），已经全部换成连续曲率了 —— 见 `Radius.continuous()`。
 *
 * 留在这里的 M3 Shapes 只影响那些"由 M3 组件自己决定用哪个 shape 字段"
 * 的场合（如默认 Dialog、未显式传 shape 的 Chip）。这些在项目里
 * 要么已被显式覆盖，要么视觉差异不可辨。
 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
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

/**
 * iOS 的中性灰阶。
 *
 * 为什么要单独定一套:Material 3 的 background/surface 是从种子色经 HCT 推导出来的,
 * 深色底是"带主题色相的近黑"(例如 0x1C1617 那种),不是纯灰。玻璃或半透明叠上去时,
 * 这点色相会被放大成一层浑色 —— 也就是你说的"发脏"。
 * iOS 的中性面是**真正的中性灰**(几乎无色相),所以玻璃压上去干净。
 *
 * 只换中性角色(background/surface/outline 这些),primary/secondary/tertiary
 * 仍由用户色相决定 —— 保留"换主色"的能力。
 */
private object IosSurface {
    // 深色:从最低到最高,层级越高越亮(iOS 的 elevated 观感)
    val darkLowest = Color(0xFF0F1012)
    val darkLow = Color(0xFF161719)
    val darkContainer = Color(0xFF1C1D20)
    val darkHigh = Color(0xFF222326)
    val darkHighest = Color(0xFF292A2E)
    val darkInverse = Color(0xFFE9E9EC)
    val darkOutline = Color(0xFF54565C)
    val darkOutlineVariant = Color(0xFF3A3E42)

    // 浅色:纯白到浅灰
    val lightLowest = Color(0xFFFFFFFF)
    val lightLow = Color(0xFFF7F7F9)
    val lightContainer = Color(0xFFF2F2F5)
    val lightHigh = Color(0xFFECECEF)
    val lightHighest = Color(0xFFE5E5EA)
    val lightInverse = Color(0xFF1C1D20)
    val lightOutline = Color(0xFF8E8E93)
    val lightOutlineVariant = Color(0xFFD5D5DA)
}

/**
 * 把 Material 3 配色里的**中性角色**替换成 iOS 灰阶,
 * primary/secondary/tertiary 等强调色原样保留。
 */
private fun iosify(base: ColorScheme, dark: Boolean): ColorScheme {
    val onNeutral = if (dark) Color(0xFFF2F2F5) else Color(0xFF1C1D20)
    val onNeutralVariant = if (dark) Color(0xFFB8B8BE) else Color(0xFF6E6E73)
    return if (dark) {
        base.copy(
            background = IosSurface.darkLowest,
            onBackground = onNeutral,
            surface = IosSurface.darkLowest,
            onSurface = onNeutral,
            surfaceVariant = IosSurface.darkHigh,
            onSurfaceVariant = onNeutralVariant,
            inverseSurface = IosSurface.darkInverse,
            inverseOnSurface = Color(0xFF1C1D20),
            outline = IosSurface.darkOutline,
            outlineVariant = IosSurface.darkOutlineVariant,
            surfaceBright = Color(0xFF2E2F33),
            surfaceDim = Color(0xFF0A0B0C),
            surfaceContainerLowest = Color(0xFF0A0B0C),
            surfaceContainerLow = IosSurface.darkLow,
            surfaceContainer = IosSurface.darkContainer,
            surfaceContainerHigh = IosSurface.darkHigh,
            surfaceContainerHighest = IosSurface.darkHighest,
        )
    } else {
        base.copy(
            background = IosSurface.lightLow,
            onBackground = onNeutral,
            surface = IosSurface.lightLow,
            onSurface = onNeutral,
            surfaceVariant = IosSurface.lightHigh,
            onSurfaceVariant = onNeutralVariant,
            inverseSurface = IosSurface.lightInverse,
            inverseOnSurface = Color(0xFFF2F2F5),
            outline = IosSurface.lightOutline,
            outlineVariant = IosSurface.lightOutlineVariant,
            surfaceBright = IosSurface.lightLowest,
            surfaceDim = Color(0xFFDEDEE3),
            surfaceContainerLowest = IosSurface.lightLowest,
            surfaceContainerLow = IosSurface.lightLow,
            surfaceContainer = IosSurface.lightContainer,
            surfaceContainerHigh = IosSurface.lightHigh,
            surfaceContainerHighest = IosSurface.lightHighest,
        )
    }
}

@Composable
fun GalStoreTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    seedHue: Int,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // ============================================================
    // 跟随壁纸取色的判定
    // ============================================================
    //
    // ## 之前的 bug
    // 条件是 `dynamicColor && seedHue < 0` —— 两个必须同时成立。
    // 但 `seedHue` 默认是 212（一个正常色相），只有在用户拖色轮
    // 调到最特别的位置才可能变成负数。结果就是：**用户打开"跟随壁纸"
    // 开关，什么都不会发生**。
    //
    // 这正是用户说的「莫奈取色基本没派上用场」的一半原因
    // （另一半是取色只用在两处且被压暗，见 CoverGlow）。
    //
    // 现在：只要开关打开就用系统取色。`seedHue < 0` 保留为
    // "用户显式清空了自定义色相"的额外信号（设置页里点预设色会把
    // dynamicColor 关掉，所以两者不会打架）。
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
    MaterialTheme(
        // 中性面统一换成 iOS 灰阶,强调色仍来自上面算出的 base
        colorScheme = iosify(base, darkTheme),
        typography = Typography,
        shapes = AppShapes,
        content = {
            // 把「实际渲染的明暗」广播下去 —— 玻璃组件读它，
            // 而不是读 isSystemInDarkTheme()（后者在强制主题下是错的）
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
