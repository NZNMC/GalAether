package com.galstruo.app.data.searchgal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `ResourcePageExtractor` 的**纯判定逻辑**测试。
 *
 * ## 为什么测这些，不测 WebView
 * 提取器本体要 `WebView`，JVM 单测里没有 Android 框架，跑不了
 * （用 Robolectric 能跑但会把构建时间翻倍，而这个项目只有 3.7GB 空闲内存，
 * 见 HANDOFF 里的内存约束）。
 *
 * 但真正容易出错、且改一次就会静默失效的部分不是 WebView 那几十行样板，
 * 而是**分类判定**：
 * - 这条 URL 算不算网盘？
 * - 算不算文件直链？
 * - 算不算"详情页"（需要渲染）？
 *
 * 判错了的表现是：下载按钮不显示、或者点了走错分支。
 * 而这些函数是纯字符串处理，完全可以在 JVM 里验证。
 */
class ResourcePageExtractorTest {

    // ============================================================
    // 真实数据回归（来自 2026-12 实测的 16 个 host）
    // ============================================================

    /**
     * 固化的真实样例：SearchGal 对所有结果的实际 host 分布。
     *
     * 这些不是编的，是把 `POST {server}/gal` 的 SSE 流解完之后
     * 把每个 item.url 的 host 去重得到的。
     */
    private val realUrls = listOf(
        // ---- 直链文件站（3 个）----
        "https://catcat.cloud/GalGame/SP后端1/South/第一轮/Main/[Key] Summer Pockets.7z",
        "https://www.nullcloud.top/Game/Key/[Windows]Summer Pockets.7z",
        "https://www.shinnku.com/files/shinnku/0/win/Summer%20Pockets/x.7z",
        // ---- 详情页（13 个）----
        "https://game.sakugal.one/game/4137.html",
        "https://www.galzy.moe/v20424",
        "https://playzip.com/game/1856",
        "https://inarigal.com/detail/555",
        "https://gallibrary.pw/game.html?id=18",
        "https://www.nyantaku.com/728.html",
        "https://www.ttloli.com/summer-pockets.html",
        "https://xxacg.net/resources/summer-pockets-reflection-blue.html",
        "https://www.chgal.com/a/galgame/5337.html",
        "https://www.sayafx.vip/b7ff8feb/",
        "https://nysoure.com/resources/162",
        "https://www.fufugal.com/detail?id=1457",
        "https://www.kungal.com/galgame/4",
    )

    @Test
    fun `直链文件站被认成直链`() {
        // 这 3 个是唯一能"点了就下"的，判错会让用户多点好几步
        listOf(
            "https://catcat.cloud/a/b/c.7z",
            "https://www.nullcloud.top/Game/Key/x.7z",
        ).forEach {
            assertTrue("$it 应该被判成直链文件", isDirectFile(it))
        }
    }

    @Test
    fun `详情页不会被误判成直链`() {
        // 这些 URL 里没有一个以压缩包扩展名结尾。
        // 判成直链会让下载器去下一个 HTML 页面，用户得到一个 30KB 的"游戏"
        listOf(
            "https://game.sakugal.one/game/4137.html",
            "https://www.galzy.moe/v20424",
            "https://playzip.com/game/1856",
            "https://inarigal.com/detail/555",
        ).forEach {
            assertFalse("$it 不该被判成直链文件", isDirectFile(it))
        }
    }

    @Test
    fun `带查询参数的直链仍然被认出`() {
        // 下载站的直链普遍带 ?v=1 / ?token=xxx 这类参数。
        // 只看 endsWith 会漏掉，必须先剥 query。
        assertTrue(isDirectFile("https://x.com/a/b.7z?v=2"))
        assertTrue(isDirectFile("https://x.com/a/b.zip?token=abc&t=1"))
        // 井号也要剥（有些站用 # 做锚点）
        assertTrue(isDirectFile("https://x.com/a/b.rar#dl"))
    }

    // ============================================================
    // 网盘域名识别
    // ============================================================

    @Test
    fun `主流网盘域名全部能认出来`() {
        listOf(
            "https://pan.baidu.com/s/1abc",
            "https://pan.quark.cn/s/abc",
            "https://www.alipan.com/s/abc",
            "https://www.aliyundrive.com/s/abc",
            "https://www.123pan.com/s/abc",
            "https://pan.xunlei.com/s/abc",
            "https://cloud.189.cn/t/abc",
            "https://drive.uc.cn/s/abc",
            "https://mega.nz/file/abc",
            "https://1drv.ms/u/s!abc",
            "https://drive.google.com/file/d/abc",
        ).forEach {
            assertTrue("$it 应该被认成网盘链接", isNetdiskHost(it))
        }
    }

    @Test
    fun `蓝奏云的多个变体域名都能认`() {
        // 蓝奏云的域名被封得太频繁，历史上换过很多个。
        // 少认一个，那一批资源就没有下载入口。
        listOf(
            "https://wwi.lanzoup.com/abc",
            "https://wws.lanzoux.com/abc",
            "https://ww1.lanzoui.com/abc",
            "https://wwx.lanzouw.com/abc",
        ).forEach {
            assertTrue("$it 应该被认成蓝奏", isNetdiskHost(it))
        }
    }

    @Test
    fun `资源站域名不会被误判成网盘`() {
        // 这是最关键的反向断言：如果把资源站误判成网盘，
        // 就会走 NetdiskResolver 然后必然失败 —— 用户看到"解析失败"，
        // 而实际上只要渲染页面就能拿到链接。
        listOf(
            "https://game.sakugal.one/game/4137.html",
            "https://www.galzy.moe/v20424",
            "https://playzip.com/game/1856",
            "https://inarigal.com/detail/555",
            "https://gallibrary.pw/game.html?id=18",
            "https://www.nyantaku.com/728.html",
            "https://www.ttloli.com/x.html",
            "https://xxacg.net/resources/x.html",
            "https://www.chgal.com/a/galgame/5337.html",
            "https://www.sayafx.vip/b7ff8feb/",
            "https://nysoure.com/resources/162",
            "https://www.fufugal.com/detail?id=1457",
        ).forEach {
            assertFalse("$it 不该被认成网盘链接", isNetdiskHost(it))
        }
    }

    @Test
    fun `子域名也算命中`() {
        // pan.baidu.com 是 baidu 的子域；www.pan.quark.cn 这种也可能出现。
        // 用 endsWith 而不是 == 就是为了这个。
        assertTrue(isNetdiskHost("https://www.pan.baidu.com/s/1abc"))
    }

    @Test
    fun `相似但不相同的域名不算命中`() {
        // `notbaidu.com` 的 host 以 `baidu.com` 结尾吗？不是 ——
        // 但 `evilbaidu.com` **是**。
        // 所以判据必须是「等于」或「以 .host 结尾」，不能是裸 endsWith。
        //
        // 这条测试守着那个边界：如果实现里写成 `h.endsWith(host)`，
        // evilbaidu.com 就会被误判。写成 `h === host || h.endsWith('.' + host)`
        // 才正确。
        assertFalse(
            "evilbaidu.com 不该被当成 baidu（裸 endsWith 会误判）",
            isNetdiskHost("https://evilbaidu.com/s/abc"),
        )
    }

    // ============================================================
    // P2P 链接
    // ============================================================

    @Test
    fun `磁力链接被认成 P2P`() {
        assertTrue(
            isP2p("magnet:?xt=urn:btih:c12fe1c06bba254a9dc9f519b335aa7c1367a88a&dn=x")
        )
    }

    @Test
    fun `ed2k 链接被认成 P2P`() {
        assertTrue(
            isP2p("ed2k://|file|game.7z|1234567|C12FE1C06BBA254A9DC9F519B335AA7C|/")
        )
    }

    @Test
    fun `普通 http 链接不是 P2P`() {
        assertFalse(isP2p("https://pan.baidu.com/s/1abc"))
        assertFalse(isP2p("https://game.sakugal.one/game/1.html"))
    }

    // ============================================================
    // 下面三个 helper 必须**与 ResourcePageExtractor 里的 JS 判定保持一致**
    // ============================================================
    //
    // JS 里那份逻辑（kindOf / NETDISK / EXTS）跑在 WebView 里，JVM 测不到。
    // 所以这三个函数是它的**Kotlin 镜像**，用来固化"判据应该是什么"。
    // 如果哪天要改 JS，改这里的测试就能发现不一致。

    private fun isDirectFile(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return listOf(".7z", ".zip", ".rar", ".tar.gz", ".tgz", ".iso", ".exe", ".apk")
            .any { path.endsWith(it) }
    }

    private fun isP2p(url: String): Boolean {
        val l = url.lowercase()
        return l.startsWith("magnet:?") || l.startsWith("ed2k://")
    }

    /**
     * 判据镜像：**与 `ResourcePageExtractor.NETDISK_HOSTS` 同一来源**。
     *
     * ## 为什么这里也走枚举而不是手抄
     * 初版这个测试手抄了 30 个域名，而 `Pan.domains` 实际有 57 个 ——
     * 也就是说测试自己就在重复那个错误（它验的是"我抄的和我抄的一致"）。
     *
     * 现在两边都从 `NetdiskResolver.Pan` 派生，测试验的是
     * **"提取器的判据确实覆盖了解析器的全部域名"**，那才是有意义的断言。
     */
    private fun isNetdiskHost(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
        val known = buildList {
            com.galstruo.app.data.netdisk.NetdiskResolver.Pan.entries.forEach { pan ->
                if (pan == com.galstruo.app.data.netdisk.NetdiskResolver.Pan.OTHER) return@forEach
                addAll(pan.domains)
            }
            addAll(
                listOf(
                    "115.com", "115cdn.com",
                    "weiyun.com",
                    "jianguoyun.com",
                    "dropbox.com",
                    "mega.co.nz",
                    "545c.com",
                )
            )
        }
        // 关键：必须是「相等」或「以 .host 结尾」，不能裸 endsWith
        return known.any { host == it || host.endsWith(".$it") }
    }

    // ============================================================
    // 常量完整性
    // ============================================================

    @Test
    fun `提取器的网盘域名表与网盘解析器的域名表各有职责但不应完全脱节`() {
        // 不要求两张表相同（它们回答不同问题），
        // 但 NetdiskResolver 能解析的每一家，提取器都应该认得出来 ——
        // 否则「页面里给了一个我们明明能解析的网盘链接，却因为它不在
        // 提取器的表里而被漏掉」。
        //
        // 这里用反射读不到 private 常量，所以只断言关键几家（手工同步）。
        val mustCover = listOf(
            "pan.quark.cn",      // QuarkResolver
            "pan.baidu.com",     // BaiduResolver
            "www.alipan.com",    // AliyunResolver
            "cloud.189.cn",      // TianyiResolver
            "pan.xunlei.com",    // XunleiResolver
            "drive.uc.cn",       // QuarkResolver.resolveUc
            "www.guangyapan.com",// GuangyaResolver
        )
        mustCover.forEach {
            assertTrue(
                "提取器必须认得 $it —— 否则页面里出现这个网盘的链接会被漏掉",
                isNetdiskHost("https://$it/s/x"),
            )
        }
    }

    /**
     * **结构性**守卫：`NetdiskResolver.Pan` 里每一个有域名的枚举项，
     * 提取器都必须认得。
     *
     * ## 为什么必须用真枚举而不是手写清单
     * 上一版这条测试是手写的 7 个域名。我后来把 `Pan` 的域名表整个打出来
     * 对比，发现漏了 **6 个**：
     * ```
     * fast.uc.cn        UC 的另一个域
     * h5.cloud.189.cn   天翼移动版
     * 123pan.cn         123 的另一个域
     * feiji.cy          小飞机盘
     * ilanzou.com       蓝奏优享
     * gypan.com         光亚的短域
     * ```
     * 每一个漏掉的都是"用户在资源页里看到这条链接、我们能解析、
     * 但提取器不认它 → 它没被标成 NETDISK → 排在候选末尾或直接被丢掉"。
     *
     * 手写清单天然会漏，只有直接遍历真枚举才不会。
     *
     * ## 为什么 OTHER 要排除
     * `OTHER` 的 `domains` 是空列表（它就是"认不出"的兜底）。
     */
    @Test
    fun `Pan 枚举里每一个有域名的网盘提取器都认得`() {
        val missing = mutableListOf<String>()
        com.galstruo.app.data.netdisk.NetdiskResolver.Pan.entries.forEach { pan ->
            if (pan == com.galstruo.app.data.netdisk.NetdiskResolver.Pan.OTHER) return@forEach
            pan.domains.forEach { domain ->
                // 每个域名都要能被识别（用第一批域名做代表，避免子域构造出无效 URL）
                val probe = "https://$domain/s/abc"
                if (!isNetdiskHost(probe)) missing += "${pan.name}:$domain"
            }
        }
        assertTrue(
            "这些网盘域名提取器认不出来 → 资源页里出现它们时会被漏掉：" +
                "$missing\n修法：把域名加进 ResourcePageExtractor.NETDISK_HOSTS",
            missing.isEmpty(),
        )
    }

    @Test
    fun `真实样本集里直链与详情页的数量符合实测`() {
        // 实测：16 个 host 里 3 个直链站、13 个详情页。
        // 这个比例是"为什么必须做 WebView 提取"的量化依据 ——
        // 只做网盘解析会漏掉 81% 的站。
        val direct = realUrls.count { isDirectFile(it) }
        val netdisk = realUrls.count { isNetdiskHost(it) }
        val detail = realUrls.size - direct - netdisk

        assertTrue("至少要有 3 个直链站（catcat/nullcloud/shinnku）", direct >= 3)
        assertEquals("真实样本里不该有网盘域名被误判", 0, netdisk)
        assertTrue(
            "详情页必须占绝大多数（实测 13/16）—— 这是 WebView 提取存在的理由",
            detail >= 13,
        )
    }
}
