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
 * 阿里云盘纯本地解析 —— 完全匿名，不需要任何服务器。
 *
 * ## 依据
 * `网盘分享解析接口文档.md` §3。
 *
 * ## 三步链路
 * 1. `POST /adrive/v3/share_link/get_share_by_anonymous` —— 匿名拿 share_token
 * 2. `POST /adrive/v3/file/list` —— 列目录
 * 3. `POST /v2/file/get_share_link_download_url` —— 取直链
 *
 * ## 两个必须注意的点
 * 1. **限流很敏感**（文档 §3 末尾）："匿名接口很敏感，每次调用间隔 ≥ 350ms"。
 *    所以三个请求之间加了 delay(350)。这不是保守 —— 不加会 429 然后封几分钟。
 * 2. **直链只有 15 分钟有效期**：所以不能缓存，也不能存起来隔天用。
 *    下载时必须带 `Referer: https://www.aliyundrive.com/`。
 */
object AliyunResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    private const val REFERER = "https://www.aliyundrive.com/"
    private const val API = "https://api.aliyundrive.com"

    /** 文档：每次调用间隔 ≥ 350ms */
    private const val THROTTLE_MS = 360L

    fun isAliyun(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("aliyundrive.com/s/") || u.contains("alipan.com/s/")
    }

    private fun shareIdOf(url: String): String? = runCatching {
        val m = Pattern.compile("""(?:aliyundrive|alipan)\.com/s/([A-Za-z0-9_-]+)""").matcher(url)
        if (m.find()) m.group(1) else null
    }.getOrNull()

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .also { NetConfig.apply(it) }
        .build()

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val shareId = shareIdOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的阿里云盘分享链接"))

            val c = client()

            // ---- ① 匿名拿 share_token ----
            val tokenJson = callJson(
                c,
                "$API/adrive/v3/share_link/get_share_by_anonymous",
                """{"share_id":"$shareId"}""",
                extraHeaders = mapOf("x-canary" to "client=web"),
            ) ?: return@withContext Result.failure(IOException("阿里云盘接口无响应"))

            val shareToken = tokenJson.strOrNull("share_token")
                ?: return@withContext Result.failure(
                    IOException("拿不到 share_token，分享可能已失效或需要提取码")
                )

            // 文档要求：间隔 ≥ 350ms
            delay(THROTTLE_MS)

            // ---- ② 列目录，找第一个文件 ----
            val rootId = tokenJson.getAsJsonArray("file_ids")
                ?.firstOrNull()?.takeIf { !it.isJsonNull }?.asString ?: "root"

            val file = listFirstFile(c, shareId, shareToken, rootId)
                ?: return@withContext Result.failure(IOException("分享里没有可下载的文件"))

            delay(THROTTLE_MS)

            // ---- ③ 取直链 ----
            val url = getDownloadUrl(c, shareId, shareToken, file.id)
                ?: return@withContext Result.failure(IOException("阿里云盘没有返回直链"))

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = url,
                    fileName = file.name,
                    sizeBytes = file.size,
                    // 直链有效期约 15 分钟，且必须带这个 Referer
                    referer = REFERER,
                    userAgent = UA,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================
    // 接口
    // ============================================================

    private data class FileEntry(val id: String, val name: String, val size: Long)

    private fun listFirstFile(
        c: OkHttpClient,
        shareId: String,
        shareToken: String,
        parentId: String,
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val body = """{"share_id":"$shareId","parent_file_id":"$parentId","limit":100,"order_by":"name","order_direction":"ASC"}"""
        val json = runCatching {
            callJson(
                c, "$API/adrive/v3/file/list", body,
                extraHeaders = mapOf(
                    "x-share-token" to shareToken,
                    "x-canary" to "client=web",
                ),
            )
        }.getOrNull() ?: return null

        val items = runCatching { json.getAsJsonArray("items") }.getOrNull() ?: return null
        val folders = mutableListOf<String>()

        for (el in items) {
            val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
            val type = o.strOrNull("type")
            val id = o.strOrNull("file_id") ?: continue
            val name = o.strOrNull("name") ?: continue

            if (type == "folder") {
                folders += id
            } else {
                return FileEntry(id, name, o.longOrNull("size") ?: 0L)
            }
        }

        for (fid in folders) {
            Thread.sleep(THROTTLE_MS)
            val found = listFirstFile(c, shareId, shareToken, fid, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun getDownloadUrl(
        c: OkHttpClient,
        shareId: String,
        shareToken: String,
        fileId: String,
    ): String? {
        val body = """{"share_id":"$shareId","file_id":"$fileId","expire_sec":14400}"""
        val json = runCatching {
            callJson(
                c, "$API/v2/file/get_share_link_download_url", body,
                extraHeaders = mapOf(
                    "x-share-token" to shareToken,
                    "x-canary" to "client=web",
                ),
            )
        }.getOrNull() ?: return null
        return json.strOrNull("url")
    }

    // ============================================================
    // 工具
    // ============================================================

    private fun callJson(
        c: OkHttpClient,
        url: String,
        jsonBody: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JsonObject? {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .header("Origin", API)
            .header("Content-Type", "application/json")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
        extraHeaders.forEach { (k, v) -> b.header(k, v) }

        c.newCall(b.build()).execute().use { resp ->
            val text = resp.readJson()
            if (resp.code == 429) throw IOException("阿里云盘限流，稍后再试")
            if (resp.code == 401 || resp.code == 403) {
                throw IOException("阿里云盘拒绝访问（HTTP ${resp.code}）。可能需要登录")
            }
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${text.take(120)}")
            return runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
        }
    }

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()
}
