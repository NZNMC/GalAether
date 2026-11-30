package com.galstruo.app.ui.glass.kyant.utils

/**
 * 等待下一帧。
 *
 * ## 为什么需要这个文件
 * 官方仓库里它是 Compose Multiplatform 的 `expect`/`actual` 对：
 * ```
 * commonMain/Coroutines.kt:  expect suspend fun awaitFrame()
 * androidMain/Coroutines.kt: actual suspend fun awaitFrame() { awaitFrame() }
 *                            ^ 实际调的是 kotlinx.coroutines.android.awaitFrame
 * ```
 * 我们是纯 Android 单平台项目，没有 expect/actual 机制的必要，
 * 所以直接把这个 actual 实现摊平成一个普通函数。
 *
 * ## 谁在用它
 * [DampedDragAnimation.release] —— 松手时先等一帧再开始回弹动画。
 * 等这一帧的作用是：让 Compose 先把当前拖拽位置提交到 snapshot，
 * 否则回弹动画的起始值可能是旧的，会看到一次跳变。
 */
suspend fun awaitFrame() {
    kotlinx.coroutines.android.awaitFrame()
}
