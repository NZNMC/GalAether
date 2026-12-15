package com.galstruo.app.data.library

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 电脑模式「游戏语言」（日文 / 简体 / 繁体 / 英文 / 韩文）的纯逻辑测试：
 * - [PcLocale] 存盘常量、文字、顺序（常量值会传给内置 Winlator，绝对不能改）
 * - 老数据没有 pcLocale 字段也能读（= 日文，不用迁移）
 * - 「改成正确的游戏」合并时语言跟着本地文件夹走
 */
class PcLocaleTest {

    @Test
    fun `存盘用的常量值不能改`() {
        assertEquals("ja_JP", PcLocale.JA)
        assertEquals("zh_CN", PcLocale.ZH_CN)
        assertEquals("zh_TW", PcLocale.ZH_TW)
        assertEquals("en_US", PcLocale.EN)
        assertEquals("ko_KR", PcLocale.KO)
        assertEquals(PcLocale.JA, PcLocale.DEFAULT)
    }

    @Test
    fun `normalize 认五种语言 其余都当日文`() {
        for (v in PcLocale.choices) assertEquals(v, PcLocale.normalize(v))
        assertEquals(PcLocale.JA, PcLocale.normalize(null))
        assertEquals(PcLocale.JA, PcLocale.normalize(""))
        assertEquals(PcLocale.JA, PcLocale.normalize("fr_FR"))
        assertEquals(PcLocale.JA, PcLocale.normalize("乱写的值"))
    }

    @Test
    fun `label 五种都有文字 且互不相同`() {
        assertEquals("日文", PcLocale.label(PcLocale.JA))
        assertEquals("简体中文", PcLocale.label(PcLocale.ZH_CN))
        assertEquals("繁体中文", PcLocale.label(PcLocale.ZH_TW))
        assertEquals("英文", PcLocale.label(PcLocale.EN))
        assertEquals("韩文", PcLocale.label(PcLocale.KO))
        assertEquals("日文", PcLocale.label(null))
        assertEquals("日文", PcLocale.label("乱写的值"))
        assertEquals(5, PcLocale.choices.map { PcLocale.label(it) }.distinct().size)
    }

    @Test
    fun `hint 五种都有说明 且互不相同 未知值回退日文`() {
        val hints = PcLocale.choices.map { PcLocale.hint(it) }
        assertTrue(hints.all { it.isNotBlank() })
        assertEquals(5, hints.distinct().size)
        assertEquals(PcLocale.hint(PcLocale.JA), PcLocale.hint(null))
        assertEquals(PcLocale.hint(PcLocale.JA), PcLocale.hint("乱写的值"))
    }

    @Test
    fun `choices 顺序是 日文 简体 繁体 英文 韩文`() {
        assertEquals(
            listOf(PcLocale.JA, PcLocale.ZH_CN, PcLocale.ZH_TW, PcLocale.EN, PcLocale.KO),
            PcLocale.choices,
        )
    }

    // ============================================================
    // 存盘兼容（Gson）
    // ============================================================

    @Test
    fun `新建条目默认是 null 也就是日文`() {
        assertNull(LibraryEntry().pcLocale)
        assertEquals("日文", PcLocale.label(LibraryEntry().pcLocale))
    }

    @Test
    fun `老数据没有 pcLocale 字段 读出来是日文`() {
        val e = Gson().fromJson("""{"gid":7,"name":"老游戏","runMode":"PC"}""", LibraryEntry::class.java)
        assertEquals(7L, e.gid)
        assertNull(e.pcLocale)
        assertEquals(PcLocale.JA, PcLocale.normalize(e.pcLocale))
    }

    @Test
    fun `pcLocale 写进 JSON 再读回来不变`() {
        val gson = Gson()
        for (v in listOf(PcLocale.ZH_CN, PcLocale.ZH_TW, PcLocale.EN, PcLocale.KO)) {
            val src = LibraryEntry(gid = 3, name = "n", localPath = "/sdcard/pc", runMode = RunMode.PC, pcLocale = v)
            val back = gson.fromJson(gson.toJson(src), LibraryEntry::class.java)
            assertEquals(v, back.pcLocale)
            assertEquals(src, back)
        }
    }

    @Test
    fun `JSON 里的怪值经 normalize 后当日文`() {
        val e = Gson().fromJson("""{"gid":1,"pcLocale":"de_DE"}""", LibraryEntry::class.java)
        assertEquals(PcLocale.JA, PcLocale.normalize(e.pcLocale))
    }

    // ============================================================
    // 「改成正确的游戏」合并（LibraryStore.mergeRekey）
    // ============================================================

    private fun le(gid: Long, path: String? = null, loc: String? = null) = LibraryEntry(
        gid = gid, name = "g", localPath = path, pcLocale = loc,
        addedAt = 1000, updatedAt = 1000,
    )

    @Test
    fun `rekey 旧条目有本地目录 用旧条目的语言`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g", loc = PcLocale.KO),
            le(9, path = "/sdcard/other", loc = PcLocale.EN),
            le(9),
            now = 1,
        )
        assertEquals("/sdcard/g", m.localPath)
        assertEquals(PcLocale.KO, m.pcLocale)
    }

    @Test
    fun `rekey 旧条目有目录但没设置 结果是日文 不借用别人的设置`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g"),
            le(9, path = "/sdcard/other", loc = PcLocale.ZH_TW),
            le(9),
            now = 1,
        )
        assertNull(m.pcLocale)
    }

    @Test
    fun `rekey 旧条目没目录 用库里已有条目的语言 都没有就用旧的`() {
        assertEquals(
            PcLocale.ZH_TW,
            LibraryStore.mergeRekey(le(-5, loc = PcLocale.EN), le(9, path = "/x", loc = PcLocale.ZH_TW), le(9), now = 1).pcLocale,
        )
        assertEquals(
            PcLocale.EN,
            LibraryStore.mergeRekey(le(-5, loc = PcLocale.EN), le(9, path = "/x"), le(9), now = 1).pcLocale,
        )
        assertEquals(
            PcLocale.KO,
            LibraryStore.mergeRekey(le(-5, loc = PcLocale.KO), null, le(9), now = 1).pcLocale,
        )
    }
}
