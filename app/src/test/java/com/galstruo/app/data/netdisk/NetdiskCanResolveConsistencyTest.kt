package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * **防回退的核心测试**：`canResolve()` 必须和"真的存在 Resolver"严格一致。
 *
 * ## 为什么这条测试比其它所有测试都重要
 * 用户能直接感受到的唯一一件"网盘功能坏没坏"的事，就是这个判定：
 *
 * | canResolve | 实际有解析器 | 用户看到什么 |
 * |---|---|---|
 * | true | 有 | ✅ 正常 |
 * | false | 没有 | ✅ 正常（显示"需手动下载"，诚实） |
 * | **true** | **没有** | ❌ 显示"下载"按钮 → 点了必然失败 → 用户以为应用坏了 |
 * | **false** | **有** | ❌ 明明能解析却没有下载入口（用户报的"光亚盘不能自动下载"） |
 *
 * 后两种情况都是**静默**的：没有崩溃、没有异常、没有日志，
 * 只有用户在使用时才撞上。所以必须用测试把两个方向都钉死。
 *
 * ## 两套枚举，不要混
 * - [NetdiskResolver.Pan] —— "这是哪个网盘的链接"（19 项，含无解析器的）
 * - [NetdiskLogin.Pan]    —— "这个网盘怎么登录"（6 项，只含需要登录的）
 *
 * 本测试同时验证 `NetdiskLogin.panOfUrl` 和 `NetdiskResolver.Pan.of`
 * 对同一批链接给出一致结论 —— 它们曾经是两份独立手写的域名表，
 * 于是 `eyun.baidu.com` 只有前者认识。
 */
class NetdiskCanResolveConsistencyTest {

    // ============================================================
    // 双向一致性
    // ============================================================

    /**
     * **方向一**：`Pan.RESOLVERS` 里的每一家，`canResolve` 都必须为 true。
     *
     * 防的是"漏写"：新加了 Resolver 但 `canResolve` 没跟上。
     */
    @Test
    fun `RESOLVERS 里每一家 canResolve 都为 true`() {
        val samples = NetdiskResolver.Pan.RESOLVERS.associateWith { sampleUrlFor(it) }

        samples.forEach { (pan, url) ->
            assertTrue(
                "[$pan] 在 RESOLVERS 里，但 canResolve(\"$url\") 返回 false —— " +
                    "这家网盘的资源在界面上会没有下载入口",
                NetdiskResolver.canResolve(url),
            )
        }
    }

    /**
     * **方向二**：不在 `RESOLVERS` 里的每一家，`canResolve` 都必须为 false。
     *
     * 防的是"多写"：界面显示能下、点了必失败。
     *
     * [NetdiskResolver.Pan.OTHER] 排除在外 —— 它没有域名，
     * 单独由 `空链接和垃圾链接不能解析` 覆盖。
     */
    @Test
    fun `不在 RESOLVERS 里的网盘 canResolve 必须为 false`() {
        val noResolver = NetdiskResolver.Pan.entries
            .filter { it != NetdiskResolver.Pan.OTHER }
            .filterNot { it in NetdiskResolver.Pan.RESOLVERS }

        // 这个集合不能是空的 —— 否则说明 RESOLVERS 误吞了所有枚举，
        // 测试会在"什么都没验证"的情况下通过
        assertTrue("应当存在若干没有解析器的网盘", noResolver.isNotEmpty())

        noResolver.forEach { pan ->
            val url = sampleUrlFor(pan)
            assertFalse(
                "[$pan] 没有解析器，但 canResolve(\"$url\") 返回 true —— " +
                    "界面会显示下载按钮，用户点了必然失败",
                NetdiskResolver.canResolve(url),
            )
        }
    }

    /**
     * `Pan.hasResolver` 与 `RESOLVERS` 集合必须完全一致。
     *
     * 这是同一个事实的两种表达，不一致说明有人只改了其中一处。
     */
    @Test
    fun `hasResolver 与 RESOLVERS 集合一致`() {
        NetdiskResolver.Pan.entries.forEach { pan ->
            assertEquals(
                "[$pan] hasResolver 与 RESOLVERS 成员关系不一致",
                pan in NetdiskResolver.Pan.RESOLVERS,
                NetdiskResolver.Pan.hasResolver(pan),
            )
        }
    }

    /**
     * `canResolve` 必须**恰好**等于 `hasResolver(Pan.of(url))`。
     *
     * 这条是"单一真相源"的直接断言。如果将来有人在 `canResolve` 里又塞了
     * 一排 `if (XxxResolver.isXxx(url)) return true`，就会在这里炸。
     */
    @Test
    fun `canResolve 严格等于 hasResolver of Pan`() {
        val allUrls = NetdiskResolver.Pan.entries
            .filter { it != NetdiskResolver.Pan.OTHER }
            .flatMap { pan -> urlVariantsFor(pan) }
            .distinct()

        assertTrue("样本数量太少，测试没有意义", allUrls.size >= 40)

        allUrls.forEach { url ->
            assertEquals(
                "canResolve(\"$url\") 与 Pan.hasResolver(Pan.of(...)) 不一致 —— " +
                    "说明 canResolve 里还有第二份判定逻辑",
                NetdiskResolver.Pan.hasResolver(NetdiskResolver.Pan.of(url)),
                NetdiskResolver.canResolve(url),
            )
        }
    }

    // ============================================================
    // 每个域名变体都要能被 canResolve 覆盖
    // ============================================================

    /**
     * 有解析器的网盘：**每一个**域名变体都必须 canResolve = true。
     *
     * 这条防的是"域名变体漏登记"：`Pan.of` 靠 `Pan.domains` 匹配，
     * 少列一个变体，那个变体的链接就没有下载入口。
     */
    @Test
    fun `有解析器的网盘 全部域名变体都可解析`() {
        NetdiskResolver.Pan.RESOLVERS.forEach { pan ->
            urlVariantsFor(pan).forEach { url ->
                assertTrue(
                    "[$pan] 的域名变体 \"$url\" 判不出可解析 —— " +
                        "检查 Pan.domains 是否漏了这个域名",
                    NetdiskResolver.canResolve(url),
                )
            }
        }
    }

    /**
     * 没有解析器的网盘：**每一个**域名变体都必须 canResolve = false。
     */
    @Test
    fun `没有解析器的网盘 全部域名变体都不可解析`() {
        NetdiskResolver.Pan.entries
            .filter { it != NetdiskResolver.Pan.OTHER }
            .filterNot { it in NetdiskResolver.Pan.RESOLVERS }
            .forEach { pan ->
                urlVariantsFor(pan).forEach { url ->
                    assertFalse(
                        "[$pan] 没有解析器，但变体 \"$url\" 被判成可解析",
                        NetdiskResolver.canResolve(url),
                    )
                }
            }
    }

    // ============================================================
    // 两套枚举对同一链接的结论必须一致
    // ============================================================

    /**
     * `NetdiskLogin.panOfUrl` 与 `NetdiskResolver.Pan.of` 必须一致。
     *
     * 这两者曾经是两份独立手写的域名表：
     * ```kotlin
     * // NetdiskResolver.Pan.of —— 一份
     * p.domains.any { lower.contains(it) }
     * // NetdiskLogin.panOfUrl  —— 另一份
     * u.contains("pan.baidu.com") || u.contains("yun.baidu.com")
     * ```
     * 结果 `eyun.baidu.com`（企业盘）只有前者认识，后者返回 null ——
     * 于是"按 URL 找登录网盘"漏掉企业盘。
     */
    @Test
    fun `登录枚举与解析枚举对同一链接结论一致`() {
        val urlToExpectedLogin = mapOf(
            "https://pan.quark.cn/s/abc" to NetdiskLogin.Pan.QUARK,
            "https://m.pan.quark.cn/s/abc" to NetdiskLogin.Pan.QUARK,
            "https://drive.uc.cn/s/abc" to NetdiskLogin.Pan.UC,
            "https://fast.uc.cn/s/abc" to NetdiskLogin.Pan.UC,
            "https://cloud.189.cn/t/abc" to NetdiskLogin.Pan.TIANYI,
            "https://h5.cloud.189.cn/share.html#/t/abc" to NetdiskLogin.Pan.TIANYI,
            "https://pan.baidu.com/s/1abc" to NetdiskLogin.Pan.BAIDU,
            "https://yun.baidu.com/s/1abc" to NetdiskLogin.Pan.BAIDU,
            // ★ 企业盘：旧 panOfUrl 返回 null，现在必须认出来
            "https://eyun.baidu.com/s/1abc" to NetdiskLogin.Pan.BAIDU,
            "https://pan.xunlei.com/s/abc" to NetdiskLogin.Pan.XUNLEI,
            "https://www.guangyapan.com/s/abc" to NetdiskLogin.Pan.GUANGYA,
            "https://share.guangyapan.com/s/abc" to NetdiskLogin.Pan.GUANGYA,
        )

        urlToExpectedLogin.forEach { (url, expected) ->
            assertEquals("登录枚举: $url", expected, NetdiskLogin.panOfUrl(url))
            // 解析枚举也必须认出同一家（映射过去的那个）
            assertEquals(
                "解析枚举: $url",
                expected,
                NetdiskLogin.panOf(NetdiskResolver.Pan.of(url)),
            )
        }
    }

    /** 不需要登录的网盘：`panOfUrl` 必须返回 null（不能弹无意义的登录框） */
    @Test
    fun `匿名网盘不该被要求登录`() {
        listOf(
            "https://wwi.lanzoup.com/b00vbmf4d",
            "https://www.123pan.com/s/abc-def",
            "https://www.aliyundrive.com/s/abc123",
            "https://www.alipan.com/s/abc123",
        ).forEach { url ->
            assertEquals("不该要求登录: $url", null, NetdiskLogin.panOfUrl(url))
        }
    }

    /** 假域名不该触发登录弹窗 */
    @Test
    fun `假域名不会被要求登录`() {
        listOf(
            "https://evil.example/?u=pan.quark.cn/s/abc",
            "https://pan.quark.cn.attacker.io/s/abc",
            "https://notlanzou.com/b00",
        ).forEach { url ->
            assertEquals("假域名不该要求登录: $url", null, NetdiskLogin.panOfUrl(url))
        }
    }

    // ============================================================
    // RESOLVERS 必须都能在 Pan.domains 里被认出来
    // ============================================================

    /**
     * `RESOLVERS` 里的每一家必须**有可能被 `Pan.of` 返回**。
     *
     * 这条抓的是"死枚举"：域名与其他枚举重叠、或声明顺序导致永远匹配不到。
     * 历史上 `LANZOU` 和 `I_LANZOU` 都列了 `lanzou.com`，
     * 而 `of()` 取第一个匹配 —— `I_LANZOU` 是个永远不可达的死分支。
     */
    @Test
    fun `RESOLVERS 里每家都能靠自己的域名被识别到`() {
        NetdiskResolver.Pan.RESOLVERS.forEach { pan ->
            assertTrue("[$pan] 没有声明任何域名", pan.domains.isNotEmpty())
            val reachable = pan.domains.any { domain ->
                NetdiskResolver.Pan.of("https://$domain/s/probe") == pan
            }
            assertTrue(
                "[$pan] 的死枚举问题：它的域名 " +
                    "${pan.domains} 全都被别的枚举抢先匹配了，" +
                    "Pan.of() 永远不会返回它 —— 这个解析器是死的",
                reachable,
            )
        }
    }

    /** 枚举里的域名不能被多个枚举同时声明（那样后者永远不可达） */
    @Test
    fun `域名不会在两个枚举之间重复声明`() {
        val seen = mutableMapOf<String, NetdiskResolver.Pan>()
        val dups = mutableListOf<String>()
        NetdiskResolver.Pan.entries.forEach { pan ->
            pan.domains.forEach { d ->
                val prev = seen.put(d, pan)
                if (prev != null && prev != pan) {
                    dups += "$d: $prev 与 $pan"
                }
            }
        }
        assertTrue("域名重复声明（后者会变成死枚举）: $dups", dups.isEmpty())
    }

    // ============================================================
    // 「每个 Resolver 都有 canResolve 通道」的结构检查
    // ============================================================

    /**
     * 源码级检查：每个 `*Resolver.kt` 文件都在 `RESOLVERS` 里有归宿，
     * 且 `RESOLVERS` 的每一项都有文件实现它。
     *
     * ## 为什么用源码检查而不是反射
     * Kotlin object 没法在 JVM 单元测试里安全地枚举（会触发 Android 依赖的
     * 静态初始化：QuarkResolver → NetdiskLogin → NetdiskCookieVault →
     * android.content.Context）。所以退一步做**文件名级别的结构检查** ——
     * 它能抓住最常见的事故：新写了一个 Resolver 文件，却忘了登记进 `RESOLVERS`。
     *
     * ## 为什么不能简单比较"文件数 == RESOLVERS 数量"
     * 一个文件可以覆盖多个枚举：`QuarkResolver.kt` 同时实现了
     * 夸克（`Pan.QUARK`）和 UC（`Pan.UC`）—— 两者接口同构，共用一个 Site 抽象。
     * 所以用**显式映射表**，而不是靠数量相等去猜。
     */
    @Test
    fun `每个 Resolver 文件都在 RESOLVERS 里有对应项 且反之亦然`() {
        // 文件 → 它实现的枚举（一个文件可以对应多个）
        val fileToPans = mapOf(
            "LanzouResolver.kt" to setOf(NetdiskResolver.Pan.LANZOU),
            "Pan123Resolver.kt" to setOf(NetdiskResolver.Pan.PAN123),
            "AliyunResolver.kt" to setOf(NetdiskResolver.Pan.ALIYUN),
            // ★ 一个文件两家：夸克和 UC 走同一套 clouddrive 接口
            "QuarkResolver.kt" to setOf(NetdiskResolver.Pan.QUARK, NetdiskResolver.Pan.UC),
            "TianyiResolver.kt" to setOf(NetdiskResolver.Pan.TIANYI),
            "BaiduResolver.kt" to setOf(NetdiskResolver.Pan.BAIDU),
            "XunleiResolver.kt" to setOf(NetdiskResolver.Pan.XUNLEI),
            "GuangyaResolver.kt" to setOf(NetdiskResolver.Pan.GUANGYA),
        )

        // ---- ① 映射表覆盖的枚举，必须与 RESOLVERS 完全一致 ----
        val mapped = fileToPans.values.flatten().toSet()
        assertEquals(
            "映射表与 Pan.RESOLVERS 不一致。\n" +
                "只在 RESOLVERS 里、没有文件实现：${NetdiskResolver.Pan.RESOLVERS - mapped}\n" +
                "只在映射表里、没登记进 RESOLVERS：${mapped - NetdiskResolver.Pan.RESOLVERS}",
            NetdiskResolver.Pan.RESOLVERS,
            mapped,
        )

        // ---- ② 磁盘上每个 *Resolver.kt 都必须出现在映射表里 ----
        val infraFiles = setOf(
            "NetdiskHttp.kt",
            "NetdiskUrl.kt",
            "NetdiskLogin.kt",
            "NetdiskProbe.kt",
            "NetdiskResolver.kt",
            "NetdiskCookieVault.kt",
            "GuangyaTokenVault.kt",
        )
        val dir = resolveNetdiskSourceDir()
        val onDisk = dir.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.filter { it.endsWith("Resolver.kt") }
            ?.filterNot { it in infraFiles }
            ?.toSet()
            ?: emptySet()

        assertTrue("找不到任何 Resolver 源文件，路径解析有问题", onDisk.isNotEmpty())

        val unregistered = onDisk - fileToPans.keys
        assertTrue(
            "这些 Resolver 文件存在但没在 RESOLVERS 里登记，它们的网盘会永远显示" +
                "「没有内置解析器」：$unregistered",
            unregistered.isEmpty(),
        )

        val missingOnDisk = fileToPans.keys - onDisk
        assertTrue(
            "映射表里有但磁盘上没有这些文件（文件被删/改名了？）：$missingOnDisk",
            missingOnDisk.isEmpty(),
        )
    }

    // ============================================================
    // 每个枚举都要有可执行的处置文案
    // ============================================================

    /**
     * 没有解析器的网盘，`resolve` 的失败文案必须告诉用户下一步做什么。
     *
     * 判据：出现「浏览器 / 手动 / 自建」之一。
     */
    @Test
    fun `没有解析器的网盘 报错文案包含可执行指引`() {
        NetdiskResolver.Pan.entries
            .filter { it != NetdiskResolver.Pan.OTHER }
            .filterNot { it in NetdiskResolver.Pan.RESOLVERS }
            .forEach { pan ->
                val url = sampleUrlFor(pan)
                val result = kotlinx.coroutines.runBlocking { NetdiskResolver.resolve(url) }
                val text = result.exceptionOrNull()?.message.orEmpty()

                assertTrue(
                    "[$pan] 的错误文案没有可执行指引，实际是：\"$text\"",
                    text.contains("浏览器") || text.contains("手动") || text.contains("自建"),
                )
            }
    }

    // ============================================================
    // 测试用样本 URL
    // ============================================================

    /**
     * 每一家的**全部** URL 变体。
     *
     * 这张表就是"域名识别规格"的可执行版本。新增网盘时在这里补一组；
     * 上面的双向一致性测试会自动覆盖它。
     */
    private fun urlVariantsFor(pan: NetdiskResolver.Pan): List<String> = when (pan) {
        NetdiskResolver.Pan.QUARK -> listOf(
            "https://pan.quark.cn/s/abc123",
            "https://m.pan.quark.cn/s/abc123",
            "https://pan.quark.cn/s/abc123#/list",
            "https://pan.quark.cn/s/abc123?pwd=4f2a",
        )
        NetdiskResolver.Pan.UC -> listOf(
            "https://drive.uc.cn/s/abc123",
            "https://fast.uc.cn/s/abc123",
            "https://drive.uc.cn/s/abc123?pwd=4f2a",
        )
        NetdiskResolver.Pan.LANZOU -> listOf(
            "https://wwi.lanzoup.com/b00vbmf4d",
            "https://xxx.lanzoux.com/iabc123",
            "https://xx.lanzoui.com/xyz",
            "https://a.lanzouw.com/b00",
            "https://b.lanzoub.com/c00",
            "https://c.lanzoue.com/d00",
            "https://d.lanzouy.com/e00",
            "https://pan.lanzou.com/abc",
            "https://www.lanzn.com/b00abc",
        )
        NetdiskResolver.Pan.I_LANZOU -> listOf(
            "https://www.ilanzou.com/s/abc",
        )
        NetdiskResolver.Pan.PAN123 -> listOf(
            "https://www.123pan.com/s/abc-def",
            "https://www.123684.com/s/abc-def",
            "https://www.123865.com/s/abc-def",
            "https://www.123912.com/s/abc-def",
            "https://www.123pan.cn/s/abc-def",
        )
        NetdiskResolver.Pan.FEIJI -> listOf(
            "https://feijipan.com/s/abc",
        )
        NetdiskResolver.Pan.CAIYUN -> listOf(
            "https://caiyun.139.com/m/i?abc",
        )
        NetdiskResolver.Pan.YIDONG -> listOf(
            "https://yun.139.com/shareweb/#/w/i/abc",
            "https://yun.139.com/w/i/abc",
        )
        NetdiskResolver.Pan.TIANYI -> listOf(
            "https://cloud.189.cn/t/abc123",
            "https://h5.cloud.189.cn/share.html#/t/abc123",
            "https://cloud.189.cn/web/share?code=abc123",
        )
        NetdiskResolver.Pan.LIANTONG -> listOf(
            "https://pan.wo.cn/s/abc",
        )
        NetdiskResolver.Pan.BAIDU -> listOf(
            "https://pan.baidu.com/s/1abc123",
            "https://yun.baidu.com/s/1abc123",
            "https://eyun.baidu.com/s/1abc123",
            "https://pan.baidu.com/share/init?surl=1abc123",
        )
        NetdiskResolver.Pan.XUNLEI -> listOf(
            "https://pan.xunlei.com/s/abc123",
            "https://pan.xunlei.com/s/abc123?pwd=abcd",
        )
        NetdiskResolver.Pan.ALIYUN -> listOf(
            "https://www.aliyundrive.com/s/abc123",
            "https://www.alipan.com/s/abc123",
            "https://alipan.com/s/abc123",
        )
        NetdiskResolver.Pan.ONEDRIVE -> listOf(
            "https://1drv.ms/u/s!abc",
            "https://onedrive.live.com/x",
        )
        NetdiskResolver.Pan.GDRIVE -> listOf(
            "https://drive.google.com/file/d/abc",
        )
        NetdiskResolver.Pan.CTFILE -> listOf(
            "https://url97.ctfile.com/f/abc-123",
        )
        NetdiskResolver.Pan.MEGA -> listOf(
            "https://mega.nz/file/abc",
        )
        NetdiskResolver.Pan.NEKOGAL -> listOf(
            "https://share.nekogal.top/x/abc",
        )
        NetdiskResolver.Pan.GUANGYA -> listOf(
            "https://www.guangyapan.com/s/abc123",
            "https://share.guangyapan.com/s/abc123",
            "https://www.gypan.com/s/abc123",
        )
        NetdiskResolver.Pan.OTHER -> listOf(
            "https://example.com/whatever",
        )
    }

    /** 取一个代表样本 */
    private fun sampleUrlFor(pan: NetdiskResolver.Pan): String =
        urlVariantsFor(pan).first()

    /**
     * 定位 `data/netdisk/` 源码目录。
     *
     * 单元测试的工作目录是模块根（`app/`），但 Gradle 版本不同可能变成
     * 项目根。两条路径都试，并向上找几层兜底 —— 找不到就 fail 而不是跳过，
     * 否则这个测试会静默变成 no-op。
     */
    private fun resolveNetdiskSourceDir(): File {
        val rel = "src/main/java/com/galstruo/app/data/netdisk"
        val candidates = listOf(
            File(rel),                              // 工作目录 = app/
            File("app/$rel"),                       // 工作目录 = 项目根
            File("../app/$rel"),                    // 工作目录 = 某个子模块
        )
        candidates.firstOrNull { it.isDirectory }?.let { return it }

        // 最后兜底：从当前目录向上找
        var cur: File? = File(".").absoluteFile
        repeat(5) {
            val probe = cur?.let { File(it, "app/$rel") }
            if (probe != null && probe.isDirectory) return probe
            cur = cur?.parentFile
        }
        throw AssertionError(
            "找不到 netdisk 源码目录。试过：${candidates.map { it.absolutePath }}，" +
                "当前工作目录=${File(".").absolutePath}",
        )
    }
}
