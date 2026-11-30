package com.galstruo.app.data.netdisk

/**
 * 光鸭云盘 access_token 的本地存储。
 *
 * ## 为什么光鸭要单独一个 vault，不能复用 Cookie 那一套
 * 其他网盘（夸克 / 百度 / 天翼 / 迅雷 / UC）的登录态都是 **Cookie**，
 * 服务端下发在 `Set-Cookie` 里，我们靠 WebView + `CookieManager.getCookie()`
 * 就能拿到。
 *
 * 光鸭不是。它的 token 存在浏览器的 **`localStorage`** 里：
 * ```js
 * localStorage["credentials_<userId>"] = JSON.stringify({
 *   access_token: "...",
 *   expires_at: 1795xxxx,
 *   user_id: "..."
 * })
 * ```
 * `localStorage` **不参与 HTTP 请求**，`CookieManager` 读不到。
 * 所以必须用 `WebView.evaluateJavascript` 注入 JS 去读它。
 *
 * ## 怎么拿到
 * 用户在 App 内打开光鸭登录页并登录成功后，[GuangyaTokenScreen] 会执行：
 * ```js
 * (function(){
 *   for (var i = 0; i < localStorage.length; i++) {
 *     var k = localStorage.key(i);
 *     if (k && k.indexOf('credentials_') === 0) {
 *       try { var o = JSON.parse(localStorage.getItem(k));
 *             if (o && o.access_token) return o.access_token; } catch(e){}
 *     }
 *   }
 *   return '';
 * })()
 * ```
 * 拿到后交给 [save] 存进加密保险库。
 *
 * ## 存储
 * 与其他网盘共用 [NetdiskCookieVault] 的加密实现，但用独立的 key
 * （`"gyp_token"`），避免和 Cookie 混淆。
 */
object GuangyaTokenVault {

    private const val KEY = "gyp_token"

    /** 读取已保存的 token；没有返回 null */
    fun load(): String? =
        NetdiskCookieVault.load(KEY)?.takeIf { it.isNotBlank() }

    /** 保存 token（传空串等于清除） */
    fun save(token: String) {
        val t = token.trim()
        if (t.isEmpty()) {
            NetdiskCookieVault.clear(KEY)
        } else {
            NetdiskCookieVault.save(KEY, t)
        }
    }

    fun clear() = NetdiskCookieVault.clear(KEY)

    fun isLoggedIn(): Boolean = load() != null

    /**
     * 从 `localStorage` 的原始 dump 里提取 `access_token`。
     *
     * `evaluateJavascript` 返回的是 JSON 字符串字面量（带引号、转义），
     * 这里做一次宽松提取，只要能找到 `access_token":"xxx"` 就行。
     */
    fun extractFromLocalStorageDump(dump: String?): String? {
        if (dump.isNullOrBlank()) return null
        // evaluateJavascript 返回形如 "eyJhbGciOi..."（带转义引号）
        Regex("""access_token\\?"\s*:\s*\\?"([^"\\]+)""")
            .find(dump)?.let { return it.groupValues[1] }
        // 也可能是直接返回的裸 token（我们注入的 JS 直接 return 它）
        val cleaned = dump.trim().trim('"').replace("\\\"", "")
        return cleaned.takeIf { it.length > 20 && !it.contains(" ") && it != "null" }
    }
}
