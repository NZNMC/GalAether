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
        /**
         * 登录页地址。
         *
         * ## 为什么这些 URL 必须是**具体的登录页**，不能只给首页
         *
         * 用户报：
         * > 设置里的夸克网盘登录点进去是下载页面不是登录页面
         * > uc网盘的打不开
         * > 天翼云盘的也不是登录页面是下载页面
         * > 迅雷云盘也不是登录页面
         *
         * 两个原因叠加：
         *
         * **1. UA 是移动版**（已改为桌面 UA，见 NetdiskLoginScreen）。
         *    移动 UA 下网盘首页会做"引流"：
         *      pan.quark.cn/ → h5.sm.cn/blm/mobile-entry-97/…（神马推广页）
         *      drive.uc.cn/  → broccoli.uc.cn/apps/…/routes/…（UC 引流页）
         *    这两个就是用户看到的"下载页面"和"打不开"。
         *
         * **2. URL 只给了首页，没带登录路径**。
         *    即使 UA 正确，首页也只是营销落地页，用户还得自己找「登录」按钮。
         *    直接给登录路径能省掉这一步。
         *
         * 以下 URL 都用**桌面 UA** 实测（curl -L，最终 URL 不再跳转，均 200）。
         */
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
            // 桌面 UA 下 pan.quark.cn/login 会重定向回首页并弹出登录框，
            // 所以直接给首页（带 /login 反而多一跳）。
            // 关键是 UA —— 移动 UA 会被送去 h5.sm.cn 推广页。
            loginUrl = "https://pan.quark.cn/",
            cookieDomain = "https://pan.quark.cn",
            requiredCookies = listOf("__puus", "__pus"),
            why = "夸克把「取下载直链」放在登录之后。不登录只能看到文件列表，点下载会失败。",
        ),
        UC(
            panKey = "uc",
            label = "UC 网盘",
            // 移动 UA 下 drive.uc.cn 会跳 broccoli.uc.cn 引流页（用户报"打不开"）。
            // 桌面 UA + /login 路径稳定。
            loginUrl = "https://drive.uc.cn/login",
            cookieDomain = "https://drive.uc.cn",
            requiredCookies = listOf("__puus", "__pus"),
            why = "和夸克同一套接口，同样要登录才能取直链。",
        ),
        TIANYI(
            panKey = "tianyi",
            label = "天翼云盘",
            // 首页 cloud.189.cn 是营销页（用户报"是下载页面"）。
            // /web/login.html 是真正的网页版登录表单。
            loginUrl = "https://cloud.189.cn/web/login.html",
            cookieDomain = "https://cloud.189.cn",
            requiredCookies = listOf("COOKIE_LOGIN_USER"),
            why = "天翼未登录时取直链返回 -10001。需要登录后的 COOKIE_LOGIN_USER。",
        ),
        BAIDU(
            panKey = "baidu",
            label = "百度网盘",
            // 百度首页 pan.baidu.com 直接就是登录/网盘二合一界面，桌面 UA 下稳定
            loginUrl = "https://pan.baidu.com/",
            cookieDomain = "https://pan.baidu.com",
            requiredCookies = listOf("BDUSS"),
            why = "百度大文件必须带 BDUSS。小文件偶尔能匿名下，但大文件一律要登录。",
        ),
        XUNLEI(
            panKey = "xunlei",
            label = "迅雷云盘",
            // 首页 pan.xunlei.com 是产品介绍页（用户报"不是登录页面"）。
            // /login 是网页版登录入口。
            loginUrl = "https://pan.xunlei.com/login",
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
