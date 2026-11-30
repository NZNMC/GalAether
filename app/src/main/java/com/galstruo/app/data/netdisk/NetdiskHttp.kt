package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 网盘解析器共用的 HTTP 底座。
 *
 * ## 为什么要有这个
 * 9 个解析器原先各自 `OkHttpClient.Builder().build()`，每个实例都带
 * **自己的连接池和线程池**：
 * - 连接池默认 5 个空闲连接 / 5 分钟 —— 每个解析器各占一份，互相不复用
 * - 资源空闲 60 秒后线程池整体回收，下次解析又要重新起线程
 *
 * 实际影响是：连续解析同一网盘的多条资源时，**每个请求都要重新 TCP 握手 +
 * TLS 握手**（网盘 API 全是 HTTPS）。在移动网络上这是几百毫秒到一秒的浪费，
 * 而且握手失败率显著高于复用连接。
 *
 * 现在所有解析器从同一个 [base] 派生：`base.newBuilder()…build()`。
 * OkHttp 的 `newBuilder()` 会**共享** connectionPool / dispatcher /
 * routeDatabase，所以连接能跨解析器、跨请求复用；
 * 各解析器仍然可以自由覆盖自己的超时和 `followRedirects`。
 *
 * ## 为什么每个解析器的超时不能统一
 * 它们不只是在"读一个网页"：
 * - 蓝奏要 POST 密码、跟随 iframe 跳转 → 需要 `followRedirects(false)` 自己判
 * - 百度要跟 302 到登录页 → `followRedirects(true)`
 * - 阿里/123 是纯 JSON API → 可以短一点
 *
 * 所以底座只固定**共用的部分**（连接池 + 全局超时兜底），
 * 差异化配置留在各自的 [base] 派生里。
 */
object NetdiskHttp {

    /**
     * 共享连接池。
     *
     * 比默认的 5 个大一些：用户可能同时在解析多条资源（合集一键下载），
     * 网盘 API 又会并发到不同子域（api / cdn / 分享页），
     * 5 个连接容易被挤掉，导致刚建好的连接被判空闲回收。
     */
    private val pool = ConnectionPool(
        maxIdleConnections = 16,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES,
    )

    /**
     * 共享的 OkHttpClient 底座。
     *
     * **不要直接用它发请求** —— 用 [newClient] 派生一个，
     * 这样各解析器的超时/重定向策略保持独立，但连接池共享。
     */
    val base: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(pool)
        // 兜底超时：派生方按需覆盖
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .also { NetConfig.apply(it) }
        .build()

    /**
     * 派生一个解析器专用 client。
     *
     * 注意：**代理配置只在这里读一次**。`NetConfig` 改了之后，
     * 已经派生的 client 不会自动更新 —— 所以调用方应该在
     * `NetConfig.version` 变化时重新派生（各解析器每次解析都新建，
     * 天然满足这一点）。
     */
    fun newClient(
        connectSeconds: Long = 12,
        readSeconds: Long = 25,
        followRedirects: Boolean = true,
        interceptor: okhttp3.Interceptor? = null,
    ): OkHttpClient {
        val b = base.newBuilder()
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .followRedirects(followRedirects)
        // 注意：拦截器是**每个 client 独有**的（它闭包捕获了当次登录的 Cookie），
        // 不能提到 [base] 上 —— 否则 A 账号的 Cookie 会泄漏给下一次解析。
        if (interceptor != null) b.addInterceptor(interceptor)
        return b.build()
    }
}
