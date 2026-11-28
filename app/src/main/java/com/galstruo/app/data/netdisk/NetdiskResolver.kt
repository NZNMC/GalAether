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
        // 这三家本地就能解析，优先算作可解析（不需要配置任何服务器）
        if (LanzouResolver.isLanzou(url)) return true
        if (Pan123Resolver.is123(url)) return true
        if (AliyunResolver.isAliyun(url)) return true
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
            // 第一层：纯本地解析（三家完全匿名，不需要任何服务器）
            // ============================================================
            //
            // 依据 `网盘分享解析接口文档.md` §0 的表：
            //   123 云盘  ✅ 匿名完整可用
            //   阿里云盘  ✅ 匿名完整可用
            //   蓝奏云    ✅ 匿名完整可用
            //
            // 这三家覆盖了 galgame 资源里绝大多数网盘分享，
            // 而且**全程普通 HTTP，能完整塞进 APK** —— 用户不需要配置任何东西。
            val local: Result<ResolvedLink>? = when {
                LanzouResolver.isLanzou(shareUrl) ->
                    LanzouResolver.resolve(shareUrl, password)

                Pan123Resolver.is123(shareUrl) ->
                    Pan123Resolver.resolve(shareUrl, password)

                AliyunResolver.isAliyun(shareUrl) ->
                    AliyunResolver.resolve(shareUrl, password)

                else -> null
            }

            if (local != null && local.isSuccess) return@withContext local

            // 本地失败时：如果是"需要提取码/提取码错误"这种**明确且换服务端也没用**的错误，
            // 直接返回。否则继续尝试服务端（本地解析可能只是被改版打挂了）。
            val localErr = local?.exceptionOrNull()
            if (localErr != null && isTerminalError(localErr)) {
                return@withContext local!!
            }

            // ============================================================
            // 第二层：服务端解析（覆盖夸克/UC/百度/天翼这些必须登录的）
            // ============================================================
            var lastError: Throwable? = null

            for (host in hosts()) {
                try {
                    val r = resolveOn(host, shareUrl, password)
                    if (r != null) return@withContext Result.success(r)
                } catch (e: Throwable) {
                    lastError = e
                }
            }

            // 两层都失败：本地错误更具体，优先抛它
            Result.failure(
                localErr
                    ?: lastError
                    ?: IOException("解析失败。可在设置里填写自建解析服务地址")
            )
        }

    /**
     * 这个错误是不是"终点错误"—— 换服务端也一样会失败。
     *
     * 提取码问题就是典型：本地说"需要提取码"，服务端也一样要密码。
     * 多打一次请求纯属浪费，而且会让用户多等几秒才看到正确提示。
     */
    private fun isTerminalError(e: Throwable): Boolean {
        if (e is LanzouResolver.LanzouPasswordRequired) return true
        if (e is LanzouResolver.LanzouPasswordWrong) return true
        val msg = e.message.orEmpty()
        return msg.contains("提取码") || msg.contains("密码")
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
            val body = resp.body?.string().orEmpty()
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
