package com.galstruo.app.data.netdisk

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 网盘登录中心。
 *
 * ## 解决什么问题
 * 用户的原话：
 * > 设置里面需要这几个网盘的登录方式，在设置登录了在查找资源那里就不用重新登录了
 *
 * 所以登录态必须是**全局单例 + 持久化**，而不是绑在某个页面上。
 * 用户在设置里登录一次，之后任何地方（资源搜索、详情页、下载）
 * 都直接复用同一份 Cookie。
 *
 * ## 各网盘需要哪几个 Cookie
 * 按接口文档 §6：
 *
 * | 网盘 | 必需 Cookie | 说明 |
 * |---|---|---|
 * | 夸克 | `__puus` / `__pus` | 取直链必须 |
 * | UC | `__puus` / `__pus` | 同上 |
 * | 天翼 | `COOKIE_LOGIN_USER` | 取直链必须 |
 * | 百度 | `BDUSS`（+ `BDCLND`） | 大文件必须；BDCLND 由提取码换来 |
 * | 迅雷 | `_PUID` / `XLA_CI` | 取直链必须 |
 * | 123 / 阿里 / 蓝奏 | 不需要 | 纯匿名即可 |
 */
object NetdiskLogin {

    /**
     * 需要登录的网盘。
     *
     * [panKey] 用作 Cookie 存储键，一旦发布不能改 ——
     * 改了等于让所有已登录用户掉线。
     */
    enum class Pan(
        val panKey: String,
        val label: String,
        /** 登录页地址 */
        val loginUrl: String,
        /** 这个网盘域名（CookieManager 按这个取） */
        val cookieDomain: String,
        /** 必需 Cookie 的名字，用来判断"登录成功了没" */
        val requiredCookies: List<String>,
        /** 为什么需要登录（给用户看的大白话） */
        val why: String,
    ) {
        QUARK(
            panKey = "quark",
            label = "夸克网盘",
            loginUrl = "https://pan.quark.cn/",
            cookieDomain = "https://pan.quark.cn",
            requiredCookies = listOf("__puus", "__pus"),
            why = "夸克把「取下载直链」放在登录之后。不登录只能看到文件列表，点下载会失败。",
        ),
        UC(
            panKey = "uc",
            label = "UC 网盘",
            loginUrl = "https://drive.uc.cn/",
            cookieDomain = "https://drive.uc.cn",
            requiredCookies = listOf("__puus", "__pus"),
            why = "和夸克同一套接口，同样要登录才能取直链。",
        ),
        TIANYI(
            panKey = "tianyi",
            label = "天翼云盘",
            loginUrl = "https://cloud.189.cn/",
            cookieDomain = "https://cloud.189.cn",
            requiredCookies = listOf("COOKIE_LOGIN_USER"),
            why = "天翼未登录时取直链返回 -10001。需要登录后的 COOKIE_LOGIN_USER。",
        ),
        BAIDU(
            panKey = "baidu",
            label = "百度网盘",
            loginUrl = "https://pan.baidu.com/",
            cookieDomain = "https://pan.baidu.com",
            requiredCookies = listOf("BDUSS"),
            why = "百度大文件必须带 BDUSS。小文件偶尔能匿名下，但大文件一律要登录。",
        ),
        XUNLEI(
            panKey = "xunlei",
            label = "迅雷云盘",
            loginUrl = "https://pan.xunlei.com/",
            cookieDomain = "https://pan.xunlei.com",
            requiredCookies = listOf("_PUID", "XLA_CI"),
            why = "迅雷直链经常为空，需要登录态。而且可能触发人机校验——那个过不了。",
        ),
    }

    /** 登录状态变化（设置页和资源区都监听它，任一处登录另一处立刻生效） */
    private val _version = MutableStateFlow(0)

    /** 每次登录/退出版本号 +1，UI 用它触发重组 */
    val version: StateFlow<Int> = _version

    /** 这个网盘当前是否已登录 */
    fun isLoggedIn(pan: Pan): Boolean =
        pan.requiredCookies.any { c -> NetdiskCookieVault.load(pan.panKey)?.contains(c) == true }

    /**
     * 保存从 WebView 抓到的 Cookie。
     *
     * @return 是否满足这个网盘的必需项（false 通常是用户还没登录完）
     */
    fun saveFromWebView(pan: Pan, rawCookie: String): Boolean {
        if (rawCookie.isBlank()) return false
        NetdiskCookieVault.save(pan.panKey, rawCookie)
        _version.value++
        return pan.requiredCookies.any { rawCookie.contains("$it=") }
    }

    /** 取 Cookie（解析时注入请求头用） */
    fun cookie(pan: Pan): String? = NetdiskCookieVault.load(pan.panKey)

    /** 退出登录 */
    fun logout(pan: Pan) {
        NetdiskCookieVault.clear(pan.panKey)
        _version.value++
    }

    fun logoutAll() {
        NetdiskCookieVault.clearAll()
        _version.value++
    }

    /** 已登录的网盘列表 */
    fun loggedInPans(): List<Pan> = Pan.entries.filter { isLoggedIn(it) }

    /**
     * 根据分享链接判断它是哪个需要登录的网盘。
     *
     * 返回 null 表示这个链接不需要登录（123 / 阿里 / 蓝奏 / 未知）。
     */
    fun panOfUrl(url: String): Pan? {
        val u = url.lowercase()
        return when {
            u.contains("pan.quark.cn") -> Pan.QUARK
            u.contains("drive.uc.cn") || u.contains("uc.cn/s/") -> Pan.UC
            u.contains("cloud.189.cn") -> Pan.TIANYI
            u.contains("pan.baidu.com") || u.contains("yun.baidu.com") -> Pan.BAIDU
            u.contains("pan.xunlei.com") -> Pan.XUNLEI
            else -> null
        }
    }
}
