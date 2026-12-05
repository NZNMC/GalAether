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
 * 123 云盘纯本地解析 —— 完全匿名，不需要任何服务器。
 *
 * ## 依据
 * `网盘分享解析接口文档.md` §2。链路最短（3 个请求），接口最稳。
 *
 * ## 三步链路
 * 1. `POST /b/api/share/info` —— 校验提取码 + 拿分享信息
 * 2. `GET /b/api/share/get` —— 列目录，拿到 FileId
 * 3. `POST /b/api/share/download/info` —— 拿直链
 *
 * ## 两个必须注意的点
 * 1. **镜像域 cookie 不通用**（文档 §1.4）。123 有 123pan.com / 123684.com /
 *    123865.com / 123912.com 等多个域，接口路径都是 b/api 下的同一套。
 *    这里用独立的 client 且不共享 cookie，避免登录态错乱。
 * 2. **直链会 302 到 CDN，下载时必须带 `Referer: {base}/`**（文档 §2 ③）。
 */
object Pan123Resolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    /**
     * 123 云盘的分享域名。
     *
     * 123 为了规避风控注册了一串"看起来无关"的备用域，
     * 用户在资源站见到的 `123684.com` / `123865.com` / `123912.com`
     * 全都是它。这里全部登记，匹配交给 [NetdiskUrl.hostMatches]。
     */
    private val HOSTS = listOf(
        "www.123pan.com", "123pan.com", "123pan.cn", "www.123pan.cn",
        "www.123684.com", "123684.com",
        "www.123865.com", "123865.com",
        "www.123912.com", "123912.com",
        "www.123952.com", "123952.com",
    )

    /**
     * 去掉 `www.` 之后的"基础域名"集合 —— 给 [NetdiskUrl.hostMatches] 用。
     *
     * ## 为什么不能直接把 HOSTS 交给 hostMatches
     * `hostMatches` 的规则是 `host == suffix || host.endsWith(".$suffix")`。
     * 传 `www.123pan.com` 进去，则 `share.www.123pan.com` 才能命中，
     * 而 `123pan.com` 本身反而**不**命中。所以这里要传不带 `www.` 的形式。
     */
    private val SUFFIXES = HOSTS.map { it.removePrefix("www.") }.distinct()

    /**
     * 是不是 123 云盘分享链接。
     *
     * ## 旧实现的两个 bug
     * ```kotlin
     * HOSTS.any { u.contains(it) } || u.contains("123pan.com/s/")
     * ```
     * 1. **裸 contains**：`https://evil.io/?u=123pan.com` 会被认成 123，
     *    解析器随后把用户请求打到那个主机。
     * 2. **漏了 `123pan.cn`**：在 HOSTS 里有 `123pan.cn`，
     *    但 `1 23pan.cn` 这种中间被插空格的链接（从网页复制时常见）
     *    自然不会被认出来 —— 这不是 contains 的错，是没做规范化。
     *    现在统一走 host 匹配，规范化在 `NetdiskUrl.sanitize` 里做。
     */
    fun is123(url: String): Boolean = NetdiskUrl.matches(url, SUFFIXES)

    /**
     * 从分享链接提取 shareKey。
     *
     * 文档给的正则只列了 4 个域名，`123952.com` 和 `123pan.cn` 会漏。
     * 现在用域名集合拼正则，加新域时只改一处。
     */
    private fun shareKeyOf(url: String): String? {
        val hostAlt = SUFFIXES.joinToString("|") { Regex.escape(it) }
        val pattern = """(?:www\.)?(?:$hostAlt)/s/([A-Za-z0-9_-]+)"""
        return matchOne(url, pattern)
    }

    /**
     * 从分享链接推断该用哪个 API 主机。
     *
     * ## 为什么不能兜底到 `www.123pan.com`
     * 旧实现的主机名解析失败时兜底到 `www.123pan.com`。但那台主机
     * **根本不再提供 `/b/api/` 接口** —— 实测：
     *
     * ```
     * GET https://www.123pan.com/b/api/share/get?...
     *   → HTTP 404，响应体是一整页 HTML（前端 SPA 的 404 页）
     * GET https://api.123pan.com/b/api/share/get?...
     *   → HTTP 200，但同样是 HTML（那是网页站点，不是 API）
     * GET https://www.123684.com/b/api/share/get?...
     *   → HTTP 200 {"code":400,"message":"ShareKey格式异常","data":null}   ← 真 API
     * ```
     *
     * 所以兜底到 `www.123pan.com` 等于必然解析失败，而且失败得很隐蔽：
     * HTML 会被 `JsonParser` 拒掉，用户看到的是一句"接口无响应"。
     *
     * 现在兜底到**实测能用**的镜像 `www.123684.com`（123 的官方备域名）。
     */
    private fun baseOf(url: String): String {
        val host = url.removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore(':')
        // 只接受自己列出的那几个分享域名，其余（含空）一律走可用镜像
        val h = HOSTS.firstOrNull { it.equals(host, ignoreCase = true) }
            ?: "www.123684.com"
        return "https://$h"
    }

    private fun client() = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = false,   // 直链要自己拿，不要跟随
    )

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val key = shareKeyOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的 123 云盘分享链接"))

            val base = baseOf(shareUrl)
            val c = client()
            val pwd = password.orEmpty()

            // ---- ① 校验提取码 + 拿分享信息 ----
            //
            // 旧代码是 `runCatching { shareInfo(...) }.getOrNull() ?: "接口无响应"`
            // —— 把**所有**异常（HTTP 错误、JSON 解析失败、网络超时、
            // 甚至协程取消）统统盖成同一句"123 云盘接口无响应"。
            // 结果用户无论如何都只看到这一句，分不清是断网、被限流还是
            // 接口变了；`canServiceHelp` 也没法据此判断该不该走服务端。
            //
            // 现在把原始异常保留在 message 里（`IOException(friendly, cause)`），
            // 日志里能查到真正的原因。
            val info = try {
                shareInfo(c, base, key, pwd)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext Result.failure(
                    IOException("123 云盘接口请求失败：${e.message ?: e::class.java.simpleName}", e)
                )
            }

            val infoCode = info.intOrNull("code") ?: -1
            if (infoCode != 0 && infoCode != 200) {
                val msg = info.strOrNull("message") ?: ""
                // 文档：5113 或 401 或 message 含「密」→ 提取码错误
                if (infoCode == 5113 || infoCode == 401 || msg.contains("密")) {
                    return@withContext Result.failure(
                        if (pwd.isBlank()) IOException("这个分享需要提取码")
                        else IOException("提取码不对")
                    )
                }
                return@withContext Result.failure(IOException("123 云盘：$msg（code=$infoCode）"))
            }

            val infoData = info.getAsJsonObject("data")

            // data.HasPwd == true 且没传 pwd → 需要提取码
            if (infoData?.boolOrNull("HasPwd") == true && pwd.isBlank()) {
                return@withContext Result.failure(IOException("这个分享需要提取码"))
            }

            // ---- ② 列目录，找到第一个文件 ----
            val file = listFirstFile(c, base, key, pwd)
                ?: return@withContext Result.failure(IOException("分享里没有可下载的文件"))

            // ---- ③ 取直链 ----
            val dl = downloadUrl(c, base, key, pwd, file.id)
                ?: return@withContext Result.failure(IOException("123 云盘没有返回直链"))

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = dl,
                    fileName = file.name,
                    sizeBytes = file.size,
                    // 直链会 302 到 CDN，下载时必须带这个
                    referer = "$base/",
                    userAgent = UA,
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================
    // 三个接口
    // ============================================================

    private fun shareInfo(c: OkHttpClient, base: String, key: String, pwd: String): JsonObject {
        val body = """{"shareKey":"$key","sharePwd":"$pwd"}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$base/b/api/share/info")
            .header("User-Agent", UA)
            .header("Referer", "$base/s/$key")
            .header("Origin", base)
            .post(body)
            .build()
        return callJson(c, req)
    }

    /** 文件项 */
    private data class FileEntry(val id: String, val name: String, val size: Long)

    /**
     * 列目录，递归找第一个真实文件。
     *
     * `Type == 1` 是目录，用它的 `FileId` 作为 `ParentFileId` 递归。
     * 递归深度限 8 层（文档 §10 第 9 条：防止 OOM）。
     */
    private fun listFirstFile(
        c: OkHttpClient,
        base: String,
        key: String,
        pwd: String,
        parentId: String = "0",
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val url = buildString {
            append("$base/b/api/share/get")
            append("?limit=100&next=0&orderBy=file_name&orderDirection=asc")
            append("&shareKey=").append(enc(key))
            if (pwd.isNotBlank()) append("&SharePwd=").append(enc(pwd))
            append("&ParentFileId=").append(parentId)
            append("&Page=1&event=homeListFile&oderDirection=asc")
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", "$base/s/$key")
            .get()
            .build()

        // 这里不能把异常吞成 null —— 目录列表失败和"分享里没有文件"
        // 是两种完全不同的情况，后者会让用户以为资源是空的。
        // 顶层（depth == 0）直接让异常冒上去，由 resolve() 分类报错；
        // 递归层继续用 null 表示"这层没找到"。
        val json = try {
            callJson(c, req)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (depth == 0) throw e
            return null
        }
        val list = runCatching {
            json.getAsJsonObject("data")?.getAsJsonArray("InfoList")
        }.getOrNull() ?: return null

        val folders = mutableListOf<String>()

        for (el in list) {
            val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
            val type = o.intOrNull("Type") ?: 0
            val id = o.strOrNull("FileId") ?: continue
            val name = o.strOrNull("FileName") ?: continue

            if (type == 1) {
                folders += id
            } else {
                // 第一个文件就是它。galgame 分享通常只有一个压缩包
                return FileEntry(id, name, o.longOrNull("Size") ?: 0L)
            }
        }

        // 没有文件就往下钻第一个目录
        for (fid in folders) {
            val found = listFirstFile(c, base, key, pwd, fid, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun downloadUrl(
        c: OkHttpClient,
        base: String,
        key: String,
        pwd: String,
        fileId: String,
    ): String? {
        val body = """{"shareKey":"$key","fileId":"$fileId","sharePwd":"$pwd","event":"homeDownloadFile"}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$base/b/api/share/download/info")
            .header("User-Agent", UA)
            .header("Referer", "$base/s/$key")
            .header("Origin", base)
            .post(body)
            .build()

        val json = runCatching { callJson(c, req) }.getOrNull() ?: return null
        val data = runCatching { json.getAsJsonObject("data") }.getOrNull() ?: return null
        // 字段名兼容：DownloadUrl 或 downloadUrl
        return data.strOrNull("DownloadUrl") ?: data.strOrNull("downloadUrl")
    }

    // ============================================================
    // 工具
    // ============================================================

    /**
     * 发请求并解析 JSON。
     *
     * ## 顺序很重要：先看状态码，再解析
     * 旧实现是 `readJson()` **先**跑，然后才检查 `resp.code`。
     * 429/5xx 时响应体通常是**HTML** 拦截页 → `JsonParser.parseString`
     * 先抛 `JsonSyntaxException`，于是 `429` 那个分支**永远走不到**，
     * 用户看到的是"Expected BEGIN_OBJECT but was STRING"这种天书。
     *
     * 现在状态码优先，解析失败也只会在"确实是 2xx 但内容不是 JSON"时发生，
     * 那种情况单独给一句能看懂的话。
     */
    private fun callJson(c: OkHttpClient, req: Request): JsonObject {
        c.newCall(req).execute().use { resp ->
            val body = resp.readJson()
            if (resp.code == 429) throw IOException("123 云盘限流，稍后再试")
            if (resp.code == 401 || resp.code == 403) {
                throw IOException("123 云盘拒绝访问（HTTP ${resp.code}）")
            }
            if (!resp.isSuccessful) throw IOException("123 云盘 HTTP ${resp.code}")
            if (body.isBlank()) throw IOException("123 云盘返回了空响应")
            return runCatching { JsonParser.parseString(body).asJsonObject }.getOrElse {
                throw IOException("123 云盘返回了非 JSON 响应（可能是维护页或被拦截）")
            }
        }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private fun matchOne(text: String, p: String): String? = runCatching {
        val m = Pattern.compile(p).matcher(text)
        if (m.find()) m.group(1) else null
    }.getOrNull()

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(k: String): Int? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()

    private fun JsonObject.boolOrNull(k: String): Boolean? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asBoolean }.getOrNull()
}
