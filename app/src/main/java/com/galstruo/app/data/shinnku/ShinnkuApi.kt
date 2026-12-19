package com.galstruo.app.data.shinnku

import com.galstruo.app.data.network.NetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.readJson
import com.galstruo.app.core.ThirdPartyThrottle

/**
 * 真红小站(shinnku.com)资源搜索。
 * 站点搜索页由服务端渲染,结果以转义 JSON 内嵌在 HTML 中,这里直接解析。
 */
object ShinnkuApi {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    /** 匹配内嵌的转义 JSON 结果:{\"id\":\"...\",\"info\":{\"file_path\":\"...\",...}} */
    private val throttle = ThirdPartyThrottle.forResourceSite("shinnku")

    /** 按关键词搜索资源文件(最多返回站点内嵌的 200 条) */
    suspend fun searchFiles(keyword: String): List<ShinnkuFile> = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(keyword, "UTF-8")
        throttle.acquire()
        val request = Request.Builder()
            .url("https://www.shinnku.com/search?q=$query")
            .header("User-Agent", UA)
            .build()
        currentClient().newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("真红小站访问失败: HTTP ${resp.code}")
            parseFiles(resp.readJson())
        }
    }

    internal fun parseFiles(body: String): List<ShinnkuFile> {
        val htmlFiles = Regex(
            """<a\b[^>]*\bhref\s*=\s*["'](?:https?://(?:www\.)?shinnku\.com)?(/files/shinnku/[^"'?#]+)["'?#]""",
            RegexOption.IGNORE_CASE,
        ).findAll(body).mapNotNull { m ->
            val encoded = m.groupValues[1].substringAfter("/files/shinnku/")
            val path = runCatching { URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8") }.getOrNull()
                ?: return@mapNotNull null
            path.takeIf { it.isNotBlank() }?.let { ShinnkuFile(filePath = it) }
        }.toList()
        // 同一页可能同时有链接和渲染数据，链接不一定列出所有文件。
        val json = body.replace("\\\"", "\"").replace("\\\\", "\\")
        val embedded = Regex("""\{[^{}]{0,2048}"file_path"\s*:[^{}]{0,4096}\}""")
            .findAll(json).mapNotNull { match ->
                runCatching {
                    val info = com.google.gson.JsonParser.parseString(match.value).asJsonObject
                    val path = info.get("file_path").asString.trimStart('/')
                    if (path.isBlank() || path.endsWith('/')) return@runCatching null
                    ShinnkuFile(filePath = path,
                        uploadTimestamp = info.get("upload_timestamp")?.asString?.toLongOrNull() ?: 0,
                        fileSize = info.get("file_size")?.asString?.toLongOrNull() ?: 0)
                }.getOrNull()
            }.toList()
        return (embedded + htmlFiles).distinctBy { it.filePath }
    }
}
