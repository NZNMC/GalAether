package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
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
import java.util.concurrent.TimeUnit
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

    private val HOSTS = listOf(
        "www.123pan.com", "123pan.cn", "www.123684.com",
        "www.123865.com", "www.123912.com",
    )

    fun is123(url: String): Boolean {
        val u = url.lowercase()
        return HOSTS.any { u.contains(it) } || u.contains("123pan.com/s/")
    }

    /**
     * 从分享链接提取 shareKey。
     *
     * 文档给的正则：
     * `(?:www\.)?(?:123pan\.(?:com|cn)|123684\.com|123865\.com|123912\.com)/s/([A-Za-z0-9_-]+)`
     */
    private fun shareKeyOf(url: String): String? = matchOne(
        url,
        """(?:www\.)?(?:123pan\.(?:com|cn)|123684\.com|123865\.com|123912\.com)/s/([A-Za-z0-9_-]+)"""
    )

    private fun baseOf(url: String): String {
        val host = url.removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore(':')
        val h = if (host.isBlank() || !host.contains("123")) "www.123pan.com" else host
        return "https://$h"
    }

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)   // 直链要自己拿，不要跟随
        .also { NetConfig.apply(it) }
        .build()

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
            val info = runCatching { shareInfo(c, base, key, pwd) }.getOrNull()
                ?: return@withContext Result.failure(IOException("123 云盘接口无响应"))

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

        val json = runCatching { callJson(c, req) }.getOrNull() ?: return null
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

    private fun callJson(c: OkHttpClient, req: Request): JsonObject {
        c.newCall(req).execute().use { resp ->
            val body = resp.readJson()
            if (resp.code == 429) throw IOException("123 云盘限流，稍后再试")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return JsonParser.parseString(body).asJsonObject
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
