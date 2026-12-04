package com.galstruo.app.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 第三方站点的请求节流器。
 *
 * ## 当前状态：**默认关闭**（用户决定，见下）
 *
 * 本类保留但 `acquire()` 立即返回。原因不是"限速没用"，而是**放错了位置**：
 *
 * ### 之前的问题
 * 早期版本对所有第三方请求一律 1000ms 串行（`forResourceSite`）。
 * 而详情页一次会发 3~4 个鲲galgame 请求（搜索 → galgameIdOf →
 * officialResources → resourceLinks），串起来就是 3~4 秒白屏。
 * 用户实测反馈："首页出封面图会特别特别慢，连详情页都进不去"。
 *
 * 封面那部分其实是误判 —— 封面走 Coil 的独立 OkHttp，`coverUrl`
 * 只是字符串拼接（见 `YmgalModels.kt`），从来不过这里。
 * 但**详情页慢是真的**，原因是串行间隔叠乘。
 *
 * ### 为什么可以去掉
 * 法律上有意义的不是"全局限速"，而是**不出现批量循环抓取**。
 * 判断"客户端浏览"还是"机器批量爬"，看的是**一次用户操作产生的
 * 请求数量**，不是请求间隔。用户点进一个详情页发 4 个请求，
 * 无论间隔 0ms 还是 1000ms，都是"一次人工浏览"。
 *
 * ### 真正需要保护的地方（已单独处理）
 * 全项目只有一处真正的批量循环：
 * `LibraryScreen` 进页面时逐个补封面（最多 20 次 `YmgalRepository.detail`）。
 * 那个位置用 [com.galstruo.app.core.ThrottleRegistry.batchThrottle] 单独限速，
 * 不牵连正常浏览路径。
 *
 * ### 保留本类的原因
 * 1. 将来若某个站点确实需要限速，改一个常量即可启用
 * 2. 注释里记录了这个决策的依据，避免后来者"好心"加回全局限速
 *
 * ## 如果将来要重新启用
 * 把 [ENABLED] 改成 `true` 即可，所有调用点无需改动。
 * 但**务必先确认**：详情页的 3~4 个串行请求不会因此叠加成数秒白屏。
 */
class ThirdPartyThrottle(
    /** 两次请求之间的最小间隔（毫秒） */
    private val minIntervalMs: Long,
    /** 给这个节流器起的名字，用于日志定位 */
    private val name: String,
) {

    private val mutex = Mutex()
    private var lastRequestAt = 0L

    /**
     * 在拿到"可以发请求"的许可之前挂起。
     *
     * [ENABLED] 为 false 时**直接返回**，不产生任何延迟。
     */
    suspend fun acquire() {
        if (!ENABLED) return
        mutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestAt
            if (lastRequestAt > 0L && elapsed < minIntervalMs) {
                delay(minIntervalMs - elapsed)
            }
            lastRequestAt = System.currentTimeMillis()
        }
    }

    /** 仅供日志/诊断用 */
    fun describe(): String = "throttle[$name, ${minIntervalMs}ms, enabled=$ENABLED]"

    companion object {
        /**
         * 全局开关。
         *
         * **false** = 不节流（当前，用户决定）
         * **true**  = 按各工厂方法的间隔串行
         *
         * 不放在 BuildConfig 里是故意的 —— 这是个需要人判断的策略开关，
         * 不该跟着 debug/release 变。
         */
        private const val ENABLED = false

        /**
         * 面向**资源聚合站**（kungal / shinnku / SearchGal）的节流器。
         *
         * 当前因 [ENABLED] = false 而不生效。间隔值保留供将来启用。
         */
        fun forResourceSite(name: String): ThirdPartyThrottle =
            ThirdPartyThrottle(minIntervalMs = 1000L, name = name)

        /**
         * 面向**元数据 API**（月幕 / NextMoe）的节流器。
         *
         * 当前因 [ENABLED] = false 而不生效。间隔值保留供将来启用。
         */
        fun forMetadataApi(name: String): ThirdPartyThrottle =
            ThirdPartyThrottle(minIntervalMs = 250L, name = name)
    }
}
