package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import com.galstruo.app.core.readJson

/**
 * 网盘直链解析。
 *
 * ## 解决的问题
 * 之前资源区给的网盘链接只能"复制后用浏览器打开"，在 App 里根本下载不了。
 * 这一层把分享链接解析成**直链**，交给现有的 [com.galstruo.app.data.download.DownloadManager] 下载。
 *
 * ## 用的是什么
 * 对接 [netdisk-fast-download](https://github.com/qaiu/netdisk-fast-download)(NFD) 的 HTTP 协议。
 * 它是开源的聚合解析服务，支持夸克/UC/蓝奏云/123/小飞机/移动云/天翼等。
 *
 * ## 一个必须说清的现实：这需要一台服务器
 * NFD 是**服务端程序**，不是能塞进 APK 的库。它必须跑在一台机器上，
 * App 通过 HTTP 调它。所以：
 *
 * - **默认用公共演示实例**（`lz.qaiu.top` / `189.qaiu.top`），能用但不保证稳定，
 *   而且公共实例不共享 123/UC 等需要登录的账号；
 * - **推荐自建**：用户可以在设置里填自己的 NFD 地址，这样解析成功率最高。
 *
 * 代码里 [host] 是可配置的，就是为了这个。
 *
 * ## 为什么不做本地解析
 * 每个网盘的分享解析都是一套独立的签名/加密逻辑（夸克要 cookie、UC 要会员、
 * 123 要登录态），而且要跟着对方改。塞进 App 里既臃肿又注定很快失效。
 * 交给专门的解析服务，App 只负责"给我直链"这件事，是唯一可持续的做法。
 */
object NetdiskResolver {

    /** 用户在设置里填的自建地址。**空 = 不使用任何服务端兜底** */
    @Volatile
    var customHost: String? = null

    /**
     * 是否配置了解析服务（自建）。
     *
     * 旧实现有一个 `publicHosts` 列表冒充"默认可用"，并对外暴露
     * `publicHost()` 给探针用。两个公共实例实测都已失效（见 [resolve] 里的
     * 探测记录），所以整套公共实例逻辑已删除 —— 留着它只会让用户在
     * 必然失败的路径上等超时。
     */
    fun hasService(): Boolean = !customHost?.trim()?.trimEnd('/').isNullOrBlank()

    private val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun buildClient() = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 30,
        // 解析接口自己会 302，不要跟随 —— 我们要的是 JSON
        followRedirects = false,
    )

    @Volatile
    private var client = buildClient()

    @Volatile
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    // ============================================================
    // 域名识别
    // ============================================================

    /**
     * 支持的网盘类型。
     *
     * [code] 是 NFD 的网盘标识，用来走 `/json/{code}/{shareKey}` 短接口。
     * 走通用接口 `/json/parser?url=` 也能用，但短接口少一次服务端识别，快一点。
     */
    enum class Pan(val code: String, val label: String, val domains: List<String>) {
        QUARK("qk", "夸克网盘", listOf("pan.quark.cn", "quark.cn")),
        UC("uc", "UC网盘", listOf("drive.uc.cn", "fast.uc.cn", "uc.cn")),
        LANZOU(
            "lz", "蓝奏云",
            listOf(
                // 原始域
                "lanzou.com", "lanzoux.com", "lanzoui.com", "lanzouy.com",
                "lanzouw.com", "lanzoup.com", "lanzoub.com", "lanzoue.com",
                "lanzouf.com", "lanzoug.com", "lanzouj.com", "lanzouo.com",
                "lanzouv.com", "lanzouc.com", "lanzoud.com", "lanzouh.com",
                "lanzouk.com", "lanzoul.com", "lanzoum.com", "lanzoun.com",
                "lanzouq.com", "lanzour.com", "lanzous.com", "lanzout.com",
                "lanzouu.com", "lanzoua.com", "lanzoui.cn",
                // 无 lanzou 前缀的独立短域（用户在真实分享里见过）
                "lanzn.com", "lanzn.cn",
            ),
        ),
        // ⚠ 这里**不能**再列 lanzou.com —— 它和上面 LANZOU 重复，而 `of()`
        // 取的是 `entries` 里的**第一个**匹配，LANZOU 声明在前，于是 I_LANZOU
        // 永远不可能被 `of()` 返回（死枚举）。蓝奏优享只有自己的独立域。
        I_LANZOU("iz", "蓝奏优享", listOf("ilanzou.com")),
        PAN123(
            "ye", "123云盘",
            listOf(
                "123pan.com", "123pan.cn", "123684.com",
                "123865.com", "123912.com", "123952.com",
            ),
        ),
        FEIJI("fj", "小飞机盘", listOf("feijipan.com", "feiji.cy")),
        // 彩云和移动是**两家**：彩云是个人云（caiyun.139.com），
        // 移动云盘是分享盘（yun.139.com）。声明顺序决定 `of()` 的结果，
        // 所以这两个的域名必须互不包含（现在它们确实不重叠）。
        CAIYUN("cy", "彩云", listOf("caiyun.139.com")),
        YIDONG("p139", "移动云盘", listOf("yun.139.com", "mcloud.139.com")),
        TIANYI("p189", "天翼云盘", listOf("cloud.189.cn", "h5.cloud.189.cn")),
        LIANTONG("pwo", "联通云盘", listOf("pan.wo.cn")),
        BAIDU("bd", "百度网盘", listOf("pan.baidu.com", "yun.baidu.com", "eyun.baidu.com")),
        XUNLEI("xl", "迅雷云盘", listOf("pan.xunlei.com")),
        ALIYUN("ali", "阿里云盘", listOf("aliyundrive.com", "alipan.com")),
        ONEDRIVE("pod", "OneDrive", listOf("1drv.ms", "onedrive.live.com")),
        GDRIVE("pgd", "Google Drive", listOf("drive.google.com")),
        CTFILE("ct", "城通网盘", listOf("ctfile.com")),
        MEGA("mega", "MEGA", listOf("mega.nz")),

        // ============================================================
        // 鲲galgame 现在大量使用这两家（2026-11 实地调查）
        // ============================================================
        //
        // 抓 `__NUXT_DATA__` 解出来的资源对象里，`provider_names` 常见值是
        // `share.nekogal.top` 和 `guangyapan.com` —— 这两家**都不是**上面那些
        // 主流网盘，本项目的解析器一个都不支持。
        //
        // 它们都是纯 SPA（首页返回 19~122 字节的壳，全靠 JS 渲染），
        // 没有公开 API，**无法自动解析出直链**。
        //
        // 为什么还是要登记进来：
        // 1. `Pan.of(url)` 能识别出来 → 界面能显示正确的网盘名字
        //    （而不是"其他网盘"让用户不知道点的是什么）
        // 2. 手动模式（复制链接 → 打开浏览器）能正常工作
        // 3. 用户看到"XX网盘（需要手动下载）"比看到一段报错有用得多
        NEKOGAL("nkg", "NekoGal 分享", listOf("nekogal.top")),
        GUANGYA("gyp", "光亚盘", listOf("guangyapan.com", "gypan.com")),

        OTHER("", "其他网盘", emptyList()),
        ;

        companion object {
            /**
             * 按 URL 认出网盘。
             *
             * ## 旧实现的三个 bug（全部实测可复现）
             *
             * **① 用裸 `contains` 判域名 → 任意子域/路径都能骗过它。**
             * ```kotlin
             * p.domains.any { lower.contains(it) }
             * ```
             * 于是 `https://evil.io/?u=pan.quark.cn` 被认成夸克，
             * 解析器会带着用户的夸克 Cookie 去访问那个主机。
             * `https://pan.quark.cn.attacker.io/s/x` 同样命中。
             *
             * **② 匹配时不看 host 边界 → 假域名也算。**
             * `notlanzou.com` 里含 `lanzou.com`，被判成蓝奏云。
             *
             * **③ 声明顺序即优先级，但顺序没有任何约束。**
             * `PAN123` 的 `123pan.com` 和 `123pan.cn` 都存在时没问题，
             * 可一旦两个枚举的域名有重叠（历史上 `LANZOU`/`I_LANZOU`
             * 都列了 `lanzou.com`），后声明的那个**永远不可达**，
             * 是个静默的死枚举。
             *
             * 现在改成"先取 host，再按 `.` 边界做后缀匹配"，
             * 并且把匹配逻辑收敛在 [NetdiskUrl.hostMatches] 一个地方。
             *
             * ## 仍然保留枚举顺序语义
             * 更具体的域名写在更靠前的枚举里只是**可读性**上的约定；
             * 正确性由后缀匹配保证 —— `caiyun.139.com`（彩云）和
             * `yun.139.com`（移动云盘）互不构成后缀，所以谁在前都不影响。
             */
            fun of(url: String): Pan {
                if (url.isBlank()) return OTHER
                val host = NetdiskUrl.hostOf(url)
                if (host.isEmpty()) return OTHER
                // 第一轮：精确按域名后缀匹配
                entries.firstOrNull { p ->
                    p.domains.isNotEmpty() && NetdiskUrl.hostMatches(host, p.domains)
                }?.let { return it }
                return OTHER
            }

            /**
             * 这个枚举有没有**真的**本地解析器。
             *
             * ## 为什么要有这个方法（防回退的核心）
             * `canResolve()` 曾经写成 `return pan != Pan.OTHER`，于是
             * 枚举里登记了 19 个网盘、本地只有 9 个解析器时，另外 10 个会对用户
             * 撒谎："能下载" → 点了必然失败。这类"声明了能力但没实现"的 bug
             * 比直接说"不支持"更糟，因为它让用户以为应用坏了。
             *
             * 反过来也一样致命：漏掉一个**确实有**解析器的网盘，那家的资源在
             * 界面上根本没有下载入口（用户报的"光亚盘显示其他网盘不能自动下载"
             * 就是这种 —— 当初漏删了一行）。
             *
             * 所以现在只允许一个真相源：[RESOLVERS]。`canResolve` 和测试都读它。
             */
            fun hasResolver(pan: Pan): Boolean = pan in RESOLVERS

            /**
             * **有本地解析器的网盘集合** —— 唯一的真相源。
             *
             * 加新解析器时只需要在这里加一行，`canResolve` 自动跟上。
             * 测试 `NetdiskCanResolveConsistencyTest` 会验证
             * "这个集合里的每一家，`canResolve` 都为 true"，
             * 以及"不在这个集合里的，都为 false"。
             */
            val RESOLVERS: Set<Pan> = setOf(
                LANZOU,
                PAN123,
                ALIYUN,
                QUARK,
                UC,
                TIANYI,
                BAIDU,
                XUNLEI,
                GUANGYA,
            )
        }
    }

    /**
     * 这条链接能不能直接解析。
     *
     * ## 为什么不能只写 `pan != OTHER`
     * 上一版最后一行是 `return pan != Pan.OTHER` —— 意思是**只要 `Pan.of()`
     * 认得这个域名就算能解析**。但 `Pan` 枚举里登记了 19 个网盘，本地真正
     * 写了解析器的只有 9 个（蓝奏/123/阿里/夸克/UC/天翼/百度/迅雷/光鸭）。
     *
     * 剩下 8 个（小飞机/彩云/移动/联通/OneDrive/GDrive/城通/MEGA）：
     * - 本地没有解析器 → `resolve()` 的 `when` 分支全部落空
     * - 兜底的公共服务实例实测**已全部失效**：
     *   `lz.qaiu.top` 对任意链接返回 HTTP 500，
     *   `189.qaiu.top` 直接回 `未提供API Key`
     *
     * 结果是：界面显示"下载"按钮 → 用户点了 → 必然失败。
     * 这正是用户报的"点了没反应/下载不了"的一大来源。
     *
     * 现在只有**真的能解析的**才返回 true；其余让 UI 走手动模式
     * （复制链接 / 浏览器打开），至少不会给用户一个假的成功预期。
     *
     * 注意：这里**不**因为"需要登录"就返回 false —— 登录后是能解析的，
     * 这类由 [resolve] 抛 `NeedLoginException` 引导用户登录。
     */
    fun canResolve(url: String): Boolean {
        if (url.isBlank()) return false

        // ============================================================
        // ★ 只认「Pan 枚举 + RESOLVERS 集合」这一个真相源
        // ============================================================
        //
        // 旧实现是一排 `if (XxxResolver.isXxx(url)) return true`。
        // 两个方向都会出问题，而且都不会被编译器或测试发现：
        //
        // **漏写** → 新加了 Resolver 但忘了往这里加一行，那家网盘的资源
        //   永远没有下载入口。光亚盘就是这么被漏掉的（用户报
        //   「光亚盘显示其他网盘不能自动下载」）。
        //
        // **多写** → 解析器删了/改名了但这里还留着，界面显示"能下载"，
        //   点了必失败，用户以为应用坏了。
        //
        // 现在判定收敛到两件事：
        //   1. `Pan.of(url)` 认出这是哪一家（域名变体全在 `Pan.domains` 里）
        //   2. 这一家在不在 `Pan.RESOLVERS` 里（唯一真相源）
        //
        // 加解析器时只动 `Pan.RESOLVERS` 一行，
        // `NetdiskCanResolveConsistencyTest` 保证它和实际解析器一致。
        return Pan.hasResolver(Pan.of(url))
    }

    // ============================================================
    // 解析
    // ============================================================

    /**
     * 解析分享链接到直链。
     *
     * @param shareUrl 网盘分享页链接
     * @param password 提取码。没有就传 null —— 传空串会被当成"有密码但为空"，可能失败。
     *                 **传 null 时会自动从 URL 里抽**（`?pwd=` / `?extract_code=` /
     *                 `#pwd=` / 「提取码：xxxx」/ URL 编码 / 全角字符都会认，
     *                 见 [NetdiskUrl.extractPassword]）。所以调用方不需要自己再
     *                 维护一份提取码正则 —— 那正是之前两处正则不同步的根因。
     * @return 解析结果。失败返回 [Result.failure] 并带明确原因
     */
    suspend fun resolve(shareUrl: String, password: String? = null): Result<ResolvedLink> =
        withContext(Dispatchers.IO) {
            if (shareUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("链接为空"))
            }

            // ============================================================
            // 入口规范化：全角 / 零宽 / 多余空白先统一掉
            // ============================================================
            //
            // 用户从 QQ/微信复制来的链接常常夹着全角问号、全角等号、
            // 零宽空格。原样丢给 OkHttp 会抛 IllegalArgumentException
            // （或者更糟：被当成"未知网盘"，因为 host 提取失败）。
            val cleanUrl = NetdiskUrl.sanitize(shareUrl)
            if (cleanUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("链接为空"))
            }

            // 提取码：调用方没给就自己从链接里找。
            // 注意用**原始** shareUrl 去抽 —— 规范化时全角字符已被转换，
            // 但「提取码：xxxx」这种中文说明在 sanitize 里会被去空白，
            // 两处都试一遍更稳。
            val pwd: String? = password?.takeIf { it.isNotBlank() }
                ?: NetdiskUrl.extractPassword(shareUrl)
                ?: NetdiskUrl.extractPassword(cleanUrl)

            // ============================================================
            // 短链先展开成真实分享页（1drv.ms / t.cn / url.cn …）
            // ============================================================
            //
            // 这些 host 本身不属于任何网盘，`Pan.of()` 只会返回 OTHER，
            // 于是"能解析"永远为 false —— 但跟一次 302 之后它就是一条
            // 正常的 OneDrive/其他分享链接。展开失败**不影响**后续流程，
            // 用原链接继续走（原来那条路径至少还能给出可读的错误）。
            val targetUrl = if (NetdiskUrl.isShortLink(cleanUrl)) {
                expandShortLink(cleanUrl) ?: cleanUrl
            } else {
                cleanUrl
            }

            // ============================================================
            // 全部八个网盘的直连解析（不经过任何服务器）
            // ============================================================
            //
            // 分两类：
            // 【纯匿名，零配置】123 / 阿里 / 蓝奏
            // 【需要登录，用 WebView 抓 Cookie】夸克 / UC / 天翼 / 百度 / 迅雷
            //
            // 登录态由 NetdiskLogin 统一管理 —— 用户在设置里登录一次，
            // 这里直接读加密保险库里的 Cookie，不需要重新登录。
            //
            // ## 为什么分支条件写的是 `Pan.of(...) == Xxx` 而不是 `XxxResolver.isXxx(...)`
            // 域名识别必须只有**一个**真相源（`Pan.domains` + [NetdiskUrl.hostMatches]）。
            // 之前两层各判一次（`canResolve` 用 Resolver 的 is*，这里也用 is*），
            // 而 `Pan.of()` 又是第三份域名表 —— 三份表必然会不同步。
            // 现在这里直接问 Pan，Resolver 自己的 is* 只作为公开 API 保留
            // （测试和兼容老调用方用），不再参与分发。
            val pan = Pan.of(targetUrl)
            val local: Result<ResolvedLink>? = when (pan) {
                // ---- 纯匿名三家 ----
                Pan.LANZOU ->
                    LanzouResolver.resolve(targetUrl, pwd)

                Pan.PAN123 ->
                    Pan123Resolver.resolve(targetUrl, pwd)

                Pan.ALIYUN ->
                    AliyunResolver.resolve(targetUrl, pwd)

                // ---- 需要登录五家 ----
                Pan.QUARK ->
                    QuarkResolver.resolveQuark(targetUrl, pwd)

                Pan.UC ->
                    QuarkResolver.resolveUc(targetUrl, pwd)

                Pan.TIANYI ->
                    TianyiResolver.resolve(targetUrl, pwd)

                Pan.BAIDU ->
                    BaiduResolver.resolve(targetUrl, pwd)

                Pan.XUNLEI ->
                    XunleiResolver.resolve(targetUrl, pwd)

                // ---- 光亚云盘（鲲galgame 资源大量挂在这）----
                //
                // **分享解析不需要登录** —— shareId 就在 URL 路径最后一段。
                // token 仅在用户登录过时顺带带上（会员直链等场景），
                // 没登录也照样能匿名走完四步链路。
                //
                // 这里不能用 `runCatching`：它会把 CancellationException
                // 一起吞掉，导致协程取消后还在继续往下走服务端兜底。
                Pan.GUANGYA ->
                    try {
                        Result.success(
                            GuangyaResolver.resolve(
                                shareUrl = targetUrl,
                                password = pwd,
                                token = GuangyaTokenVault.load(),
                            )
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Result.failure(e)
                    }

                else -> null
            }

            if (local != null) {
                // 本地的结果（成功或失败）就是最终结果 ——
                // 这八家已经覆盖了全部主流网盘，没有必要再打服务端。
                //
                // 例外：如果是"页结构变了"这种**可能**靠新版服务端救回来的错误，
                // 允许继续往下走服务端（如果用户配了的话）。
                val err = local.exceptionOrNull()
                if (local.isSuccess || !canServiceHelp(err)) {
                    return@withContext local
                }
            }

            // ============================================================
            // 兜底层：用户**自建**的解析服务（可选，默认没有）
            // ============================================================
            //
            // ## 为什么默认不再打任何公共服务
            // 旧代码有一份 `publicHosts = [lz.qaiu.top, 189.qaiu.top]`，
            // 实测**两个都不可用**（2026-11 逐个验证）：
            //
            // ```
            // lz.qaiu.top  /json/parser?url=<蓝奏目录分享>
            //   → HTTP 500 {"code":500,"msg":"该链接为蓝奏云目录分享，请使用目录解析接口"}
            // 189.qaiu.top /json/parser?url=<任意>
            //   → HTTP 500 {"code":500,"msg":"未提供API Key（请在请求头X-API-Key或URL参数token中提供）"}
            // ```
            //
            // 也就是说：一个拒绝主流分享形态，另一个已经改成要 API Key。
            // 留着它们只会让用户**白等两次超时**（各 12s 连接 + 30s 读），
            // 最后还得到一句把责任推给"公共服务"的误导性文案。
            //
            // 现在只有用户真的填了 [customHost] 才走这条路。
            val custom = customHost?.trim()?.trimEnd('/')
            if (custom.isNullOrBlank()) {
                return@withContext Result.failure(
                    local?.exceptionOrNull() ?: noResolverError(shareUrl)
                )
            }

            var lastError: Throwable? = null
            try {
                val r = resolveOn(custom, shareUrl, password)
                if (r != null) return@withContext Result.success(r)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }

            Result.failure(
                local?.exceptionOrNull()
                    ?: lastError
                    ?: noResolverError(shareUrl)
            )
        }

    // ============================================================
    // 短链展开
    // ============================================================

    /**
     * 跟随一次 302 拿到短链的真实地址。
     *
     * ## 为什么必须手动跟，不能交给 OkHttp 的 followRedirects
     * 我们要的是**中间那一跳的目标 URL**，不是最终响应体。
     * `followRedirects=true` 会把 `Location` 头吞掉，只给你最后一页的 HTML ——
     * 那时候原始分享链接已经丢了，无法再交给解析器。
     *
     * ## 三条约束（都是踩过的坑）
     *
     * 1. **不跟随，自己读 `Location`**，然后判断这个目标值不值得再跟一跳。
     *    只跟一到两跳：短链服务偶尔会套两层（`t.cn → url.cn → pan.xunlei.com`）。
     *
     * 2. **超时压到 8 秒**。短链服务一旦挂了就是黑洞，
     *    拖住整个 `resolve()` 会让用户在"点了下载"上等十几秒。
     *    展开失败要快速返回 null，让主流程用原链接继续，
     *    而不是把 15s 全耗在一个跳转上。
     *
     * 3. **结果写进 [NetdiskUrl] 的缓存**。`canResolve()` 在列表里会被反复调用，
     *    不缓存的话滚一屏就是几十个请求 —— 短链服务会直接把 IP 拦掉。
     *
     * @return 展开后的 URL；失败或展开后仍是短链则返回 null（调用方用原链接）
     */
    private fun expandShortLink(shortUrl: String): String? {
        NetdiskUrl.cachedShortLink(shortUrl)?.let { return it }

        // 展开用**独立的短客户端**：8 秒超时 + 不跟随跳转。
        // 不复用 currentClient()，因为那是给国内网盘 API 调的 30 秒读超时，
        // 放在这里只会让一个坏掉的短链拖住整条链路。
        val c = runCatching {
            NetdiskHttp.newClient(
                connectSeconds = 6,
                readSeconds = 8,
                followRedirects = false,
            )
        }.getOrNull() ?: return null

        var cursor = shortUrl
        repeat(MAX_SHORT_LINK_HOPS) {
            val next = runCatching {
                val req = Request.Builder()
                    .url(cursor)
                    .header("User-Agent", UA)
                    .header("Accept", "text/html,*/*")
                    .get()
                    .build()

                c.newCall(req).execute().use { resp ->
                    // 3xx 看 Location；2xx 说明这个短链直接把内容返回了（少见）
                    if (resp.isRedirect) {
                        val loc = resp.header("Location")
                        if (loc.isNullOrBlank()) null else resolveLocation(cursor, loc)
                    } else {
                        null
                    }
                }
            }.getOrNull()

            if (next.isNullOrBlank()) return null
            // 展开结果必须是个合法 http(s) 地址，否则丢掉
            if (!next.startsWith("http", ignoreCase = true)) return null

            cursor = next
            // 已经是可识别的分享链接（或不是短链了）就可以停
            if (!NetdiskUrl.isShortLink(cursor) && Pan.of(cursor) != Pan.OTHER) {
                NetdiskUrl.cacheShortLink(shortUrl, cursor)
                return cursor
            }
            // 还是短链但不在名单里（比如跳到了另一个短链服务）→ 继续跟
            if (!NetdiskUrl.isShortLink(cursor)) {
                // 认不出的最终目标也返回 —— 调用方会给出"未知网盘"的提示，
                // 但至少 URL 是真实的，用户能复制出去
                NetdiskUrl.cacheShortLink(shortUrl, cursor)
                return cursor
            }
        }
        return null
    }

    /**
     * 把 `Location` 头补成绝对地址。
     *
     * 短链服务有时回相对跳转（`Location: /abc`），直接拿去当 URL 会抛
     * `IllegalArgumentException: Expected URL scheme 'http' or 'https'`。
     */
    private fun resolveLocation(base: String, loc: String): String {
        val l = loc.trim()
        if (l.startsWith("http://", true) || l.startsWith("https://", true)) return l
        // 协议相对
        if (l.startsWith("//")) return "https:$l"
        return runCatching { java.net.URI(base).resolve(l).toString() }.getOrDefault(l)
    }

    /** 短链最多跟几跳。两跳足够（t.cn → url.cn → 目标），再多基本是循环。 */
    private const val MAX_SHORT_LINK_HOPS = 3

    /**
     * 没有任何解析器能处理时的错误 —— **必须告诉用户具体该怎么办**。
     *
     * ## 为什么不能只说"不支持"
     * 用户看到"无法识别这个网盘的分享链接"只能干瞪眼。他不知道：
     * - 是这条链接坏了，还是这个网盘整个不支持
     * - 有没有别的办法拿到文件
     *
     * 所以这里按网盘分类给出可执行的下一步。
     */
    private fun noResolverError(shareUrl: String): IOException {
        val pan = Pan.of(shareUrl)
        return when (pan) {
            Pan.OTHER -> IOException(
                "认不出这个链接是哪个网盘。它可能不是分享链接，" +
                    "或者是一个还没支持的网盘。" +
                    "你可以点资源右边的「链接」，在浏览器里打开后手动保存。"
            )
            Pan.NEKOGAL -> IOException(
                "NekoGal 分享站只提供分享页，没有公开的直链接口，App 内取不到文件。" +
                    "请点资源右边的「链接」，在浏览器里打开后手动下载。"
            )
            else -> IOException(
                "${pan.label}还没有内置解析器，App 内取不到直链。" +
                    "请点资源右边的「链接」，在浏览器里打开后手动保存。" +
                    "（如果你自建了 netdisk-fast-download 解析服务，可以在设置页填上地址再试）"
            )
        }
    }

    /**
     * 这个错误值得再问一次服务端吗？
     *
     * "需要登录"和"提取码错误"是**终点** —— 服务端也一样要。
     * 只有"页面结构变了"这种可能因为服务端版本更新而修好的，
     * 才值得再试一次。
     */
    private fun canServiceHelp(e: Throwable?): Boolean {
        if (e == null) return true
        // 需要登录：服务端没我们的 Cookie，问了也白问
        if (e is NeedLogin) return false
        if (e is XunleiResolver.XunleiCaptcha) return false
        if (e is LanzouResolver.LanzouPasswordRequired) return false
        if (e is LanzouResolver.LanzouPasswordWrong) return false
        val msg = e.message.orEmpty()
        if (msg.contains("提取码") || msg.contains("密码")) return false
        // 页面结构变化 / 未知网盘 → 值得试服务端
        return true
    }

    /**
     * 在指定 host 上解析。
     *
     * 用通用接口 `/json/parser?url=&pwd=` —— 它不需要我们自己拼分享 key，
     * 对方会从完整 URL 里提取。比短接口更稳（短接口要正确切出 key，容易出错）。
     */
    private fun resolveOn(host: String, shareUrl: String, password: String?): ResolvedLink? {
        val url = buildString {
            append(host)
            append("/json/parser?url=")
            append(android.net.Uri.encode(shareUrl))
            if (!password.isNullOrBlank()) {
                append("&pwd=")
                append(android.net.Uri.encode(password))
            }
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .get()
            .build()

        currentClient().newCall(req).execute().use { resp ->
            val body = resp.readJson()

            // ============================================================
            // ★ 网关返回 HTML 必须识别出来，不能当成 JSON 去解析
            // ============================================================
            //
            // 自建服务挂了 / 反代配错 / 打到了 Cloudflare 的 5xx 页时，
            // 拿到的是一段 HTML。旧代码先判状态码再解析，结果：
            // - 502 会走到 `HTTP 502: <!DOCTYPE html>…`（还算能看）
            // - **200 + HTML** 会走到 `JsonParser.parseString` 抛
            //   `JsonSyntaxException: Expected BEGIN_OBJECT but was STRING`
            //   —— 用户看到一句天书
            //
            // 现在先看响应**长相**：不是 `{`/`[` 开头的一律按"不是 JSON"报，
            // 并把状态码带上，让用户知道到底是服务挂了还是打到了网页。
            val head = body.trimStart()
            val looksJson = head.startsWith("{") || head.startsWith("[")

            if (!looksJson) {
                // 空响应单独说 —— 那是"服务活着但没回东西"，和 HTML 不同
                if (head.isBlank()) {
                    throw IOException("解析服务返回了空响应（HTTP ${resp.code}）")
                }
                val hint = when {
                    head.startsWith("<") ->
                        "解析服务返回了网页而不是 JSON —— 地址可能填成了它的网页界面，" +
                            "或者反向代理把请求转到了错误的后端（HTTP ${resp.code}）"
                    else ->
                        "解析服务返回的不是 JSON（HTTP ${resp.code}）：${head.take(120)}"
                }
                throw IOException(hint)
            }

            if (!resp.isSuccessful) {
                // 到这里 body 确实是 JSON，可以把服务端的 msg 带出来
                throw IOException("HTTP ${resp.code}: ${body.take(160)}")
            }

            val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                ?: throw IOException("解析服务返回的 JSON 结构异常：${body.take(120)}")

            return parseResult(json)
        }
    }

    /**
     * 解析 NFD 的响应。
     *
     * 它的结构大致是：
     * ```json
     * {
     *   "code": 200,
     *   "msg": "success",
     *   "data": {
     *     "shareKey": "...",
     *     "fileName": "xxx.zip",
     *     "directLink": "https://...",     // 或 urls[] 里带 url
     *     "size": 1234567
     *   }
     * }
     * ```
     *
     * 字段名在不同版本有变化（directLink / direct_link / url / urls[]），
     * 所以这里把几种可能都试一遍 —— 比死盯一个字段名稳妥。
     */
    private fun parseResult(json: JsonObject): ResolvedLink? {
        // 有的版本直接返回，有的包在 data 里
        val data = json.getAsJsonObject("data") ?: json

        // 错误码：非 200 就是失败，把 msg 带出去让用户看到原因
        val code = json.get("code")?.takeIf { !it.isJsonNull }?.asInt
        if (code != null && code != 200 && code != 0) {
            val msg = json.get("msg")?.takeIf { !it.isJsonNull }?.asString ?: "解析失败"
            throw IOException("$msg (code=$code)")
        }

        val fileName = data.strOrNull("fileName")
            ?: data.strOrNull("file_name")
            ?: data.strOrNull("name")
            ?: "未命名文件"

        val size = data.get("size")?.takeIf { !it.isJsonNull }?.let {
            runCatching { it.asLong }.getOrNull()
        } ?: 0L

        // 直链可能叫 directLink，也可能在 urls 数组里
        var direct: String? = data.strOrNull("directLink")
            ?: data.strOrNull("direct_link")
            ?: data.strOrNull("url")

        if (direct.isNullOrBlank()) {
            direct = data.getAsJsonArray("urls")
                ?.firstNotNullOfOrNull { el ->
                    runCatching {
                        val o = el.asJsonObject
                        // urls 里的项可能是 {url: "..."} 也可能是纯字符串
                        o.strOrNull("url") ?: o.strOrNull("directLink")
                    }.getOrNull()
                }
        }

        // urls 也可能是纯字符串数组
        if (direct.isNullOrBlank()) {
            direct = data.getAsJsonArray("urls")
                ?.firstNotNullOfOrNull { el ->
                    runCatching { el.asString }.getOrNull()
                }
        }

        if (direct.isNullOrBlank()) return null

        return ResolvedLink(
            directUrl = direct,
            fileName = fileName,
            sizeBytes = size,
        )
    }

    private fun JsonObject.strOrNull(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    /**
     * 解析结果。
     *
     * ## referer / userAgent 为什么必须带出去
     *
     * 接口文档 §1.2 写得很清楚：
     * > **直链不是裸 URL 就能下。** 解析出来时必须同时记录
     * > `Referer` / `User-Agent` / `Cookie`，下载的每个请求都原样带上，
     * > 否则 403 或返回一段 HTML 错误页。
     *
     * 这是最常见的踩坑点：浏览器里复制直链能下，App 里直接 GET 就失败。
     *
     * 所以 [ResolvedLink] 不只是"一个 URL"，它是"URL + 下载所需的全部上下文"。
     * 下载器必须把这些头带上，一个都不能省。
     */
    /**
     * 「这个网盘需要登录才能解析」的专用异常。
     *
     * ## 为什么要一个专门的类型
     * 解析失败的字符串千奇百怪（HTTP 500 / token 无效 / 密码错误 / 页面改版），
     * 但 UI 只想分两种反应：
     * - **能行动的**（去登录 / 补提取码）→ 显示一个引导按钮
     * - **不能行动的**（网盘坏了 / 资源没了）→ 显示一行说明
     *
     * 用异常类型区分，比在字符串里搜关键词可靠得多。
     *
     * `findNeedLogin(e)` 会认这个类型，自动弹出登录引导框。
     */
    class NeedLoginException(
        /** 对应 NetdiskLogin.Pan 的 panKey，用来决定跳到哪个登录页 */
        val panKey: String,
        message: String,
    ) : IOException(message)
    data class ResolvedLink(
        /** 可以直接下载的直链 */
        val directUrl: String,
        val fileName: String,
        val sizeBytes: Long,
        /**
         * 下载时必须带的 Referer。
         *
         * 蓝奏云要求 `https://{host}/`，不带会拿到 HTML。
         * null 表示这个网盘不校验 Referer。
         */
        val referer: String? = null,
        /** 下载时必须带的 User-Agent（百度必须用 netdisk 前缀，浏览器 UA 会 403） */
        val userAgent: String? = null,
        /** 下载时必须带的 Cookie（部分网盘需要） */
        val cookie: String? = null,
    )
}
