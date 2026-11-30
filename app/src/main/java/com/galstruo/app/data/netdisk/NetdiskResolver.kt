package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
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

    /**
     * 解析服务地址。
     *
     * 公共实例按顺序尝试；用户自建的话只有他填的那一个。
     * 这样默认能用，又不强迫每个人自建。
     */
    private val publicHosts = listOf(
        "https://lz.qaiu.top",
        "https://189.qaiu.top",
    )

    /** 用户在设置里填的自建地址，非空时优先用它 */
    @Volatile
    var customHost: String? = null

    /** 当前会用的第一个公共实例（探测用） */
    fun publicHost(): String = publicHosts.first()

    private fun hosts(): List<String> {
        val custom = customHost?.trim()?.trimEnd('/')
        return if (!custom.isNullOrBlank()) listOf(custom) else publicHosts
    }

    private val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // 解析接口自己会 302，不要跟随 —— 我们要的是 JSON
        .followRedirects(false)
        .also { NetConfig.apply(it) }
        .build()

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
        QUARK("qk", "夸克网盘", listOf("pan.quark.cn")),
        UC("uc", "UC网盘", listOf("drive.uc.cn", "fast.uc.cn")),
        LANZOU("lz", "蓝奏云", listOf("lanzou.com", "lanzoux.com", "lanzoui.com", "lanzouy.com", "lanzouw.com", "lanzoup.com", "lanzoub.com", "lanzoue.com")),
        I_LANZOU("iz", "蓝奏优享", listOf("lanzou.com", "ilanzou.com")),
        PAN123("ye", "123云盘", listOf("123pan.com", "123684.com", "123865.com", "123912.com")),
        FEIJI("fj", "小飞机盘", listOf("feijipan.com", "feiji.cy")),
        CAIYUN("cy", "彩云", listOf("caiyun.139.com")),
        YIDONG("p139", "移动云盘", listOf("yun.139.com")),
        TIANYI("p189", "天翼云盘", listOf("cloud.189.cn")),
        LIANTONG("pwo", "联通云盘", listOf("pan.wo.cn")),
        BAIDU("bd", "百度网盘", listOf("pan.baidu.com")),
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
        GUANGYA("gyp", "光雅盘", listOf("guangyapan.com")),

        OTHER("", "其他网盘", emptyList()),
        ;

        companion object {
            fun of(url: String): Pan {
                val lower = url.lowercase()
                return entries.firstOrNull { p ->
                    p.domains.any { lower.contains(it) }
                } ?: OTHER
            }
        }
    }

    /**
     * 这条链接能不能直接解析。
     *
     * 有些必然失败的情况提前拦掉，省一次网络请求：
     * - NFD 不支持的域名（OTHER）
     * - 明显不是分享链接的（没有路径）
     */
    fun canResolve(url: String): Boolean {
        if (url.isBlank()) return false
        // 八个网盘全部支持直连解析（三个纯匿名 + 五个需登录）
        if (LanzouResolver.isLanzou(url)) return true
        if (Pan123Resolver.is123(url)) return true
        if (AliyunResolver.isAliyun(url)) return true
        if (QuarkResolver.isQuark(url)) return true
        if (QuarkResolver.isUc(url)) return true
        if (TianyiResolver.isTianyi(url)) return true
        if (BaiduResolver.isBaidu(url)) return true
        if (XunleiResolver.isXunlei(url)) return true
        // 光鸭云盘：能识别，但**必须登录**才能解析（token 不是 Cookie）。
        // 这里返回 true 表示"这个盘我们认识"，具体能不能下载由 resolve 决定。
        if (GuangyaResolver.isGuangya(url)) return true
        val pan = Pan.of(url)
        return pan != Pan.OTHER
    }

    // ============================================================
    // 解析
    // ============================================================

    /**
     * 解析分享链接到直链。
     *
     * @param shareUrl 网盘分享页链接
     * @param password 提取码。没有就传 null —— 传空串会被当成"有密码但为空"，可能失败
     * @return 解析结果。失败返回 [Result.failure] 并带明确原因
     */
    suspend fun resolve(shareUrl: String, password: String? = null): Result<ResolvedLink> =
        withContext(Dispatchers.IO) {
            if (shareUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("链接为空"))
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
            val local: Result<ResolvedLink>? = when {
                // ---- 纯匿名三家 ----
                LanzouResolver.isLanzou(shareUrl) ->
                    LanzouResolver.resolve(shareUrl, password)

                Pan123Resolver.is123(shareUrl) ->
                    Pan123Resolver.resolve(shareUrl, password)

                AliyunResolver.isAliyun(shareUrl) ->
                    AliyunResolver.resolve(shareUrl, password)

                // ---- 需要登录五家 ----
                QuarkResolver.isQuark(shareUrl) ->
                    QuarkResolver.resolveQuark(shareUrl, password)

                QuarkResolver.isUc(shareUrl) ->
                    QuarkResolver.resolveUc(shareUrl, password)

                TianyiResolver.isTianyi(shareUrl) ->
                    TianyiResolver.resolve(shareUrl, password)

                BaiduResolver.isBaidu(shareUrl) ->
                    BaiduResolver.resolve(shareUrl, password)

                XunleiResolver.isXunlei(shareUrl) ->
                    XunleiResolver.resolve(shareUrl, password)

                // ---- 光鸭云盘（鲲galgame 资源大量挂在这）----
                //
                // token 不是 Cookie，所以要从我们自己的保险库单独取。
                // 没登录时 GuangyaResolver 会抛 NeedLoginException，
                // UI 收到后引导用户去登录，而不是显示一个看不懂的 HTTP 错误。
                GuangyaResolver.isGuangya(shareUrl) ->
                    runCatching {
                        GuangyaResolver.resolve(
                            shareUrl = shareUrl,
                            password = password,
                            token = GuangyaTokenVault.load(),
                        )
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
            // 兜底层：用户自建的解析服务（可选）
            // ============================================================
            //
            // 只有两种情况会走到这里：
            // 1. 上面八个解析器都不认识的网盘（比如移动云盘、城通）
            // 2. 本地解析报"页面结构变化"，用户可能配了更新的服务端
            //
            // 没配 customHost 时 hosts() 返回公共实例；
            // 公共实例实测都已失效（HTTP 500），所以这条路基本是给自建用的。
            var lastError: Throwable? = null

            for (host in hosts()) {
                try {
                    val r = resolveOn(host, shareUrl, password)
                    if (r != null) return@withContext Result.success(r)
                } catch (e: Throwable) {
                    lastError = e
                }
            }

            Result.failure(
                local?.exceptionOrNull()
                    ?: lastError
                    ?: IOException("无法识别这个网盘的分享链接。支持的网盘见设置页")
            )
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
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}: ${body.take(120)}")
            }

            val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                ?: throw IOException("响应不是 JSON")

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
