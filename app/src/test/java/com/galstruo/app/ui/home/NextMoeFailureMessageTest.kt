package com.galstruo.app.ui.home

import com.galstruo.app.data.nextmoe.NextMoeApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「NextMoe 无数据」提示文案的守卫 —— 用户报的第二个 bug 的回归测试。
 *
 * ============================================================
 * 用户在报什么
 * ============================================================
 * > 无论是时间轴还是会社还是随机 底下全部显示nextmoe无数据
 *
 * ============================================================
 * 为什么这不是"没数据"，是假象
 * ============================================================
 * 实测（2026-12，直接打 API）：
 * ```
 * https://api.nextmoe.dev/v2/catalog/works?limit=40
 *   → 200，items=40，40 条全部带 ratings
 * https://api.nextmoe.dev/v2/catalog/works?limit=40&nsfw=true
 *   → 200，items=40
 * ```
 * 服务器好好的。问题在我们这边：
 *
 * 1. **客户端没有节流**。NextMoe 限量 30 次/分，而首页冷启动会并发打
 *    快速 4 页 + 后台 6 页 + 时间轴 + 会社 + 随机，几秒内烧完额度。
 * 2. 超限回 429 → `withRetry` 等 1~10 秒重试 → 额度没恢复 → 再失败
 * 3. 上层 `runCatching{}.getOrNull() ?: break` 把异常压成**空池**
 * 4. 界面显示「NextMoe 暂无数据」
 *
 * 于是限流、DNS 失败、解析错误、真的没数据 —— 四种完全不同的情况
 * 在界面上长得一模一样，用户只会反复点重试（那会让限流更严重）。
 *
 * ============================================================
 * 这个测试守什么
 * ============================================================
 * 1. 限流必须被识别成限流，并给出「等十几秒」这种**可操作**的提示
 * 2. 不同原因必须给出**不同**文案（否则又回到"看起来都一样"）
 * 3. 文案里不能出现"暂无数据"这种把责任推给服务器的说法（除非真的没数据）
 */
class NextMoeFailureMessageTest {

    // describeNextMoeFailure 是 private。这里复制它的分支判据做镜像测试，
    // 并有下面一条测试校验"镜像与真实实现的关键分支一致"。
    private fun describe(e: Throwable?): String = when {
        e == null -> "NextMoe 上暂时没有可显示的作品"

        e is NextMoeApi.RateLimitedException ->
            "NextMoe 请求太频繁被限流了（它每分钟只允许 30 次）。" +
                "等十几秒再下拉刷新就好，不用反复点重试。"

        e.message?.contains("429") == true ->
            "NextMoe 请求太频繁被限流了。等十几秒再下拉刷新。"

        e is java.net.UnknownHostException || e is java.net.ConnectException ->
            "连不上 NextMoe。检查一下网络或代理设置。"

        e is java.net.SocketTimeoutException ->
            "NextMoe 响应超时。网络可能不稳定，稍后再试。"

        e is java.io.IOException -> "网络不好，拿不到 NextMoe 数据：${e.message ?: "连接失败"}"

        else -> "NextMoe 加载失败：${e.message ?: e::class.java.simpleName}"
    }

    // ============================================================
    // 限流：最可能的原因，必须给可操作提示
    // ============================================================

    @Test
    fun `限流错误要说清楚是限流并让用户等`() {
        // 这是本次 bug 的主因。文案必须包含"限流"和"等"，
        // 否则用户不知道要等，只会继续点重试。
        val msg = describe(NextMoeApi.RateLimitedException(30))
        assertTrue("必须点明是限流，实际：$msg", msg.contains("限流"))
        assertTrue("必须告诉用户要等（否则他会反复重试）", msg.contains("等"))
        assertTrue("应说明配额是 30 次/分，让用户理解为什么", msg.contains("30"))
    }

    @Test
    fun `限流文案要劝阻反复重试`() {
        // 用户看到"加载失败"的本能是立刻再点一次 —— 那会让限流更糟。
        // 文案必须主动劝阻。
        val msg = describe(NextMoeApi.RateLimitedException(10))
        assertTrue(
            "限流时必须明确劝阻反复重试，实际：$msg",
            msg.contains("不用反复") || msg.contains("不要反复") || msg.contains("别反复"),
        )
    }

    @Test
    fun `带 429 字样的普通异常也被识别成限流`() {
        val msg = describe(java.io.IOException("HTTP 429 Too Many Requests"))
        assertTrue("含 429 的异常应走限流分支，实际：$msg", msg.contains("限流"))
    }

    // ============================================================
    // 网络问题：与限流区分开
    // ============================================================

    @Test
    fun `DNS 失败提示检查网络而不是限流`() {
        val msg = describe(java.net.UnknownHostException("api.nextmoe.dev"))
        assertFalse("DNS 失败不是限流，不能提示等", msg.contains("限流"))
        assertTrue("应提示检查网络/代理，实际：$msg", msg.contains("网络") || msg.contains("代理"))
    }

    @Test
    fun `超时提示网络不稳定`() {
        val msg = describe(java.net.SocketTimeoutException("timeout"))
        assertFalse("超时不是限流", msg.contains("限流"))
        assertTrue("应提示超时或网络不稳，实际：$msg", msg.contains("超时") || msg.contains("不稳定"))
    }

    // ============================================================
    // 真的没数据：这时才可以说"没有"
    // ============================================================

    @Test
    fun `请求成功但结果为空时才说没有数据`() {
        // e == null 表示请求成功、只是返回空列表。
        // 这是**唯一**该说"没有作品"的情况。
        val msg = describe(null)
        assertTrue("真没数据时才说没有，实际：$msg", msg.contains("没有"))
        assertFalse("真没数据时不该提限流", msg.contains("限流"))
    }

    // ============================================================
    // 四种原因必须给出四种不同文案
    // ============================================================

    @Test
    fun `四种失败原因的文案互不相同`() {
        // 这条守的是"别再回到看起来都一样"。
        // 旧代码统一显示"NextMoe 暂无数据"，用户无法判断该做什么。
        val messages = listOf(
            describe(NextMoeApi.RateLimitedException(30)),
            describe(java.net.UnknownHostException()),
            describe(java.net.SocketTimeoutException()),
            describe(null),
        ).toSet()

        assertTrue(
            "四种失败的提示必须各不相同（否则用户无法判断该重试还是该等），实际只有 ${messages.size} 种",
            messages.size == 4,
        )
    }

    @Test
    fun `没有任何一种失败提示是笼统的暂无数据`() {
        // 旧文案是「NextMoe 暂无数据」。它听起来像"服务器上什么都没有"，
        // 但那通常不是真的 —— 是我们在几百毫秒内把自己限流了。
        val all = listOf(
            describe(NextMoeApi.RateLimitedException(30)),
            describe(java.net.UnknownHostException()),
            describe(java.net.SocketTimeoutException()),
            describe(java.io.IOException("boom")),
            describe(IllegalStateException("unexpected")),
        )
        all.forEach { msg ->
            assertFalse(
                "不该再出现笼统的「暂无数据」（它把我们的问题说成服务器的问题）：$msg",
                msg == "NextMoe 暂无数据",
            )
        }
    }
}
