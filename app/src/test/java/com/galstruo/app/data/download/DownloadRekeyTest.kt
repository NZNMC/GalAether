package com.galstruo.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** 「改成正确的游戏」之后下载记录跟着换游戏 */
class DownloadRekeyTest {

    private fun rec(url: String, gid: Long?, name: String? = null, cover: String? = null) =
        DownloadRecord(url = url, fileName = "$url.7z", typeLabel = "游戏本体", gid = gid, gameName = name, coverUrl = cover)

    @Test
    fun onlyOldGidRecordsAreMoved() {
        val list = listOf(rec("a", -3, "旧"), rec("b", 11843, "命运石之门"), rec("c", -3, "旧"), rec("d", null))
        val (out, n) = rekeyRecordList(list, -3, 555, "女装山脉", "cover.jpg")
        assertEquals(2, n)
        assertEquals(listOf("a", "b", "c", "d"), out.map { it.url })
        assertEquals(listOf<Long?>(555, 11843, 555, null), out.map { it.gid })
        assertEquals("女装山脉", out[0].gameName)
        assertEquals("cover.jpg", out[2].coverUrl)
        assertSame(list[1], out[1])
        assertSame(list[3], out[3])
    }

    @Test
    fun nullNameAndCoverKeepOldValues() {
        val (out, n) = rekeyRecordList(listOf(rec("a", 7, "原名", "old.jpg")), 7, 8, null, null)
        assertEquals(1, n)
        assertEquals(8L, out[0].gid)
        assertEquals("原名", out[0].gameName)
        assertEquals("old.jpg", out[0].coverUrl)
    }

    @Test
    fun noMatchChangesNothing() {
        val list = listOf(rec("a", 1), rec("b", 2))
        val (out, n) = rekeyRecordList(list, 99, 100, "x", "y")
        assertEquals(0, n)
        assertEquals(list, out)
    }
}