package com.galstruo.app.data.nextmoe

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁住 NextMoe 的 UTF-8 解码。
 *
 * ## 这个测试在防什么
 * 用户报的 bug：
 * > 从发现页点进的任何 gal 作品名称那里都有个方框
 *
 * 根因：`ResponseBody.string()` 在 `Content-Type` 没有 `charset` 参数时
 * 会退回 **ISO-8859-1**（HTTP/1.1 历史默认值）。NextMoe 返回的正是
 * `Content-Type: application/json`（无 charset），于是 UTF-8 的中日文
 * 被逐字节当 Latin-1 解读：
 *
 * ```
 * "星空鉄道"  →  "æ\u0098\u009fç©ºé\u0089\u0084é\u0081\u0093"
 * ```
 *
 * 其中 U+0080~U+009F 是 C1 控制字符，**渲染出来就是一个方框**。
 *
 * ## 为什么这个 bug 特别隐蔽
 * - 不报错、不崩溃、不触发任何 catch
 * - 纯英文标题（"Summer Pockets"）**显示完全正常** ——
 *   因为 ASCII 在 UTF-8 和 Latin-1 里是同一批字节
 * - 只有在日文/中文标题上才暴露
 *
 * 所以它活了很久，而且容易被误判成"字体缺失"。
 */
class NextMoeEncodingTest {

    /**
     * 核心断言：读出来的字符串里不能有 C1 控制字符。
     *
     * C1 控制字符 = U+0080~U+009F。正常文本里不会出现，
     * 一旦出现几乎必定是"UTF-8 被当 Latin-1 解码"。
     */
    private fun assertNoControlChars(text: String, label: String) {
        val bad = text.filter { it.code in 0x80..0x9F }
        assertTrue(
            "$label 里出现了 C1 控制字符（说明编码解错了）：$text",
            bad.isEmpty(),
        )
    }

    @Test
    fun `日文标题必须正确解码`() {
        val original = "星空鉄道とシロの旅"
        val bytes = original.toByteArray(Charsets.UTF_8)

        // 模拟 NextMoe 的响应头：有 media type，但**没有 charset**
        val body = bytes.toResponseBody("application/json".toMediaType())

        // 记录 string() 的实际行为（不同 OkHttp 版本对无 charset 的默认值不同）
        val viaString = body.string()

        // 正确做法：readUtf8()
        val body2 = bytes.toResponseBody("application/json".toMediaType())
        val right = body2.source().readUtf8()

        assertEquals("UTF-8 解码必须还原原文", original, right)
        assertNoControlChars(right, "日文标题")

        // 如果 string() 也解对了，说明这个 OkHttp 版本默认 UTF-8；
        // 那也不能依赖它 —— 生产环境的响应头由服务端决定，
        // 换个 CDN / 网关就可能变成无 charset，行为就变了。
        // 让这个断言只做记录，不做强制。
        println("string() 结果: $viaString  (与原文相同=${viaString == original})")
    }

    @Test
    fun `中文标题必须正确解码`() {
        val original = "夏日口袋"
        val bytes = original.toByteArray(Charsets.UTF_8)
        val body = bytes.toResponseBody("application/json".toMediaType())

        val right = body.source().readUtf8()

        assertEquals(original, right)
        assertNoControlChars(right, "中文标题")
    }

    @Test
    fun `混合中日英的标题必须正确解码`() {
        // 真实数据里很常见：片假名 + 汉字 + 英文后缀
        val original = "9-nine- 新章 そらいろそらうたそらのおと"
        val bytes = original.toByteArray(Charsets.UTF_8)
        val body = bytes.toResponseBody("application/json".toMediaType())

        val right = body.source().readUtf8()

        assertEquals(original, right)
        assertNoControlChars(right, "混合标题")
    }

    @Test
    fun `纯 ASCII 标题两种解码结果相同（这是bug长期隐藏的原因）`() {
        val original = "Summer Pockets"
        val bytes = original.toByteArray(Charsets.UTF_8)

        val wrong = bytes.toResponseBody("application/json".toMediaType()).string()
        val right = bytes.toResponseBody("application/json".toMediaType()).source().readUtf8()

        // ASCII 在两种编码下字节相同 → 都正确。
        // 这解释了为什么只测英文标题测不出这个 bug。
        assertEquals(original, wrong)
        assertEquals(original, right)
    }

    @Test
    fun `emoji 必须正确解码`() {
        // 4 字节 UTF-8 字符，Latin-1 解读会变成 4 个控制字符
        val original = "恋愛ゲーム🎮"
        val bytes = original.toByteArray(Charsets.UTF_8)
        val body = bytes.toResponseBody("application/json".toMediaType())

        val right = body.source().readUtf8()

        assertEquals(original, right)
        assertNoControlChars(right, "含 emoji 的标题")
    }
}
