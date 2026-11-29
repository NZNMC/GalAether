package com.galstruo.app.core

import okhttp3.Response
import okhttp3.ResponseBody

/**
 * 统一的响应体读取 —— **强制 UTF-8**。
 *
 * ## 为什么不能直接用 `body.string()`
 * 用户报的 bug：
 * > 从发现页点进的任何 gal 作品名称那里都有个方框
 *
 * 根因是 [ResponseBody.string] 的 charset 推断规则：
 *
 * 1. 看 `Content-Type` 头里有没有 `charset=...`
 * 2. **没有就用 ISO-8859-1**（HTTP/1.1 的历史默认值，写在 RFC 2616 里）
 *
 * 而 NextMoe 返回的是：
 * ```
 * Content-Type: application/json
 * ```
 * 没有 charset 参数。于是服务端发的 UTF-8 字节被**逐字节**当成 Latin-1 字符：
 *
 * ```
 * "星空鉄道とシロの旅"        （UTF-8）
 *   → "æ\u0098\u009fç©ºé\u0089\u0084é\u0081\u0093…"  （Latin-1 解读）
 * ```
 *
 * 其中 `U+0080`~`U+009F` 是 C1 控制字符，**在 Android 上渲染出来就是一个方框**。
 *
 * 所以用户看到的现象不是"缺字体"，是"字被拆成了字节"。
 * 这个 bug 会让所有日文/中文标题变成乱码，而且不报错、不崩溃 ——
 * 只是静静地显示一堆方框。
 *
 * ## 为什么可以硬编码 UTF-8
 * JSON 规范（RFC 8259 §8.1）明确规定：
 * > JSON text exchanged between systems that are not part of a closed
 * > ecosystem MUST be encoded using UTF-8.
 *
 * HTML 页面的情况更宽松些（可能有 GBK 站点），所以 [readText] 会先看
 * `Content-Type` 里的 charset，**有就用，没有才退回 UTF-8**。
 * 这比 OkHttp 的"没有就用 Latin-1"正确得多 ——
 * 现代网络服务里 Latin-1 已经基本不存在了。
 */

/** 读 JSON 响应 —— 无条件 UTF-8（JSON 规范要求） */
fun Response.readJson(): String = body?.source()?.readUtf8().orEmpty()

/** 读文本响应 —— 优先用响应头声明的 charset，没有才退回 UTF-8 */
fun Response.readText(): String {
    val body = body ?: return ""
    val charset = body.contentType()?.charset()
        ?: Charsets.UTF_8
    return body.source().use { it.readString(charset) }
}

/** 同 [readJson]，用于只有 [ResponseBody] 没有完整 [Response] 的场景 */
fun ResponseBody.readJson(): String = source().readUtf8()

/** 同 [readText]，用于只有 [ResponseBody] 的场景 */
fun ResponseBody.readText(): String {
    val charset = contentType()?.charset() ?: Charsets.UTF_8
    return source().use { it.readString(charset) }
}
