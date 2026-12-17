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
    private val itemRegex = Regex(
        """\{\\"id\\":\\"([^\\]+)\\",\\"info\\":\{\\"file_path\\":\\"([^\\]+)\\",\\"upload_timestamp\\":(\d+),\\"file_size\\":(\d+)\}\}"""
    )

    /**
     * 对 shinnku.com 的请求节流（每秒最多 1 次）。
     *
     * 这个站是个人维护的资源索引，搜索页是服务端渲染的整页 HTML ——
     * 一次搜索就是一次完整的页面渲染开销。连发几次就可能给它造成
     * 可感知的负担。详见 [ThirdPartyThrottle] 的类注释。
     */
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
            val body = resp.readJson()
            // SearchGal 上游已经切换到解析 HTML 链接：当前真红页面不再稳定地
            // 内嵌旧版 \"file_path\" JSON。先按站点实际返回的 /files/shinnku/ 链接解析，
            // 再保留旧 JSON 解析作为兼容，避免新旧页面结构互相影响。
            val htmlFiles = Regex(
                """<a\b[^>]*href=["'](/files/shinnku/[^"']+)[^>]*>""",
                RegexOption.IGNORE_CASE,
            ).findAll(body).mapNotNull { m ->
                val encoded = m.groupValues[1].substringAfter("/files/shinnku/")
                val path = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
                    ?: return@mapNotNull null
                path.takeIf { it.isNotBlank() }?.let { ShinnkuFile(filePath = it) }
            }.toList()
            if (htmlFiles.isNotEmpty()) {
                htmlFiles.distinctBy { it.filePath }
            } else {
                itemRegex.findAll(body).map { m ->
                    ShinnkuFile(
                        filePath = decodeEscapes(m.groupValues[1]),
                        uploadTimestamp = m.groupValues[3].toLongOrNull() ?: 0,
                        fileSize = m.groupValues[4].toLongOrNull() ?: 0,
                    )
                }.toList()
            }
        }
    }

    /** 还原 HTML 中的转义序列(\uXXXX、\"、\\) */
    private fun decodeEscapes(s: String): String = s
        .replace(Regex("""\\u([0-9a-fA-F]{4})""")) { m ->
            m.groupValues[1].toInt(16).toChar().toString()
        }
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}
