package com.galstruo.app.data.download

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.2 给 DownloadRecord 加了 savedPath。
 * 旧版本写下的 download_records.json 没有这个字段，必须能正常读出来，
 * 而且读出来的 savedPath 是 null（= 文件仍在应用私有目录）。
 */
class DownloadRecordCompatTest {

    private val gson = Gson()
    private val listType = object : TypeToken<List<DownloadRecord>>() {}.type

    @Test
    fun oldJsonWithoutSavedPath_loadsWithNull() {
        val old = """[{"url":"https://x/a.7z","fileName":"a.7z","typeLabel":"游戏本体",
            "fileSize":123,"time":1,"state":"DONE","archived":false,
            "gid":42,"gameName":"测试","coverUrl":null}]"""
        val list: List<DownloadRecord> = gson.fromJson(old, listType)
        assertEquals(1, list.size)
        val r = list[0]
        assertNull(r.savedPath)
        assertNull(r.savedUri)
        assertFalse(r.archived)
        assertEquals("a.7z", r.fileName)
        assertEquals(42L, r.gid)
        assertTrue(r.hasGame)
    }

    @Test
    fun veryOldJsonWithoutGameFields_loads() {
        val old = """[{"url":"https://x/b.zip","fileName":"b.zip","typeLabel":"补丁","state":"DONE"}]"""
        val list: List<DownloadRecord> = gson.fromJson(old, listType)
        val r = list[0]
        assertNull(r.savedPath)
        assertNull(r.gid)
        assertFalse(r.hasGame)
    }

    @Test
    fun savedPath_roundTrips() {
        val rec = DownloadRecord(
            url = "https://x/c.rar", fileName = "c.rar", typeLabel = "游戏本体",
            fileSize = 9, state = "DONE", archived = true,
            savedPath = "/storage/emulated/0/Galgame/c.rar",
            savedUri = "content://com.android.externalstorage.documents/tree/primary%3AGalgame/document/primary%3AGalgame%2Fc.rar",
        )
        val json = gson.toJson(listOf(rec))
        val back: List<DownloadRecord> = gson.fromJson(json, listType)
        assertEquals("/storage/emulated/0/Galgame/c.rar", back[0].savedPath)
        assertTrue(back[0].archived)
        assertEquals(rec.savedUri, back[0].savedUri)
        assertEquals(rec.id, back[0].id)
    }
}
