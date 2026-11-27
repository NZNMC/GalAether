package com.galstruo.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.galstruo.app.R

/**
 * 全局字体:HarmonyOS Sans SC(华为开源字体,允许随应用分发,
 * 许可证见 docs/HarmonyOS_Sans_LICENSE.txt)。
 * 为控制包体积只带 Regular / Medium 两档(各 8MB)。
 *
 * ⚠️ 只有 Normal / Medium 两档真实存在。写 [FontWeight.SemiBold] / Bold / ExtraBold
 * 都会被系统塌成 Medium —— 于是"靠加粗做层级"这件事在本 App 里是**不成立的**。
 * 层级必须由**字号 + 颜色**承担(见 [AppText] 的三级定则)。
 */
private val AppFontFamily = FontFamily(
    Font(R.font.harmonyos_sans_sc_regular, FontWeight.Normal),
    Font(R.font.harmonyos_sans_sc_medium, FontWeight.Medium),
    Font(R.font.harmonyos_sans_sc_medium, FontWeight.Bold),
)

/** Material 3 默认排版,全局使用 HarmonyOS Sans SC(样式逐项换成该字体) */
val Typography: Typography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = AppFontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = AppFontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = AppFontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = AppFontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = AppFontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = AppFontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = AppFontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = AppFontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = AppFontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = AppFontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = AppFontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = AppFontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = AppFontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = AppFontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = AppFontFamily),
    )
}

/**
 * 三级层级定则(唯一规则,见 docs/UI设计规范.md §2)。
 *
 * > 同屏只允许三级:L1 标题(Medium / 16sp+)、L2 内容(Regular 14sp)、L3 元信息(Regular 12sp)。
 * > 字号跨度 ≥ 2sp;Medium 只给 L1 与数字,Regular 只给 L2/L3,永不反过来。
 *
 * 由于没有 Bold,**颜色与字号承担 90% 的层级信号**。任何"想靠加粗区分"的地方,
 * 改成"降一级颜色"。
 */
object AppText {

    /** 等宽数字:评分/时长/统计/计数必须开,否则切换筛选时数字宽度变化会让整行抖动 */
    private const val TNUM = "tnum"

    /** 页面大字标题(滚动内容内),每页仅 1 个 */
    val pageTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    )

    /** 顶栏内滚动后标题 */
    val barTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    )

    /** 章节标题(Section header) */
    val section = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    )

    /** 列表行主标题 / 网格海报标题 */
    val rowTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )

    /** 正文 / 简介 */
    val body = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )

    /** meta 行(会社·年份·时长) */
    val meta = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )

    /** meta 行里的数字(评分/时长),等宽 */
    val metaNumber = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = TNUM,
    )

    /** 网格单元的次级 meta */
    val metaTiny = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )

    /** 徽章文字 */
    val badge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )

    /** 筛选 chip 文字 */
    val chip = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )

    /** 统计大数字,等宽必开 */
    val statNumber = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        fontFeatureSettings = TNUM,
    )

    /** 统计小标签 */
    val statLabel = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )

    /** 按钮文字 */
    val button = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )

    /** 底部导航 label */
    val navLabel = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )
}
