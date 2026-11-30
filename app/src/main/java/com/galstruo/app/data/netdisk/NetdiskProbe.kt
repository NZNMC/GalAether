package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.galstruo.app.core.readJson
import java.util.concurrent.TimeUnit

/**
 * 解析服务（netdisk-fast-download / NFD）连通性检测。
 *
 * ## 为什么需要这个
 * 用户填了自建解析服务地址之后，**没有任何反馈**说明它到底通不通。
 * 等到真正点下载时才发现失败，那时候已经分不清是
 * "地址填错了" / "服务没启动" / "网盘链接失效" / "提取码不对"。
 *
 * 这个检测把问题定位到"服务通不通"这一层，和"这条链接能不能解析"分开。
 *
 * ## 旧实现的致命问题：探针用的分享链接**已经失效**
 *
 * 旧代码拿一个固定的蓝奏云分享当探针：
 * ```
 * PROBE_URL = "https://wwi.lanzoup.com/b00vbmf4d"
 * ```
 * 实测这个分享**已被删除**（返回「文件不存在，或已删除」）。于是：
 *
 * - 用户自建的服务**完全正常**，也会因为 `解析异常` 被判成"服务内部错误"
 * - 用户看到"网络异常 / 服务内部错误"，去折腾自己的部署 —— **假报**
 *
 * 探针绝不能依赖任何一个具体的分享文件，那是别人的数据，随时会消失。
 *
 * ## 现在怎么探
 *
 * 直接打 `/json/parser` 但**故意给一个必然解析不了的 URL**，
 * 然后看响应**是不是 NFD 的标准信封**：
 * ```json
 * {"code":500,"msg":"...","success":false,"data":null,"timestamp":1796062236744}
 * ```
 * 关键点：**HTTP 状态是 500，但 body 是合法 JSON 信封**。
 * 这说明"服务活着、路由对、只是这条 URL 解析不了" —— 正好是我们要的信息。
 *
 * 它同时能区分出真正的问题：
 * - 连不上 → 服务没起 / 地址错
 * - 200 且是 HTML → 填成了网页地址，不是 API
 * - 有 JSON 但没有 `success`/`code` 字段 → 不是 NFD
 * - 要 API Key（`189.qaiu.top` 现在就是）→ 从 msg 里认出来
 */
object NetdiskProbe {

    /**
     * 探测用的**故意无效**的 URL。
     *
     * 用保留域名 `.invalid`（RFC 2606，永不存在），保证任何实现都无法解析成功，
     * 于是"解析失败"本身成为服务存活的证据 —— 不再依赖任何真实分享文件。
     */
    private const val PROBE_URL = "https://nfd-probe.invalid/share"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    /** 探测结果 */
    sealed interface Result {
        /** 服务活着 */
        data class Ok(val latencyMs: Long, val host: String) : Result

        /** 服务能连上但返回错误 —— 通常是版本不对、需要认证、或填错了地址 */
        data class ServiceError(val httpCode: Int, val host: String, val hint: String) : Result

        /** 连不上 */
        data class Unreachable(val host: String, val reason: String) : Result
    }

    /**
     * 探测指定地址。传 null 则探测当前生效的地址
     * （自建优先；**没有公共实例可退了**，见 [NetdiskResolver.hasService]）。
     */
    suspend fun probe(host: String? = null): Result = withContext(Dispatchers.IO) {
        val target = host?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: NetdiskResolver.customHost?.trim()?.trimEnd('/')

        if (target.isNullOrBlank()) {
            return@withContext Result.Unreachable(
                "",
                "还没有填解析服务地址。公共实例已全部失效，需要自建（见设置页说明）",
            )
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(false)
            // 探测也必须走用户配的代理 —— 否则在只有代理能出网的环境里，
            // 设置页的"测试连接"永远显示失败，而实际下载是通的
            .also { NetConfig.apply(it) }
            .build()

        val url = "$target/json/parser?url=" + android.net.Uri.encode(PROBE_URL)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .get()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(req).execute().use { resp ->
                val ms = System.currentTimeMillis() - start
                val body = resp.readJson()
                val trimmed = body.trimStart()

                val looksJson = trimmed.startsWith("{") || trimmed.startsWith("[")

                // NFD 的信封特征：有 success 字段（或 code+msg+data 三件套）
                val isNfdEnvelope = looksJson &&
                    (body.contains("\"success\"") ||
                        (body.contains("\"code\"") && body.contains("\"msg\"")))

                when {
                    // ---- 认出是 NFD 的信封 → 服务活着 ----
                    // 注意 HTTP 可能是 500（因为探针 URL 本来就解析不了），
                    // 这正是预期的：能返回信封就说明路由和业务逻辑都正常。
                    isNfdEnvelope -> {
                        // 但要排除"要 API Key"这种：服务活着但用不了
                        if (body.contains("API Key", ignoreCase = true) ||
                            body.contains("X-API-Key", ignoreCase = true) ||
                            body.contains("未提供API", ignoreCase = true)
                        ) {
                            Result.ServiceError(
                                resp.code, target,
                                "服务在运行，但要求 API Key。这个实例不接受匿名调用，换一个自建实例，" +
                                    "或在你的服务端开启匿名访问"
                            )
                        } else {
                            Result.Ok(ms, target)
                        }
                    }

                    // ---- 200 但是 HTML → 填成了网页地址 ----
                    resp.isSuccessful && !looksJson -> Result.ServiceError(
                        resp.code, target,
                        "这个地址返回的是网页而不是 JSON。确认填的是 NFD 服务地址（通常带端口 6400），不是它的网页界面"
                    )

                    // ---- 有 JSON 但不是 NFD 的结构 ----
                    looksJson -> Result.ServiceError(
                        resp.code, target,
                        "这个地址有响应，但返回的 JSON 不是 netdisk-fast-download 的格式。" +
                            "确认填的是 NFD 服务，而不是别的解析项目"
                    )

                    resp.code == 401 || resp.code == 403 -> Result.ServiceError(
                        resp.code, target,
                        "服务要求认证。检查服务端是否开启了 auth 配置"
                    )

                    resp.code == 404 -> Result.ServiceError(
                        resp.code, target,
                        "找不到 /json/parser 接口。确认是 netdisk-fast-download 服务，且版本 >= 0.1.8"
                    )

                    resp.code >= 500 -> Result.ServiceError(
                        resp.code, target,
                        "服务返回了 HTTP ${resp.code} 而且不是 JSON 信封。" +
                            "服务可能在运行但被网关/反代拦了，检查一下反代配置"
                    )

                    else -> Result.ServiceError(resp.code, target, "HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            val reason = when {
                e.message?.contains("Failed to connect", true) == true ->
                    "连不上。服务没启动，或地址/端口填错，或手机和服务不在同一网络"
                e.message?.contains("timeout", true) == true ->
                    "超时。服务无响应，或网络被拦截"
                e.message?.contains("UnknownHost", true) == true ->
                    "域名解析失败。检查地址拼写"
                else -> e.message ?: "未知错误"
            }
            Result.Unreachable(target, reason)
        }
    }
}
