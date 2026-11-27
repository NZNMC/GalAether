package com.galstruo.app.data.kungal

import android.content.Context
import android.webkit.CookieManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 鲲galgame 登录用户信息 */
data class KungalUser(
    val id: Long,
    val name: String,
    val avatar: String = "",
    /** 萌汁点数(官网积分,下载资源用) */
    val moemoepoint: Int = 0,
    /** 今日是否已签到 */
    val isCheckIn: Boolean = false,
)

/**
 * 鲲galgame 登录状态管理。
 * 登录方式:App 内置浏览器(WebView)打开 kungal.com,和平时在浏览器登录一模一样,
 * 登录成功后 WebView 会把会话 Cookie 存在系统 CookieManager 里(重启 App 也在)。
 *
 * 官网 2026-09 改版后旧接口 /api/user 退役,登录验证与用户信息有三个来源,按顺序:
 * 1. 官方接口(/api/user/session → /api/user 兜底);
 * 2. 登录网页的页面数据里直接读(登录时 WebView 提取);
 * 3. 本地暂存的上次登录信息(接口退役期间的兜底,重启也能显示)。
 */
object KungalAuth {

    private val _user = MutableStateFlow<KungalUser?>(null)

    /** 当前登录用户;null 表示未登录 */
    val user: StateFlow<KungalUser?> = _user

    /** 会话 Cookie(发给 kungal.com /api 接口用) */
    @Volatile
    private var cookies: String? = null

    @Volatile
    private var store: KungalUserStore? = null

    val isLoggedIn: Boolean get() = _user.value != null

    fun cookie(): String? = cookies

    /** 应用启动时调用:初始化本地暂存,并把上次登录的用户信息恢复到界面 */
    fun init(context: Context) {
        if (store != null) return
        val s = KungalUserStore(context.applicationContext)
        store = s
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { _user.value = s.load() }
        }
    }

    /**
     * 从 WebView 的 CookieManager 读取会话 Cookie,并用官方接口验证。
     *
     * **网络失败不等于登录过期**。旧实现在接口抛异常/超时时就把 cookie 置空,
     * 于是弱网环境下登录态反复"假掉线":界面显示已登录,但所有需要 cookie 的请求都失败。
     * 现在只有明确的"未授权"才清,其它错误保留现状。
     */
    suspend fun refresh() {
        val cookie = CookieManager.getInstance().getCookie("https://www.kungal.com")
            ?.takeIf { it.isNotBlank() }
        if (cookie == null) {
            // 没有 cookie:可能从未登录,也可能是用户清过浏览器数据
            cookies = null
            _user.value = store?.load()
            return
        }
        val apiUser = runCatching { KungalApi.currentUser(cookie) }
        if (apiUser.isFailure) {
            // 网络/服务异常:保留 cookie 与已缓存的用户信息,不做降级
            com.galstruo.app.core.AppLog.w("鲲galgame 会话验证失败,保留本地登录态", apiUser.exceptionOrNull())
            cookies = cookie
            if (_user.value == null) _user.value = store?.load()
            return
        }
        val user = apiUser.getOrNull()
        if (user != null) {
            cookies = cookie
            store?.save(user)
            _user.value = user
        } else {
            // 接口明确返回无用户 → 真的没登录/已过期
            cookies = null
            _user.value = null
        }
    }

    /** 登录网页里读到的用户信息(官网接口退役后的主要来源),保存并立即显示 */
    suspend fun applyUserFromPage(user: KungalUser) {
        _user.value = user
        cookies = CookieManager.getInstance().getCookie("https://www.kungal.com")
            ?.takeIf { it.isNotBlank() }
        store?.save(user)
    }

    /** 会话失效(接口明确返回未授权)时调用:cookie 与用户状态同步清掉 */
    fun expire() {
        cookies = null
        _user.value = null
    }

    /**
     * 退出登录:清掉本地 Cookie、暂存信息并通知服务器。
     *
     * 只清 kungal.com 域的 cookie,不用 `removeAllCookies` ——
     * 那会把同一 WebView 里其它站点的登录态一起清掉。
     */
    suspend fun logout() {
        val c = cookies
        cookies = null
        _user.value = null
        store?.clear()
        runCatching {
            val cm = CookieManager.getInstance()
            cm.getCookie("https://www.kungal.com")?.split(';')?.forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie("https://www.kungal.com", "$name=; Max-Age=0; Path=/")
                }
            }
            cm.flush()
        }
        if (!c.isNullOrBlank()) runCatching { KungalApi.logout(c) }
    }
}
