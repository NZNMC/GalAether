package com.galstruo.app.data.library

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 电脑模式「居中放大游戏画面」开关的纯逻辑测试：
 * - 默认 null = 开启（老数据不用迁移）
 * - 只有存成 false 才算关闭
 * - JSON 往返不丢
 * - 「改成正确的游戏」合并时开关跟着本地文件夹走
 */
class PcCenterScaleTest {

    /** 和 PcPackUi.pcCenterScaleForPath 一致：null / true 都是开，false 才是关 */
    private fun effective(v: Boolean?) = v != false

    @Test
    fun `新建条目默认是 null 也就是开启`() {
        assertNull(LibraryEntry().pcCenterScale)
        assertTrue(effective(LibraryEntry().pcCenterScale))
    }

    @Test
    fun `只有 false 才算关闭`() {
        assertTrue(effective(null))
        assertTrue(effective(true))
        assertFalse(effective(false))
    }

    @Test
    fun `老数据没有 pcCenterScale 字段 读出来是开启`() {
        val e = Gson().fromJson("""{"gid":7,"name":"老游戏","runMode":"PC"}""", LibraryEntry::class.java)
        assertEquals(7L, e.gid)
        assertNull(e.pcCenterScale)
        assertTrue(effective(e.pcCenterScale))
    }

    @Test
    fun `pcCenterScale 写进 JSON 再读回来不变`() {
        val gson = Gson()
        for (v in listOf<Boolean?>(null, true, false)) {
            val src = LibraryEntry(gid = 3, name = "n", localPath = "/sdcard/pc", runMode = RunMode.PC, pcCenterScale = v)
            val back = gson.fromJson(gson.toJson(src), LibraryEntry::class.java)
            assertEquals(v, back.pcCenterScale)
            assertEquals(src, back)
        }
    }

    @Test
    fun `语言和居中两个设置互不影响`() {
        val gson = Gson()
        val src = LibraryEntry(gid = 4, name = "n", runMode = RunMode.PC, pcLocale = PcLocale.ZH_CN, pcCenterScale = false)
        val back = gson.fromJson(gson.toJson(src), LibraryEntry::class.java)
        assertEquals(PcLocale.ZH_CN, back.pcLocale)
        assertEquals(false, back.pcCenterScale)
    }

    // ============================================================
    // 「改成正确的游戏」合并（LibraryStore.mergeRekey）
    // ============================================================

    private fun le(gid: Long, path: String? = null, center: Boolean? = null) = LibraryEntry(
        gid = gid, name = "g", localPath = path, pcCenterScale = center,
        addedAt = 1000, updatedAt = 1000,
    )

    @Test
    fun `rekey 旧条目有本地目录 用旧条目的设置`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g", center = false),
            le(9, path = "/sdcard/other", center = true),
            le(9),
            now = 1,
        )
        assertEquals("/sdcard/g", m.localPath)
        assertEquals(false, m.pcCenterScale)
    }

    @Test
    fun `rekey 旧条目有目录但没设置 结果是开启 不借用别人的关闭`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g"),
            le(9, path = "/sdcard/other", center = false),
            le(9),
            now = 1,
        )
        assertNull(m.pcCenterScale)
        assertTrue(effective(m.pcCenterScale))
    }

    @Test
    fun `rekey 旧条目没目录 用库里已有条目的设置 都没有就用旧的`() {
        assertEquals(
            false,
            LibraryStore.mergeRekey(le(-5, center = true), le(9, path = "/x", center = false), le(9), now = 1).pcCenterScale,
        )
        assertEquals(
            false,
            LibraryStore.mergeRekey(le(-5, center = false), le(9, path = "/x"), le(9), now = 1).pcCenterScale,
        )
        assertEquals(
            false,
            LibraryStore.mergeRekey(le(-5, center = false), null, le(9), now = 1).pcCenterScale,
        )
    }
}