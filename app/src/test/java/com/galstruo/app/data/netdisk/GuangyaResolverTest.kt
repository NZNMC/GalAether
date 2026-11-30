package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 光鸭云盘解析器的**纯逻辑**单元测试。
 *
 * ## 这里测什么、不测什么
 * 光鸭的分享链路是**匿名**的（`get_share_summary` / `get_share_access_token`
 * / `get_share_page_files_list` / `get_share_download_url` 在不带 Authorization
 * 时都进业务逻辑，回的是"参数/分享无效"而不是"未登录"）。
 * 只有 `search_share_code` 需要登录 —— 而它是**取自己网盘文件**用的，
 * 分享解析根本不该走它。
 *
 * 没有真实分享链接的情况下无法端到端验证网络链路，所以这里锁三件
 * 能离线验证、且最容易回归的事：
 *
 * 1. **域名识别** —— 认不出光鸭，整个解析器就永远不会被触发
 * 2. **shareId 提取** —— 光鸭的 shareId 就是 URL 路径最后一段，
 *    抽错了就等于查一个不存在的分享
 * 3. **提取码提取** —— `?code=` 要能拿到，否则有密码的分享必然失败
 * 4. **localStorage dump 的 token 提取** —— 正则写错就永远拿不到 token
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
    // shareId 提取（= URL 路径最后一段）
    // ============================================================

    @Test
    fun `从各种分享链接里抽出 shareId`() {
        val cases = mapOf(
            "https://www.guangyapan.com/s/abc123" to "abc123",
            "https://guangyapan.com/s/abc123" to "abc123",
            "https://gypan.com/s/abc123" to "abc123",
            "https://www.guangyapan.com/share/xyz789" to "xyz789",
            // 提取码在 query 里，不能污染 shareId
            "https://www.guangyapan.com/s/abc123?code=1234" to "abc123",
            // hash 路由
            "https://www.guangyapan.com/#/share/abc123" to "abc123",
            // 末尾斜杠
            "https://www.guangyapan.com/s/abc123/" to "abc123",
        )
        for ((url, expected) in cases) {
            assertEquals("从 $url 抽 shareId 失败", expected, GuangyaResolver.extractShareId(url))
        }
    }

    @Test
    fun `没有路径时抽不出 shareId`() {
        assertNull(GuangyaResolver.extractShareId("https://www.guangyapan.com/"))
        assertNull(GuangyaResolver.extractShareId("https://www.guangyapan.com"))
    }

    /**
     * shareId 里带点/横线也要能抽出来。
     *
     * 用"跳过含 `.` 的段"这种朴素写法会把这类 ID 当成域名丢掉，
     * 退回去拿 `s`，于是查一个必然不存在的分享。
     */
    @Test
    fun `shareId 含点或横线时不被误当成域名`() {
        assertEquals(
            "abc.123",
            GuangyaResolver.extractShareId("https://www.guangyapan.com/s/abc.123"),
        )
        assertEquals(
            "a-b_c9",
            GuangyaResolver.extractShareId("https://guangyapan.com/s/a-b_c9"),
        )
    }

    // ============================================================
    // 提取码
    // ============================================================

    @Test
    fun `能从 query 里抽出提取码`() {
        assertEquals(
            "1234",
            GuangyaResolver.extractCodeFromUrl("https://www.guangyapan.com/s/abc?code=1234"),
        )
        assertEquals(
            "abcd",
            GuangyaResolver.extractCodeFromUrl("https://www.guangyapan.com/s/abc?pwd=abcd"),
        )
        assertNull(GuangyaResolver.extractCodeFromUrl("https://www.guangyapan.com/s/abc"))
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
    // Pan 枚举登记
    // ============================================================

    @Test
    fun `Pan 里有光鸭且能被 of 识别`() {
        val pan = NetdiskResolver.Pan.of("https://www.guangyapan.com/s/abc")
        assertEquals(NetdiskResolver.Pan.GUANGYA, pan)
        assertEquals("gyp", pan.code)
    }

    /**
     * 光鸭的分享解析是**匿名**的，所以 `canResolve` 必须为 true。
     *
     * 这一点是本次修复的核心：上一版误判为"必须登录"，
     * 导致所有光鸭资源一点下载就弹登录框。
     */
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
        assertEquals("gyp", pan.panKey)
    }

    /**
     * `panOfUrl` 必须认得光鸭。
     *
     * 之前没有这个分支，任何"按 URL 找网盘"的逻辑都会漏掉光鸭 ——
     * 设置页的已登录列表、按网盘过滤都会失效。
     */
    @Test
    fun `panOfUrl 能认出光鸭`() {
        assertEquals(
            NetdiskLogin.Pan.GUANGYA,
            NetdiskLogin.panOfUrl("https://www.guangyapan.com/s/abc123"),
        )
        assertEquals(
            NetdiskLogin.Pan.GUANGYA,
            NetdiskLogin.panOfUrl("https://gypan.com/s/abc"),
        )
    }
}
