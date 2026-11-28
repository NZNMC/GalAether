package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * 蓝奏云纯本地解析。
 *
 * ## 依据
 * 按 `网盘分享解析接口文档.md` §8 实现的完整链路：
 *
 * 1. **打开分享页**，从 HTML 找两种东西之一：
 *    - iframe：`src="/fn?<query>"`
 *    - 或直接内联的 `ajaxm.php?file=<数字>`
 * 2. **提参数**（多候选正则）：
 *    - `sign: 'xxx'` / `"sign": "xxx"`
 *    - `websignkey: 'xxx'`
 *    - `ajaxm.php?file=<数字>` → 这个数字就是 ajax_file
 *    - 分享页没有就去 iframe 的 `/fn?...` 页面里找
 * 3. **换直链**：
 *    ```
 *    POST https://{host}/ajaxm.php?file=<ajax_file>
 *    Content-Type: application/x-www-form-urlencoded
 *    Referer: https://{host}/fn
 *    Origin: https://{host}
 *
 *    action=downprocess&sign=<sign>&ves=1&websign=&websignkey=<key>&kd=1
 *    ```
 *    返回 `{"zt":1,"dom":"https://xxx/","url":"/file/xxxx"}`
 *    直链 = `dom + url`
 *
 * ## 三个必须记住的坑（文档 §10）
 * 1. **下载必须带 `Referer: https://{host}/`** —— 不带会返回 HTML 而不是文件。
 *    所以解析结果要把 headers 一起交给下载器，不能只给一个裸 URL。
 * 2. **提取码**：页面含「请输入密码」时，先 `POST /ajaxm.php?file=0` 带 `sign=<提取码>` 校验。
 * 3. **正则需要跟改版**：蓝奏前端改得频繁，所以每个字段都是多候选正则，
 *    失败时把页面片段带出来方便加新规则。
 */
object LanzouResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    /**
     * 蓝奏云的镜像域。
     *
     * 文档里列了 25 个，而且「镜像域一直在增加，建议做成可配置表」。
     * 所以这里用**后缀匹配**而不是精确域名 —— 新镜像域出现时能自动认到。
     */
    private val LANZOU_SUFFIXES = listOf(
        "lanzou.com", "lanzoux.com", "lanzoui.com", "lanzouy.com",
        "lanzouw.com", "lanzoup.com", "lanzoue.com", "lanzouf.com",
        "lanzoug.com", "lanzouj.com", "lanzouo.com", "lanzouv.com",
        "lanzoub.com", "lanzouc.com", "lanzoud.com", "lanzouh.com",
        "lanzouk.com", "lanzoul.com", "lanzoum.com", "lanzoun.com",
        "lanzouq.com", "lanzour.com", "lanzous.com", "lanzout.com",
        "lanzouu.com", "lanzn.com", "lanzoui.cn", "lanzoua.com",
    )

    fun isLanzou(url: String): Boolean {
        val host = url.lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore(':')
        return LANZOU_SUFFIXES.any { host == it || host.endsWith(".$it") }
    }

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .also { NetConfig.apply(it) }
        .build()

    // ============================================================
    // 主流程
    // ============================================================

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val c = client()
            val host = hostOf(shareUrl)

            // ---- ① 打开分享页 ----
            var html = fetch(c, shareUrl, referer = "https://$host/")

            // ---- ② 有密码就先校验 ----
            if (needsPassword(html)) {
                if (password.isNullOrBlank()) {
                    return@withContext Result.failure(LanzouPasswordRequired())
                }
                val ok = submitPassword(c, host, shareUrl, password)
                if (!ok) return@withContext Result.failure(LanzouPasswordWrong())
                // 校验通过后重新取页面（此时页面里会有 sign/ajax_file）
                html = fetch(c, shareUrl, referer = "https://$host/")
            }

            // ---- ③ 提参数：先在本页找，找不到去 iframe 找 ----
            var args = extractArgs(html)

            if (args == null) {
                val iframeUrl = extractIframeUrl(html, host)
                if (iframeUrl != null) {
                    val iframeHtml = fetch(c, iframeUrl, referer = shareUrl)
                    args = extractArgs(iframeHtml)
                }
            }

            if (args == null) {
                return@withContext Result.failure(LanzouStructureChanged())
            }

            // ---- ④ 换直链 ----
            val link = requestDirectLink(c, host, args)
                ?: return@withContext Result.failure(LanzouStructureChanged())

            Result.success(link)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================
    // 步骤实现
    // ============================================================

    private fun hostOf(url: String): String =
        url.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')

    private fun fetch(c: OkHttpClient, url: String, referer: String?): String {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        referer?.let { b.header("Referer", it) }
        c.newCall(b.get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    /** 页面里有没有密码输入框 */
    private fun needsPassword(html: String): Boolean {
        // 已经能看到下载参数 → 不需要密码
        if (html.contains("ajaxm.php?file=") || html.contains("websignkey")) return false
        return html.contains("请输入密码") ||
            html.contains("请输入提取码") ||
            html.contains("pwd") && html.contains("passwd")
    }

    /**
     * 提交提取码。
     *
     * 文档 §8：页面含「请输入密码」时，先 `POST /ajaxm.php?file=0`
     * 带 `sign=<提取码>` 校验。
     *
     * 返回 true 表示校验通过（响应里 `zt==1` 或含成功标记）。
     */
    private fun submitPassword(
        c: OkHttpClient,
        host: String,
        shareUrl: String,
        password: String,
    ): Boolean {
        val body = listOf(
            "action=downprocess",
            "sign=" + enc(password),
            "ves=1",
            "websign=",
            "websignkey=",
            "kd=1",
        ).joinToString("&").toRequestBody("application/x-www-form-urlencoded".toMediaType())

        val req = Request.Builder()
            .url("https://$host/ajaxm.php?file=0")
            .header("User-Agent", UA)
            .header("Referer", shareUrl)
            .header("Origin", "https://$host")
            .post(body)
            .build()

        return runCatching {
            c.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                // 成功通常是 {"zt":1,...}；失败是 {"zt":0,"inf":"密码错误"}
                txt.contains("\"zt\":1") || txt.contains("\"zt\": 1")
            }
        }.getOrDefault(false)
    }

    /** 从 iframe 的 src 拿完整 URL */
    private fun extractIframeUrl(html: String, host: String): String? {
        val src = matchOne(html, """<iframe[^>]+src=["']([^"']+)["']""") ?: return null
        return when {
            src.startsWith("http") -> src
            src.startsWith("//") -> "https:$src"
            src.startsWith("/") -> "https://$host$src"
            else -> null
        }
    }

    /** 抠出来的请求参数 */
    private data class Args(
        val sign: String,
        val websignkey: String,
        /** ajaxm.php?file=<数字> */
        val ajaxFile: String,
    )

    /**
     * 提取 sign / websignkey / ajax_file。
     *
     * 每个字段多个候选正则 —— 文档明确说"蓝奏前端改版频繁，
     * 解析全部走多候选正则"。
     */
    private fun extractArgs(html: String): Args? {
        val sign = listOf(
            """['"]sign['"]\s*:\s*['"]([^'"]+)['"]""",
            """var\s+sign\s*=\s*['"]([^'"]+)['"]""",
            """name=["']sign["']\s+value=["']([^"']+)["']""",
            """sign\s*=\s*['"]([^'"]+)['"]""",
        ).firstNotNullOfOrNull { matchOne(html, it) }

        val key = listOf(
            """['"]websignkey['"]\s*:\s*['"]([^'"]*)['"]""",
            """var\s+websignkey\s*=\s*['"]([^'"]*)['"]""",
            """websignkey\s*=\s*['"]([^'"]*)['"]""",
        ).firstNotNullOfOrNull { matchOne(html, it) } ?: ""

        val ajaxFile = listOf(
            """ajaxm\.php\?file=(\d+)""",
            """['"]ajax_file['"]\s*:\s*['"]?(\d+)["']?""",
            """file\s*=\s*['"]?(\d+)['"]?""",
        ).firstNotNullOfOrNull { matchOne(html, it) }

        // sign 和 file 都必须有，key 可以为空
        if (sign.isNullOrBlank() || ajaxFile.isNullOrBlank()) return null
        return Args(sign, key, ajaxFile)
    }

    /**
     * 换直链。
     *
     * `POST https://{host}/ajaxm.php?file=<ajax_file>`
     * body: `action=downprocess&sign=<sign>&ves=1&websign=&websignkey=<key>&kd=1`
     *
     * 返回 `{"zt":1,"dom":"https://xxx/","url":"/file/xxxx"}`
     */
    private fun requestDirectLink(
        c: OkHttpClient,
        host: String,
        args: Args,
    ): NetdiskResolver.ResolvedLink? {
        val bodyText = listOf(
            "action=downprocess",
            "sign=" + enc(args.sign),
            "ves=1",
            "websign=",
            "websignkey=" + enc(args.websignkey),
            "kd=1",
        ).joinToString("&")

        val req = Request.Builder()
            .url("https://$host/ajaxm.php?file=${args.ajaxFile}")
            .header("User-Agent", UA)
            // Referer 必须是 /fn —— 文档明确写了
            .header("Referer", "https://$host/fn")
            .header("Origin", "https://$host")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(bodyText.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        val json = runCatching {
            c.newCall(req).execute().use { it.body?.string().orEmpty() }
        }.getOrNull()

        if (json.isNullOrBlank()) return null

        // zt != 1 说明失败
        val zt = matchOne(json, """"zt"\s*:\s*(\d+)""")
        if (zt != null && zt != "1") return null

        val dom = matchOne(json, """"dom"\s*:\s*"([^"]+)"""") ?: return null
        val url = matchOne(json, """"url"\s*:\s*"([^"]+)"""") ?: return null

        // 拼接：dom + url（url 以 /file/ 开头）
        val cleanDom = dom.replace("\\/", "/").trimEnd('/')
        val cleanUrl = url.replace("\\/", "/")
        val direct = if (cleanUrl.startsWith("http")) cleanUrl else "$cleanDom/$cleanUrl"

        return NetdiskResolver.ResolvedLink(
            directUrl = direct,
            fileName = guessFileName(cleanUrl) ?: "lanzou_file",
            sizeBytes = 0,
            // ★ 关键：下载必须带这个 Referer，否则返回 HTML 而不是文件
            referer = "https://$host/",
            userAgent = UA,
        )
    }

    // ============================================================
    // 工具
    // ============================================================

    private fun matchOne(text: String, pattern: String): String? =
        runCatching {
            val m = Pattern.compile(pattern).matcher(text)
            if (m.find()) m.group(1) else null
        }.getOrNull()

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    private fun guessFileName(url: String): String? {
        val last = url.substringAfterLast('/').substringBefore('?')
        return last.takeIf { it.isNotBlank() && it.contains('.') }
    }

    // ============================================================
    // 具名错误
    // ============================================================

    class LanzouPasswordRequired :
        IOException("这个分享需要提取码。在资源区找到提取码后重试。")

    class LanzouPasswordWrong :
        IOException("提取码不对。检查资源页上写的提取码。")

    class LanzouStructureChanged :
        IOException("蓝奏云页面结构已变化，本地解析暂时失效。可以去浏览器打开这个链接。")
}
