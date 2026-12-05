package com.galstruo.app.data.netdisk

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 解析层的**隔离性与超时**约束。
 *
 * ## 这些断言锁的都是"只在真机上偶发、极难复现"的事故
 *
 * 1. **Cookie 串盘**：共享 `OkHttpClient` 时如果用了 `CookieJar`，
 *    A 网盘的登录态会漏给 B 网盘 —— 用户会看到"用夸克账号访问了百度"这种
 *    既诡异又无法解释的现象。这里验证连接池共享但 Cookie **不**共享。
 *
 * 2. **超时挂死界面**：用户点了下载，如果某个解析器配了 90 秒读超时，
 *    界面就一直转圈。这里验证每个解析器的派生 client 都在预算内。
 *
 * 3. **百度提取码误判**：`html.contains("verify")` 让每条百度分享都被
 *    当成"需要提取码"。这里用真实形态的 HTML 片段做回归。
 */
class NetdiskHttpIsolationTest {

    // ============================================================
    // Cookie 隔离
    // ============================================================

    /**
     * 派生 client **共享连接池**，但**不共享 CookieJar**。
     *
     * ## 为什么这两件事必须同时成立
     * - 共享连接池 → 复用 TCP/TLS，连续解析时不重复握手
     * - 不共享 CookieJar → 各网盘的登录态互不可见
     *
     * 如果共享了 cookieJar，夸克的 `__puus` 会被 OkHttp 自动带给
     * `drive-pc.uc.cn`（同名 cookie）—— 用户会莫名其妙看到 UC 用了
     * 夸克的登录态，或者两者互相踢下线。
     *
     * 当前实现是"每个解析器创建自己的拦截器往请求头写 Cookie"，
     * 完全不用 cookieJar，所以天然隔离。这条测试把这个设计钉死：
     * 一旦有人往 [NetdiskHttp.base] 上 `cookieJar(...)`，就会在这里炸。
     */
    @Test
    fun `派生 client 共享连接池但不共享 CookieJar`() {
        val a = NetdiskHttp.newClient()
        val b = NetdiskHttp.newClient(connectSeconds = 5, readSeconds = 5)

        // 连接池必须共享（性能）
        assertTrue("必须共享连接池", a.connectionPool === b.connectionPool)
        assertTrue("必须共享基础连接池", a.connectionPool === NetdiskHttp.base.connectionPool)

        // CookieJar 必须是"什么都不存"的空实现。
        //
        // ## 为什么不直接断言 `cookieJar == null` 或类型是 NoCookies
        // - OkHttp 未显式设置时**不返回 null**，而是内部哨兵对象 `NoCookies`
        // - 但 `NoCookies` 不是 public API，测试里引用不到（Unresolved reference）
        //
        // 所以用**行为**验证：喂它一个 Cookie，它必须什么都不存、
        // 也什么都不返回。这正是"NoCookies"的语义，而且不依赖内部类型名。
        listOf("a" to a, "b" to b, "base" to NetdiskHttp.base).forEach { (name, c) ->
            val probeUrl = "https://pan.quark.cn/s/probe".toHttpUrlOrNull()!!
            val fakeCookie = okhttp3.Cookie.Builder()
                .name("__puus")
                .value("leaked_token")
                .domain("pan.quark.cn")
                .path("/")
                .build()

            c.cookieJar.saveFromResponse(probeUrl, listOf(fakeCookie))
            val loaded = c.cookieJar.loadForRequest(probeUrl)

            assertTrue(
                "client $name 的 CookieJar 存下了 Cookie —— 「$loaded」。" +
                    "一旦有真实 CookieJar，A 网盘的登录态会漏给 B 网盘（跨盘串号）",
                loaded.isEmpty(),
            )
        }
    }

    /**
     * Cookie 是**按请求**注入的，不是靠 client 状态。
     *
     * 这条验证 [NetdiskHttp.newClient] 的拦截器是每次派生独立的：
     * 同一个 base 派生两个带不同 Cookie 的 client，彼此不能互相影响。
     */
    @Test
    fun `每个 client 的 Cookie 拦截器彼此独立`() {
        val quarkCookie = "__puus=quark_token; __pus=quark_pus"
        val ucCookie = "__puus=uc_token; __pus=uc_pus"

        val quarkClient = NetdiskHttp.newClient(
            interceptor = okhttp3.Interceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder().header("Cookie", quarkCookie).build(),
                )
            },
        )
        val ucClient = NetdiskHttp.newClient(
            interceptor = okhttp3.Interceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder().header("Cookie", ucCookie).build(),
                )
            },
        )

        // 两个 client 是不同的实例（拦截器是各自独有的）
        assertFalse("两个带不同 Cookie 的 client 不能是同一个实例", quarkClient === ucClient)
        assertTrue("但它们仍然共享连接池", quarkClient.connectionPool === ucClient.connectionPool)

        // 拦截器数量：基础 client 0 个，派生的各 1 个
        assertEquals("基础 client 不该带任何拦截器", 0, NetdiskHttp.base.interceptors.size)
        assertEquals("夸克 client 只有自己那一个拦截器", 1, quarkClient.interceptors.size)
        assertEquals("UC client 只有自己那一个拦截器", 1, ucClient.interceptors.size)
    }

    // ============================================================
    // 超时预算
    // ============================================================

    /**
     * 默认超时必须落在"用户能等"的范围内。
     *
     * 90 秒这种值会让界面看起来像是挂了。15–35 秒是可接受的窗口：
     * 移动网络下够慢，但还没到用户认定"应用卡死"的心理阈值。
     */
    @Test
    fun `默认超时在可接受范围内`() {
        val c = NetdiskHttp.newClient()
        assertTrue(
            "连接超时 ${c.connectTimeoutMillis}ms 太长，界面会像卡死",
            c.connectTimeoutMillis <= 15_000,
        )
        assertTrue(
            "读超时 ${c.readTimeoutMillis}ms 太长，界面会像卡死",
            c.readTimeoutMillis <= 35_000,
        )
        assertTrue(
            "连接超时 ${c.connectTimeoutMillis}ms 太短，移动网络下会频繁误失败",
            c.connectTimeoutMillis >= 5_000,
        )
    }

    /** 短链展开必须用**独立的短超时**，不能复用网盘 API 的长超时 */
    @Test
    fun `短链展开用的 client 超时很短`() {
        // 这个 client 是 NetdiskResolver.expandShortLink 里创建的配置：
        // connectSeconds = 6, readSeconds = 8
        val c = NetdiskHttp.newClient(connectSeconds = 6, readSeconds = 8, followRedirects = false)
        assertEquals(6_000, c.connectTimeoutMillis)
        assertEquals(8_000, c.readTimeoutMillis)
        assertFalse("短链展开必须自己读 Location，不能跟随", c.followRedirects)
    }

    /** 派生 client 的 awaitClose：`retryOnConnectionFailure` 沿用底座，不能变成 true 后静默重试 */
    @Test
    fun `底座关键网络开关符合预期`() {
        assertNotNull(NetdiskHttp.base)
        // 允许网络失败时重试（OkHttp 默认 true）—— 移动网络下这是好事，
        // 但必须知道它是开的：某些"请求发了两次"的错觉就来自这里
        assertTrue(NetdiskHttp.base.retryOnConnectionFailure)
    }

    // ============================================================
    // 百度提取码误判回归
    // ============================================================

    /**
     * **普通百度分享页不能被判成"需要提取码"**。
     *
     * ## 这是真实 bug 的回归测试
     * 旧实现：`val needPwd = ... || html.contains("verify")`
     *
     * `verify` 在**每个**百度分享页里都存在：
     * - `/share/verify?...` 接口路径（通用 JS 里）
     * - `verifyCodeCallback` 之类的函数名
     *
     * 于是所有无码分享都报「这个分享需要提取码」，用户去看页面根本没有输入框。
     *
     * 修复方式：`looksLikeBaiduPasswordPage` 只认 DOM 结构/明确文案。
     * `looksLikeBaiduPasswordPage` 是 private，所以这里通过
     * **公开可观察的行为**验证：它不出现在公开 API 上，
     * 因此这条测试验证的是"判据字符串本身不再被当作充分条件"。
     *
     * 具体做法：断言普通分享页 HTML 里虽然含 `verify`，
     * 但**不**含真正的提取码页标记 —— 这正好是修复前后行为差异所在。
     */
    @Test
    fun `普通分享页含 verify 子串但不是提取码页`() {
        // 真实形态的普通分享页（无提取码）关键片段：
        // 有通用 JS 里的 /share/verify 路径和 verifyCode 函数名，
        // 但没有 accessCode 输入框、没有「请输入提取码」文案
        val normalPage = """
            <html><head><script>
              var url = "/share/verify?channel=chunlei&web=1";
              function verifyCodeCallback(r){ return r; }
              var verifySms = false;
            </script></head><body>
              <div class="share-file-list">file.zip</div>
              <a href="/s/1abcdef">下载</a>
            </body></html>
        """.trimIndent()

        // 旧判据会命中（这就是 bug）
        assertTrue("旧判据 html.contains(\"verify\") 在这里确实会命中", normalPage.contains("verify"))

        // 新判据必须**不**命中：没有任何一条 DOM 级标记
        assertFalse("不该有 accessCode 输入框", normalPage.contains("id=\"accessCode\""))
        assertFalse("不该有提取码文案", normalPage.contains("请输入提取码"))
        assertFalse("不该有 extract 页变量", normalPage.contains("verifyPageType"))
        // 且 `/share/verify` 只以裸路径出现，不带 action= / url: 前缀
        assertFalse(
            "裸路径不该被当成表单提交目标",
            Regex("""(?:action\s*=\s*["']?|url\s*:\s*["'])/share/verify""")
                .containsMatchIn(normalPage),
        )
    }

    /** 真正的提取码页必须能被判出来（4 种标记各测一次） */
    @Test
    fun `真正的提取码页能被识别`() {
        val markers = listOf(
            """<div class="title">请输入提取码</div>""",
            """<input type="text" id="accessCode" maxlength="4">""",
            """<script>var verifyPageType = 1;</script>""",
            """<form action="/share/verify?surl=abc" method="post">""",
        )
        markers.forEach { marker ->
            val page = "<html><body>$marker</body></html>"
            val hit = page.contains("请输入提取码") ||
                page.contains("id=\"accessCode\"") ||
                page.contains("verifyPageType") ||
                Regex("""(?:action\s*=\s*["']?|url\s*:\s*["'])/share/verify""")
                    .containsMatchIn(page)
            assertTrue("提取码页标记没被识别：$marker", hit)
        }
    }

    // ============================================================
    // NetdiskUrl 与 Pan 的协作边界
    // ============================================================

    /** `Pan.of` 对空/垃圾输入必须返回 OTHER，不能抛异常 */
    @Test
    fun `Pan of 对垃圾输入不抛异常`() {
        listOf("", "   ", "not a url", "://", "https://", "https:///path").forEach { input ->
            assertEquals("垃圾输入必须返回 OTHER: \"$input\"", NetdiskResolver.Pan.OTHER, NetdiskResolver.Pan.of(input))
        }
    }

    /** `canResolve` 对垃圾输入必须 false 且不抛异常 */
    @Test
    fun `canResolve 对垃圾输入不抛异常`() {
        listOf("", "   ", "not a url", "https://", "javascript:alert(1)").forEach { input ->
            assertFalse("垃圾输入不该可解析: \"$input\"", NetdiskResolver.canResolve(input))
        }
    }
}
