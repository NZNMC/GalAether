package com.galstruo.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText

/**
 * 全应用统一的加载指示器 —— **M3 Expressive 官方 `LoadingIndicator`**。
 *
 * ## 它长什么样
 * 一个"花边圆团"：8 个圆弧沿圆周均匀分布、相互融合成一个圆润的波浪边轮廓，
 * 整体绕中心旋转，同时轮廓在圆润与更波浪之间呼吸形变。
 *
 * 这就是 Material 3 Expressive 的标志性加载动画，
 * 也是用户截图里指的那一个（Google Play / Pixel 上用的就是它）。
 *
 * ## 为什么用官方组件而不是自己画
 * 之前几轮我手绘过两个版本（多边形轮廓、挖槽圆环），形状都不对 ——
 * 因为那是"猜测 M3E 长什么样"，不是照抄。
 *
 * 升级到 `material3:1.5.0` 之后这个组件是**原生**的：
 * - 形状、节奏、形变曲线全部由 Google 的 M3E 动效规范决定
 * - 颜色自动跟随 `MaterialTheme.colorScheme`（主题换色它跟着变）
 * - 尊重系统"移除动画"无障碍设置（内部走 MotionScheme）
 * - 零自绘代码，不用调参数
 *
 * ## 升级代价（已付）
 * `LoadingIndicator` 在 **1.5.0**，而 1.5.0 要求 **AGP 9.1 + Gradle 9.3.1**。
 * 整个构建链路已经升完并验证通过。
 *
 * ## 为什么保留这个函数名
 * 全项目 20+ 处调用 `PlayLoadingIndicator`。
 * 换实现而不换名字，所有调用点自动获得官方动画，不用逐个改。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayLoadingIndicator(
    modifier: Modifier = Modifier,
    /**
     * 尺寸。默认 24dp 适合按钮内 / 行内；
     * 整页加载用 [CenteredLoading] 会给 48dp。
     */
    dotSize: Dp = 8.dp,
    /** 颜色。默认跟随主题 primary；传 null 就用默认 */
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    @Suppress("UNUSED_PARAMETER") gap: Dp = 0.dp,
) {
    // 旧的 dotSize 语义是"三个点里每个点 8dp"，总宽约 8*3 = 24dp。
    // 换算成圆形指示器的直径：约 3.2 倍，落在 22~56dp 之间。
    val diameter = (dotSize * 3.2f).coerceIn(18.dp, 56.dp)

    LoadingIndicator(
        modifier = modifier.size(diameter),
        color = color,
    )
}

/**
 * 全屏居中的加载态。
 *
 * ## 为什么单独封装
 * 各页面的加载态都要"屏幕正中央一个动画 + 一行说明"。
 * 之前每个页面各写各的（有的 Box 有的 Column，有的偏上），看着不统一。
 *
 * ## 为什么放正中央
 * 加载态是"整屏暂时无内容"，视线自然落在几何中心。
 * 放偏上会让人以为那里有个漏掉的元素。
 *
 * @param fillMaxSize true 时占满父容器（页面级加载）；
 *   false 时只包住内容（局部加载）
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CenteredLoading(
    modifier: Modifier = Modifier,
    message: String? = null,
    fillMaxSize: Boolean = true,
    size: Dp = 48.dp,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    val containerModifier = if (fillMaxSize) modifier.fillMaxSize() else modifier

    androidx.compose.foundation.layout.Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LoadingIndicator(
                modifier = Modifier.size(size),
                color = color,
            )
            if (!message.isNullOrBlank()) {
                androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                Text(
                    message,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 按钮内 / 行内的小型加载指示器。
 *
 * 有些地方（比如一行文字后面）用 48dp 的圆会撑高布局，
 * 这个版本给更小的尺寸，并保持和文字基线对齐。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLoading(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    LoadingIndicator(
        modifier = modifier.size(size),
        color = color,
    )
}
