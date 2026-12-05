package com.galstruo.app.data.netdisk

import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * 网盘分享链接的**统一解析层**：域名识别 + 提取码提取 + 链接规范化。
 *
 * ## 为什么必须单独抽一层
 * 之前域名识别散落在 9 个 Resolver 各自的 `isXxx(url)` 里，各写各的：
 *
 * ```
 * QuarkResolver.isQuark  →  url.contains("pan.quark.cn/s/")
 * TianyiResolver.isTianyi →  url.contains("cloud.189.cn")
 * BaiduResolver.isBaidu   →  url.contains("pan.baidu.com/s/") || ...
 * ```
 *
 * 这带来三类真实事故：
 *
 * **1. 变体漏判 → 该能解析的判定为不能。**
 * `pan.quark.cn/s/` 这个判断要求路径以 `/s/` 开头。但夸克的移动版域名是
 * `m.pan.quark.cn`，天翼的 H5 是 `h5.cloud.189.cn`，阿里换了域名
 * `www.alipan.com` 之后旧代码还能认（因为用了 contains），可
 * `alipan.com/s/` 之外的形态就不认了。用户拿到的链接在界面上显示
 * "还没有内置解析器" —— 明明有。
 *
 * **2. `contains` 判主子域 → 误判。**
 * `url.contains("cloud.189.cn")` 会把 `evil.example/?redirect=cloud.189.cn`
 * 也算成天翼；更现实的是把 `notcloud.189.cn.attacker.com` 认成天翼网盘。
 * 解析器随即带着用户的 Cookie 去打一个非官方主机。
 *
 * **3. 提取码各解析器各猜一遍 → 一半的链接拿不到码。**
 * URL 里的码有 `?pwd=` / `?password=` / `&pwd=` / `?code=` / `?extract_code=`
 * 等一堆写法，还会被 URL 编码、放进 `#` 片段、甚至写成全角字符。
 * 解析器内部没做这层，最终都得靠调用方 `GameDetailViewModel.extractPassword()`
 * —— 而那个正则只认 `pwd|password|code|passcode|extract`，漏掉
 * `extract_code`，也不解码百分号。
 *
 * ## 这里的原则
 * 域名判定一律**先取 host 再按标签后缀匹配**，不做裸 `contains`。
 * 后缀匹配要卡在 `.` 边界上，所以 `notlanzou.com` 不会被认成 `lanzou.com`。
 */
object NetdiskUrl {

    // ============================================================
    // Host 提取
    // ============================================================

    /**
     * 从任意形态的输入里取出**小写的主机名**。
     *
     * 处理的情况：
     * - 带不带 `http://` / `https://` 都行（资源站经常把协议剪掉）
     * - 带端口（`pan.quark.cn:443`）→ 去掉端口
     * - 带不带路径都行
     * - 大写（`HTTPS://PAN.QUARK.CN/S/X`）→ 统一小写
     * - 前后有空白、有中文括号/引号（资源站把链接包在「」里是常态）→ 剥掉
     * - `//pan.quark.cn/s/x` 协议相对
     *
     * 取不到就返回空串，让调用方走"认不出"分支 —— 绝不返回一个猜的主机名。
     */
    fun hostOf(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""

        // 资源站常把链接包在标点里： 「链接」、<url>、"url"、'url'
        s = s.trim('「', '」', '『', '』', '<', '>', '"', '\'', '“', '”', '‘', '’', '，', ',', '。', ' ')

        // 协议相对 //host/path
        if (s.startsWith("//")) s = "https:$s"

        // 去掉协议（含 ftp:// file:// 这类意外的，统一按"协议之后是主机"处理）
        val schemeEnd = s.indexOf("://")
        if (schemeEnd >= 0) {
            s = s.substring(schemeEnd + 3)
        }

        // 到这里 s 形如 host[:port][/path][?query][#frag]
        // 先切掉 userinfo（user:pass@host）—— 攻击者可以用它伪装主机
        val at = s.indexOf('@')
        val slash = s.indexOfAny(charArrayOf('/', '?', '#'))
        if (at >= 0 && (slash < 0 || at < slash)) {
            s = s.substring(at + 1)
        }

        val end = s.indexOfAny(charArrayOf('/', '?', '#'))
        if (end >= 0) s = s.substring(0, end)

        // 去端口
        val colon = s.indexOf(':')
        if (colon >= 0) s = s.substring(0, colon)

        // 末尾的点（FQDN 写法 pan.quark.cn.）去掉
        s = s.trimEnd('.')

        return s.lowercase()
    }

    /**
     * host 是否属于 [suffixes] 里的某个域。
     *
     * 匹配规则：`host == suffix` 或 `host.endsWith("." + suffix)`。
     *
     * ## 为什么必须卡 `.` 边界
     * 裸 `contains` / 裸 `endsWith` 会把这些认错：
     * ```
     * notlanzou.com          endsWith("lanzou.com")     → 假蓝奏
     * cloud.189.cn.evil.com  contains("cloud.189.cn")  → 假天翼
     * pan.quark.cn.attacker.io                          → 假夸克
     * ```
     * 卡了边界之后这三个都正确排除。
     */
    fun hostMatches(host: String, suffixes: Collection<String>): Boolean {
        if (host.isEmpty()) return false
        return suffixes.any { suf ->
            suf.isNotEmpty() && (host == suf || host.endsWith(".$suf"))
        }
    }

    /** host 是否属于 [suffixes]。内部会先把 [url] 规范化成 host。 */
    fun matches(url: String, suffixes: Collection<String>): Boolean =
        hostMatches(hostOf(url), suffixes)

    // ============================================================
    // 链接规范化
    // ============================================================

    /**
     * 去掉末尾斜杠与空白，并补全协议。
     *
     * 分享 ID 的提取正则都要求 `/s/<id>` 后面不能再有字符，
     * 而资源站给的链接经常是 `https://pan.quark.cn/s/abc123/`（多一个斜杠）。
     * 旧正则 `pan\.quark\.cn/s/([A-Za-z0-9]+)` 因为没锚定结尾所以侥幸能过，
     * 但只要 ID 后面跟了斜杠再加东西（`/s/abc/?pwd=1234`）就会把 `pwd` 之前
     * 那段当 ID 抓 —— 所以规范化要在提取之前做一次。
     */
    fun normalize(raw: String): String {
        var s = decodePercentTwice(raw.trim())
        if (s.isEmpty()) return s
        if (s.startsWith("//")) s = "https:$s"
        if (!s.contains("://")) s = "https://$s"
        // 只砍掉**主机之后**的尾部斜杠（协议里不会出现在末尾，所以安全）
        while (s.length > 8 && s.endsWith("/")) s = s.dropLast(1)
        return s
    }

    /**
     * 做两次百分号解码。
     *
     * ## 为什么要两次
     * 资源站把链接塞进自己的查询参数时，会编码一次；App 端再把它当 URL 解一次。
     * 于是真实链接 `?pwd=1234` 到我们手上可能是：
     * ```
     * https://pan.quark.cn/s/abc%3Fpwd%3D1234          ← 编码一次
     * https://pan.quark.cn/s/abc%253Fpwd%253D1234      ← 编码两次
     * ```
     * 只解一次的话第二种仍然拿到 `%3F`，`pwd=` 匹配不到。
     *
     * 上限两次是刻意的：解太多层会把正常链接里的 `%25`（字面百分号）吃掉。
     *
     * ## 解码失败 / 解出乱码时返回原文
     * 这层**不能**成为解析链上的失败点，但也不能把原文弄坏。
     * `URLDecoder` 的两个坑：
     * 1. 非法百分号序列（`100% pure`）抛 `IllegalArgumentException` → 用 runCatching 兜住
     * 2. **截断的多字节序列**（`%E4%B8` 是半个汉字）不抛异常，而是解成
     *    `U+FFFD` 替换字符 —— 这会**静默损坏** URL。所以解出来要检查
     *    有没有替换字符，有就放弃这次解码。
     */
    fun decodePercentTwice(raw: String): String {
        var s = raw
        repeat(2) {
            val next = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrNull()
            // 没变化就停（避免无意义循环）
            if (next == null || next == s || next.isEmpty()) return s
            // 解出替换字符 = 原文里有多字节序列被截断 → 这次解码不可信，保留原样
            if (next.contains('\uFFFD')) return s
            s = next
        }
        return s
    }

    /**
     * 全角 → 半角，并去掉零宽字符。
     *
     * 用户从 QQ / 微信里复制链接时，标点和字母经常被输入法转成全角：
     * ```
     * https：//pan.quark.cn/s/abc１２３４？pwd＝１２３４
     * ```
     * 这类链接原样丢给 OkHttp 会直接抛 `IllegalArgumentException`，
     * 或者更糟 —— 被当成"未知网盘"。
     *
     * ## 处理范围（**只动 ASCII 区，中文标点不动**）
     * - 全角 ASCII（U+FF01..U+FF5E）整体平移 0xFEE0
     * - 全角空格 U+3000 → 半角空格
     * - 零宽空格 / ZWJ / ZWNJ（U+200B..U+200D）、BOM（U+FEFF）删除
     *
     * ## 为什么中文全角标点（，：。！？）**不**转换
     * 它们不在 U+FF01..U+FF5E 里 —— 中文逗号是 U+FF0C（在范围内，
     * 会变成半角 `,`）、中文冒号是 U+FF1A（在范围内 → `:`）。
     * 但**真正的中文句号 U+3002、顿号 U+3001、中文引号 U+201C/201D 不在范围内**，
     * 所以「提取码：1234」这种正文里的中文不会被破坏 ——
     * 只把里面充当语法的全角标点归一成半角，这是**想要的**行为
     * （`？pwd＝` 必须变成 `?pwd=` 才能被正则匹配）。
     */
    fun toHalfWidth(raw: String): String {
        if (raw.isEmpty()) return raw
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch.code in 0xFF01..0xFF5E -> sb.append((ch.code - 0xFEE0).toChar())
                ch.code == 0x3000 -> sb.append(' ')
                ch.code in 0x200B..0x200D || ch.code == 0xFEFF -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * 渲染成"能直接发给 OkHttp"的形态。
     *
     * 组合了 [toHalfWidth] + 去空白。所有解析器在发请求前都该过一遍。
     */
    fun sanitize(raw: String): String =
        toHalfWidth(raw).trim().filterNot { it == ' ' || it == '\n' || it == '\r' || it == '\t' }

    // ============================================================
    // 提取码
    // ============================================================

    /**
     * 各网盘常见的提取码参数名。
     *
     * ## 为什么要这么多个
     * 它们不是"随便加的"，每一条都对应真实见到的链接形态：
     *
     * | 参数 | 出处 |
     * |---|---|
     * | `pwd` | 夸克/UC/百度/阿里 分享链接的惯例 |
     * | `password` | 移动云盘、部分资源站的通用写法 |
     * | `passcode` | 迅雷分享页 |
     * | `code` | 天翼 `?code=` / 通用简写 |
     * | `extract_code` | 部分聚合站的完整写法（**旧正则漏了这个**） |
     * | `sharepwd` | 123 云盘的接口字段名外露到 URL 上的情况 |
     * | `p` | 少数短链 |
     *
     * 顺序**从长到短**：`extract_code` 必须在 `code` 之前匹配，
     * 否则 `?extract_code=abcd` 会被 `code` 抓成空值。
     */
    private val PASSWORD_KEYS = listOf(
        "extract_code", "extractcode", "access_code",
        "password", "passcode", "sharepwd",
        "pwd", "code",
    )

    /**
     * 从 URL / 文本里抽提取码。
     *
     * 依次尝试：
     * 1. **查询参数**：`?pwd=` / `&pwd=` / `?extract_code=` … 大小写不敏感
     * 2. **`#` 片段**：`.../s/abc#pwd=1234`（SPA 路由把码放在 hash 里）
     * 3. **整条链接被编码**：`.../s/abc%3Fpwd%3D1234`（资源站塞进自己的查询参数时）
     * 4. **中文说明文字**：`提取码：1234` / `密码:abcd`
     *
     * 返回 null 表示"没找到码" —— **不要返回空串**。空串传给解析器会被
     * 当成"有密码但为空"，反而把无密码分享也搞失败（各解析器里
     * `password.isNullOrBlank()` 的分支就是为这个写的）。
     */
    fun extractPassword(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        // 全角/零宽字符先归一，否则 `？pwd＝1234` 匹配不到
        val text = toHalfWidth(raw)

        // ---- ① 原样文本里按参数名找 ----
        PASSWORD_KEYS.forEach { key ->
            queryValue(text, key)?.let { return it }
        }

        // ---- ② 整条链接被百分号编码时，编码后 `?pwd=` 会变成 `%3Fpwd%3D` ----
        //
        // 解码一次就够了（编码两次的 `%253Fpwd%253D` 解一次得到 `%3Fpwd%3D`，
        // 解两次才得到 `?pwd=`）—— 所以这里用 decodePercentTwice 的结果，
        // 而不是只解一次。原文已在 ① 试过，这里解出来一定不同才会命中。
        val decoded = decodePercentTwice(text)
        if (decoded != text) {
            PASSWORD_KEYS.forEach { key ->
                queryValue(decoded, key)?.let { return it }
            }
        }

        // ---- ③ 中文说明文字 / 括号包裹 ----
        for (source in if (decoded != text) listOf(text, decoded) else listOf(text)) {
            for (p in TEXT_PATTERNS) {
                val m = p.find(source) ?: continue
                cleanCode(m.groupValues[1])?.let { return it }
            }
        }

        return null
    }

    /** 取 `?key=v` / `&key=v` / `#key=v` 的值；解码后清洗 */
    private fun queryValue(text: String, key: String): String? {
        // 边界：前面必须是 ? & # 之一（或字符串开头），避免 `mypwd=` 命中 pwd
        val pattern = Regex(
            """(?:^|[?&#])${Regex.escape(key)}=([^&#\s]*)""",
            RegexOption.IGNORE_CASE,
        )
        val m = pattern.find(text) ?: return null
        return cleanCode(m.groupValues[1])
    }

    /**
     * 清洗一个候选码。
     *
     * 规则（来自实际踩坑）：
     * - 百分号编码要解码（`%31%32%33%34` → `1234`）
     * - 去掉包裹的引号/括号
     * - 长度 2..12：1 位码不存在，超过 12 位通常是别的东西（比如整个 token）
     * - 只保留 ASCII 可见字符：中文说明会被误抓
     *
     * 不合格返回 null，让上层继续找下一个候选。
     */
    private fun cleanCode(rawIn: String): String? {
        var v = rawIn.trim()
        if (v.isEmpty()) return null
        // 再解一次（参数值本身可能被编码）
        v = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
        v = v.trim().trim('"', '\'', '「', '」', '(', ')', '（', '）', '[', ']', '<', '>', ',', '.', ';')
        if (v.length !in 2..12) return null
        if (!v.all { it.code in 0x21..0x7E }) return null
        return v
    }

    /**
     * 从说明文字里抠码。
     *
     * ## 只认"明确写了提取码"的形态
     * **不猜裸的 4 位数字**。猜裸数字的代价太大：`141414`（版本号）、
     * `20240101`（日期）、容量数字都会被当成码，然后**所有无码分享**
     * 都会因为"提取码错误"失败。
     *
     * ## 为什么不再包含 `(?:pwd|code|pass)[:=](...)` 这条
     * 曾经有一条 `(?:pwd|code|pass)\s*[:：=]\s*([A-Za-z0-9]{2,12})`，
     * 本意是兜住 `pwd:1234` 这种写法。但它是**有害**的：
     * `?pwd=abcdefghijklmnopqrstuvwxyz` 这种超长值时，[queryValue]
     * 因为长度超限正确地返回 null，然后这条正则兜上来把它**截断**成
     * `abcdefghijkl`（前 12 位）—— 于是一个明显不是提取码的 token
     * 被当成码传给了网盘接口，用户看到"提取码错误"。
     *
     * `pwd=`/`code=` 形态已经由 [queryValue] 精确处理（带边界、带长度校验），
     * 这里只保留中文说明文字和括号包裹两种。
     */
    private val TEXT_PATTERNS = listOf(
        Regex("""(?:提取码|提取密码|访问码|访问密码|分享码|密\s*码)\s*[:：=]?\s*([A-Za-z0-9]{2,12})"""),
        Regex("""\[\s*([A-Za-z0-9]{4,12})\s*]"""),
        Regex("""【\s*([A-Za-z0-9]{4,12})\s*】"""),
    )

    /**
     * 一次性把链接里的网盘 + 提取码都拿出来。
     *
     * 调用方（[NetdiskResolver.resolve]）用它避免了"先猜网盘、再猜码"两处
     * 各写一份正则的老问题。
     */
    fun parse(raw: String): ParsedShare {
        val clean = sanitize(raw)
        return ParsedShare(
            pan = NetdiskResolver.Pan.of(clean),
            password = extractPassword(raw),
            normalized = normalize(clean),
        )
    }

    data class ParsedShare(
        val pan: NetdiskResolver.Pan,
        val password: String?,
        val normalized: String,
    )

    // ============================================================
    // 短链 302 展开
    // ============================================================

    /**
     * 短链展开结果的缓存。
     *
     * ## 为什么要缓存
     * `canResolve()` 在 Compose 的 `remember(item.url) { ... }` 里调用，
     * 列表滚动会重算；如果每次都发一次网络请求去跟 302，滚动一屏就会打出
     * 几十个请求，直接把对方站点惹毛（然后所有短链都解析失败）。
     *
     * 缓存 10 分钟：短链的有效期远长于这个值，而"短链被改指向"的情况
     * 十天内也不会遇到一次。
     */
    private val shortLinkCache = ConcurrentHashMap<String, CachedHop>()

    private data class CachedHop(val resolved: String, val at: Long)

    private const val SHORT_LINK_TTL_MS = 10 * 60 * 1000L

    /** 这些 host 的链接**一定是**短链，需要跟一次 302 才知道真实网盘 */
    val SHORT_LINK_HOSTS: List<String> = listOf(
        "1drv.ms",
        "kdocs.cn",       // 金山文档短链
        "url.cn",         // 腾讯短链
        "t.cn",           // 微博短链
        "w.url.cn",
        "dwz.cn",
        "sourl.cn",
        "m.tb.cn",
        // 自建/第三方跳转
        "go.galstruo.dev",
        "pan.lanzou.com",  // 部分蓝奏短跳
    )

    /** 这个链接是不是需要展开的短链 */
    fun isShortLink(url: String): Boolean {
        val host = hostOf(url)
        if (host.isEmpty()) return false
        return hostMatches(host, SHORT_LINK_HOSTS)
    }

    /** 读缓存（过期即失效） */
    fun cachedShortLink(url: String): String? {
        val hit = shortLinkCache[url] ?: return null
        if (System.currentTimeMillis() - hit.at > SHORT_LINK_TTL_MS) {
            shortLinkCache.remove(url)
            return null
        }
        return hit.resolved
    }

    /** 写缓存 */
    fun cacheShortLink(url: String, resolved: String) {
        if (url.isBlank() || resolved.isBlank()) return
        // 上限保护：避免长时间运行后无限增长
        if (shortLinkCache.size > 256) shortLinkCache.clear()
        shortLinkCache[url] = CachedHop(resolved, System.currentTimeMillis())
    }

    /** 仅供测试：清缓存 */
    fun clearShortLinkCache() = shortLinkCache.clear()
}
