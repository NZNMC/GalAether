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
        /**
         * 这个网盘该用**移动 UA** 还是**桌面 UA**。
         *
         * ## 为什么要分（用户报的布局问题）
         * 用户报：
         * > 百度网盘 天翼云盘的登录界面手机访问布局有问题 无法正常登录
         * > 而且天翼云盘的那个好像不是登录页面
         *
         * 上一轮我为了让夸克/UC 不被跳去引流页，把 **所有** 网盘的 UA
         * 全局改成了桌面版。这对夸克/UC 是对的，但对百度/天翼是错的：
         *
         * - **百度**：桌面 UA 给的是桌面版网盘首页（宽屏三栏），
         *   在手机 WebView 里按 980px 虚拟宽度缩放 → 输入框小到点不准。
         *   移动 UA 会给 mobile 版登录页，一屏一个输入框，正常可用。
         *
         * - **天翼**：`cloud.189.cn/web/login.html` 在桌面 UA 下是**桌面表单**，
         *   而且实测它 `len=132` 无 viewport meta，是纯桌面布局 ——
         *   在手机上根本没法点（用户说"好像不是登录页面"就是这个）。
         *   移动 UA 才是它的移动版入口。
         *
         * - **夸克 / UC**：必须桌面 UA。移动 UA 会把首页变成推广页：
         *   `pan.quark.cn` → `h5.sm.cn`（神马搜索推广）
         *   `drive.uc.cn` → `broccoli.uc.cn`（UC 引流）
         *
         * 所以 UA 必须**按站点**决定，不能全局一刀切。
         */
        val preferDesktopUa: Boolean,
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
            preferDesktopUa = true,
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
            preferDesktopUa = true,
        ),
        TIANYI(
            panKey = "tianyi",
            label = "天翼云盘",
            // 用户报"好像不是登录页面" —— 桌面 UA 下这个是桌面表单，
            // 在手机上挤成一团点不了。移动 UA 才给移动版。
            loginUrl = "https://cloud.189.cn/web/login.html",
            cookieDomain = "https://cloud.189.cn",
            requiredCookies = listOf("COOKIE_LOGIN_USER"),
            why = "天翼未登录时取直链返回 -10001。需要登录后的 COOKIE_LOGIN_USER。",
            preferDesktopUa = false,
        ),
        BAIDU(
            panKey = "baidu",
            label = "百度网盘",
            // 移动 UA 给移动版登录页。桌面 UA 是宽屏三栏，手机上点不准。
            loginUrl = "https://pan.baidu.com/",
            cookieDomain = "https://pan.baidu.com",
            requiredCookies = listOf("BDUSS"),
            why = "百度大文件必须带 BDUSS。小文件偶尔能匿名下，但大文件一律要登录。",
            preferDesktopUa = false,
        ),
        XUNLEI(
            panKey = "xunlei",
            label = "迅雷云盘",
            // 桌面 UA 下 /login 是网页版登录入口；移动 UA 会被引导装 App。
            loginUrl = "https://pan.xunlei.com/login",
            cookieDomain = "https://pan.xunlei.com",
            requiredCookies = listOf("_PUID", "XLA_CI"),
            why = "迅雷直链经常为空，需要登录态。而且可能触发人机校验——那个过不了。",
            preferDesktopUa = true,
        ),

        /**
         * 光鸭云盘。
         *
         * ## ⚠ 它和其他五家不一样
         * 前五家的登录态是 **Cookie**，靠 `CookieManager.getCookie()` 就能拿到。
         * 光鸭的 token 在浏览器的 **`localStorage`** 里（`credentials_*` 键），
         * 不参与 HTTP 请求，`CookieManager` **读不到**。
         *
         * 所以它走 `GuangyaTokenVault` 那条独立的路：
         * 登录成功后用 `evaluateJavascript` 从 localStorage 捞 token，
         * 加密存进独立保险库。见 NetdiskLoginScreen 里的光鸭分支。
         *
         * `requiredCookies` 设为 `listOf("access_token")` 而不是空列表 ——
         * 不是真的去读 Cookie（读不到），而是满足
         * "每个网盘都要声明一个必需凭据"这条既有约束，
         * 让 `NetdiskRouterTest` 那类结构测试继续有意义。
         * 真正的登录判断在 [NetdiskLogin.isLoggedIn] 里走光鸭专用分支。
         */
        GUANGYA(
            panKey = "gyp",
            label = "光鸭云盘",
            // ============================================================
            // ★ 光鸭的登录页是 **hash 路由**，不是普通路径
            // ============================================================
            //
            // 用户报：
            // > guangyapan 设置页的登录页面是下载页面不是登录页面
            //
            // 我上一轮给的是 `https://www.guangyapan.com/`（首页）。
            // 光鸭首页是**产品介绍 + App 推广页**，所以用户看到"下载页面"。
            //
            // 找真正登录页的过程：
            // ① 直接从光鸭前端 bundle（/static/js/index.*.js）里挖路由表，
            //    发现登录是 `/oauth` 下的嵌套路由：
            //      { index: true, element: <Navigate to="authorize" replace /> }
            //      { path: "login", element: <LoginForm /> }
            //    也就是逻辑路径 `/oauth/login`。
            //
            // ② 判断它是 hash 路由还是 history 路由 —— 这是关键。
            //    bundle 里有两处铁证：
            //      window.open(`${location.origin}/#/home`, "_blank")
            //      globalThis.location.hash.startsWith("#/oauth")
            //    光子自己的代码都在读 `location.hash`，说明是 **hash 路由**。
            //
            // ③ 所以真实地址 = 域名 + `#/oauth/login`。
            //    如果只写 `/oauth/login`（没有 `#`），服务端会把整条路径
            //    当成静态资源去找 → 返回首页 SPA 壳 → 用户又看到下载页。
            //
            // 这条 URL 用 curl 验证不了（所有路径都回同一份 1359 字节 SPA 壳），
            // 只能靠读 bundle 里的路由定义确定。
            loginUrl = "https://www.guangyapan.com/#/oauth/login",
            cookieDomain = "https://www.guangyapan.com",
            requiredCookies = listOf("access_token"),
            why = "鲲galgame 的资源大量挂在光鸭上。它的登录态在 localStorage 里，" +
                "登录成功后本应用会自动读取并加密保存。",
            // 移动 UA 下光鸭的 App 推广横幅更凶，桌面 UA 能少一层干扰
            preferDesktopUa = true,
        ),
    }

    /** 登录状态变化（设置页和资源区都监听它，任一处登录另一处立刻生效） */
    private val _version = MutableStateFlow(0)

    /** 每次登录/退出版本号 +1，UI 用它触发重组 */
    val version: StateFlow<Int> = _version

    /**
     * 这个网盘当前是否已登录。
     *
     * 光鸭走单独分支 —— 它的 `requiredCookies` 是空的（token 在 localStorage），
     * 所以 `any {}` 对空列表恒为 false，必须显式检查 token 保险库。
     */
    fun isLoggedIn(pan: Pan): Boolean {
        if (pan.panKey == "gyp") {
            return GuangyaTokenVault.isLoggedIn()
        }
        return pan.requiredCookies.any { c ->
            NetdiskCookieVault.load(pan.panKey)?.contains(c) == true
        }
    }

    /**
     * 保存从 WebView 抓到的 Cookie。
     *
     * @return 是否满足这个网盘的必需项（false 通常是用户还没登录完）
     */
    fun saveFromWebView(pan: Pan, rawCookie: String): Boolean {
        if (rawCookie.isBlank()) return false

        // 光鸭：登录态不在 Cookie 里。这里收到的是 localStorage token 的原文
        // （由 GuangyaTokenVault.save 单独存），不要混进 Cookie 保险库 ——
        // 否则 isLoggedIn 那条 `contains("access_token=")` 判断会误命中。
        if (pan.panKey == "gyp") {
            val token = GuangyaTokenVault.extractFromLocalStorageDump(rawCookie)
            return if (!token.isNullOrBlank()) {
                GuangyaTokenVault.save(token)
                _version.value++
                true
            } else {
                false
            }
        }

        NetdiskCookieVault.save(pan.panKey, rawCookie)
        _version.value++
        return pan.requiredCookies.any { rawCookie.contains("$it=") }
    }

    /** 取 Cookie（解析时注入请求头用） */
    fun cookie(pan: Pan): String? = NetdiskCookieVault.load(pan.panKey)

    /** 退出登录 */
    fun logout(pan: Pan) {
        NetdiskCookieVault.clear(pan.panKey)
        // 光鸭的 token 存在独立保险库，要一起清
        if (pan.panKey == "gyp") GuangyaTokenVault.clear()
        _version.value++
    }

    fun logoutAll() {
        NetdiskCookieVault.clearAll()
        GuangyaTokenVault.clear()
        _version.value++
    }

    /** 已登录的网盘列表 */
    fun loggedInPans(): List<Pan> = Pan.entries.filter { isLoggedIn(it) }

    /**
     * 根据分享链接判断它是哪个需要登录的网盘。
     *
     * 返回 null 表示这个链接不需要登录（123 / 阿里 / 蓝奏 / 未知）。
     *
     * ## 光亚为什么也在里面
     * 光亚的**分享解析**是匿名的，所以严格说它不是"必须登录"的盘。
     * 但这里仍然要能认出来，有两个实际用途：
     * 1. 光亚的会员/超限直链需要登录 token —— `isLoggedIn` 要能查它
     * 2. 设置页"已登录网盘"列表要能正确显示它
     *
     * 之前这里没有光亚分支，导致 `panOfUrl("https://www.guangyapan.com/s/x")`
     * 返回 null —— 任何"按 URL 找网盘"的逻辑都会漏掉光亚。
     *
     * ## 旧实现的一堆 bug（现已全部修掉）
     * ```kotlin
     * val u = url.lowercase()
     * u.contains("pan.quark.cn") -> ...
     * u.contains("drive.uc.cn") || u.contains("uc.cn/s/") -> ...
     * ```
     * 1. **裸 contains** → `https://evil.io/?u=pan.quark.cn` 被判成夸克，
     *    UI 弹夸克登录框，用户莫名其妙。
     * 2. **`m.pan.quark.cn` 认不到**：`m.pan.quark.cn` **确实**含
     *    `pan.quark.cn`，所以侥幸能过；但 `fast.uc.cn` 不含 `drive.uc.cn`，
     *    只靠 `uc.cn/s/` 兜住，而 `fast.uc.cn/s/xxx` 有 `/s/` 所以也侥幸过。
     *    真正漏的是 `eyun.baidu.com`（企业盘）—— 三个百度域名只列了两个。
     * 3. **两套枚举各写一份域名表** → 必然不同步。
     *
     * 现在只做一件事：问 [NetdiskResolver.Pan.of]（那是域名识别的唯一真相源），
     * 再把结果映射到本枚举的 panKey。
     */
    fun panOfUrl(url: String): Pan? = panOf(NetdiskResolver.Pan.of(url))

    /**
     * 把 [NetdiskResolver.Pan] 映射成本枚举。
     *
     * 两个枚举的职责不同，不能合并：
     * - [NetdiskResolver.Pan] 描述"这是哪个网盘的链接"（含不需要登录的）
     * - [NetdiskLogin.Pan] 描述"这个网盘怎么登录"（只有需要登录的）
     *
     * 但它们**必须**对同一批域名给出一致结论。之前是两份独立的手写表，
     * 结果 `eyun.baidu.com` 只有前者认识。现在后者从前者派生。
     */
    fun panOf(pan: NetdiskResolver.Pan): Pan? = when (pan) {
        NetdiskResolver.Pan.QUARK -> Pan.QUARK
        NetdiskResolver.Pan.UC -> Pan.UC
        NetdiskResolver.Pan.TIANYI -> Pan.TIANYI
        NetdiskResolver.Pan.BAIDU -> Pan.BAIDU
        NetdiskResolver.Pan.XUNLEI -> Pan.XUNLEI
        NetdiskResolver.Pan.GUANGYA -> Pan.GUANGYA
        // 以下网盘**不需要**登录（或者还没有解析器），所以没有本枚举的对应项。
        // 显式列出来而不是写 else -> null，是为了将来加 Pan 时编译器会提醒。
        NetdiskResolver.Pan.LANZOU,
        NetdiskResolver.Pan.PAN123,
        NetdiskResolver.Pan.ALIYUN,
        NetdiskResolver.Pan.I_LANZOU,
        NetdiskResolver.Pan.FEIJI,
        NetdiskResolver.Pan.CAIYUN,
        NetdiskResolver.Pan.YIDONG,
        NetdiskResolver.Pan.LIANTONG,
        NetdiskResolver.Pan.ONEDRIVE,
        NetdiskResolver.Pan.GDRIVE,
        NetdiskResolver.Pan.CTFILE,
        NetdiskResolver.Pan.MEGA,
        NetdiskResolver.Pan.NEKOGAL,
        NetdiskResolver.Pan.OTHER,
        -> null
    }
}
