package com.galstruo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 紧凑图标按钮(32dp 视觉尺寸,40dp 可点区域)。
 *
 * ## 为什么不用 Material 的 IconButton
 * M3 的 `IconButton` 视觉是 48dp 的方块,塞进 40dp 的分区标题行里会撑高整行;
 * 而 `IconButton(modifier = Modifier.size(32.dp))` 会把**可点区域也压到 32dp**,
 * 低于 Material 无障碍规范要求的 48dp 触控目标(实际视觉 32 + 外围透明 padding = 40)。
 *
 * 这里的做法:外层 40dp 盒是触控区域,内层 32dp 圆形是视觉。
 * 视觉轻、但手指按得准 —— 这正是 M3 "视觉密度"与"触控目标"分离的思路。
 *
 * @param size 触控区域边长,默认 40dp。若外面已经给了足够空间可传 32dp。
 */
@Composable
fun CompactIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
    size: Dp = 40.dp,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size - 8.dp)
                .clip(CircleShape)
                .background(
                    if (enabled) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else tint.copy(alpha = 0.38f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 图标按钮 —— **带半透明圆底**，浮在内容上。
 *
 * ## 为什么从"无底色"改成"有圆底"
 * 用户要求「作品详情页最上方的标题和返回下面不要垫白底」，
 * 于是顶栏不再有任何背景层。这时按钮如果还是无底色的，
 * 压在浅色封面图上就会**看不见**（深灰图标配浅灰背景，对比度不够）。
 *
 * 所以按钮必须有**自己的**底 —— 但它要轻，不能重新变成"一条白带"：
 * - 用 `primaryContainer` 的低透明度（不是纯白），带一点色调
 * - 圆形，直径 40dp，视觉上是一个"浮在图上的圆点"而不是一条横杠
 * - 圆底只包裹按钮本身，按钮之间是透明的，不会连成一条
 *
 * 这就是为什么"不垫白底"不等于"按钮没底"：
 * 底要**局部化**，不要**横贯整条**。
 */
@Composable
fun GhostIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
) {
    GhostIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        enabled = enabled,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 同一个按钮的 lambda 版本 —— 用来放自定义图标（比如收藏状态的切换图标）。
 *
 * 底是 `surfaceContainerHighest` 的 55% 透明度：
 * 在浅色封面上呈现为"一层薄灰"，在深色封面上呈现为"一层淡光"，
 * 两个方向都保证图标可读。
 */
@Composable
fun GhostIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    // ============================================================
    // 用户要求：去掉圆形底
    // ============================================================
    //
    // > 一些页面的返回按钮后面有个圆形底 和其他文字靠的太紧了 很丑
    // > 把圆底删掉
    //
    // 之前这里是：
    // ```
    // .clip(CircleShape)
    // .background(surfaceContainerHighest.copy(alpha = 0.55f))
    // ```
    //
    // 那个圆底的初衷是「顶栏不垫白底时，按钮压在浅色封面上会看不见」。
    // 但实际效果是：一个 40dp 的灰圆紧贴着标题文字，视觉上像
    // "标题被一颗按钮挤住了"——圆本身的形状比图标更抢眼。
    //
    // 现在改成**无底色纯图标**。可读性靠两点保证：
    // 1. 图标色用 `onSurfaceVariant`（不是纯白/纯黑），在深浅封面上都有对比
    // 2. 需要压在复杂封面上的场景，由外层 `OverlayTopBar` 的
    //    滚动 scrim 负责（滚动后会自动浮现一层浅底），
    //    那是**整条**的兜底，不是按钮自己的圆
    //
    // 保留 `size(40.dp)`：这是命中区，与视觉无关。
    // 圆角 clip 保留是为了 ripple 的按下反馈仍是圆形（不显示就不影响视觉）。
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
