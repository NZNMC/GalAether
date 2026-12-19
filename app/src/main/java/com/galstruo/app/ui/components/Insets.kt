package com.galstruo.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

/** 只在可滚动内容末尾添加空间，按窗口实际像素计算，独立于页面缩放。 */
@Composable
fun contentBottomInset(): Dp = with(androidx.compose.ui.platform.LocalDensity.current) {
    androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() / 4
}
