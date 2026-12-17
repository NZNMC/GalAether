package com.galstruo.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * M3 表面分层系统。
 *
 * ## 为什么需要它
 * 之前的界面把每个页面都铺成同一个 `surface`,于是所有内容看起来"浮在同一张纸上",
 * 没有前后关系 —— 用户的原话是"过于扁平"。M3 的解法不是加阴影,而是
 * **用色调层级(tonal surface)表达深度**:
 *
 * | 层 | 角色 | 用途 |
 * |---|---|---|
 * | 0 底色 | `surfaceContainerLowest` | 页面背景(最"远") |
 * | 1 面板 | `surfaceContainerLow` | 内容分组(卡片、设置组) |
 * | 2 可交互 | `surfaceContainerHigh` | chip / 输入框 / 行内按钮 |
 * | 3 悬浮 | `surfaceContainerHighest` + 阴影 | 底栏、弹层(最"近") |
 *
 * 层级越高越"近"。浅色下越"近"越深(灰),深色下越"近"越亮 —— 这正好契合
 * 本项目的 palettes(lightLowest 纯白 → lightHighest 浅灰;深色反之)。
 *
 * ## 为什么不全用阴影
 * 阴影只在"真的悬浮于内容之上"的元素上成立(底栏、对话框、Bottomsheet)。
 * 列表里的分组用阴影会变成"一堆飘着的卡片",既脏又费性能。
 * 分组用 **色调 + 1dp 描边** 就足够拉开层次,这是 M3 filled card 的标准做法。
 */

/**
 * 页面背景色 —— 近白，**不是灰**。
 *
 * 这一条是「不要颜色分割线」的技术前提：一旦页面底色和被内容色拉开差距，
 * 屏幕上就会自然而然地出现"色块边界"。所以底色必须几乎与内容同色。
 *
 * ## 液态玻璃开启时返回透明
 *
 * 这是让玻璃真的像玻璃的**关键一环**。
 *
 * 玻璃的原理是「抓身后像素 → 模糊 → 折射 → 画回来」。
 * 它抓到的必须是**有层次的内容**（明暗、色彩变化），
 * 模糊和折射才有效果。
 *
 * 但项目里 13 个页面各自都画了一层 `pageBackground` 纯色。
 * 如果这些纯色盖住了全局的光斑层（[com.galstruo.app.ui.glass.GlassLightField]），
 * 玻璃抓到的还是纯色 —— 模糊后是同色，折射也没东西可折，
 * 结果就是一块磨砂塑料。用户原话："并没有液态玻璃 反而像固态塑料"。
 *
 * 所以开玻璃时这里返回 `Color.Transparent`：
 * - 页面不再自己盖底色
 * - 底下的光斑层露出来
 * - 玻璃抓到光斑 → 有明暗梯度 → 显出液体质感
 *
 * 关掉玻璃时返回原来的 `surfaceContainerLowest`，视觉**完全不变**。
 *
 * 一处改动（这里）比改 13 个页面安全得多 —— 那些页面写的是
 * `.background(pageBackground)`，语义不变，只是这个颜色变透明了。
 */
val pageBackground: Color
    @Composable get() = if (com.galstruo.app.ui.components.LocalGlassBackgroundTransparent.current) {
        Color.Transparent
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

/**
 * 页面是否应该让出底色（把背景交给光斑层 + 液态玻璃）。
 *
 * 由 `GalStoreApp` 在顶层 provide：开启液态玻璃时为 true。
 * 默认 false = 保持原样，任何没接这个 Local 的地方行为不变。
 */
val LocalGlassBackgroundTransparent =
    androidx.compose.runtime.staticCompositionLocalOf { false }

/** 内容色（与页面底色只差一丝，靠 hairline 而不是色差区分） */
val panelColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerLowest

/** 可交互元素底色（chip / 输入框底槽） */
val interactiveColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

/** 悬浮元素底色（胶囊底栏） */
val floatingColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow

/**
 * 内容面板:把一组相关信息收进一个视觉容器(白卡)。
 *
 * 白卡浮在灰底页面之上,靠**色调差**拉开层次,配 1dp 极轻阴影"托"一下。
 * 不用描边:白卡 + 灰底本身边界已经清楚,再加描边会显脏。
 */
@Composable
fun AppPanel(
    modifier: Modifier = Modifier,
    padding: Dp = Sp.item,
    shape: Shape = Radius.posterShape,
    color: Color = panelColor,
    bordered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            // 无阴影。用户明确否掉了"有阴影的框"，所以这里只保留结构，不画容器
            .then(
                if (bordered) {
                    Modifier
                        .clip(shape)
                        .border(
                            BorderStroke(Sp.hairline, MaterialTheme.colorScheme.outlineVariant),
                            shape,
                        )
                } else {
                    Modifier
                }
            )
            .padding(padding),
        content = content,
    )
}

/**
 * 带标题的面板(设置页/详情页的分组)。
 *
 * 标题在面板**内部**顶部 —— 这是 M3 filled card 的分组写法:
 * 标题属于这组内容,而不是漂泊在组外的孤立文字。
 * 组与组之间用 [GroupGap] 分开。
 */
@Composable
fun AppSectionPanel(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppPanel(modifier, padding = 0.dp) {
        // ---- 标题区 ----
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = Sp.item, vertical = Sp.tight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = AppText.section,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            action?.invoke()
        }
        PanelDivider(startInset = 0.dp)
        // ---- 内容区 ----
        Column(Modifier.padding(vertical = Sp.tight)) {
            content()
        }
    }
}

/**
 * 面板内的可点行:左图标可选、右侧操作可选。
 * 垂直内边距 12dp,行高约 56~60dp(带副标题时),符合 M3 list item 的密度。
 */
@Composable
fun PanelRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Sp.item, vertical = Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Sp.item))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(Sp.base))
            trailing()
        }
    }
}

/** 面板内分隔线。@param startInset 左侧缩进(有图标时留出图标宽度) */
@Composable
fun PanelDivider(
    modifier: Modifier = Modifier,
    startInset: Dp = Sp.item,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(Sp.hairline)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    )
}

/**
 * iOS 风格的「Inset Grouped」分组。
 *
 * 参照 Apple HIG 的 grouped table view:
 * ```
 *   分组标题                     ← 小号、大写/次要色、在卡片**外面**
 *   ┌──────────────────────┐
 *   │  行1                  │    ← 白卡、圆角 14、无边框
 *   ├──────────────────────┤    ← 分隔线左缩进,与行内容对齐
 *   │  行2                  │
 *   └──────────────────────┘
 * ```
 *
 * 与 [AppSectionPanel] 的区别:
 * - [AppSectionPanel] 标题在卡片**内部**顶部(M3 filled card 写法);
 * - 本组件标题在卡片**外部**(iOS grouped 写法),更适合"设置项/信息列表"这类
 *   一眼要扫过很多组的长页面 —— 组标题在卡外,视觉上更轻、分组感更强。
 *
 * @param elevated 是否给卡片极轻的阴影。iOS 的 grouped cell 实际没有阴影,
 *   但纯白卡在灰底上如果完全无阴影,某些调色板下会显得"贴得太平";
 *   给 1dp 极轻阴影能在保持干净的同时把卡片"托"起来。
 */
@Composable
fun GroupedSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    elevated: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        // ---- 组标题(卡片外部,左对齐,小号次要色 + 可选右侧动作)----
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .padding(start = Sp.base, end = Sp.base, bottom = Sp.tight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
            action?.invoke()
        }
        // ---- 内容：Google/MD3 风格的圆角分组卡片 ----
        // 外层用 tonal surface + 连续圆角承载整组设置，组内仍沿用原有行与分隔线，
        // 因此只改变分组层级，不改变任何设置项或交互。
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Radius.posterShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(
                    if (elevated) Modifier.shadow(1.dp, Radius.posterShape, clip = false)
                    else Modifier
                ),
            content = content,
        )
    }
}

/** 组与组之间的间距(iOS grouped 也是这个尺度) */
@Composable
fun GroupGap() = Spacer(Modifier.height(Sp.gutter))

/**
 * 悬浮元素:带真实阴影的表面。
 *
 * **这是全 App 唯一允许加阴影的地方** —— 只有真正悬浮于内容之上的元素
 * (胶囊底栏、Bottomsheet、对话框)才配拥有阴影,否则会变成"到处飘纸片"。
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(percent = 50),
    elevation: Dp = 6.dp,
    color: Color = floatingColor,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .shadow(elevation = elevation, shape = shape, clip = false)
            .clip(shape)
            .background(color),
    ) {
        content()
    }
}
