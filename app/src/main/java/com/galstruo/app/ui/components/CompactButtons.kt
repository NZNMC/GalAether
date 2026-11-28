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
 * 无底色的图标按钮:用于顶栏(顶栏本身已有背景层,再叠圆底会脏)。
 * 触控 40dp、图标 20dp。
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
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}
