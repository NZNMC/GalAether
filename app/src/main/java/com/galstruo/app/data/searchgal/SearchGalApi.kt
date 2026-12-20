package com.galstruo.app.data.searchgal

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.ThirdPartyThrottle

/** 一个资源平台在 SearchGal 里的搜索结果 */
data class SearchGalPlatform(
    val name: String,
    /** 平台标识颜色名(red/lime/white…,来自接口 color 字段) */
    val color: String = "",
    val tags: List<String> = emptyList(),
    val items: List<SearchGalItem> = emptyList(),
)

/** 一条资源(发布页链接,不是直链,需打开网页查看) */
data class SearchGalItem(val name: String, val url: String)

/**
 * SearchGal 聚合搜索:一次同时搜索 27+ 个 Gal 资源站。
 * 接口:POST {服务器}/gal,表单字段 game,SSE 流式返回一行一个 JSON:
 *   {"total":N} → {"progress":{"completed":x,"total":N},"result":{平台结果}} → {"done":true}
 * 平台结果边搜边返回,可用回调实时显示;某台服务器失败会自动换下一台。
 */
object SearchGalApi {

    /** 公开接口服务器,按优先级排列(实测第一台可用) */
    /**
     * 搜索服务器列表，**按实测可用性排序**。
     *
     * ## 用户报的错误（2026-11 实测）
     * > 点击查找资源 点击网盘分类 点击查找资源 点击下载
     * > 报错 HTTP 500: {"code":500,"msg":"未提供API Key（请在请求头X-API-Key
     * > 或URL参数token中提供）",...}
     *
     * 对四台服务器实测（multipart POST /gal，body 里 game=Summer Pockets）：
     * ```
     * vercel.api.searchgal.top    → "Payment required"        ← 已转付费，402
     * cf.api.searchgal.top        → "<!DOCTYPE html>"         ← 返回 HTML 壳，不是 SSE
     * netlify.api.searchgal.top   → {"total":26}              ← 可用
     * gal.0721ciallo.top          → {"total":17}              ← 可用
     * ```
     *
     * 前三台里有两台坏了，而 `vercel` 原本排在**第一位** ——
     * 每次搜索第一枪就打在一个付费墙上。
     *
     * 虽然 [search] 的 try/catch 会换下一台，但有两个副作用：
     * 1. 白白浪费一次往返（用户感到"点了要等很久才出结果"）
     * 2. 某些部署下 `vercel` 的 402 响应体可能被当成 SSE 流去解析，
     *    解析出脏行 → 抛出的错误信息就是那段 JSON 里的 msg，
     *    用户看到的就是"未提供API Key"这种完全对不上号的提示
     *
     * ## 现在的顺序
     * 把两台实测可用的排前面，坏的后置（保留是为了它们哪天恢复）。
     */
    private val servers = listOf(
        "https://netlify.api.searchgal.top",
        "https://gal.0721ciallo.top",
        // ---- 以下两台当前不可用，保留作备份 ----
        // vercel: 2026-11 实测返回 402 Payment required（已转付费）
        // cf: 2026-11 实测返回 HTML 页面而非 SSE 流
        "https://vercel.api.searchgal.top",
        "https://cf.api.searchgal.top",
    )

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        // SearchGal 是 SSE，但正常一轮应在几十秒内结束；90 秒会让
        // 一个失效镜像把“更多站”卡很久，还会被别名重试放大。
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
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

    /**
     * 聚合搜索游戏资源,返回所有找到结果的平台。
     * @param game 游戏名(中文名效果最好)
     * @param onProgress 搜索进度回调(已完成平台数, 总平台数)
     * @param onPlatform 每搜完一个平台就回调一次(可边搜边显示)
     */
    suspend fun searchGal(
        game: String,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
        onPlatform: (SearchGalPlatform) -> Unit = {},
    ): List<SearchGalPlatform> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        val combined = linkedMapOf<String, SearchGalPlatform>()
        var completed = 0
        var partial = false
        for ((index, server) in servers.withIndex()) {
            if (index >= 2 && completed > 0) break
            currentCoroutineContext().ensureActive()
            var received = false
            try {
                searchOn(server, game, onProgress) { platform ->
                    received = true
                    val old = combined[platform.name]
                    val merged = platform.copy(items = (old?.items.orEmpty() + platform.items).distinctBy { it.url })
                    combined[platform.name] = merged
                    onPlatform(merged)
                }
                completed++
                if (received) partial = false
                if (received || completed >= 2) break
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (received) partial = true
                lastError = e
            }
        }
        // Partial results have already been delivered through onPlatform. Signal
        // an interrupted search so the UI can retain them and offer a retry.
        if (completed > 0 && !partial) return@withContext combined.values.toList()
        throw lastError ?: IOException("所有搜索服务器都不可用")
    }

    /**
     * 对 SearchGal 各镜像域名的请求节流（每秒最多 1 次）。
     *
     * 这个"服务"实际上是若干志愿者维护的镜像（netlify / cloudflare /
     * 自建域名）。它们之间虽然域名不同，但承担的是同一份工作 ——
     * 把它们当成一个整体来节流才符合本意。
     */
    private val throttle = ThirdPartyThrottle.forResourceSite("searchgal")

    internal fun streamPayload(line: String): String? {
        val text = line.trim().removePrefix("\uFEFF").removePrefix("data:").trim()
        if (text == "[DONE]") return """{"done":true}"""
        return text.takeIf { it.startsWith("{") }
    }

    private suspend fun searchOn(
        server: String,
        game: String,
        onProgress: (Int, Int) -> Unit,
        onPlatform: (SearchGalPlatform) -> Unit,
    ) {
        val body = MultipartBody.Builder()
            .setType("multipart/form-data".toMediaType())
            .addFormDataPart("game", game)
            .build()
        val request = Request.Builder()
            .url("$server/gal")
            .header("User-Agent", UA)
            .post(body)
            .build()
        // 每次真正发请求前都过一遍节流（含第一次和失败后的每一次重试）。
        // searchOn 声明成 suspend 就是为了这里能挂起等待间隔 ——
        // 用 Thread.sleep 会占住 IO 线程，是更差的做法。
        throttle.acquire()
        currentClient().newCall(request).execute().use { resp ->
            // ============================================================
            // ★ 非 2xx 一律跳过这一台（含 402 Payment required）
            // ============================================================
            //
            // 用户看到的那个报错：
            // > HTTP 500: {"code":500,"msg":"未提供API Key（请在请求头
            // > X-API-Key或URL参数token中提供）","success":false,...}
            //
            // 这段 JSON 不是标准 SSE 行，旧代码在
            // `if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")`
            // 之后会被抛到 search() 的 catch 里换下一台 —— 理论上不会显示给用户。
            //
            // 但如果服务器返回的是 **2xx 状态码 + 错误 JSON 体**
            // （有些网关会把后端错误包装成 200），就会走进下面按行解析的分支：
            //   - 那行 JSON 解析成功（是合法 JSON）
            //   - 没有 done / total / progress / result 字段
            //   - 于是被静默跳过，直到读不出行 → `throw IOException("搜索流中断")`
            //   - 最终 lastError 是"搜索流中断"，而界面上某个地方
            //     可能把服务端原文丢了回来
            //
            // 现在加两层防护：
            // 1. 状态码非 2xx → 明确记录原因（含 402 付费墙）
            // 2. 响应体看起来是错误 JSON（有 error/code/msg 但无 result）
            //    → 判定这台服务器不可用，立刻换下一台，不要把脏数据当结果
            if (!resp.isSuccessful) {
                throw IOException(
                    when (resp.code) {
                        402 -> "搜索服务器已转为付费（HTTP 402）"
                        401, 403 -> "搜索服务器需要鉴权（HTTP ${resp.code}）"
                        else -> "HTTP ${resp.code}"
                    }
                )
            }
            val contentType = resp.body?.contentType()?.toString().orEmpty()
            // SSE 流必须是 text/event-stream；如果是 text/html 说明打到了网页壳
            if (contentType.contains("text/html", ignoreCase = true)) {
                throw IOException("搜索服务器返回了网页而不是数据流")
            }
            val source = resp.body?.source() ?: throw IOException("空响应")
            var done = false
            source.use {
                while (!done) {
                    currentCoroutineContext().ensureActive()
                    val line = it.readUtf8Line() ?: break
                    val payload = streamPayload(line) ?: continue
                    val obj = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull() ?: continue
                    if (obj.has("error") || (obj.has("msg") && !obj.has("result") && !obj.has("done") && !obj.has("progress"))) {
                        throw IOException("搜索服务暂不可用")
                    }
                    done = obj.get("done")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
                    obj.get("total")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()?.let { onProgress(0, it) }
                    obj.get("progress")?.takeIf { it.isJsonObject }?.asJsonObject?.let { p ->
                        onProgress(p.get("completed")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull() ?: 0,
                            p.get("total")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull() ?: 0)
                    }
                    val result = obj.get("result") ?: continue
                    val rows = if (result.isJsonArray) result.asJsonArray.toList() else listOf(result)
                    rows.forEach { row ->
                        if (!row.isJsonObject) return@forEach
                        val r = row.asJsonObject
                        val items = r.get("items")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { el ->
                            if (!el.isJsonObject) return@mapNotNull null
                            val item = el.asJsonObject
                            val url = item.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                                ?: return@mapNotNull null
                            if (!url.startsWith("https://") && !url.startsWith("http://")) return@mapNotNull null
                            val name = (item.get("name") ?: item.get("title"))?.takeIf { it.isJsonPrimitive }?.asString
                            name?.takeIf { it.isNotBlank() }?.let { SearchGalItem(it, url) }
                        }.orEmpty()
                        if (items.isNotEmpty()) onPlatform(SearchGalPlatform(
                            name = r.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: "未知平台",
                            color = r.get("color")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                            tags = r.get("tags")?.takeIf { it.isJsonArray }?.asJsonArray
                                ?.mapNotNull { it.takeIf { it.isJsonPrimitive }?.asString }.orEmpty(),
                            items = items,
                        ))
                    }
                }
            }
            if (!done) throw IOException("搜索流中断")
        }
    }
}
