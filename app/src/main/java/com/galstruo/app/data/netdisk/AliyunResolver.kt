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

    /**
     * 是不是阿里云盘分享链接。
     *
     * ## 必须覆盖的域名（阿里 2023 年从 aliyundrive 改名 alipan）
     * - `www.aliyundrive.com/s/<id>`   — 老域名，存量资源最多
     * - `www.alipan.com/s/<id>`        — 新域名
     * - `alipan.com/s/<id>`            — 不带 www
     * - `www.alipan.com/s/<id>?pwd=x`  — 带提取码
     *
     * ## 旧实现的两个 bug
     * ```kotlin
     * u.contains("aliyundrive.com/s/") || u.contains("alipan.com/s/")
     * ```
     * 1. **要求必须带 `/s/`**：阿里还有 `/drive/file/resource/xxx` 这种
     *    "资源库"分享形态（不含 `/s/`），被判成未知网盘。
     * 2. **裸 contains 会误判**：`evil.io/?u=alipan.com/s/x` 也算。
     *
     * 现在识别只按 host 判，路径结构交给 [shareIdOf]。
     */
    fun isAliyun(url: String): Boolean =
        NetdiskUrl.matches(url, listOf("aliyundrive.com", "alipan.com"))

    /**
     * 取 share_id。
     *
     * 覆盖 `/s/<id>`、`/drive/file/resource/<id>`，以及把 share_id
     * 放在查询参数里的形态（`?share_id=xxx`）。
     */
    private fun shareIdOf(url: String): String? {
        runCatching {
            val m = Pattern.compile(
                """(?:aliyundrive|alipan)\.com/(?:s|drive/file/resource)/([A-Za-z0-9_-]+)"""
            ).matcher(url)
            if (m.find()) return m.group(1)
        }
        runCatching {
            val m = Pattern.compile("""[?&]share_id=([A-Za-z0-9_-]+)""").matcher(url)
            if (m.find()) return m.group(1)
        }
        return null
    }

    private fun client() = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = false,
    )

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val shareId = shareIdOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的阿里云盘分享链接"))

            val c = client()

            // ---- ① 匿名拿 share_token ----
            //
            // ## 提取码在这里就要带上
            // 旧代码把 `password` 参数**整个忽略**了：签名收下了，从头到尾没用过。
            // 有提取码的分享于是必然失败，而且失败得莫名其妙 ——
            // 用户明明填了提取码，却still 拿不到 share_token。
            //
            // `get_share_by_anonymous` 的请求体接受 `share_pwd`，
            // 带上它服务端才会对有码分享返回 share_token。
            val tokenBody = buildString {
                append("""{"share_id":"""").append(esc(shareId)).append(""""""")
                if (!password.isNullOrBlank()) {
                    append(""","share_pwd":"""").append(esc(password)).append(""""""")
                }
                append("}")
            }
            val tokenJson = callJson(
                c,
                "$API/adrive/v3/share_link/get_share_by_anonymous",
                tokenBody,
                extraHeaders = mapOf("x-canary" to "client=web"),
            ) ?: return@withContext Result.failure(IOException("阿里云盘接口无响应"))

            val shareToken = tokenJson.strOrNull("share_token")
                ?: return@withContext Result.failure(
                    // 拿不到 token 的两种情况必须分开说，否则用户不知道该补什么
                    if (password.isNullOrBlank())
                        IOException("拿不到分享凭证。这个分享可能设了提取码（请在资源页填提取码），或者已经失效")
                    else
                        IOException("提取码不对，或者这个分享已经失效")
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

    private suspend fun listFirstFile(
        c: OkHttpClient,
        shareId: String,
        shareToken: String,
        parentId: String,
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val body = """{"share_id":"$shareId","parent_file_id":"$parentId","limit":100,"order_by":"name","order_direction":"ASC"}"""
        // 注意：这里**不能**把异常吞成 null。目录列表失败和"分享里没有文件"
        // 是两种完全不同的情况；旧代码用 runCatching{}.getOrNull() 把前者
        // 也说成后者，用户会以为资源是空的。
        val json = if (depth == 0) {
            callJson(
                c, "$API/adrive/v3/file/list", body,
                extraHeaders = mapOf(
                    "x-share-token" to shareToken,
                    "x-canary" to "client=web",
                ),
            ) ?: return null
        } else {
            runCatching {
                callJson(
                    c, "$API/adrive/v3/file/list", body,
                    extraHeaders = mapOf(
                        "x-share-token" to shareToken,
                        "x-canary" to "client=web",
                    ),
                )
            }.getOrNull() ?: return null
        }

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
            // ⚠ 这里原来是 `Thread.sleep(THROTTLE_MS)` —— 阻塞了 IO dispatcher
            // 的线程。`listFirstFile` 是 suspend 函数、跑在 Dispatchers.IO 上，
            // 用 Thread.sleep 会占死一个线程。深目录（最多 8 层）时可能连续
            // 阻塞数秒，把整个协程池的线程都吃掉。
            delay(THROTTLE_MS)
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

    /** JSON 字符串转义（shareId / 提取码都可能含特殊字符） */
    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}
