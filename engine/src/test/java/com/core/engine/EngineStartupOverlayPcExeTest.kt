package com.core.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 1.7.6 引擎失败页「用电脑模式运行」按钮：只有文件夹（或下一层）里有真正的游戏 .exe 才显示。
 * 安装 / 卸载 / 运行库这类 .exe 不算。
 */
class EngineStartupOverlayPcExeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun touch(dir: File, name: String): File =
        File(dir, name).apply { parentFile?.mkdirs(); writeText("x") }

    @Test
    fun gameExeInRoot_isFound() {
        val dir = tmp.newFolder("g1")
        touch(dir, "data.xp3")
        touch(dir, "Game.EXE")
        assertTrue(EngineStartupOverlay.hasPcExe(dir))
    }

    @Test
    fun gameExeOneLevelDown_isFound() {
        val dir = tmp.newFolder("g2")
        touch(File(dir, "sub"), "start.exe")
        assertTrue(EngineStartupOverlay.hasPcExe(dir))
    }

    @Test
    fun gameExeTwoLevelsDown_isNotFound() {
        val dir = tmp.newFolder("g3")
        touch(File(dir, "a/b"), "start.exe")
        assertFalse(EngineStartupOverlay.hasPcExe(dir))
    }

    @Test
    fun onlyInstallerAndRuntimes_isNotFound() {
        val dir = tmp.newFolder("g4")
        for (n in listOf("setup.exe", "Setup_x64.exe", "uninst.exe", "unins000.exe", "config.exe",
            "vcredist_x86.exe", "DXSETUP.exe", "dxwebsetup.exe", "UnityCrashHandler64.exe")) {
            touch(dir, n)
        }
        assertFalse(EngineStartupOverlay.hasPcExe(dir))
    }

    @Test
    fun noExe_isNotFound() {
        val dir = tmp.newFolder("g5")
        touch(dir, "0.txt")
        touch(dir, "arc.nsa")
        touch(dir, ".exe")
        assertFalse(EngineStartupOverlay.hasPcExe(dir))
    }

    @Test
    fun folderNamedExe_isIgnored() {
        val dir = tmp.newFolder("g6")
        File(dir, "game.exe").mkdirs()
        assertFalse(EngineStartupOverlay.hasPcExe(dir))
    }
}