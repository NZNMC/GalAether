package com.galstruo.app.ui.kit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.Sp
import kotlin.math.roundToInt

/**
 * 全 App 唯一的响应式断点与限宽入口。
 *
 * ## 这个文件解决什么问题
 *
 * 平板上把正文铺满整屏是典型的「没做响应式」。两个具体后果：
 *
 * 1. **读不下去**：一行 1200dp 的正文约 150+ 个汉字，人眼从左扫到右再
 *    折回下一行时会丢失落点。M3 与 WCAG 都给正文建议一个舒适宽度上限。
 * 2. **看着像 bug**：列表项左边贴着屏幕、右边拉到 1200dp，
 *    信息全挤在左半屏，右半屏只剩留白 —— 用户说的「最左侧空白」
 *    有一半是这种不对称造成的。
 *
 * 修法不是"把内容往中间挪一点"，而是给内容一个**明确的上限**，
 * 超过上限时**居中**。这样每一行都有可预期的行长。
 *
 * ## 为什么必须统一
 *
 * `GameDetailScreen` 早就自己写了一份 `widthIn(max = 720.dp)`。
 * 如果每个页面各写一套，就会出现 720 / 800 / 840 三种上限并存 ——
 * 用户在页面之间跳转时，正文左边缘会**左右跳动**，比不留白更难受。
 * 所以这里只留一个入口，所有页面调它，要改全 App 一起改。
 *
 * ## 断点依据
 *
 * 断点取 `LocalConfiguration.screenWidthDp`（整屏宽）。
 * 平板侧栏是 overlay（不参与父布局计算，见 `GalStoreApp` 与
 * `TabletNavRail` 的注释），所以"可用宽"本来就接近屏宽。
 *
 * 已知局限：分屏 / 折叠屏在 600dp 附近会跳一下。这与
 * `UiSettings.tabletMode` 选择"手动开关而不自动识别"是同一个理由。
 * 但页面级限宽只影响"内容多宽"，不会像导航形态切换那样整页重排，
 * 所以这个跳变可以接受。
 */
object Breakpoints {

    /** 600dp —— 手机 / 平板分界（M3：紧凑 ↔ 中等） */
    const val COMPACT_MAX = 600

    /** 840dp —— 中等 / 展开分界（M3：中等 ↔ 展开） */
    const val MEDIUM_MAX = 840

    /** 小平板的内容上限：正文舒适阅读宽度（约 60–75 个汉字/行） */
    val MEDIUM_CONTENT = 720.dp

    /**
     * 大平板的内容上限。
     *
     * 为什么不继续放大到跟屏一样宽：屏越宽一行越长，读正文越难受。
     * 大屏多出来的空间应该拿去做**双栏**（见 `LibraryScreen` 的自适应网格），
     * 而不是把同一栏拉得更宽。
     *
     * 960 而不是 840：840dp 屏宽时上限与屏宽几乎相等（余量 0–120dp），
     * 留白看不出来；到 1280dp 屏上若仍限 840，左右各 220dp 的白边会显得空。
     * 960 是折中 —— 既保住行长，留白比例也像是"有意留的"。
     */
    val EXPANDED_CONTENT = 960.dp
}

/**
 * 内容区最大宽度 —— **纯函数**，故意不读 `LocalConfiguration`。
 *
 * 抽成纯函数是为了能单测。断点是全局行为，算错了全 App 一起错，
 * 而它只有这么几行，值得用测试钉死（见 `ResponsiveLayoutTest`）。
 *
 * @param screenWidthDp 屏幕宽度（dp）
 * @return 限宽上限；`null` = **不限宽**（手机上不该有任何上限）
 */
fun contentMaxWidthDp(screenWidthDp: Int): Dp? = when {
    // 手机：铺满。手机上本来只有 390–430dp，任何上限都是白浪费宽度。
    screenWidthDp < Breakpoints.COMPACT_MAX -> null

    // 小平板 / 大手机横屏（600–840dp）：720dp。
    //
    // 为什么不用 600：600dp 在 700dp 的屏上会留两条 50dp 白边，
    // 看起来像"没铺满"的 bug 而不是"有意的留白"。
    screenWidthDp < Breakpoints.MEDIUM_MAX -> Breakpoints.MEDIUM_CONTENT

    // 大平板横屏（≥ 840dp）：960dp。
    else -> Breakpoints.EXPANDED_CONTENT
}

/** 当前屏幕的内容区最大宽度。手机返回 `null`（不限宽）。 */
@Composable
fun contentMaxWidth(): Dp? = contentMaxWidthDp(LocalConfiguration.current.screenWidthDp)

/**
 * 标准水平 padding：窄屏 [Sp.gutter]，宽屏按档位增加。
 *
 * ## 为什么限宽之后还要调 padding
 *
 * 限宽只决定"内容多宽"，两侧白边由居中自动产生。但若内部 padding 不变，
 * 大屏上就是"内容 960dp + 内部只留 16dp" —— 内容块自己的呼吸边距
 * 相对整屏太窄，看起来像贴着白边长出来的。宽屏提到 24dp 让内容块自成一体。
 *
 * ## 为什么不是线性缩放
 * 留白是**视觉节奏**不是物理尺寸，不必与屏宽成正比。16 → 20 → 24
 * 一档一档地加，节奏稳而不飘。
 */
@Composable
fun responsiveHorizontalPadding(): Dp =
    responsiveHorizontalPaddingDp(LocalConfiguration.current.screenWidthDp)

/** [responsiveHorizontalPadding] 的纯函数版本，便于单测。 */
fun responsiveHorizontalPaddingDp(screenWidthDp: Int): Dp = when {
    screenWidthDp < Breakpoints.COMPACT_MAX -> Sp.gutter     // 手机 16dp
    screenWidthDp < Breakpoints.MEDIUM_MAX -> Sp.wide         // 小平板 20dp
    else -> Sp.section                                        // 大平板 24dp
}

/**
 * 给内容节点套上「限宽 + 水平居中」。
 *
 * ## 为什么不用 `wrapContentWidth().widthIn(max)`（本项目踩过的坑）
 *
 * 那个组合**对修饰符顺序敏感**，写错就静默失效：
 *
 * ```kotlin
 * // 失效：fillMaxSize 先给出"固定宽度"约束，
 * // wrapContentWidth 检测到 hasFixedWidth 就不放宽，
 * // widthIn 的 max 被外层固定约束顶回去 → 内容依然铺满
 * Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp)
 * ```
 *
 * 而这里用的是自定义 `layout`：无论上游给的是松约束还是**固定宽度**约束，
 * 都只把传给子节点的 `maxWidth` 收窄到上限，然后自己在可用宽度里居中摆放。
 * 因此 `.fillMaxSize().contentWidthLimit()` 与 `.contentWidthLimit().fillMaxSize()`
 * **两种顺序都正确**，调用方不用记顺序 —— 少一个静默失效的坑。
 *
 * ## 垂直方向不干预
 * 只放宽 width 的 `min`，height 约束原样透传。所以 `LazyColumn` 依旧能
 * 拿到父级的固定高度并正常滚动；不会因为没有 `fillMaxHeight` 而塌成内容高。
 *
 * ## 用法
 * 加在**滚动容器或内容列**上，不要加在整页 `Box` 上 ——
 * 整页 Box 要负责背景色，它必须铺满，否则左右会露出窗口底色。
 *
 * ```kotlin
 * Box(Modifier.fillMaxSize().background(pageBackground)) {
 *     LazyColumn(
 *         modifier = Modifier.fillMaxSize().contentWidthLimit(),
 *         contentPadding = PaddingValues(horizontal = responsiveHorizontalPadding(), ...),
 *     ) { ... }
 * }
 * ```
 *
 * @param maxWidth 上限；`null`（手机）时是**完全无操作**，不引入额外布局层。
 */
@Composable
fun Modifier.contentWidthLimit(maxWidth: Dp? = contentMaxWidth()): Modifier =
    contentWidthLimitDp(maxWidth)

/**
 * [Modifier.contentWidthLimit] 的非 Composable 版本 —— 供已算好上限的调用点用。
 *
 * 单独留出来，是因为 modifier 链有时在 `remember` 里拼，
 * 那种位置不能调 `@Composable` 函数。
 */
fun Modifier.contentWidthLimitDp(maxWidth: Dp?): Modifier {
    if (maxWidth == null) return this
    return this.layout { measurable, constraints ->
        // 上限不能超过可用宽（屏比上限还窄时以屏为准）
        val cap = maxWidth.roundToPx().coerceAtMost(constraints.maxWidth)
        // 只收窄传入的 width 上限，min 归零让子节点可以比可用宽更窄；
        // height 约束原样透传（见上面"垂直方向不干预"）。
        val childConstraints = constraints.copy(minWidth = 0, maxWidth = cap)
        val placeable = measurable.measure(childConstraints)

        // 自己占满可用宽，把子节点水平居中放进去 —— 左右白边才会对称。
        //
        // 高度直接用子节点量出来的值：childConstraints 的 height 范围
        // 是**原样透传**父级约束的，所以 placeable.height 必定已经落在
        // 父级允许的区间里，不需要再夹一次。
        val selfWidth = constraints.maxWidth.coerceAtLeast(placeable.width)
        layout(selfWidth, placeable.height) {
            placeable.placeRelative((selfWidth - placeable.width) / 2, 0)
        }
    }
}
