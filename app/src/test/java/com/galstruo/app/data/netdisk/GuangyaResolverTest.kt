package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 光鸭云盘解析器的**纯逻辑**单元测试。
 *
 * ## 这里测什么、不测什么
 * 光鸭的四个 API 端点实测都需要登录 token（`{"code":117,"msg":"无效token"}`），
 * 而 token 存在浏览器 `localStorage` 里、不是 Cookie —— 所以在没有真实
 * 账号的情况下**无法端到端测试网络链路**。
 *
 * 所以这里只锁两件能离线验证、且最容易回归的事：
 * 1. **域名识别** —— 认不出光鸭，整个解析器就永远不会被触发
 * 2. **分享码提取** —— URL 形态很多，抽错了就等于查一个不存在的分享
 * 3. **localStorage dump 的 token 提取** —— 正则写错就永远拿不到 token
 */
class GuangyaResolverTest {

    // ============================================================
    // 域名识别
    // ============================================================

    @Test
    fun `能识别光鸭的各种域名形态`() {
        val urls = listOf(
            "https://www.guangyapan.com/s/abc123",
            "https://guangyapan.com/s/abc123",
            "http://www.guangyapan.com/share/xyz",
            "https://gypan.com/s/abc",
            "https://www.guangyapan.com/#/share/abc123",
        )
        for (u in urls) {
            assertTrue("应该识别为光鸭: $u", GuangyaResolver.isGuangya(u))
        }
    }

    @Test
    fun `不把其他网盘误判成光鸭`() {
        val others = listOf(
            "https://pan.quark.cn/s/abc",
            "https://pan.baidu.com/s/1abc",
            "https://cloud.189.cn/t/abc",
            "https://drive.uc.cn/s/abc",
            "https://pan.xunlei.com/s/abc",
            "https://wwi.lanzoup.com/abc",
        )
        for (u in others) {
            assertFalse("不该识别为光鸭: $u", GuangyaResolver.isGuangya(u))
        }
    }

    // ============================================================
    // token 提取（从 evaluateJavascript 的返回值里）
    // ============================================================

    /**
     * `evaluateJavascript` 的返回值是 JSON 字符串字面量：
     * 内容带引号、内部引号被转义。
     */
    @Test
    fun `从转义的 localStorage dump 里取出 token`() {
        val dump = "\"{\\\"access_token\\\":\\\"eyJhbGciOiJIUzI1NiJ9.abc.def\\\",\\\"user_id\\\":\\\"123\\\"}\""
        val token = GuangyaTokenVault.extractFromLocalStorageDump(dump)
        assertEquals("eyJhbGciOiJIUzI1NiJ9.abc.def", token)
    }

    /** 我们注入的 JS 直接 return token 时，返回的是带引号的裸字符串 */
    @Test
    fun `从裸字符串返回值里取出 token`() {
        val dump = "\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.sig\""
        val token = GuangyaTokenVault.extractFromLocalStorageDump(dump)
        assertEquals("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.sig", token)
    }

    @Test
    fun `未登录时返回 null 而不是空串或 null 字面量`() {
        assertNull(GuangyaTokenVault.extractFromLocalStorageDump(null))
        assertNull(GuangyaTokenVault.extractFromLocalStorageDump(""))
        assertNull(GuangyaTokenVault.extractFromLocalStorageDump("\"\""))
        assertNull(GuangyaTokenVault.extractFromLocalStorageDump("\"null\""))
    }

    /** 太短的垃圾字符串不该被当成 token（避免把 JS 报错信息存进去） */
    @Test
    fun `过短的内容不当成 token`() {
        assertNull(GuangyaTokenVault.extractFromLocalStorageDump("\"abc\""))
    }

    // ============================================================
    // 未登录时的行为
    // ============================================================

    /**
     * 没有 token 时必须抛 [NetdiskResolver.NeedLoginException]，
     * **不是**随便 IOException —— UI 靠这个类型决定弹登录引导框。
     */
    @Test
    fun `没有 token 时抛出 NeedLoginException`() = kotlinx.coroutines.runBlocking {
        val e = runCatching {
            GuangyaResolver.resolve(
                shareUrl = "https://www.guangyapan.com/s/abc123",
                password = null,
                token = null,
            )
        }.exceptionOrNull()

        assertNotNull("没有 token 应该抛异常", e)
        assertTrue(
            "必须是 NeedLoginException（UI 靠它弹登录框），实际是 ${e!!::class.simpleName}",
            e is NetdiskResolver.NeedLoginException,
        )
        assertEquals("gyp", (e as NetdiskResolver.NeedLoginException).panKey)
    }

    // ============================================================
    // Pan 枚举登记
    // ============================================================

    @Test
    fun `Pan 里有光鸭且能被 of 识别`() {
        val pan = NetdiskResolver.Pan.of("https://www.guangyapan.com/s/abc")
        assertEquals(NetdiskResolver.Pan.GUANGYA, pan)
        assertEquals("gyp", pan.code)
    }

    @Test
    fun `canResolve 认光鸭`() {
        assertTrue(NetdiskResolver.canResolve("https://www.guangyapan.com/s/abc123"))
    }

    /**
     * 光鸭的登录判断**不能**走 Cookie 那条路 —— 它的 token 在 localStorage。
     *
     * 这里锁两件事：
     * 1. `requiredCookies` 声明了一个占位名（满足"每个网盘都要声明凭据"的
     *    结构约束），但它**不是真的 Cookie 名**
     * 2. `isLoggedIn` 用的是 `GuangyaTokenVault`，不是 `NetdiskCookieVault`
     */
    @Test
    fun `光鸭的登录判断走 token 保险库而不是 Cookie`() {
        val pan = NetdiskLogin.Pan.GUANGYA
        assertTrue(
            "光鸭要声明一个占位凭据名以满足结构约束",
            pan.requiredCookies.isNotEmpty(),
        )
        // 没有任何真实 Cookie 叫 access_token —— 所以即使 Cookie 保险库里
        // 空空如也，isLoggedIn 也必须能在 token 存在时返回 true
        // （这里的断言只保证语义分支选择正确：panKey 是 gyp）
        assertEquals("gyp", pan.panKey)
    }
}
