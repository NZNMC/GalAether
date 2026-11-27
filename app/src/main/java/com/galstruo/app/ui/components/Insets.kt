package com.galstruo.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.galstruo.app.ui.theme.Sp

/**
 * 列表页 `contentPadding.bottom` 该留多少。
 *
 * ## 为什么这里只需要一个"呼吸间距"
 *
 * 顶部和底部 inset 的归属必须分工清楚,否则必然算错:
 *
 * - **顶部**:`Scaffold` 用 `contentWindowInsets = WindowInsets.navigationBars`,
 *   所以 `innerPadding.top = 0`;状态栏由每个页面的 [OverlayTopBar] 自己消费。
 *   顶部只有一处加,不会重复。
 *
 * - **底部**:`Scaffold` 已经把底栏高度写进 `innerPadding.bottom` ——
 *   而且 [com.galstruo.app.ui.GalStoreApp] 里的 `FloatingBottomBar` 自己调了
 *   `navigationBarsPadding()`,所以它**测出来的高度已经包含导航栏**;
 *   没有底栏的页面(搜索/历史/收藏/分类)则由 `contentWindowInsets` 给出导航栏高度。
 *   两种情况下 `innerPadding.bottom` 都已经是对的。
 *
 * `NavHost` 上的 `Modifier.padding(innerPadding)` 把这些 inset 一次性扣掉了,
 * 因此页面内**不需要也不应该**再补系统 inset。这里只留一个区块间距做视觉呼吸,
 * 让滚到底时最后一条上方还有余白。
 *
 * ## 曾经的错误做法
 * 早期版本让每个页面写 `bottom = 96.dp`(或等于底栏总高的计算值)。叠加上
 * `innerPadding` 之后,滚到底部会多出将近一屏空白 —— 用户以为"后面还有内容但加载不出来"。
 * 更早的版本反过来完全不留(`HistoryScreen` 连 `contentPadding` 都没有),
 * 于是最后一条被底栏永久压住且滚不出来。
 *
 * 教训:**系统 inset 只能有一个消费者**。写成"我猜底栏大概多高"就一定会错。
 */
@Composable
fun contentBottomInset(): Dp = Sp.section

/**
 * @deprecated 名字暗示它要补底栏高度,但底栏高度已经由 `Scaffold` 的 `innerPadding` 下发。
 * 保留只为兼容旧调用点,等价于 [contentBottomInset]。
 */
@Deprecated("改用 contentBottomInset()", ReplaceWith("contentBottomInset()"))
@Composable
fun bottomBarContentInset(): Dp = contentBottomInset()

/**
 * @deprecated 同上:导航栏高度已经由 `Scaffold` 的 `innerPadding` 下发,不应再补一次。
 * 保留只为兼容旧调用点,等价于 [contentBottomInset]。
 */
@Deprecated("改用 contentBottomInset()", ReplaceWith("contentBottomInset()"))
@Composable
fun screenBottomInset(): Dp = contentBottomInset()
