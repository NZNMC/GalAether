package com.galstruo.app.data.library

import com.galstruo.app.engine.GameScanner
import com.galstruo.app.ui.components.normalizeLocalPath
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 1.7.5「运行方式」（自动 / 安卓引擎 / 电脑模式）的纯逻辑测试：
 * - [RunMode] 的取值、文字、顺序（存盘用的常量值绝对不能改）
 * - 老数据没有 runMode 字段也能正常读（= 自动，不用迁移）
 * - 「改成正确的游戏」合并时运行方式跟着本地文件夹走
 * - [normalizeLocalPath] 路径规整（同一个文件夹不同写法要对得上）
 * - [GameScanner.pickPcExe] 电脑模式挑 exe 的规则
 */
class RunModeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // ============================================================
    // RunMode
    // ============================================================

    @Test
    fun `RunMode 存盘用的常量值不能改`() {
        assertEquals("ANDROID", RunMode.ANDROID)
        assertEquals("PC", RunMode.PC)
    }

    @Test
    fun `normalize 只认 ANDROID 和 PC 其余都当自动`() {
        assertEquals(RunMode.ANDROID, RunMode.normalize("ANDROID"))
        assertEquals(RunMode.PC, RunMode.normalize("PC"))
        assertNull(RunMode.normalize(null))
        assertNull(RunMode.normalize(""))
        assertNull(RunMode.normalize("pc"))
        assertNull(RunMode.normalize("WINE"))
    }

    @Test
    fun `label 和 hint 覆盖三种取值 未知值回退自动`() {
        assertEquals("自动", RunMode.label(null))
        assertEquals("安卓引擎", RunMode.label(RunMode.ANDROID))
        assertEquals("电脑模式", RunMode.label(RunMode.PC))
        assertEquals("自动", RunMode.label("乱写的值"))
        val hints = RunMode.choices.map { RunMode.hint(it) }
        assertTrue(hints.all { it.isNotBlank() })
        assertEquals(3, hints.distinct().size)
        assertEquals(RunMode.hint(null), RunMode.hint("乱写的值"))
    }

    @Test
    fun `choices 顺序是 自动 安卓引擎 电脑模式`() {
        assertEquals(listOf(null, RunMode.ANDROID, RunMode.PC), RunMode.choices)
    }

    // ============================================================
    // 存盘兼容（Gson）
    // ============================================================

    @Test
    fun `新建条目默认是自动`() {
        assertNull(LibraryEntry().runMode)
    }

    @Test
    fun `老数据没有 runMode 字段 读出来是自动`() {
        val e = Gson().fromJson("""{"gid":7,"name":"老游戏","localPath":"/sdcard/g"}""", LibraryEntry::class.java)
        assertEquals(7L, e.gid)
        assertEquals("/sdcard/g", e.localPath)
        assertNull(e.runMode)
        assertEquals("自动", RunMode.label(e.runMode))
    }

    @Test
    fun `runMode 写进 JSON 再读回来不变`() {
        val gson = Gson()
        val src = LibraryEntry(gid = 3, name = "n", localPath = "/sdcard/pc", runMode = RunMode.PC)
        val back = gson.fromJson(gson.toJson(src), LibraryEntry::class.java)
        assertEquals(RunMode.PC, back.runMode)
        assertEquals(src, back)
    }

    @Test
    fun `JSON 里的怪值经 normalize 后当自动`() {
        val e = Gson().fromJson("""{"gid":1,"runMode":"WINE"}""", LibraryEntry::class.java)
        assertNull(RunMode.normalize(e.runMode))
        assertEquals("自动", RunMode.label(e.runMode))
    }

    // ============================================================
    // 「改成正确的游戏」合并（LibraryStore.mergeRekey）
    // ============================================================

    private fun le(gid: Long, path: String? = null, mode: String? = null) = LibraryEntry(
        gid = gid, name = "g", localPath = path, runMode = mode,
        addedAt = 1000, updatedAt = 1000,
    )

    @Test
    fun `rekey 旧条目有本地目录 用旧条目的运行方式`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g", mode = RunMode.PC),
            le(11843, path = "/sdcard/other", mode = RunMode.ANDROID),
            le(11843),
            now = 1,
        )
        assertEquals("/sdcard/g", m.localPath)
        assertEquals(RunMode.PC, m.runMode)
    }

    @Test
    fun `rekey 旧条目有目录但没设置 结果是自动 不会借用别人的设置`() {
        val m = LibraryStore.mergeRekey(
            le(-5, path = "/sdcard/g"),
            le(9, path = "/sdcard/other", mode = RunMode.ANDROID),
            le(9, mode = RunMode.PC),
            now = 1,
        )
        assertEquals("/sdcard/g", m.localPath)
        assertNull(m.runMode)
    }

    @Test
    fun `rekey 旧条目没有本地目录 用已有条目的运行方式`() {
        val m = LibraryStore.mergeRekey(
            le(-5),
            le(200, path = "/sdcard/x", mode = RunMode.ANDROID),
            le(200),
            now = 1,
        )
        assertEquals("/sdcard/x", m.localPath)
        assertEquals(RunMode.ANDROID, m.runMode)
    }

    @Test
    fun `rekey 两边都没目录 已有条目没设置时保留旧条目的设置`() {
        assertEquals(RunMode.PC, LibraryStore.mergeRekey(le(-5, mode = RunMode.PC), null, le(9), now = 1).runMode)
        assertEquals(RunMode.PC, LibraryStore.mergeRekey(le(-5, mode = RunMode.PC), le(9), le(9), now = 1).runMode)
    }

    @Test
    fun `rekey 谁都没设置 结果还是自动`() {
        assertNull(LibraryStore.mergeRekey(le(-5, path = "/a"), le(9, path = "/b"), le(9), now = 1).runMode)
        assertNull(LibraryStore.mergeRekey(le(-5), null, le(9), now = 1).runMode)
    }

    // ============================================================
    // 路径规整（normalizeLocalPath）
    // ============================================================

    @Test
    fun `normalizeLocalPath 空的一律 null`() {
        assertNull(normalizeLocalPath(null))
        assertNull(normalizeLocalPath(""))
        assertNull(normalizeLocalPath("   "))
        assertNull(normalizeLocalPath("/"))
    }

    @Test
    fun `normalizeLocalPath 去掉两头空白和末尾斜杠`() {
        assertEquals("/sdcard/Galgame/sg", normalizeLocalPath("/sdcard/Galgame/sg/"))
        assertEquals("/sdcard/Galgame/sg", normalizeLocalPath("  /sdcard/Galgame/sg  "))
        assertEquals("/sdcard/a", normalizeLocalPath("/sdcard/a//"))
        assertEquals("D:\\games\\x", normalizeLocalPath("D:\\games\\x\\"))
        assertEquals("/sdcard/a", normalizeLocalPath("/sdcard/a"))
    }

    @Test
    fun `同一个文件夹不同写法 规整后相等 不同文件夹不相等`() {
        assertEquals(normalizeLocalPath("/sdcard/g"), normalizeLocalPath("/sdcard/g/"))
        assertNotEquals(normalizeLocalPath("/sdcard/g"), normalizeLocalPath("/sdcard/g2"))
    }

    // ============================================================
    // 电脑模式挑 exe（GameScanner.pickPcExe / hasPcExe）
    // ============================================================

    private fun put(dir: File, name: String, size: Int): File =
        File(dir, name).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(size))
        }

    @Test
    fun `pickPcExe 跳过安装 卸载 运行库 崩溃上报`() {
        val d = tmp.newFolder("SomeGame")
        put(d, "setup.exe", 5000)
        put(d, "unins000.exe", 4000)
        put(d, "UnityCrashHandler64.exe", 3000)
        put(d, "vcredist_x64.exe", 6000)
        put(d, "config.exe", 2000)
        put(d, "play.exe", 100)
        assertEquals("play.exe", GameScanner.pickPcExe(d)?.name)
        assertTrue(GameScanner.hasPcExe(d))
    }

    @Test
    fun `pickPcExe 和文件夹同名的优先 不管大小`() {
        val d = tmp.newFolder("Sakura")
        put(d, "sakura.exe", 10)
        put(d, "launcher.exe", 9000)
        assertEquals("sakura.exe", GameScanner.pickPcExe(d)?.name)
    }

    @Test
    fun `pickPcExe 没有同名的就取最大的`() {
        val d = tmp.newFolder("X")
        put(d, "a.exe", 10)
        put(d, "b.exe", 900)
        put(d, "c.exe", 50)
        assertEquals("b.exe", GameScanner.pickPcExe(d)?.name)
    }

    @Test
    fun `pickPcExe 大写扩展名也认`() {
        val d = tmp.newFolder("Up")
        put(d, "GAME.EXE", 10)
        assertEquals("GAME.EXE", GameScanner.pickPcExe(d)?.name)
    }

    @Test
    fun `pickPcExe 这层没有就往下找一层子文件夹`() {
        val d = tmp.newFolder("Outer")
        put(d, "readme.txt", 10)
        put(File(d, "Game"), "Game.exe", 10)
        val exe = GameScanner.pickPcExe(d)
        assertEquals("Game.exe", exe?.name)
        assertEquals("Game", exe?.parentFile?.name)
    }

    @Test
    fun `pickPcExe 这层有 exe 就不往下找`() {
        val d = tmp.newFolder("Top")
        put(d, "small.exe", 10)
        put(File(d, "sub"), "big.exe", 9999)
        assertEquals("small.exe", GameScanner.pickPcExe(d)?.name)
    }

    @Test
    fun `pickPcExe 多个子文件夹各有主程序时需要手选`() {
        val d = tmp.newFolder("Multi")
        put(File(d, "b_dir"), "two.exe", 10)
        put(File(d, "a_dir"), "one.exe", 10)
        assertNull(GameScanner.pickPcExe(d))
        assertEquals("two.exe", GameScanner.selectedPcExe(d, "b_dir/two.exe")?.name)
    }

    @Test
    fun `只有安装包没有能玩的 exe`() {
        val d = tmp.newFolder("OnlyInstaller")
        put(d, "setup.exe", 100)
        put(d, "data.bin", 10)
        assertNull(GameScanner.pickPcExe(d))
        assertFalse(GameScanner.hasPcExe(d))
    }

    @Test
    fun `安卓游戏文件夹没有 exe`() {
        val d = tmp.newFolder("OnsGame")
        put(d, "0.txt", 10)
        put(d, "arc.nsa", 100)
        assertFalse(GameScanner.hasPcExe(d))
    }

    @Test
    fun `文件夹不存在或是空的 不崩 返回 null`() {
        assertNull(GameScanner.pickPcExe(File(tmp.root, "nope")))
        assertNull(GameScanner.pickPcExe(tmp.newFolder("Empty")))
    }

    @Test
    fun `名字叫 xxx exe 的文件夹不算 exe`() {
        val d = tmp.newFolder("DirTrap")
        File(d, "fake.exe").mkdirs()
        assertNull(GameScanner.pickPcExe(d))
    }
}
