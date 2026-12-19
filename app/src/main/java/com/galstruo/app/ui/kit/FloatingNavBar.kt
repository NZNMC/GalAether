package com.galstruo.app.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galstruo.app.ui.theme.Radius
import kotlin.math.roundToInt

/** 普通版悬浮导航。系统手势区和胶囊外侧保持透明。 */
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        SlidingTabs(
            count = items.size,
            current = items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0),
            expandedBy = 0.8f,
            onSelect = { onNavigate(items[it].route) },
            modifier = Modifier.widthIn(max = 404.dp).fillMaxWidth()
                .shadow(8.dp, Radius.circle, clip = false,
                    ambientColor = colors.primary, spotColor = colors.onSurface.copy(alpha = 0.36f))
                .clip(Radius.circle)
                .background(colors.surface)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.46f), Radius.circle)
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .height(58.dp),
        ) { index, focus ->
            NavCell(items[index], focus)
        }
    }
}

/** 底栏一项的数据 */
data class NavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun NavCell(item: NavItem, expansion: Float) {
    val active = expansion >= 0.5f
    val icon = when (item.route) {
        "home" -> if (active) item.icon else Icons.Outlined.Home
        "discover" -> if (active) Icons.Rounded.Explore else Icons.Outlined.Explore
        "downloads" -> if (active) item.icon else Icons.Outlined.FileDownload
        "library" -> if (active) Icons.Rounded.CollectionsBookmark else Icons.Outlined.CollectionsBookmark
        "profile" -> if (active) item.icon else Icons.Outlined.Person
        else -> item.icon
    }
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = item.label, Modifier.size(23.dp), tint = tint)
        // 文字按实际字宽展开，图标与文字始终作为一个整体居中。
        if (expansion > 0f) {
            Text(
                item.label,
                Modifier.clearAndSetSemantics { }
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val label = measurable.measure(constraints)
                        layout((label.width * expansion).roundToInt(), label.height) { label.placeRelative(0, 0) }
                    }
                    .graphicsLayer { alpha = ((expansion - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                    .padding(start = 6.dp),
                color = tint, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                lineHeight = 18.sp, maxLines = 1, softWrap = false,
            )
        }
    }
}

/**
 * 底部内容淡出遮罩。
 *
 * **不是白色色块**,是从透明到页面底色的垂直渐变 —— 列表内容在胶囊后面柔和消失,
 * 而不是被一条硬边切断。
 *
 * 放在 `Box` 的最上层(在列表之后、底栏之前),`pointerEvents` 不拦截,
 * 所以不影响滚动和点击。
 */
@Composable
fun BottomFadeScrim(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(navBarTotalHeight)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.00f to androidx.compose.ui.graphics.Color.Transparent,
                    0.42f to MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                    1.00f to MaterialTheme.colorScheme.surfaceContainerLowest,
                )
            )
    )
}

/** 底栏占用高度(62 胶囊 + 16 下边距 + 约 22 留白),列表底部留白用这个 */
val navBarTotalHeight = 112.dp
