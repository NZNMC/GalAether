package com.galstruo.app.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LibraryEntry] 派生展示值的回归测试。
 *
 * 与同目录的 `LibraryStoreTest` 互补:那个测 [PlayStatus] 契约与 [LibraryEntry]
 * 的少量 getter,这里专钉**已经修掉的格式化缺陷**,防止被"简化"回去。
 *
 * [LibraryEntry] 是纯 data class,`canLaunch` 虽然做 IO 但不触碰
 * `GalAetherApp.appContext`,所以普通 JVM 单测能直接跑。
 */
class LibraryEntryLabelTest {

    private fun entry(minutes: Int) = LibraryEntry(gid = 1, name = "测试", playtimeMinutes = minutes)

    // ============================================================
    // playtimeLabel:整点不能带 ".0"
    // ============================================================

    @Test
    fun `整点时长不带小数位`() {
        assertEquals("1h", entry(60).playtimeLabel)
        assertEquals("2h", entry(120).playtimeLabel)
        assertEquals("5h", entry(300).playtimeLabel)
        assertEquals("24h", entry(1440).playtimeLabel)
    }

    /**
     * 这条是本次修复的核心。
     *
     * 旧实现 `if (m == 0) "${h}h" else "$h.${m * 10 / 60}h"` 判的是
     * **分钟余数是否为 0**,而小数位是 `m * 10 / 60`。于是 301 分钟:
     * 余数 1 ≠ 0 → 走进小数分支 → 小数位 `1 * 10 / 60 = 0` → 输出 `"5.0h"`。
     * 而它上面的 300 分钟输出 `"5h"`。同一档内两种格式并存。
     */
    @Test
    fun `小数位算出 0 时退化成整数`() {
        assertEquals("5h", entry(300).playtimeLabel)
        assertEquals("5h", entry(301).playtimeLabel)
        assertEquals("5h", entry(305).playtimeLabel)
        // 余数够大、小数位非 0 时才保留小数
        assertEquals("5.5h", entry(330).playtimeLabel)
    }

    @Test
    fun `小数位取值正确`() {
        assertEquals("1.5h", entry(90).playtimeLabel)
        assertEquals("3.3h", entry(200).playtimeLabel)   // 200 = 3h20m → 20*10/60 = 3
        assertEquals("3.9h", entry(239).playtimeLabel)   // 239 = 3h59m → 59*10/60 = 9
    }

    @Test
    fun `不足一小时用分钟且零时长是空串`() {
        assertEquals("", entry(0).playtimeLabel)
        assertEquals("", entry(-5).playtimeLabel)        // 负数(手改时长可能产生)也不该显示
        assertEquals("1m", entry(1).playtimeLabel)
        assertEquals("45m", entry(45).playtimeLabel)
        assertEquals("59m", entry(59).playtimeLabel)
    }

    // ============================================================
    // hasRating / hasPlaytime 边界
    // ============================================================

    @Test
    fun `评分与时长的是否有值边界`() {
        assertFalse(LibraryEntry(gid = 1, name = "a", rating = 0).hasRating)
        assertTrue(LibraryEntry(gid = 1, name = "a", rating = 1).hasRating)
        assertFalse(entry(0).hasPlaytime)
        assertTrue(entry(1).hasPlaytime)
    }

    // ============================================================
    // canLaunch:必须真的看文件系统,不只看路径非空
    // ============================================================

    @Test
    fun `路径为空或空白时不可启动`() {
        assertFalse(LibraryEntry(gid = 1, name = "a", localPath = null).canLaunch)
        assertFalse(LibraryEntry(gid = 1, name = "a", localPath = "").canLaunch)
        assertFalse(LibraryEntry(gid = 1, name = "a", localPath = "   ").canLaunch)
    }

    @Test
    fun `目录不存在时不可启动`() {
        // 用户删了游戏文件但库记录还在 —— 按钮不能出现
        assertFalse(
            LibraryEntry(
                gid = 1,
                name = "a",
                localPath = "/definitely/not/a/real/path/gal-audit-$${System.nanoTime()}",
            ).canLaunch
        )
    }

    @Test
    fun `真实存在的目录才可启动`() {
        val dir = java.io.File(
            System.getProperty("java.io.tmpdir"),
            "gal-audit-${System.nanoTime()}",
        )
        assertTrue("测试目录应能创建", dir.mkdirs())
        try {
            assertTrue(LibraryEntry(gid = 1, name = "a", localPath = dir.absolutePath).canLaunch)
        } finally {
            dir.delete()
        }
        // 目录删掉后立刻失效
        assertFalse(LibraryEntry(gid = 1, name = "a", localPath = dir.absolutePath).canLaunch)
    }

    @Test
    fun `路径指向文件而不是目录时不可启动`() {
        val f = java.io.File.createTempFile("gal-audit", ".txt")
        try {
            // 引擎要的是游戏根**目录**,一个普通文件不是可启动目标
            assertFalse(LibraryEntry(gid = 1, name = "a", localPath = f.absolutePath).canLaunch)
        } finally {
            f.delete()
        }
    }
}
