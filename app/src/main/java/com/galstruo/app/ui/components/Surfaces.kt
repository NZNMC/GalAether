package com.galstruo.app.ui.components

import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.LocalAppDarkTheme
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/** 手机玻璃底栏可见时，由 NavHost 统一绘制底纸和环境光。 */
val pageBackground: Color
    @Composable get() = if (LocalGlassBackgroundTransparent.current) {
        Color.Transparent
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

val LocalGlassBackgroundTransparent = androidx.compose.runtime.compositionLocalOf { false }

/** 放在滚动内容之上，不改变列表位置，也不把系统栏的遮罩录进玻璃采样层。 */
@Composable
internal fun StatusBarProtection() {
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    if (inset <= 0.dp) return
    val paper = MaterialTheme.colorScheme.surfaceContainerLowest
    val height = inset + 8.dp
    Spacer(
        Modifier.fillMaxWidth().height(height).background(
            Brush.verticalGradient(
                0f to paper,
                (inset / height) to paper.copy(alpha = 0.97f),
                1f to paper.copy(alpha = 0f),
            ),
        ),
    )
}

/** 「我的」和设置共用的分组底色：浅色卡片比底纸更亮，深色卡片提高一层。 */
val panelColor: Color
    @Composable get() = if (LocalAppDarkTheme.current) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

/** 设置与个人页共用的分组：标题和列表正文对齐，组内只用细分隔线。 */
@Composable
internal fun PreferenceSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            modifier = Modifier.padding(start = 16.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        content()
    }
}

@Composable
internal fun PreferenceCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = com.galstruo.app.ui.theme.Radius.continuous(21.dp),
        colors = CardDefaults.cardColors(containerColor = panelColor),
        content = content,
    )
}

@Composable
internal fun PreferenceDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
}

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

/** 账号与同步共用设置页的无阴影分组。 */
@Composable
fun GroupedSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    PreferenceSection(title) {
        PreferenceCard {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), content = content)
        }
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

@Composable
internal fun ActionPill(
    onClick: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) = com.galstruo.app.ui.SizedPart("操作按钮") {
    val colors = MaterialTheme.colorScheme
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed = interaction.collectIsPressedAsState()
    val scale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed.value) 0.93f else 1f,
        animationSpec = com.galstruo.app.ui.theme.motionSpec(
            if (pressed.value) com.galstruo.app.ui.theme.Motion.exit() else com.galstruo.app.ui.theme.Motion.press()),
        label = "操作按钮回弹",
    )
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }.heightIn(min = 36.dp),
        shape = androidx.compose.foundation.shape.CircleShape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = if (primary) colors.primary else colors.primaryContainer,
            contentColor = if (primary) colors.onPrimary else colors.onPrimaryContainer,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 7.dp),
        content = content,
    )
}
