package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 八个网盘解析器的**链接识别**与**登录判断**。
 *
 * ## 为什么这些能单元测试
 * 识别和判断是纯字符串逻辑，不需要网络。而它们恰好是**最容易写错**
 * 且错了后果最严重的部分：
 * - 识别错 → 把夸克链接交给百度解析器 → 用户看到莫名其妙的错误
 * - 登录判断错 → 明明登录了还说没登录，或者反过来
 *
 * 真正的 HTTP 解析只能靠真机验证（对方接口随时变），
 * 但这一层锁住之后，剩下的问题一定出在网络/接口侧，不会在分发侧。
 */
class NetdiskRouterTest {

    // ============================================================
    // 链接识别
    // ============================================================

    @Test
    fun `八家网盘的链接都能被正确识别`() {
        // 纯匿名三家
        assertTrue("蓝奏云", LanzouResolver.isLanzou("https://wwi.lanzoup.com/b00vbmf4d"))
        assertTrue("123", Pan123Resolver.is123("https://www.123pan.com/s/abc-def"))
        assertTrue("阿里", AliyunResolver.isAliyun("https://www.aliyundrive.com/s/abc123"))

        // 需要登录五家
        assertTrue("夸克", QuarkResolver.isQuark("https://pan.quark.cn/s/abc123"))
        assertTrue("UC", QuarkResolver.isUc("https://drive.uc.cn/s/abc123"))
        assertTrue("天翼", TianyiResolver.isTianyi("https://cloud.189.cn/t/abc123"))
        assertTrue("百度", BaiduResolver.isBaidu("https://pan.baidu.com/s/1abcdef"))
        assertTrue("迅雷", XunleiResolver.isXunlei("https://pan.xunlei.com/s/abc123"))
    }

    @Test
    fun `不同网盘不会互相误判`() {
        // 这是最容易出的事故：夸克和 UC 用同一套接口，
        // 如果 is 判断写宽了，夸克链接会被 UC 解析器拿走，
        // 然后 Referer 和 host 都是错的，必然失败
        assertFalse("夸克链接不该被认成 UC", QuarkResolver.isUc("https://pan.quark.cn/s/abc"))
        assertFalse("UC 链接不该被认成夸克", QuarkResolver.isQuark("https://drive.uc.cn/s/abc"))

        assertFalse("百度不该被认成天翼", TianyiResolver.isTianyi("https://pan.baidu.com/s/1abc"))
        assertFalse("天翼不该被认成百度", BaiduResolver.isBaidu("https://cloud.189.cn/t/abc"))

        assertFalse("蓝奏不该被认成 123", Pan123Resolver.is123("https://wwi.lanzoup.com/abc"))
    }

    @Test
    fun `canResolve 覆盖全部八家`() {
        // SearchGalResultRow 用它决定要不要显示「下载」按钮。
        // 少一家等于那家的资源在界面上没有下载入口
        val all = listOf(
            "https://wwi.lanzoup.com/b00vbmf4d",
            "https://www.123pan.com/s/abc-def",
            "https://www.aliyundrive.com/s/abc123",
            "https://pan.quark.cn/s/abc123",
            "https://drive.uc.cn/s/abc123",
            "https://cloud.189.cn/t/abc123",
            "https://pan.baidu.com/s/1abcdef",
            "https://pan.xunlei.com/s/abc123",
        )
        all.forEach { url ->
            assertTrue("应该可解析: $url", NetdiskResolver.canResolve(url))
        }
        assertFalse(NetdiskResolver.canResolve(""))
        assertFalse(NetdiskResolver.canResolve("https://unknown.example/abc"))
    }

    // ============================================================
    // 登录判断
    // ============================================================

    @Test
    fun `需要登录的网盘能被正确归类`() {
        // panOfUrl 用来在解析失败时判断"该不该弹登录框"
        assertEquals(
            NetdiskLogin.Pan.QUARK,
            NetdiskLogin.panOfUrl("https://pan.quark.cn/s/abc"),
        )
        assertEquals(
            NetdiskLogin.Pan.UC,
            NetdiskLogin.panOfUrl("https://drive.uc.cn/s/abc"),
        )
        assertEquals(
            NetdiskLogin.Pan.TIANYI,
            NetdiskLogin.panOfUrl("https://cloud.189.cn/t/abc"),
        )
        assertEquals(
            NetdiskLogin.Pan.BAIDU,
            NetdiskLogin.panOfUrl("https://pan.baidu.com/s/1abc"),
        )
        assertEquals(
            NetdiskLogin.Pan.XUNLEI,
            NetdiskLogin.panOfUrl("https://pan.xunlei.com/s/abc"),
        )
    }

    @Test
    fun `纯匿名的三家不需要登录`() {
        // 这三家如果被误判成"需要登录"，用户会看到一个毫无必要的
        // 登录引导框 —— 而他明明什么都不用做就能下载
        assertNull(
            "123 纯匿名，不该要求登录",
            NetdiskLogin.panOfUrl("https://www.123pan.com/s/abc"),
        )
        assertNull(
            "阿里纯匿名",
            NetdiskLogin.panOfUrl("https://www.aliyundrive.com/s/abc"),
        )
        assertNull(
            "蓝奏纯匿名",
            NetdiskLogin.panOfUrl("https://wwi.lanzoup.com/b00vbmf4d"),
        )
    }

    @Test
    fun `每个需要登录的网盘都有登录页和必需cookie定义`() {
        NetdiskLogin.Pan.entries.forEach { pan ->
            assertTrue("${pan.label} 缺登录页地址", pan.loginUrl.startsWith("http"))
            assertTrue("${pan.label} 缺 cookie 域", pan.cookieDomain.startsWith("http"))
            assertTrue("${pan.label} 没定义必需 cookie", pan.requiredCookies.isNotEmpty())
            assertTrue("${pan.label} 缺说明文案", pan.why.isNotBlank())
            assertTrue("${pan.label} 的 panKey 不该为空", pan.panKey.isNotBlank())
        }
    }

    @Test
    fun `panKey 唯一且稳定`() {
        // panKey 是 Cookie 的存储键。重复会让两个网盘互相覆盖登录态；
        // 改了会让所有已登录用户掉线 —— 所以这条必须锁死。
        //
        // ⚠ 新增网盘时要**追加**到期望列表末尾，绝不能改动已有条目的顺序或拼写。
        // 一旦改了已有的 panKey，所有用户存的登录态都会失效（要重新登录）。
        val keys = NetdiskLogin.Pan.entries.map { it.panKey }
        assertEquals("panKey 不能重复", keys.size, keys.distinct().size)
        assertEquals(
            "panKey 是对外契约，改动等于让用户重新登录",
            listOf("quark", "uc", "tianyi", "baidu", "xunlei", "gyp"),
            keys,
        )
    }

    // ============================================================
    // 提取码抽取（用户可见行为的最后一环）
    // ============================================================

    @Test
    fun `需要登录的错误能明确表达是哪个网盘`() {
        // UI 靠这个字段决定弹哪个网盘的登录框。
        // 如果传错了，用户点"去登录"会进到错误网盘的登录页
        val e = NeedLogin(NetdiskLogin.Pan.QUARK)
        assertEquals(NetdiskLogin.Pan.QUARK, e.pan)
        assertTrue("错误信息里应该有网盘名", e.message!!.contains("夸克"))

        val e2 = NeedLogin(NetdiskLogin.Pan.BAIDU)
        assertTrue(e2.message!!.contains("百度"))
    }
}
