package com.galstruo.app.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.Sp

/**
 * 悬浮底栏在**内容区**占用的总高度 —— 供每个列表页的 `contentPadding.bottom` 使用。
 *
 * ## 为什么必须有这个函数
 * 底栏的真实高度 = `navigationBarsPadding` + Surface 的 padding + 64dp 行高。
 * 三个导航模式下手势导航 inset 是 0~24dp、三键导航是 48dp,所以底栏在 82~130dp 之间浮动。
 *
 * 旧代码在每个页面里硬编码 `bottom = 96.dp`,于是在三键导航设备上,
 * 最后一条记录被底栏永久压住且滚不出来。**凡是"内容高度"和"装饰高度"分开算的地方,
 * 迟早会算错** —— 所以这里把它变成一个函数,所有页面共用同一个数。
 *
 * 额外 +[Sp.section] 留一个区块间距做呼吸,让滚到底时最后一条上方还有余白。
 */
@Composable
fun bottomBarContentInset(): Dp {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Sp.snug(6) + 64 行高 + Sp.item(12) 是 FloatingBottomBar 自身占高
    return navBottom + Sp.snug + 64.dp + Sp.item + Sp.section
}

/**
 * 没有底栏的页面(详情页这类全屏页)的底部留白:
 * 只要避开导航条,再留一个区块间距。
 */
@Composable
fun screenBottomInset(): Dp {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return navBottom + Sp.section
}
