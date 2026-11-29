package com.galstruo.app.data.netdisk

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.readJson

/**
 * 解析服务连通性检测。
 *
 * ## 为什么需要这个
 * 用户填了自建解析服务地址之后，**没有任何反馈**说明它到底通不通。
 * 等到真正点下载时才发现失败，那时候已经分不清是
 * "地址填错了" / "服务没启动" / "网盘链接失效" / "提取码不对"。
 *
 * 这个检测用一个**已知的公开分享链接**去探活，把问题定位到
 * "服务通不通"这一层，和后面的"这条链接能不能解析"分开。
 *
 * ## 为什么不用健康检查端点
 * NFD 没有稳定的 `/health` 之类的端点（版本间会变）。
 * 但它的 `/json/parser` 一定会存在 —— 那是核心功能。
 * 所以直接打它，用"有没有返回 JSON 结构"来判断服务是否活着，
 * **不判断解析结果是否成功**（那取决于链接本身）。
 */
object NetdiskProbe {

    /**
     * 探测用的分享链接。
     *
     * 用蓝奏云的公开示例 —— 它是最常见的类型，而且不需要登录态。
     * **不保证这个链接一直有效** —— 所以我们不要求解析成功，
     * 只要求服务返回了"像样的响应"（HTTP 200 且有 JSON 结构）。
     */
    private const val PROBE_URL = "https://wwi.lanzoup.com/b00vbmf4d"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    /** 探测结果 */
    sealed interface Result {
        /** 服务活着 */
        data class Ok(val latencyMs: Long, val host: String) : Result

        /** 服务能连上但返回错误 —— 通常是版本不对或需要认证 */
        data class ServiceError(val httpCode: Int, val host: String, val hint: String) : Result

        /** 连不上 */
        data class Unreachable(val host: String, val reason: String) : Result
    }

    /**
     * 探测指定地址。传 null 则探测当前生效的地址（自建优先，否则公共）。
     */
    suspend fun probe(host: String? = null): Result = withContext(Dispatchers.IO) {
        val target = host?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: NetdiskResolver.customHost?.trim()?.trimEnd('/')
            ?: NetdiskResolver.publicHost()

        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(false)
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

                when {
                    // 200 + 看起来是 JSON → 服务活着
                    resp.isSuccessful && (body.trimStart().startsWith("{") ||
                        body.trimStart().startsWith("[")) -> {
                        Result.Ok(ms, target)
                    }
                    // 200 但不是 JSON → 多半填成了网页地址
                    resp.isSuccessful -> Result.ServiceError(
                        resp.code, target,
                        "这个地址返回的是网页而不是 JSON。确认填的是 NFD 服务地址（通常带端口 6400），不是它的网页界面"
                    )
                    // 401/403 → 需要认证
                    resp.code == 401 || resp.code == 403 -> Result.ServiceError(
                        resp.code, target,
                        "服务要求认证。检查服务端是否开启了 auth 配置"
                    )
                    // 404 → 路径不对
                    resp.code == 404 -> Result.ServiceError(
                        resp.code, target,
                        "找不到 /json/parser 接口。确认是 netdisk-fast-download 服务，且版本 >= 0.1.8"
                    )
                    // 5xx → 服务在跑但内部出错
                    resp.code >= 500 -> Result.ServiceError(
                        resp.code, target,
                        "服务内部错误（HTTP ${resp.code}）。服务在运行但解析失败，可能是它的网盘解析器需要更新"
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
