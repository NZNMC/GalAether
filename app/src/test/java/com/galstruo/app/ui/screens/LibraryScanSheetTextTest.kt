package com.galstruo.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** 扫描面板里给用户看的文字：文件夹名字 + 扫描结果 */
class LibraryScanSheetTextTest {

    private val ext = "com.android.externalstorage.documents"
    private val dl = "com.android.providers.downloads.documents"

    // ---------- 文件夹名字 ----------

    @Test fun nullOrBlankDocIdGivesNull() {
        assertNull(scanFolderLabelOf(ext, null))
        assertNull(scanFolderLabelOf(ext, ""))
        assertNull(scanFolderLabelOf(null, "   "))
    }

    @Test fun primaryRootIsPhoneStorage() {
        assertEquals("手机存储", scanFolderLabelOf(ext, "primary:"))
    }

    @Test fun primarySubFolder() {
        assertEquals("手机存储/Games", scanFolderLabelOf(ext, "primary:Games"))
        assertEquals("手机存储/Games/Gal", scanFolderLabelOf(ext, "primary:Games/Gal"))
    }

    @Test fun primaryIsCaseInsensitive() {
        assertEquals("手机存储/A", scanFolderLabelOf(ext, "PRIMARY:A"))
    }

    @Test fun trailingSlashIsTrimmed() {
        assertEquals("手机存储/Games", scanFolderLabelOf(ext, "primary:Games/"))
    }

    @Test fun sdCardRootAndSub() {
        assertEquals("存储卡", scanFolderLabelOf(ext, "1A2B-3C4D:"))
        assertEquals("存储卡/Games", scanFolderLabelOf(ext, "1A2B-3C4D:Games"))
    }

    @Test fun downloadsRawPathShowsRealPlace() {
        assertEquals(
            "手机存储/Download/gal",
            scanFolderLabelOf(dl, "raw:/storage/emulated/0/Download/gal"),
        )
    }

    @Test fun rawPhoneRootIsPhoneStorage() {
        assertEquals("手机存储", scanFolderLabelOf(dl, "raw:/storage/emulated/0"))
        assertEquals("手机存储", scanFolderLabelOf(dl, "raw:/storage/emulated/0/"))
    }

    @Test fun downloadsIdIsDownloadFolder() {
        assertEquals("下载文件夹", scanFolderLabelOf(dl, "msd:123"))
    }

    @Test fun downloadsTreeRootWithoutColonIsDownloadFolder() {
        assertEquals("下载文件夹", scanFolderLabelOf(dl, "downloads"))
    }

    @Test fun unknownIdWithoutColonIsKept() {
        assertEquals("something", scanFolderLabelOf("com.example.docs", "something"))
    }

    // ---------- 扫描结果 ----------

    @Test fun nothingAtAllGivesFriendlyEmptyText() {
        assertEquals("没在这些文件夹里找到能玩的游戏。", buildScanResultText(null, emptyList()))
        assertEquals("没在这些文件夹里找到能玩的游戏。", buildScanResultText("  ", emptyList()))
    }

    @Test fun summaryOnlyIsPassedThrough() {
        assertEquals("新加了 2 个游戏。", buildScanResultText("新加了 2 个游戏。", emptyList()))
    }

    @Test fun unreadableOnlyNamesTheFolder() {
        val s = buildScanResultText(null, listOf("手机存储/A"))
        assertTrue(s.startsWith("有 1 个文件夹没法直接读取：「手机存储/A」。"))
        assertTrue(s.contains("「存储」"))
        assertFalse(s.contains("所有文件访问"))
        assertFalse(s.contains("没在这些文件夹里找到能玩的游戏"))
        assertFalse(s.startsWith("\n"))
    }

    @Test fun summaryAndUnreadableAreOnSeparateLines() {
        val s = buildScanResultText("新加了 1 个游戏。", listOf("A", "B"))
        assertTrue(s.startsWith("新加了 1 个游戏。\n有 2 个文件夹没法直接读取："))
        assertTrue(s.contains("「A」、「B」"))
    }
}
