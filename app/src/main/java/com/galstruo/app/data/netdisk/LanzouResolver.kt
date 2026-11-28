package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * 蓝奏云**纯本地**解析 —— 不需要任何服务器。
 *
 * ## 为什么蓝奏云能纯本地做
 * 它的分享页是一个普通的服务端渲染 HTML，直链就明文写在里面。
 * 流程完全是确定性的：
 * 1. GET 分享页 → 拿到 HTML
 * 2. 如果页面里有 `ifr2` 或密码表单 → 说明要提取码，POST 一次拿到真实页面
 * 3. 正则从 HTML 里抠出 `sign` / `ajaxdata` 等参数
 * 4. POST 到 `/ajaxm.php` → 返回 JSON，里面 `dom` + `url` 拼起来就是直链
 *
 * 全程都是普通 HTTP 请求，没有任何加密或签名算法会变 ——
 * 所以可以完整放进 APK 里，用户不需要配置任何东西。
 *
 * ## 为什么其他网盘不行
 * - **夸克 / UC**：要登录 Cookie 且校验会员状态，客户端做不到可信校验
 * - **百度 / 天翼 / 移动**：直链有 IP 绑定 + 时间戳签名，需要服务端中转
 * - **123 云盘**：小文件可以，大文件要登录
 *
 * 所以本地解析覆盖蓝奏云（galgame 资源里非常常见），
 * 其余仍走 [NetdiskResolver]（需要服务端）。
 *
 * ## 一个必须接受的脆弱性
 * 蓝奏云会改页面结构。一旦它改了 HTML 里的变量名，
 * 这里的正则就会失效。所以每个正则都要有多个候选写法，
 * 而且失败时要给出**可理解的原因**，不能只是"解析失败"。
 */
object LanzouResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .also { NetConfig.apply(it) }
        .build()

    /**
     * 判断这个 URL 是不是蓝奏云。
     *
     * 蓝奏云的域名换过很多次（lanzou/lanzoux/lanzoui/lanzouy/lanzouw/
     * lanzoup/lanzoub/lanzoue），所以按后缀匹配而不是精确域名。
     */
    fun isLanzou(url: String): Boolean {
        val u = url.lowercase()
        return LANZOU_HOSTS.any { u.contains(it) }
    }

    private val LANZOU_HOSTS = listOf(
        "lanzou.com", "lanzoux.com", "lanzoui.com", "lanzouy.com",
        "lanzouw.com", "lanzoup.com", "lanzoub.com", "lanzoue.com",
        "lanzn.com", "lanzoui.cn", "lanzoua.com", "lanzoui.cc",
    )

    /**
     * 本地解析。
     *
     * @param shareUrl 分享页链接
     * @param password 提取码。蓝奏云有"有密码"和"无密码"两种页面，传 null 表示没密码
     */
    suspend fun resolve(shareUrl: String, password: String? = null): Result<NetdiskResolver.ResolvedLink> =
        withContext(Dispatchers.IO) {
            try {
                val c = client()

                // ---- 第 1 步：取分享页 ----
                var html = fetchPage(c, shareUrl)

                // ---- 第 2 步：如果有密码表单，POST 一次 ----
                if (needsPassword(html)) {
                    if (password.isNullOrBlank()) {
                        return@withContext Result.failure(
                            LanzouPasswordRequired()
                        )
                    }
                    html = submitPassword(c, shareUrl, password, html)
                        ?: return@withContext Result.failure(IOException("提取码错误或提交失败"))
                }

                // ---- 第 3 步：从 HTML 抠参数 ----
                val args = extractArgs(html)
                    ?: return@withContext Result.failure(
                        LanzouStructureChanged()
                    )

                // ---- 第 4 步：拿直链 ----
                val link = requestDirectLink(c, shareUrl, args)
                    ?: return@withContext Result.failure(IOException("服务端没有返回直链"))

                Result.success(link)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ============================================================
    // 各步骤
    // ============================================================

    private fun fetchPage(c: OkHttpClient, url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
            .build()
        c.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    /**
     * 页面里有没有密码输入框。
     *
     * 蓝奏云的无密码页面直接给出下载按钮；
     * 有密码的页面会包含一个 `pwd` 输入框和 `ifr2` 隐藏域。
     */
    private fun needsPassword(html: String): Boolean {
        if (html.contains("ifr2")) return true
        if (html.contains("请输入提取码")) return true
        if (html.contains("passwd")) return true
        // 已经能看到下载按钮 → 不需要密码
        if (html.contains("downprocess") || html.contains("down_url")) return false
        return false
    }

    /**
     * 提交提取码。
     *
     * 蓝奏云的密码校验有两个阶段：
     * 1. POST 到 `ajaxm.php` 带 `action=passwd` 校验
     * 2. 通过后页面会切到真实内容页
     *
     * 这里直接 POST 到分享页本身（带 pwd 参数），拿返回的 HTML。
     * 这是最稳的做法 —— 不依赖 ajaxm 的中间状态。
     */
    private fun submitPassword(
        c: OkHttpClient,
        shareUrl: String,
        password: String,
        html: String,
    ): String? {
        // 从页面里找隐藏域（如果有）
        val ifr2 = matchOne(html, """name=["']ifr2["']\s+value=["']([^"']+)["']""")
            ?: "1"

        val body = okhttp3.FormBody.Builder()
            .add("action", "downprocess")
            .add("sign", "")
            .add("p", password)
            .add("ifr2", ifr2)
            .add("pwd", password)
            .build()

        val req = Request.Builder()
            .url(shareUrl)
            .header("User-Agent", UA)
            .header("Referer", shareUrl)
            .post(body)
            .build()

        return runCatching {
            c.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                if (txt.isBlank()) null else txt
            }
        }.getOrNull()
    }

    /** 从 HTML 里抠出来的参数 */
    private data class Args(
        val sign: String,
        val ajaxData: String,
        /** 直链接口的路径，不同版本可能不同 */
        val action: String,
    )

    /**
     * 提取 `sign` 和 `ajaxdata`。
     *
     * ## 为什么要多个正则候选
     * 蓝奏云三个域名族（lanzou/lanzoux/lanzoui）页面结构略有差异，
     * 而且它会 A/B 测试。所以每个字段都试几种写法。
     */
    private fun extractArgs(html: String): Args? {
        val sign = listOf(
            """['"]sign['"]\s*:\s*['"]([a-zA-Z0-9]+)['"]""",
            """var\s+sign\s*=\s*['"]([a-zA-Z0-9]+)['"]""",
            """data\s*:\s*\{[^}]*sign['"]?\s*:\s*['"]([a-zA-Z0-9]+)['"]""",
            """name=["']sign["']\s+value=["']([a-zA-Z0-9]+)["']""",
        ).firstNotNullOfOrNull { matchOne(html, it) }

        val ajaxData = listOf(
            """['"]ajaxdata['"]\s*:\s*['"]([a-zA-Z0-9]+)['"]""",
            """var\s+ajaxdata\s*=\s*['"]([a-zA-Z0-9]+)['"]""",
            """ajaxdata["']?\s*[:=]\s*["']([a-zA-Z0-9]+)["']""",
        ).firstNotNullOfOrNull { matchOne(html, it) }

        if (sign.isNullOrBlank() || ajaxData.isNullOrBlank()) return null

        // 直链接口路径
        val action = listOf(
            """['"]action['"]\s*:\s*['"](/ajaxm\.php[^'"]*)['"]""",
            """url\s*:\s*['"](/ajaxm\.php[^'"]*)['"]""",
        ).firstNotNullOfOrNull { matchOne(html, it) } ?: "/ajaxm.php"

        return Args(sign, ajaxData, action)
    }

    /**
     * POST 到 ajaxm 拿直链。
     *
     * 返回的 JSON 形如：
     * ```json
     * {"zt":1,"dom":"https://xxx.lanzou.com","url":"/file/xxxx","inf":12345}
     * ```
     * `dom + url` 就是完整直链。
     */
    private fun requestDirectLink(
        c: OkHttpClient,
        shareUrl: String,
        args: Args,
    ): NetdiskResolver.ResolvedLink? {
        // ajaxm 的 host 是分享页的 host
        val base = shareUrl.substringBefore("/").let {
            if (it.startsWith("http")) it else "https://$it"
        }
        // 更稳的做法：取 scheme + host
        val scheme = if (shareUrl.startsWith("https")) "https" else "http"
        val host = shareUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
        val ajaxUrl = "$scheme://$host${args.action}"

        val body = okhttp3.FormBody.Builder()
            .add("action", "downprocess")
            .add("sign", args.sign)
            .add("signs", args.ajaxData)
            .add("websign", "")
            .add("websignkey", "")
            .add("ves", "1")
            .build()

        val req = Request.Builder()
            .url(ajaxUrl)
            .header("User-Agent", UA)
            .header("Referer", shareUrl)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(body)
            .build()

        val json = runCatching {
            c.newCall(req).execute().use { resp ->
                resp.body?.string().orEmpty()
            }
        }.getOrNull()

        if (json.isNullOrBlank()) return null

        // 不用 Gson 解析：返回可能是 JSONP 或者字段名变化，正则更宽容
        val dom = matchOne(json, """"dom"\s*:\s*"([^"]+)"""") ?: return null
        val url = matchOne(json, """"url"\s*:\s*"([^"]+)"""") ?: return null
        val name = matchOne(json, """"inf"\s*:\s*(\d+)""")

        // dom 通常是 "https://xxx.lanzou.com" 但有时带反斜杠转义
        val cleanDom = dom.replace("\\/", "/").trimEnd('/')
        val cleanUrl = url.replace("\\/", "/")

        val direct = if (cleanUrl.startsWith("http")) cleanUrl else "$cleanDom/$cleanUrl"

        return NetdiskResolver.ResolvedLink(
            directUrl = direct,
            fileName = guessFileName(cleanUrl) ?: "lanzou_$name",
            sizeBytes = 0,
        )
    }

    // ============================================================
    // 小工具
    // ============================================================

    private fun matchOne(text: String, pattern: String): String? {
        return runCatching {
            val m = Pattern.compile(pattern).matcher(text)
            if (m.find()) m.group(1) else null
        }.getOrNull()
    }

    /** 从 URL 猜文件名 */
    private fun guessFileName(url: String): String? {
        val last = url.substringAfterLast('/').substringBefore('?')
        return last.takeIf { it.isNotBlank() && it.contains('.') }
    }

    // ============================================================
    // 具名错误 —— 让用户知道到底怎么了
    // ============================================================

    /** 需要提取码但没给 */
    class LanzouPasswordRequired : IOException("这个分享需要提取码。在资源区找到提取码后重试。")

    /**
     * 页面结构变了。
     *
     * 这个错误会真实发生（蓝奏云改版），所以提示要具体：
     * 告诉用户"这不是你的问题"，并且给出替代方案。
     */
    class LanzouStructureChanged :
        IOException("蓝奏云页面结构已变化，本地解析暂时失效。可以去浏览器打开这个链接，或配置解析服务。")
}
