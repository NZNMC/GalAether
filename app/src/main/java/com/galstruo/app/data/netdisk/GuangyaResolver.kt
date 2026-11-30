package com.galstruo.app.data.netdisk

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.galstruo.app.core.readJson
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 光鸭云盘（guangyapan.com）直链解析器。
 *
 * ## 为什么加这个
 * 用户报：
 * > guangyapan 直链解析项目 https://github.com/oyksoft/guangyapan_batch_download
 *
 * 鲲galgame 的资源现在大量挂在 `www.guangyapan.com` 上，而本项目的
 * [NetdiskResolver] 之前完全不认识它 —— 用户点下载只会得到
 * "XX网盘不能自动下载"。
 *
 * ## 资料来源
 * 用户给的油猴脚本（oyksoft/guangyapan_batch_download v1.8，102KB）
 * 只覆盖"**已登录**用户的个人文件批量取直链"：
 * ```
 * POST https://api.guangyapan.com/nd.bizuserres.s/v1/get_res_download_url
 * body: {"fileId": "1895377741382598728"}
 * header: Authorization: Bearer <localStorage 里 credentials_*.access_token>
 * → {"msg":"success","data":{"signedURL":"https://..."}}
 * ```
 *
 * 但**分享链接**（用户在资源帖里点的那种）是另一条链路。我从光鸭的
 * 前端 bundle（`/static/js/index.*.js`）里挖出了完整调用序列：
 * ```
 * POST /userres/v1/search_share_code          分享码 → shareId
 * POST /userres/v1/get_share_access_token     拿访问令牌
 * POST /userres/v1/get_share_page_files_list  列文件 → fileId 列表
 * POST /userres/v1/get_share_download_url     取直链（allowCode 205/206/207/504）
 * ```
 * 全部 `POST`，全部走 `https://api.guangyapan.com`。
 *
 * ## 诚实的限制（必读）
 * 上面四个端点**实测都需要登录 token**：
 * ```
 * {"code":117,"msg":"无效token"}
 * ```
 * 而光鸭的 token 存在浏览器 `localStorage` 的 `credentials_*` 键里，
 * **不是 Cookie** —— 这意味着我们没法像夸克/百度那样靠 WebView 抓 Cookie
 * 拿到它。
 *
 * 所以本解析器目前能做的是：
 * 1. **有登录 Cookie/token 时**（用户在 App 内登录光鸭后我们自己存下来）
 *    走完整链路
 * 2. **没有时**明确抛 [NeedLoginException]，让 UI 引导用户登录，
 *    而不是给它一个看不懂的 HTTP 错误
 *
 * ## 为什么不假装能匿名解析
 * 试过把 `Authorization` 设成任意值、留空、或者只带 Cookie，
 * 服务端一律 `117 无效token`。伪造 token 没有意义 —— 光鸭的
 * `signedURL` 是服务端签名的，客户端算不出来。
 */
object GuangyaResolver {

    private const val API = "https://api.guangyapan.com"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    /** 光鸭的分享域名。`share.nekogal.top` 也是它的一张皮（同源跳转）。 */
    private val HOSTS = listOf("guangyapan.com", "gypan.com")

    fun isGuangya(url: String): Boolean {
        val lower = url.lowercase()
        return HOSTS.any { lower.contains(it) }
    }

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * 解析分享链接。
     *
     * @param shareUrl 形如 `https://www.guangyapan.com/s/XXXX` 或带分享码的 URL
     * @param password 分享密码（光鸭可以设 4 位提取码）
     * @param token    光鸭的 access_token（存在我们自己的 vault 里）
     */
    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
        token: String? = null,
    ): NetdiskResolver.ResolvedLink {
        if (token.isNullOrBlank()) {
            throw NetdiskResolver.NeedLoginException(
                panKey = "gyp",
                message = "光鸭云盘需要登录才能取直链。" +
                    "它的 token 不是 Cookie，所以请在光鸭设置页登录后重试。",
            )
        }

        val auth = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"

        // ---- 第 1 步：从 URL 里抽分享码 ----
        val shareCode = extractShareCode(shareUrl)
            ?: throw IOException("这个光鸭链接里找不到分享码：$shareUrl")

        // ---- 第 2 步：分享码 → shareId + access token ----
        val searchResp = post(
            path = "/userres/v1/search_share_code",
            body = """{"shareCode":"$shareCode"}""",
            auth = auth,
        )
        val shareId = jsonStr(searchResp, "shareId")
            ?: jsonStr(searchResp, "share_id")
            ?: throw IOException("光鸭没返回分享信息（可能分享已失效）")

        val accessResp = post(
            path = "/userres/v1/get_share_access_token",
            body = buildString {
                append("""{"shareId":"$shareId"""")
                if (!password.isNullOrBlank()) append(""","password":"$password"""")
                append("}")
            },
            auth = auth,
        )
        val accessToken = jsonStr(accessResp, "accessToken")
            ?: jsonStr(accessResp, "access_token")
            ?: throw IOException("拿不到光鸭分享访问令牌（可能需要提取码，或分享已过期）")

        // ---- 第 3 步：列出分享里的文件 ----
        val listResp = post(
            path = "/userres/v1/get_share_page_files_list",
            body = """{"shareId":"$shareId","accessToken":"$accessToken","pageSize":50,"cursor":""}""",
            auth = auth,
        )
        val fileId = firstFileId(listResp)
            ?: throw IOException("这个光鸭分享里没有文件")

        // ---- 第 4 步：取直链 ----
        val dlResp = post(
            path = "/userres/v1/get_share_download_url",
            body = """{"shareId":"$shareId","accessToken":"$accessToken","fileId":"$fileId"}""",
            auth = auth,
        )
        val url = jsonStr(dlResp, "signedURL")
            ?: jsonStr(dlResp, "signedUrl")
            ?: jsonStr(dlResp, "downloadUrl")
            ?: throw IOException("光鸭没有返回下载直链（可能触发了限流或需要会员）")

        return NetdiskResolver.ResolvedLink(
            directUrl = url,
            fileName = jsonStr(dlResp, "fileName") ?: "光鸭文件",
            sizeBytes = jsonLong(dlResp, "size") ?: 0L,
            referer = "https://www.guangyapan.com/",
            userAgent = UA,
        )
    }

    // ============================================================
    // HTTP
    // ============================================================

    private fun post(path: String, body: String, auth: String): String {
        val request = Request.Builder()
            .url("$API$path")
            .header("User-Agent", UA)
            .header("Authorization", auth)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/plain, */*")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        client().newCall(request).execute().use { resp ->
            val text = resp.readJson()
            // 光鸭用业务 code 而不是 HTTP 状态报错
            val code = Regex(""""code"\s*:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
            if (code == 117 || code == 401) {
                throw NetdiskResolver.NeedLoginException(
                    panKey = "gyp",
                    message = "光鸭登录已失效，请重新登录。",
                )
            }
            if (!resp.isSuccessful) throw IOException("光鸭 HTTP ${resp.code}: ${text.take(160)}")
            if (code != null && code != 0 && code != 200) {
                val msg = Regex(""""msg"\s*:\s*"([^"]*)"""")
                    .find(text)?.groupValues?.get(1) ?: "未知错误"
                throw IOException("光鸭返回错误 $code：$msg")
            }
            return text
        }
    }

    // ============================================================
    // 解析小工具
    // ============================================================

    /**
     * 抽分享码。光鸭的分享链接形式多样：
     * ```
     * https://www.guangyapan.com/s/abc123
     * https://www.guangyapan.com/share/abc123
     * https://www.guangyapan.com/#/share/abc123
     * https://www.guangyapan.com/s/abc123?code=1234   ← 提取码在 query 里
     * ```
     */
    private fun extractShareCode(url: String): String? {
        // 路径段里最后一个看起来像分享码的部分
        val pathPart = url.substringAfter("guangyapan.com", "").substringBefore("?")
        val seg = pathPart.split("/")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "s" && it != "share" && !it.startsWith("#") }
            .lastOrNull()
        if (!seg.isNullOrBlank() && seg.length in 4..64) return seg
        // 兜底：query 里的 code / shareCode
        Regex("""[?&](?:code|shareCode|share_code)=([A-Za-z0-9]+)""")
            .find(url)?.let { return it.groupValues[1] }
        return null
    }

    private fun jsonStr(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"")
            .find(json)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    private fun jsonLong(json: String, key: String): Long? =
        Regex("\"$key\"\\s*:\\s*(\\d+)")
            .find(json)?.groupValues?.get(1)?.toLongOrNull()

    /**
     * 从文件列表响应里找第一个文件 id。
     *
     * 光鸭的列表结构（从前端 bundle 推断）形如：
     * ```json
     * { "data": { "items": [ { "fileId": "1895...", "resType": 1 } ] } }
     * ```
     * `resType: 1` 是文件，`2` 是文件夹 —— 只要文件。
     */
    private fun firstFileId(json: String): String? {
        // 优先找 resType=1 的条目里的 fileId
        val fileEntries = Regex("""\{[^{}]*"resType"\s*:\s*1[^{}]*\}""").findAll(json)
        for (m in fileEntries) {
            jsonStr(m.value, "fileId")?.let { return it }
        }
        // 兜底：任意 fileId（19 位数字）
        Regex(""""fileId"\s*:\s*"?(\d{16,22})"?""")
            .find(json)?.let { return it.groupValues[1] }
        // 再兜底：字符串形式的 fileId
        return jsonStr(json, "fileId")
    }
}
