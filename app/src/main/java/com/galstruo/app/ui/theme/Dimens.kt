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
}

/** 圆角 token:只有可点物有圆角,且不超过 20dp(胶囊底栏与 sheet 顶角除外) */
object Radius {
    /** 徽章 6dp(= shapes.extraSmall) */
    val badge = 6.dp

    /** chip / 缩略图 / 列表行 8~10dp */
    val chip = 8.dp
    val thumb = 10.dp

    /** 海报封面 / 卡片 14dp(= shapes.medium) */
    val poster = 14.dp

    /** sheet 顶角 20dp(= shapes.large) */
    val sheet = 20.dp

    val badgeShape = RoundedCornerShape(badge)
    val chipShape = RoundedCornerShape(chip)
    val thumbShape = RoundedCornerShape(thumb)
    val posterShape = RoundedCornerShape(poster)

    /** 只有环形进度、状态圆点这类真圆才用它 */
    val circle = RoundedCornerShape(percent = 50)
}
