package com.galstruo.app.data.archive

import com.galstruo.app.data.archive.ArchiveNames.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ArchiveNames 是纯字符串逻辑，决定：显不显示「解压」按钮、从哪一卷开始解、
 * 解到哪个文件夹、删除时要删哪几个分卷。这里把每种写法都钉死，防止以后改坏。
 */
class ArchiveNamesTest {

    // ============================================================
    // volume：判断文件身份
    // ============================================================

    @Test
    fun numberedSplitFirstAndOther() {
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.7z.001"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.7z.002"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.zip.001"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.rar.001"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.tar.001"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.7z.010"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.7z.0001"))
    }

    @Test
    fun partRarFirstAndOther() {
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.part1.rar"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.part01.rar"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("游戏.part001.rar"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.part2.rar"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.part10.rar"))
    }

    @Test
    fun oldRarAndZipSplitTailsAreOther() {
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.r00"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.r01"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.z01"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("游戏.z02"))
    }

    @Test
    fun singleArchives() {
        for (name in listOf("游戏.zip", "游戏.rar", "游戏.7z", "游戏.tar", "游戏.tar.gz", "游戏.tgz", "游戏.xz")) {
            assertEquals(name, Volume.SINGLE, ArchiveNames.volume(name))
        }
    }

    @Test
    fun caseInsensitive() {
        assertEquals(Volume.FIRST, ArchiveNames.volume("GAME.7Z.001"))
        assertEquals(Volume.FIRST, ArchiveNames.volume("Game.PART1.RAR"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("GAME.R00"))
        assertEquals(Volume.OTHER, ArchiveNames.volume("GAME.Z01"))
        assertEquals(Volume.SINGLE, ArchiveNames.volume("GAME.ZIP"))
        assertEquals(Volume.SINGLE, ArchiveNames.volume("Game.TAR.GZ"))
    }

    @Test
    fun notArchives() {
        assertNull(ArchiveNames.volume("游戏.001")) // 光秃秃的 .001 故意不认
        assertNull(ArchiveNames.volume("游戏.exe"))
        assertNull(ArchiveNames.volume("readme.txt"))
        assertNull(ArchiveNames.volume(".7z")) // 只有后缀没有名字
        assertNull(ArchiveNames.volume(""))
        assertNull(ArchiveNames.volume("   "))
    }

    @Test
    fun surroundingSpacesIgnored() {
        assertEquals(Volume.SINGLE, ArchiveNames.volume("  游戏.7z  "))
    }

    // ============================================================
    // isArchive / showsExtractButton
    // ============================================================

    @Test
    fun isArchiveCoversEveryVolume() {
        assertTrue(ArchiveNames.isArchive("游戏.7z.002"))
        assertTrue(ArchiveNames.isArchive("游戏.r00"))
        assertTrue(ArchiveNames.isArchive("游戏.zip"))
        assertFalse(ArchiveNames.isArchive("游戏.001"))
        assertFalse(ArchiveNames.isArchive("游戏.apk"))
    }

    @Test
    fun extractButtonOnlyOnSingleOrFirst() {
        assertTrue(ArchiveNames.showsExtractButton("游戏.7z"))
        assertTrue(ArchiveNames.showsExtractButton("游戏.7z.001"))
        assertTrue(ArchiveNames.showsExtractButton("游戏.part1.rar"))
        assertTrue(ArchiveNames.showsExtractButton("游戏.rar"))
        assertFalse(ArchiveNames.showsExtractButton("游戏.7z.002"))
        assertFalse(ArchiveNames.showsExtractButton("游戏.part2.rar"))
        assertFalse(ArchiveNames.showsExtractButton("游戏.r00"))
        assertFalse(ArchiveNames.showsExtractButton("游戏.z01"))
        assertFalse(ArchiveNames.showsExtractButton("游戏.exe"))
    }

    // ============================================================
    // firstVolumeName：从哪一卷开始解
    // ============================================================

    @Test
    fun firstVolumeKeepsDigitWidth() {
        assertEquals("游戏.7z.001", ArchiveNames.firstVolumeName("游戏.7z.003"))
        assertEquals("游戏.7z.0001", ArchiveNames.firstVolumeName("游戏.7z.0042"))
        assertEquals("游戏.part1.rar", ArchiveNames.firstVolumeName("游戏.part3.rar"))
        assertEquals("游戏.part01.rar", ArchiveNames.firstVolumeName("游戏.part10.rar"))
        assertEquals("游戏.7z.001", ArchiveNames.firstVolumeName("游戏.7z.001"))
    }

    @Test
    fun firstVolumeKeepsOriginalCase() {
        assertEquals("Game.Part01.RAR", ArchiveNames.firstVolumeName("Game.Part03.RAR"))
        assertEquals("GAME.7Z.001", ArchiveNames.firstVolumeName("GAME.7Z.002"))
        assertEquals("游戏.rar", ArchiveNames.firstVolumeName("游戏.r05"))
        assertEquals("游戏.RAR", ArchiveNames.firstVolumeName("游戏.R05"))
        assertEquals("game.zip", ArchiveNames.firstVolumeName("game.z01"))
        assertEquals("Game.ZIP", ArchiveNames.firstVolumeName("Game.Z02"))
    }

    @Test
    fun firstVolumeOfSingleIsItself() {
        assertEquals("游戏.7z", ArchiveNames.firstVolumeName("游戏.7z"))
        assertEquals("游戏.7z", ArchiveNames.firstVolumeName("  游戏.7z  "))
        assertNull(ArchiveNames.firstVolumeName("游戏.exe"))
        assertNull(ArchiveNames.firstVolumeName("游戏.001"))
    }

    // ============================================================
    // baseName：去掉后缀和分卷号
    // ============================================================

    @Test
    fun baseNameStripsEverything() {
        assertEquals("游戏", ArchiveNames.baseName("游戏.part1.rar"))
        assertEquals("游戏", ArchiveNames.baseName("游戏.7z.003"))
        assertEquals("游戏", ArchiveNames.baseName("游戏.r00"))
        assertEquals("游戏", ArchiveNames.baseName("游戏.z01"))
        assertEquals("游戏", ArchiveNames.baseName("游戏.7z"))
        assertEquals("游戏", ArchiveNames.baseName("游戏.tar.gz"))
        assertEquals("Game", ArchiveNames.baseName("Game.TAR.GZ"))
        assertEquals("游戏 v1.2", ArchiveNames.baseName("游戏 v1.2.zip"))
    }

    @Test
    fun baseNameOfNonArchive() {
        assertEquals("readme", ArchiveNames.baseName("readme.txt"))
        assertEquals("noext", ArchiveNames.baseName("noext"))
    }

    // ============================================================
    // sameSet：删除时要删的所有分卷
    // ============================================================

    @Test
    fun sameSetNumbered() {
        val all = listOf("游戏.7z.001", "游戏.7z.002", "游戏.7z.003", "游戏.zip", "别的.7z.001", "游戏.7z", "游戏.zip.001")
        val expected = listOf("游戏.7z.001", "游戏.7z.002", "游戏.7z.003")
        assertEquals(expected, ArchiveNames.sameSet("游戏.7z.001", all))
        assertEquals(expected, ArchiveNames.sameSet("游戏.7z.002", all))
    }

    @Test
    fun sameSetPartRarIgnoresCase() {
        val all = listOf("Game.part1.rar", "GAME.PART2.RAR", "Game.part3.rar", "Game.rar", "Other.part1.rar")
        assertEquals(
            listOf("Game.part1.rar", "GAME.PART2.RAR", "Game.part3.rar"),
            ArchiveNames.sameSet("Game.part1.rar", all),
        )
    }

    @Test
    fun sameSetOldRarIncludesFirstRar() {
        val all = listOf("游戏.rar", "游戏.r00", "游戏.r01", "游戏.zip")
        val expected = listOf("游戏.rar", "游戏.r00", "游戏.r01")
        assertEquals(expected, ArchiveNames.sameSet("游戏.rar", all))
        assertEquals(expected, ArchiveNames.sameSet("游戏.r01", all))
    }

    @Test
    fun sameSetZipSplitIncludesZip() {
        val all = listOf("游戏.zip", "游戏.z01", "游戏.z02", "游戏.rar")
        assertEquals(listOf("游戏.zip", "游戏.z01", "游戏.z02"), ArchiveNames.sameSet("游戏.z01", all))
    }

    @Test
    fun sameSetSingleAndFallbacks() {
        assertEquals(listOf("游戏.7z"), ArchiveNames.sameSet("游戏.7z", listOf("游戏.7z", "其他.7z")))
        assertEquals(listOf("readme.txt"), ArchiveNames.sameSet("readme.txt", listOf("readme.txt", "游戏.7z")))
        assertEquals(listOf("游戏.7z.001"), ArchiveNames.sameSet("游戏.7z.001", emptyList()))
    }

    // ============================================================
    // extractDirName / safeDirName：解压文件夹名
    // ============================================================

    @Test
    fun extractDirPrefersGameName() {
        assertEquals("千恋＊万花", ArchiveNames.extractDirName("千恋＊万花", "senren.7z.001"))
        assertEquals("Fate_stay night", ArchiveNames.extractDirName("Fate/stay night", "x.zip"))
    }

    @Test
    fun extractDirFallsBackToFileName() {
        assertEquals("游戏", ArchiveNames.extractDirName("  ", "游戏.part1.rar"))
        assertEquals("Game", ArchiveNames.extractDirName(null, "Game.tar.gz"))
    }

    @Test
    fun safeDirReplacesIllegalChars() {
        assertEquals("a_b_c_d_e_f_g_h_i_j", ArchiveNames.safeDirName("a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("a_b", ArchiveNames.safeDirName("a\u0001b"))
        assertEquals("a_b", ArchiveNames.safeDirName("a\tb"))
        assertEquals("游戏：副标题", ArchiveNames.safeDirName("游戏：副标题")) // 全角冒号合法，保留
    }

    @Test
    fun safeDirTrimsSpacesAndDots() {
        assertEquals("游戏", ArchiveNames.safeDirName("  ..游戏..  "))
    }

    @Test
    fun safeDirBlankUsesFallback() {
        assertEquals("game", ArchiveNames.safeDirName(""))
        assertEquals("game", ArchiveNames.safeDirName("   "))
        assertEquals("game", ArchiveNames.safeDirName("..."))
        assertEquals("x", ArchiveNames.safeDirName("", "x"))
    }

    @Test
    fun safeDirLengthCap() {
        assertEquals(80, ArchiveNames.safeDirName("啊".repeat(100)).length)
    }

    @Test
    fun safeDirDoesNotCutSurrogatePair() {
        val raw = "a".repeat(79) + "\uD83D\uDE00"
        assertEquals("a".repeat(79), ArchiveNames.safeDirName(raw))
    }

    @Test
    fun safeDirTrimsAfterCut() {
        assertEquals("a".repeat(79), ArchiveNames.safeDirName("a".repeat(79) + " b"))
    }
}
