package com.galstruo.app.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText

/**
 * 悬浮胶囊底栏 —— **底部唯一有背景的东西**。
 *
 * ## 为什么底部没有"白条"
 * 关键就在这个组件:它在**胶囊之外没有任何背景**。
 *
 * 之前的做法是 `Box(Modifier.fillMaxWidth().background(pageBackground))` 铺满整宽,
 * 那就是用户说的"底部白条"。现在:
 *
 * - 外层只负责给胶囊定位 + 让出导航条高度,**不画任何颜色**;
 * - 只有胶囊自己有 `background` + `shadow`。
 *
 * 于是胶囊**左右两侧是透明的**,下面的列表内容会直接从那里透出来 ——
 * 视觉上是"一个胶囊浮在内容上",而不是"内容被一条白带切断"。
 *
 * ## 内容为什么会淡出
 * 胶囊后面如果不处理,列表会硬生生被胶囊切断。所以调用方要在列表的
 * `contentPadding.bottom` 留出 [navBarTotalHeight],并且在滚动内容最后
 * 加一个透明渐变的遮罩（见 [BottomFadeScrim]）。
 *
 * ## 导航条区域
 * 用 `navigationBarsPadding()` 让胶囊自己往上抬,而不是给外层加底色。
 * 这样手势导航条下方也是透的。
 */
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 外层:定位 + 让出系统导航条。**不加任何 background**
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(percent = 50)
        Row(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                // 阴影先画,再裁切背景 —— 顺序反了阴影会被裁掉
                .shadow(elevation = 10.dp, shape = shape, clip = false)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                NavCell(
                    item = item,
                    selected = selected,
                    onClick = { onNavigate(item.route) },
                    modifier = Modifier.weight(1f),
                )
            }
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
private fun NavCell(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .clip(RoundedCornerShape(percent = 50))
            // 去掉默认涟漪:胶囊里出现方块涟漪会破坏形状
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // 选中态:图标装进一个浅色胶囊里(M3 NavigationBar 的标准做法)
        Box(
            Modifier
                .height(26.dp)
                .width(46.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer
                    else androidx.compose.ui.graphics.Color.Transparent
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                item.icon,
                contentDescription = item.label,
                modifier = Modifier.size(19.dp),
                tint = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            item.label,
            style = AppText.navLabel,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
        )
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
