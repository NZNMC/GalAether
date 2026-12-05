package com.galstruo.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 尺寸 token —— 全 App 唯一的间距与圆角来源。
 *
 * 规范见 `docs/UI设计规范.md`。一句话:垂直只有一种节奏(行 68dp / 网格 262dp / 区块 24dp),
 * 圆角只属于可点物,数字只从下面这套阶梯里取。
 *
 * 不要在调用处硬编码 dp 值,统一走这里 —— 否则下一次调整又要满仓库 grep。
 */
object Sp {

    /** 1dp —— 分隔线厚度、堆叠条段间隙 */
    val hairline = 1.dp

    /** 2dp —— 徽章内垂直留白、迷你条厚度 */
    val micro = 2.dp

    /** 4dp —— 图标↔文字、徽章之间、标题↔meta */
    val tight = 4.dp

    /** 6dp —— 徽章水平内边距 */
    val snug = 6.dp

    /** 8dp —— 组件内部留白、section header↔内容(基准值) */
    val base = 8.dp

    /** 12dp —— 网格列间距、行内左 padding */
    val item = 12.dp

    /** 16dp —— 屏幕水平 gutter(全局唯一) */
    val gutter = 16.dp

    /** 20dp —— 横向列表首尾、sheet 内容 */
    val wide = 20.dp

    /** 24dp —— 区块之间垂直间距(上限) */
    val section = 24.dp

    /** 32dp —— 统计/设置页的大分段 */
    val chunk = 32.dp

    // ---- 固定节奏高度(不要改,密度靠它) ----

    /** 紧凑列表行高(方案 A) */
    val rowHeight = 68.dp

    /** 两行标题行高(方案 A 变体) */
    val rowHeightTwoLine = 76.dp

    /** 列表行封面 42x56(严格 3:4) */
    val rowCoverWidth = 42.dp
    val rowCoverHeight = 56.dp

    /** 筛选条高 */
    val filterBarHeight = 48.dp

    /** 筛选 chip 高 */
    val chipHeight = 30.dp

    /** 顶栏可见内容高(不含状态栏) */
    val topBarHeight = 56.dp

    /** 徽章高 */
    val badgeHeight = 18.dp

    /** 徽章单枚最大宽(约 6 汉字) */
    val badgeMaxWidth = 72.dp

    /** 元信息行高 */
    val metaHeight = 16.dp

    /**
     * 内容区最大宽度 —— 平板/大屏居中限宽的唯一来源。
     *
     * ## 为什么必须有这个值
     * 手机上内容宽 ≈ 360dp，一行正文 20~24 个汉字，读起来正合适。
     * 平板横屏可用宽能到 1000dp 以上，同样的 Column 会变成"一行 60 个字"——
     * 人眼扫一行超过约 90 个字符就会丢行，这是典型的"没做适配"。
     *
     * 720dp 的来由：M3 规范里正文舒适阅读宽度上限约 600–720dp
     * （约 60–75 个汉字）。取上限，既不浪费屏宽，也不至于缩成手机那样窄。
     *
     * ## 用法：必须配 align(Alignment.TopCenter)
     * ```
     * Modifier
     *     .wrapContentWidth()          // 只在超过 720dp 时才收窄
     *     .widthIn(max = Sp.contentMaxWidth)
     *     .align(Alignment.TopCenter)  // ← 少了这句，空白全跑到右边
     * ```
     * 只写 `widthIn` 而不居中，内容会靠左、右侧留一条大空白 ——
     * 那就是用户报的「平板模式最左侧/一侧空白」的同一种病。
     */
    val contentMaxWidth = 720.dp
}

/**
 * 圆角 token：只有可点物有圆角，且不超过 20dp（胶囊底栏与 sheet 顶角除外）。
 *
 * ## 全部改为连续曲率（squircle）
 *
 * 用户要求：「所有卡片的圆角改成连续曲率」。
 *
 * ### 什么是连续曲率
 * 普通 `RoundedCornerShape` 画的是**圆弧**（Circular）：直边在某一点突然
 * 开始弯，曲率从 0 跳到 1/r —— 这个突变在视觉上就是"转角处有一道硬边的痕迹"。
 * iOS 和现代设计系统用的是**连续曲率**（Continuous / squircle）：
 * 曲率沿边平滑过渡，从直边到弯角没有突变点，看起来更"自然"。
 *
 * 数学上椭圆弧是 `x²+ a²y²= ...` 的分段，而连续曲率用超椭圆
 * `|x/a|ⁿ + |y/b|ⁿ = 1`（n≈5）逼近，曲率函数连续可导。
 *
 * ### 为什么直接用 kyant shapes 的实现
 * 项目里已经有 `io.github.kyant0:shapes:1.2.1`（接入液态玻璃时引入的）。
 * 它就是干这个的，且经过实测：
 * ```
 * com.kyant.shapes.RoundedRectangle(radius, RoundedCornerStyle.Continuous)
 * ```
 * `RoundedRectangularShape extends androidx.compose.ui.graphics.Shape`，
 * 所以能直接塞进任何要 `Shape` 的地方（clip / background / Card）。
 *
 * 自己实现超椭圆要处理 cornerRadii 退化（某角半径超半边长）、
 * LayoutDirection、Density 换算 —— 没必要重造。
 *
 * ### 保留 Circular 的出口
 * 有少数场景圆弧才正确：
 * - 真圆（头像、环形进度）→ 用 [circle]
 * - 胶囊（底栏）     → 用 [circle] 的 percent 50
 * 这两种曲率无意义。其余全部走连续曲率。
 */
object Radius {
    /** 徽章 6dp */
    val badge = 6.dp

    /** chip / 缩略图 / 列表行 8~10dp */
    val chip = 8.dp
    val thumb = 10.dp

    /** 海报封面 / 卡片 14dp */
    val poster = 14.dp

    /** sheet 顶角 20dp */
    val sheet = 20.dp

    /**
     * 连续曲率圆角。
     *
     * 这是全 App 卡片的默认圆角来源 —— 传 dp 进来即可。
     *
     * 注意：返回值类型是 `Shape`（Compose 的接口），不是
     * `RoundedCornerShape`。如果某处代码显式要求 `RoundedCornerShape`
     * （比如要做 `copy(topStart=...)` 这种单角修改），就不能用这个，
     * 得留 RoundedCornerShape —— 那种情况下面几个 `*Shape` 常量仍然提供。
     */
    fun continuous(radius: androidx.compose.ui.unit.Dp): androidx.compose.ui.graphics.Shape =
        com.kyant.shapes.RoundedRectangle(
            cornerRadius = radius,
            style = com.kyant.shapes.RoundedCornerStyle.Continuous,
        )

    // ---- 预置形状（连续曲率）----

    val badgeShape: androidx.compose.ui.graphics.Shape get() = continuous(badge)
    val chipShape: androidx.compose.ui.graphics.Shape get() = continuous(chip)
    val thumbShape: androidx.compose.ui.graphics.Shape get() = continuous(thumb)
    val posterShape: androidx.compose.ui.graphics.Shape get() = continuous(poster)
    val sheetShape: androidx.compose.ui.graphics.Shape get() = continuous(sheet)

    /**
     * 真圆 / 胶囊。
     *
     * 曲率概念对圆不适用（整条边曲率恒定），所以这里保持圆弧。
     * 用于：环形进度、状态圆点、胶囊底栏。
     */
    val circle: RoundedCornerShape = RoundedCornerShape(percent = 50)
}
