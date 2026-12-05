package com.galstruo.app.data.netdisk

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.regex.Pattern
import com.galstruo.app.core.readJson

/**
 * 百度网盘解析 —— **部分匿名，大文件需要登录**。
 *
 * 依据接口文档 §6.6。四步：
 * 1. `GET /s/<surl>` —— 从 HTML 抠 shareid / uk
 * 2. `POST /share/verify` —— 校验提取码，拿 randsk 存成 cookie BDCLND
 * 3. `GET /share/list` —— 列目录，拿 dlink
 * 4. 下载（**必须用 netdisk 前缀 UA**）
 *
 * ## 这个网盘最容易翻车的三点
 * 1. **下载必须用 `netdisk` 前缀 UA**。用浏览器 UA 访问 `d.pcs.baidu.com`
 *    必然 403 —— 这是文档 §8 踩坑清单第 2 条。
 * 2. **errno 有一整套对照表**，不能笼统报"失败"。用户看到"提取码错误"
 *    和"访问频繁要验证码"的反应完全不同。
 * 3. **大文件需要 BDUSS**，而且很多分享要先"转存"到自己网盘才能取链。
 *    这一步 App 里做不到（要模拟转存操作），所以这条链路只能覆盖小文件。
 */
object BaiduResolver {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    /**
     * 下载专用 UA —— **这一条是成败关键**。
     *
     * `d.pcs.baidu.com` 只认这个前缀，用浏览器 UA 必然 403。
     * 这不是"更好"，是"唯一可行"。
     */
    private const val NETDISK_UA =
        "netdisk;P2SP;3.0.0.8;netdisk;11.12.3;ANG-AN00;android-android;10.0;" +
            "JSbridge4.4.0;jointBridge;1.1.0;"

    private const val REFERER = "https://pan.baidu.com/"

    /**
     * 是不是百度网盘分享链接。
     *
     * ## 为什么必须覆盖三个域名
     * 百度有三套分享域名，用户拿到的链接哪种都可能：
     * - `pan.baidu.com/s/xxx`  — 主力
     * - `yun.baidu.com/s/xxx`  — 老域名，资源站里存量很大
     * - `eyun.baidu.com/xxx`   — **企业盘**，旧实现漏了它，
     *   于是企业盘分享被判成"未知网盘"，界面不给下载入口
     *
     * 另外还要认 `pan.baidu.com/share/init?surl=xxx`（提取码校验页）
     * 和 `/s/1xxxx#list/path=%2F`（带路径的分享）。
     */
    fun isBaidu(url: String): Boolean =
        NetdiskUrl.matches(
            url,
            listOf("pan.baidu.com", "yun.baidu.com", "eyun.baidu.com", "baidu.com"),
        )

    /**
     * 从链接取 surl。
     *
     * 覆盖的形态：
     * - `pan.baidu.com/s/1AbCdEf`                   — 标准
     * - `pan.baidu.com/s/1AbCdEf#list/path=%2F`     — 带路径
     * - `pan.baidu.com/share/init?surl=1AbCdEf`     — 提取码校验页
     * - `pan.baidu.com/share/init?shorturl=1AbCdEf` — 旧参数名
     * - `eyun.baidu.com/xxx`                        — 企业盘（无 surl 结构）
     *
     * ## 旧实现的 bug
     * 正则 `(?:pan|yun)\.baidu\.com/(?:s/|share/init\?(?:surl|shorturl)=)([A-Za-z0-9_-]+)`
     * 有两个问题：
     * 1. **不认 `eyun.baidu.com`** —— 企业盘链接必然报"不是有效的百度网盘分享链接"
     * 2. `surl` 后面如果还有别的参数（`?surl=1Abc&pwd=1234`），
     *    `[A-Za-z0-9_-]+` 会正确地停在 `&` 上，这点没问题；
     *    但 `#list/path=` 这种方案下，`/s/1Abc#list` 里的 `#` 会让
     *    正则停在 `1Abc` —— 也对。真正漏的是企业盘。
     */
    private fun surlOf(url: String): String? {
        // ① /s/<surl>
        runCatching {
            val m = Pattern.compile(
                """(?:pan|yun|eyun)\.baidu\.com/s/([A-Za-z0-9_-]+)"""
            ).matcher(url)
            if (m.find()) return m.group(1)
        }
        // ② /share/init?surl=|shorturl=
        runCatching {
            val m = Pattern.compile(
                """(?:pan|yun|eyun)\.baidu\.com/share/init\?(?:surl|shorturl)=([A-Za-z0-9_-]+)"""
            ).matcher(url)
            if (m.find()) return m.group(1)
        }
        // ③ 企业盘 eyun.baidu.com/<xxx>（路径最后一段就是 surl）
        runCatching {
            val m = Pattern.compile(
                """eyun\.baidu\.com/([A-Za-z0-9_-]{4,})"""
            ).matcher(url)
            if (m.find()) return m.group(1)
        }
        return null
    }

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val surl = surlOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的百度网盘分享链接"))

            val userCookie = NetdiskLogin.cookie(NetdiskLogin.Pan.BAIDU)

            val c = client()

            // ---- ① 拿 shareid / uk ----
            val pageUrl = "https://pan.baidu.com/s/$surl"
            val html = fetch(c, pageUrl, userCookie)

            val shareId = matchOne(html, """"shareid"\s*:\s*(\d+)""")
                ?: return@withContext Result.failure(
                    IOException("拿不到 shareid。分享可能已失效，或被百度风控拦截")
                )
            val uk = matchOne(html, """"uk"\s*:\s*(\d+)""")
                ?: return@withContext Result.failure(IOException("拿不到 uk"))

            // 页面里若已有 dlink，说明不需要提取码且能直接取
            // 否则要走 verify

            // ---- ② 校验提取码 ----
            //
            // ============================================================
            // ★ 旧判断几乎恒为 true —— 是个"无码分享也会被判成需要提取码"的 bug
            // ============================================================
            //
            // 旧代码：
            // ```kotlin
            // val needPwd = html.contains("请输入提取码") ||
            //     html.contains("input type=\"text\" id=\"accessCode\"") ||
            //     html.contains("verify")
            // ```
            //
            // 第三条 `html.contains("verify")` 是致命的：百度的分享页 HTML 里
            // `verify` 这个子串**到处都是** ——
            //   - `/share/verify?...`（接口地址，任何分享页的 JS 里都有）
            //   - `verifySmsCode` / `verifyCodeCallback`（函数名）
            //   - CDN 路径里的 hash 段
            //
            // 结果：**每一条**百度分享都被判成"需要提取码"。
            // 于是无码分享在 `password == null` 时直接失败并报
            // 「这个分享需要提取码」—— 用户去看分享页，根本没有提取码框。
            //
            // 现在只认**表单本身**的标记。百度的提取码页有这几个特征：
            // - 文案「请输入提取码」/「请输入密码」
            // - `<input ... id="accessCode">`
            // - 表单 action 指向 `/share/verify`
            // - 页面里带 `verifyPageType` / `initAccessCode`
            //
            // 判据全部要求"是 DOM 结构而不是任意子串"。
            var cookie = userCookie.orEmpty()
            val needPwd = looksLikeBaiduPasswordPage(html)

            if (needPwd && !password.isNullOrBlank()) {
                val randsk = verify(c, surl, password)
                if (randsk == null) {
                    return@withContext Result.failure(
                        IOException("提取码不对，或访问太频繁被要求验证码")
                    )
                }
                // randsk 存成 cookie BDCLND
                cookie = listOf(cookie, "BDCLND=$randsk")
                    .filter { it.isNotBlank() }
                    .joinToString("; ")
            } else if (needPwd && password.isNullOrBlank()) {
                return@withContext Result.failure(IOException("这个分享需要提取码"))
            }

            delay(300)

            // ---- ③ 列目录，拿 dlink ----
            val file = listFirstFile(c, uk, shareId, cookie)
                ?: return@withContext Result.failure(
                    IOException("拿不到文件列表。大文件可能需要登录，或分享需要先转存")
                )

            if (file.dlink.isBlank()) {
                return@withContext Result.failure(
                    if (userCookie.isNullOrBlank())
                        NeedLogin(NetdiskLogin.Pan.BAIDU)
                    else
                        IOException("这个分享需要先转存到你自己的网盘才能下载")
                )
            }

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = file.dlink,
                    fileName = file.name,
                    sizeBytes = file.size,
                    referer = REFERER,
                    // ★ 必须用 netdisk UA，否则 d.pcs.baidu.com 一定 403
                    userAgent = NETDISK_UA,
                    cookie = cookie.takeIf { it.isNotBlank() },
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================
    // 接口
    // ============================================================

    private data class FileEntry(val name: String, val size: Long, val dlink: String)

    /** 校验提取码，返回 randsk（存成 BDCLND） */
    private fun verify(c: OkHttpClient, surl: String, pwd: String): String? {
        val t = System.currentTimeMillis()
        val url = "https://pan.baidu.com/share/verify" +
            "?surl=$surl&t=$t&channel=chunlei&web=1&app_id=250528&clienttype=0"
        val body = "pwd=$pwd&vcode=&vcode_str="
            .toRequestBody("application/x-www-form-urlencoded".toMediaType())

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Referer", "https://pan.baidu.com/s/$surl")
            .header("Origin", "https://pan.baidu.com")
            .post(body)
            .build()

        return runCatching {
            c.newCall(req).execute().use { resp ->
                val text = resp.readJson()
                val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                val errno = json?.intOrNull("errno") ?: -1
                if (errno != 0) return@use null
                json?.strOrNull("randsk")
            }
        }.getOrNull()
    }

    private fun listFirstFile(
        c: OkHttpClient,
        uk: String,
        shareId: String,
        cookie: String,
        dir: String = "/",
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val url = "https://pan.baidu.com/share/list" +
            "?uk=$uk&shareid=$shareId&order=other&desc=1&showempty=0&web=1" +
            "&page=1&num=100&dir=${enc(dir)}&channel=chunlei&app_id=250528&clienttype=0"

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Referer", "https://pan.baidu.com/s/$shareId")
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .get()
            .build()

        val json = runCatching {
            c.newCall(req).execute().use { resp ->
                val text = resp.readJson()
                if (text.isBlank()) null
                else JsonParser.parseString(text).asJsonObject
            }
        }.getOrNull() ?: return null

        // errno 非 0 说明失败，别猜
        val errno = json.intOrNull("errno") ?: 0
        if (errno != 0) {
            throw IOException(baiduErrorText(errno))
        }

        val list = json.getAsJsonArray("list") ?: return null
        val folders = mutableListOf<String>()

        for (el in list) {
            val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
            val isDir = (o.intOrNull("isdir") ?: 0) == 1
            val name = o.strOrNull("server_filename") ?: continue

            if (isDir) {
                o.strOrNull("path")?.let { folders += it }
            } else {
                return FileEntry(
                    name = name,
                    size = o.longOrNull("size") ?: 0L,
                    // dlink 可能不存在（需要登录/转存）
                    dlink = o.strOrNull("dlink") ?: "",
                )
            }
        }

        for (f in folders) {
            val found = listFirstFile(c, uk, shareId, cookie, f, depth + 1)
            if (found != null) return found
        }
        return null
    }

    /**
     * 把百度 errno 翻译成人话。
     *
     * 文档 §6.6 给了完整对照表。这一步很重要 ——
     * 用户看到"提取码错误"会去改提取码，看到"访问频繁"会等一会儿，
     * 而如果统一显示"解析失败"，他只能放弃。
     */
    private fun baiduErrorText(errno: Int): String = when (errno) {
        -9, -12, 115 -> "提取码错误"
        -62 -> "访问太频繁，百度要求输入验证码。等几分钟再试"
        2 -> "分享不存在"
        9 -> "分享已过期"
        105 -> "分享已取消"
        112, 113 -> "分享已被删除或屏蔽"
        118 -> "需要登录百度账号，或先把文件转存到自己网盘"
        else -> "百度网盘返回错误（errno=$errno）"
    }

    // ============================================================

    private fun client() = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = true,
    )

    /**
     * 抓一个百度页面/接口的文本。
     *
     * ## 为什么必须检查状态码
     * 旧实现只 `it.readJson()` 就返回 —— 403（风控拦截）、404（分享不存在）、
     * 302 后的登录页都被当成正常 HTML 交给正则去抠 `shareid`/`uk`。
     * 抠不到就报"不是有效的分享链接"，把"被风控拦了"说成"链接不对"，
     * 用户换三个链接都一样，永远不知道该去登录。
     */
    private fun fetch(c: OkHttpClient, url: String, cookie: String?): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Referer", REFERER)
            .apply { if (!cookie.isNullOrBlank()) header("Cookie", cookie) }
            .get()
            .build()
        return c.newCall(req).execute().use { resp ->
            val text = resp.readJson()
            if (resp.code == 403) {
                throw IOException("百度网盘拒绝了这次请求（HTTP 403，通常是风控）。等几分钟再试，或先在浏览器里打开一次这个分享")
            }
            if (resp.code == 404) {
                throw IOException("百度网盘分享不存在（HTTP 404），链接可能已失效")
            }
            if (!resp.isSuccessful) {
                throw IOException("百度网盘 HTTP ${resp.code}")
            }
            text
        }
    }

    private fun matchOne(text: String, p: String): String? = runCatching {
        val m = Pattern.compile(p).matcher(text)
        if (m.find()) m.group(1) else null
    }.getOrNull()

    /**
     * 这个百度分享页是不是"要求输入提取码"的页面。
     *
     * ## 为什么不能只 `contains("verify")`
     * 见调用处的注释 —— 那个子串在**每一个**分享页里都存在（接口地址、
     * JS 函数名都带它），会让所有分享都被判成需要提取码。
     *
     * ## 判据
     * 只认 DOM 结构或明确文案，任一条命中即可：
     * 1. 文案「请输入提取码」/「请输入密码」（提取码页的标题）
     * 2. `<input ... id="accessCode"` 或 `id="accessCode"`（输入框本身）
     * 3. 表单提交到 `/share/verify`（`action="/share/verify"` 或 `url:"/share/verify"`）
     * 4. `verifyPageType` / `initAccessCode` 这类提取码页独有的 JS 变量
     *
     * 反例（必须**不**命中）：普通分享页里出现的 `/share/verify` 接口路径
     * 只以 `"/share/verify?` 的形式出现在通用 JS 里，不带 `action=` / `url:`，
     * 所以第 3 条要求带引号或 action 前缀。
     */
    private fun looksLikeBaiduPasswordPage(html: String): Boolean {
        if (html.isBlank()) return false
        return html.contains("请输入提取码") ||
            html.contains("请输入密码") ||
            html.contains("id=\"accessCode\"") ||
            html.contains("id='accessCode'") ||
            html.contains("verifyPageType") ||
            html.contains("initAccessCode") ||
            // 表单提交目标（必须是 action= 或 url: 形态，不是裸路径）
            Regex("""(?:action\s*=\s*["']?|url\s*:\s*["'])/share/verify""")
                .containsMatchIn(html)
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(k: String): Int? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()
}
