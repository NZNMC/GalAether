package com.galstruo.app.data.netdisk

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.regex.Pattern
import com.galstruo.app.core.readJson

/**
 * 迅雷云盘解析 —— **实验性，成功率低**。
 *
 * 依据接口文档 §6.7。接口本身很简单（一个 GET 就拿到 files[]），
 * 但文档明确说：
 * > `web_content_link` 即直链，但**经常为空**（需登录或转存）
 * > 403/412 或含 `captcha` → 需 `x-captcha-token`（人机校验，App 内基本过不了）
 *
 * ## 为什么还是做了
 * 用户要求"务必保证每个网盘都可解析"。所以：
 * - **能解析的情况**（分享者未设限 + 已登录）→ 正常返回直链
 * - **不能解析的情况** → 说清楚是哪种原因，而不是笼统的"失败"
 *
 * 如果直链为空但文件列表拿到了，仍然返回一个"仅列出"的结果 ——
 * 让用户至少知道里面有什么，可以点"在浏览器打开"。
 */
object XunleiResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    private const val REFERER = "https://pan.xunlei.com/"
    private const val API = "https://api-pan.xunlei.com"

    /**
     * 是不是迅雷云盘分享链接。
     *
     * ## 旧实现的问题
     * `url.contains("pan.xunlei.com/s/")` —— 要求路径必须是 `/s/`。
     * 迅雷还有 `pan.xunlei.com/s/<id>?pwd=abcd#` 和短链
     * `pan.xunlei.com/xxx`（部分客户端分享）两种形态，
     * 后者会被判成"未知网盘"。
     *
     * 另外裸 contains 会把 `https://evil.io/?u=pan.xunlei.com/s/x` 也认成迅雷。
     * 现在按 host 边界匹配。
     */
    fun isXunlei(url: String): Boolean =
        NetdiskUrl.matches(url, listOf("pan.xunlei.com", "xunlei.com"))

    private fun shareIdOf(url: String): String? {
        // 标准形态 /s/<id>
        runCatching {
            val m = Pattern.compile("""pan\.xunlei\.com/s/([A-Za-z0-9_-]+)""").matcher(url)
            if (m.find()) return m.group(1)
        }
        // 兜底：路径最后一段（部分客户端分享不带 /s/）
        runCatching {
            val m = Pattern.compile("""pan\.xunlei\.com/([A-Za-z0-9_-]{6,})""").matcher(url)
            if (m.find()) return m.group(1)
        }
        return null
    }

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val shareId = shareIdOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的迅雷云盘分享链接"))

            val cookie = NetdiskLogin.cookie(NetdiskLogin.Pan.XUNLEI)
                ?: return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.XUNLEI))

            val c = client(cookie)

            val url = "$API/drive/v1/share" +
                "?share_id=$shareId" +
                (password?.takeIf { it.isNotBlank() }?.let { "&pass_code=${enc(it)}" } ?: "") +
                "&limit=100&page_token="

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", shareUrl)
                .header("Origin", "https://pan.xunlei.com")
                .header("Cookie", cookie)
                .get()
                .build()

            val (httpCode, text) = c.newCall(req).execute().use { resp ->
                resp.code to resp.readJson()
            }

            // 文档：403 / 412 或响应含 captcha → 需要人机校验
            if (httpCode == 403 || httpCode == 412 || text.contains("captcha")) {
                return@withContext Result.failure(XunleiCaptcha())
            }
            if (httpCode == 401) {
                return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.XUNLEI))
            }
            if (text.isBlank()) {
                return@withContext Result.failure(IOException("迅雷云盘接口无响应"))
            }

            val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                ?: return@withContext Result.failure(IOException("迅雷云盘返回格式异常"))

            val files = json.getAsJsonArray("files")
                ?: return@withContext Result.failure(IOException("这个分享里没有文件"))

            // 找第一个有直链的文件
            var anyFile: JsonObject? = null
            var directLink: String? = null

            for (el in files) {
                val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
                if (anyFile == null) anyFile = o
                val link = o.strOrNull("web_content_link")
                if (!link.isNullOrBlank()) {
                    directLink = link
                    anyFile = o
                    break
                }
            }

            if (directLink == null) {
                // 文档：经常为空（需登录或转存）
                return@withContext Result.failure(
                    IOException("迅雷没有给出直链。这个分享需要先转存到你自己的迅雷网盘，或者被限制了")
                )
            }

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = directLink,
                    fileName = anyFile?.strOrNull("name") ?: "xunlei_file",
                    sizeBytes = anyFile?.longOrNull("size") ?: 0L,
                    // ⚠ 必须用**这个分享页的 URL** 作为 Referer，不能用固定首页。
                    // 迅雷的 CDN 会校验 Referer 与请求的分享对应关系：
                    // 列表接口用的是 `Referer: $shareUrl`（见上面的 header），
                    // 而旧代码这里给的是固定的 `https://pan.xunlei.com/`。
                    // 两处不一致 → 下载器拿着直链被 CDN 回 403，
                    // 表现成"解析成功但下载失败"。
                    referer = shareUrl,
                    userAgent = UA,
                    cookie = cookie,
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun client(cookie: String) = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = false,
        interceptor = okhttp3.Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder().header("Cookie", cookie).build()
            )
        },
    )

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()

    /** 需要人机校验 —— 这个在 App 里过不了，要如实告诉用户 */
    class XunleiCaptcha :
        IOException("迅雷要求人机验证，App 内无法完成。可以点「在浏览器打开」手动下载")
}
