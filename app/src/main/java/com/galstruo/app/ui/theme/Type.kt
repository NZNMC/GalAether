package com.galstruo.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.galstruo.app.R

/**
 * 全局字体：HarmonyOS Sans **SC**（华为开源字体，允许随应用分发，
 * 许可证见 docs/HarmonyOS_Sans_LICENSE.txt）。
 * 为控制包体积只带 Regular / Medium 两档（各约 8MB）。
 *
 * ⚠️ 只有 Normal / Medium 两档真实存在。写 [FontWeight.SemiBold] / Bold / ExtraBold
 * 都会被系统塌成 Medium —— 于是"靠加粗做层级"这件事在本 App 里是**不成立的**。
 * 层级必须由**字号 + 颜色**承担（见 [AppText] 的三级定则）。
 *
 * ## ★ 关于「作品名称里有个方框」
 *
 * 排查结论（重要，避免以后重走弯路）：
 * - 不是编码问题。实测本项目的 OkHttp 版本 `body.string()` 在
 *   `Content-Type` 无 charset 时**默认按 UTF-8** 解，中日文都正确。
 *   （仍然改成了显式 `readUtf8()`，见 core/HttpText.kt —— 那是防御性写法，
 *   因为不同 OkHttp 版本/不同 CDN 网关的行为不完全一致。）
 * - 真实原因是**字体字形缺失**：
 *   `harmonyos_sans_sc` 的 SC = Simplified Chinese，只覆盖简体中文 +
 *   拉丁字母 + 常用标点，**不含日文假名和日本特有汉字**。
 *   而 galgame 标题大量是日文（`星空鉄道とシロの旅`、`ネコぱら`、`サクラノ詩`），
 *   这些字在 SC 字体里没有字形 → 渲染成豆腐块 `□`。
 *
 * ## 为什么不能靠 FontFamily 列表做回退
 * Compose 的 `FontFamily(Font(...), Font(...))` 是**同一字体的不同字重**，
 * 不是"缺字时换下一个字体"。真正的字形回退是 **Typeface 层**的事：
 * Android 在渲染时会用 `Typeface` 的 fallback chain 补字，
 * 但这需要 `Typeface` 是 `Typeface.CUSTOM` 且标记了可回退，
 * 而 Compose 的 `Font(resId)` 走的是 createFromResources，通常能正常回退。
 *
 * 所以下面的 [AppFontFamily] 保持原样（三档字重），
 * 方框问题在**真正需要的地方按字体处理**：
 * 见 [JpFallbackFamily] —— 给"可能是日文"的文本用系统默认字体族，
 * 系统字体的日文覆盖是完整的。
 */
private val AppFontFamily = FontFamily(
    Font(R.font.harmonyos_sans_sc_regular, FontWeight.Normal),
    Font(R.font.harmonyos_sans_sc_medium, FontWeight.Medium),
    Font(R.font.harmonyos_sans_sc_medium, FontWeight.Bold),
)

/**
 * 日文安全字体族。
 *
 * 用于**标题类**文本 —— 因为 galgame 标题里日文比例极高，
 * 而 HarmonyOS SC 缺日文字形会画出方框。
 *
 * 直接返回 `FontFamily.Default`（系统字体）。
 * 系统字体在中文 Android 上是「思源黑体 / Noto Sans CJK」，
 * 本身覆盖中日韩全部字形，**中文观感也不差**；
 * 在日文系统上则用系统日文字体，最正确。
 *
 * ## 为什么不全局替换成这个
 * HarmonyOS Sans 的中文排版（字重、字距、标点）比系统字体更整齐，
 * 正文用它更舒服。只有标题（混合日文概率高）才切成系统族。
 *
 * ## 代价
 * 标题和正文的字体不完全一致。但这个差异远小于"标题里出现方框"。
 */
val JpFallbackFamily: FontFamily = FontFamily.Default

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
        // ★ 用日文安全字体族 —— 作品标题里假名/日文汉字概率极高，
        // HarmonyOS SC 没有这些字形会画成方框 □
        fontFamily = JpFallbackFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    )

    /** 顶栏内滚动后标题 */
    val barTitle = TextStyle(
        fontFamily = JpFallbackFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    )

    /** 章节标题(Section header) */
    val section = TextStyle(
        // 章节标题是我们自己写的固定中文（"资源"/"简介"/"更多"），
        // 不会出现日文，继续用 HarmonyOS 保证中文观感统一
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    )

    /** 列表行主标题 / 网格海报标题 */
    val rowTitle = TextStyle(
        // ★ 作品名会出现日文原名
        fontFamily = JpFallbackFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )

    /** 正文 / 简介 */
    val body = TextStyle(
        // ★ 简介里可能夹日文人名/专有名词
        fontFamily = JpFallbackFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )

    /** meta 行(会社·年份·时长) */
    val meta = TextStyle(
        // ★ 会社名大量是日文（ネコぱら / サクラノ詩 的发行方等）
        fontFamily = JpFallbackFamily,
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
