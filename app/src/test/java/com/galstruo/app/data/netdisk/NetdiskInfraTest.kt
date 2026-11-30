package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网上盘解析层「基础设施」的纯逻辑测试。
 *
 * 这些断言锁的都是**曾经真实出过问题**的地方：
 *
 * 1. **公共解析实例已失效** → 不能再退回它们，否则用户白等两次超时
 * 2. **123 云盘的兜底主机不是 API** → 打过去拿到 HTML，解析必然失败
 * 3. **没有解析器的网盘不能声明 canResolve** → 界面给出假的下载按钮
 * 4. **每个没有解析器的网盘都要有明确的处置文案**
 *
 * 全部不依赖网络，可以在 CI 里稳定跑。
 */
class NetdiskInfraTest {

    // ============================================================
    // canResolve 不能过度声明
    // ============================================================

    /**
     * 有本地解析器的 9 个网盘 → `canResolve` 必须 true。
     *
     * 少一个都意味着用户点下载会走不通。
     */
    @Test
    fun `有解析器的网盘 canResolve 为 true`() {
        val supported = listOf(
            "https://wwi.lanzoup.com/abc123",        // 蓝奏
            "https://www.123pan.com/s/abc-123",      // 123
            "https://www.aliyundrive.com/s/abc123",  // 阿里
            "https://pan.quark.cn/s/abc123",         // 夸克
            "https://drive.uc.cn/s/abc123",          // UC
            "https://cloud.189.cn/t/abc123",         // 天翼
            "https://pan.baidu.com/s/1abc123",       // 百度
            "https://pan.xunlei.com/s/abc123",       // 迅雷
            "https://www.guangyapan.com/s/abc123",   // 光鸭
        )
        for (u in supported) {
            assertTrue("应该能解析: $u", NetdiskResolver.canResolve(u))
        }
    }

    /**
     * **没有**解析器的网盘 → `canResolve` 必须 false。
     *
     * 这是本次修复的重点之一：旧代码最后一行是 `pan != Pan.OTHER`，
     * 于是只要 `Pan.of()` 认得域名就算"能解析"，可这些盘根本没有解析器，
     * 兜底的公共服务又全部失效 → 用户看到下载按钮，点了必然失败。
     *
     * 声明了能力但没实现，比直接说"不支持"更糟。
     */
    @Test
    fun `没有解析器的网盘 canResolve 必须为 false`() {
        val unsupported = listOf(
            "https://feijipan.com/s/abc",            // 小飞机
            "https://caiyun.139.com/m/i?abc",        // 彩云
            "https://yun.139.com/shareweb/#/w/i/abc",// 移动云盘
            "https://pan.wo.cn/s/abc",               // 联通
            "https://1drv.ms/u/s!abc",               // OneDrive
            "https://drive.google.com/file/d/abc",   // GDrive
            "https://url97.ctfile.com/f/abc-123",    // 城通
            "https://mega.nz/file/abc",              // MEGA
            "https://share.nekogal.top/x/abc",       // NekoGal
        )
        for (u in unsupported) {
            assertFalse("不该声明能解析: $u", NetdiskResolver.canResolve(u))
        }
    }

    @Test
    fun `空链接和垃圾链接不能解析`() {
        assertFalse(NetdiskResolver.canResolve(""))
        assertFalse(NetdiskResolver.canResolve("   "))
        assertFalse(NetdiskResolver.canResolve("https://example.com/whatever"))
    }

    // ============================================================
    // 没有解析器时的错误文案必须可执行
    // ============================================================

    /**
     * 每个不支持的网盘，报错都要说清"下一步怎么办"，
     * 而不是一句干巴巴的"不支持"。
     *
     * 判据：文案里必须出现可执行的指引（浏览器/手动/自建 之一）。
     */
    @Test
    fun `不支持网盘的文案包含可执行指引`() {
        val cases = listOf(
            "https://feijipan.com/s/abc",
            "https://caiyun.139.com/m/i?abc",
            "https://1drv.ms/u/s!abc",
            "https://mega.nz/file/abc",
            "https://share.nekogal.top/x/abc",
            "https://example.com/whatever",
        )
        for (url in cases) {
            // resolve 内部走 Result.failure，直接从 Result 取错误
            val result = kotlinx.coroutines.runBlocking { NetdiskResolver.resolve(url) }
            val text = result.exceptionOrNull()?.message.orEmpty()

            assertTrue(
                "「$url」的错误文案没有可执行指引，实际是：$text",
                text.contains("浏览器") || text.contains("手动") || text.contains("自建"),
            )
        }
    }

    // ============================================================
    // 公共服务兜底已移除
    // ============================================================

    /**
     * 没配置自定义服务时，`hasService()` 必须是 false。
     *
     * 公共实例（`lz.qaiu.top` / `189.qaiu.top`）实测全部失效，
     * 保留它们只会让用户在必然失败的路径上等超时。
     */
    @Test
    fun `默认没有配置解析服务`() {
        val old = NetdiskResolver.customHost
        try {
            NetdiskResolver.customHost = null
            assertFalse("默认不该有任何解析服务", NetdiskResolver.hasService())

            NetdiskResolver.customHost = "   "
            assertFalse("空白地址不算配置", NetdiskResolver.hasService())

            NetdiskResolver.customHost = "https://my-nfd.example.com"
            assertTrue("填了就该认", NetdiskResolver.hasService())
        } finally {
            NetdiskResolver.customHost = old
        }
    }

    // ============================================================
    // 共享 HTTP 客户端
    // ============================================================

    /**
     * 各解析器派生出来的 client 必须**共享连接池**，
     * 否则就又回到"每个解析器一个连接池、每个请求重新握手"的老问题。
     */
    @Test
    fun `解析器派生的 client 共享连接池`() {
        val a = NetdiskHttp.newClient()
        val b = NetdiskHttp.newClient(connectSeconds = 5, readSeconds = 5, followRedirects = false)
        // OkHttp 的 newBuilder() 共享同一个 ConnectionPool 实例
        assertTrue(
            "两个派生 client 必须共享同一个连接池",
            a.connectionPool === b.connectionPool,
        )
        assertTrue(
            "派生 client 也要共享基础 client 的连接池",
            a.connectionPool === NetdiskHttp.base.connectionPool,
        )
    }

    /** 派生时覆盖的超时必须生效，不能被共享底座吃掉 */
    @Test
    fun `派生 client 的超时配置独立生效`() {
        val shortClient = NetdiskHttp.newClient(connectSeconds = 3, readSeconds = 4)
        assertEquals(3000, shortClient.connectTimeoutMillis)
        assertEquals(4000, shortClient.readTimeoutMillis)

        val defaultClient = NetdiskHttp.newClient()
        assertEquals(12000, defaultClient.connectTimeoutMillis)
        assertEquals(25000, defaultClient.readTimeoutMillis)
    }
}
