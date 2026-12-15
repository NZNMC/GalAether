package com.galstruo.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PC 游戏挂载盘符计算（EngineDispatcher.pcDrivesFor / parseDrives）。
 *
 * Winlator 的 unixToDOSPath 取第一个路径是目标前缀的盘符，
 * 所以这里重点验证：已覆盖时不改动、未覆盖时新盘符放最前、满 8 个时的淘汰规则。
 */
class PcDrivesTest {
    private val dl = "/storage/emulated/0/Download"
    private val internal = "/storage/emulated/0"
    private val defaults = "D:${dl}E:$internal"

    @Test
    fun parseDefaultDrives() {
        assertEquals(listOf('D' to dl, 'E' to internal), EngineDispatcher.parseDrives(defaults))
    }

    @Test
    fun parseEmptyDrives() {
        assertTrue(EngineDispatcher.parseDrives("").isEmpty())
    }

    @Test
    fun gameInDownloadKeepsDrives() {
        assertEquals(defaults, EngineDispatcher.pcDrivesFor(defaults, "$dl/MyGame"))
    }

    @Test
    fun gameInInternalStorageKeepsDrives() {
        assertEquals(defaults, EngineDispatcher.pcDrivesFor(defaults, "$internal/Games/X"))
    }

    @Test
    fun trailingSlashIsIgnored() {
        assertEquals(defaults, EngineDispatcher.pcDrivesFor(defaults, "$dl/MyGame/"))
    }

    @Test
    fun sdCardGameGetsNewLetterFirst() {
        assertEquals(
            "F:/storage/ABCD-1234/Games/X" + defaults,
            EngineDispatcher.pcDrivesFor(defaults, "/storage/ABCD-1234/Games/X"),
        )
    }

    @Test
    fun prefixWithoutFolderBoundaryIsNotTrusted() {
        assertEquals(
            "E:/sdcard/GamesD:/sdcard/Gam",
            EngineDispatcher.pcDrivesFor("D:/sdcard/Gam", "/sdcard/Games"),
        )
    }

    @Test
    fun existingExactMappingIsMovedFirst() {
        assertEquals(
            "F:/mnt/gameD:/mnt/ga",
            EngineDispatcher.pcDrivesFor("D:/mnt/gaF:/mnt/game", "/mnt/game"),
        )
    }

    @Test
    fun fullDrivesEvictLastNonDE() {
        val full = "D:/aE:/bF:/cG:/dH:/eI:/fJ:/gK:/h"
        val out = EngineDispatcher.pcDrivesFor(full, "/z")
        assertEquals("K:/zD:/aE:/bF:/cG:/dH:/eI:/fJ:/g", out)
        assertEquals(8, EngineDispatcher.parseDrives(out!!).size)
    }

    @Test
    fun nullDrivesStartFromD() {
        assertEquals("D:/storage/X", EngineDispatcher.pcDrivesFor(null, "/storage/X"))
    }

    @Test
    fun badPathsReturnNull() {
        assertNull(EngineDispatcher.pcDrivesFor(defaults, "/storage/x:y"))
        assertNull(EngineDispatcher.pcDrivesFor(defaults, ""))
        assertNull(EngineDispatcher.pcDrivesFor(defaults, "/"))
    }
}
