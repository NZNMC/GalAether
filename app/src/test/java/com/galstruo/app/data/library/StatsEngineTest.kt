package com.galstruo.app.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 时长展示与统计聚合的回归测试。
 *
 * 这里锁的都是**会算错数**而不是"看起来不优雅"的行为 ——
 * 每一处都对应一个真实的实现缺陷,修完必须有个测试钉住,
 * 否则下次重构又会被"简化"回去。
 */
class StatsEngineTest {

    // ============================================================
    // 总时长:不能无条件整除丢余数
    // ============================================================

    @Test
    fun `总时长保留一位小数而不是直接截断`() {
        // 旧实现是 (minutes / 60) 整除 → 599 显示成 "9h",少报近 1 小时
        assertEquals("9.9h", stats(599).totalHoursLabel)
        assertEquals("1.5h", stats(90).totalHoursLabel)
        assertEquals("9.9h", stats(599).totalHoursLabel)
    }

    @Test
    fun `总时长整点不显示多余的小数位`() {
        // 300 分钟必须显示 "5h" 而不是 "5.0h"
        assertEquals("5h", stats(300).totalHoursLabel)
        assertEquals("10h", stats(600).totalHoursLabel)
        assertEquals("1h", stats(60).totalHoursLabel)
    }

    @Test
    fun `总时长不足一小时用分钟`() {
        assertEquals("0h", stats(0).totalHoursLabel)
        assertEquals("45m", stats(45).totalHoursLabel)
        assertEquals("59m", stats(59).totalHoursLabel)
    }

    @Test
    fun `总时长跨档边界不跳变`() {
        // 299→4.9h, 300→5h, 301→5.0h 曾经出现 ——
        // 同一个量级里一个写 "5h" 一个写 "5.0h",看起来像两个不同的值
        assertEquals("4.9h", stats(299).totalHoursLabel)
        assertEquals("5h", stats(300).totalHoursLabel)
        // 修完后 301 仍应是 "5h"(小数位算出 0 就退化成整数)
        assertEquals("5h", stats(301).totalHoursLabel)
    }

    // ============================================================
    // 月度完成:只统计本年度
    // ============================================================

    /**
     * 建一个「3 月通关」的时间戳。年份可指定 —— 这条测试的核心就是
     * **不同年份的同一个月不能累加到同一根柱子上**。
     */
    private fun marchOf(year: Int): Long =
        java.util.Calendar.getInstance().apply {
            clear()
            set(year, java.util.Calendar.MARCH, 15, 12, 0, 0)
        }.timeInMillis

    private fun currentYear(): Int =
        java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)

    @Test
    fun `月度完成不混入往年同月数据`() {
        val thisYear = currentYear()
        val entries = listOf(
            LibraryEntry(gid = 1, name = "今年三月通的", finishedAt = marchOf(thisYear)),
            // 三年前的同一个月份 —— 旧实现会和上面那条一起计入 3 月
            LibraryEntry(gid = 2, name = "三年前三月通的", finishedAt = marchOf(thisYear - 3)),
            LibraryEntry(gid = 3, name = "两年前三月通的", finishedAt = marchOf(thisYear - 2)),
        )
        val monthly = StatsEngine.compute(entries).monthlyFinished
        assertEquals(
            "今年 3 月只通关了 1 部,往年同月不能算进来",
            1,
            monthly[3],
        )
    }

    @Test
    fun `年度分布仍然按年分桶不丢历史`() {
        val thisYear = currentYear()
        val entries = listOf(
            LibraryEntry(gid = 1, name = "今年", finishedAt = marchOf(thisYear)),
            LibraryEntry(gid = 2, name = "三年前", finishedAt = marchOf(thisYear - 3)),
        )
        val yearly = StatsEngine.compute(entries).yearlyFinished
        // 月度只算今年,但年度分布是历史看板,往年必须留着
        assertEquals(1, yearly[thisYear.toString()])
        assertEquals(1, yearly[(thisYear - 3).toString()])
        assertEquals(2, yearly.values.sum())
    }

    @Test
    fun `没通关的记录不进月度也不进年度`() {
        val entries = listOf(
            LibraryEntry(gid = 1, name = "在玩", status = PlayStatus.PLAYING),
            LibraryEntry(gid = 2, name = "弃坑", status = PlayStatus.DROPPED),
            LibraryEntry(gid = 3, name = "已通关", finishedAt = marchOf(currentYear())),
        )
        val s = StatsEngine.compute(entries)
        assertEquals(1, s.monthlyFinished.values.sum())
        assertEquals(1, s.yearlyFinished.values.sum())
    }

    // ============================================================
    // 边界
    // ============================================================

    @Test
    fun `空库返回全零而不是崩溃`() {
        val s = StatsEngine.compute(emptyList())
        assertEquals(0, s.total)
        assertEquals("0h", s.totalHoursLabel)
        assertEquals(0f, s.averageRating, 0.0001f)
        assertTrue(s.monthlyFinished.isEmpty())
        assertTrue(s.topTags.isEmpty())
    }

    @Test
    fun `评分分布只统计 1 到 10 且忽略未评分`() {
        val entries = listOf(
            LibraryEntry(gid = 1, name = "a", rating = 8),
            LibraryEntry(gid = 2, name = "b", rating = 8),
            LibraryEntry(gid = 3, name = "c", rating = 0),   // 未评分
            LibraryEntry(gid = 4, name = "d", rating = 10),
        )
        val s = StatsEngine.compute(entries)
        assertEquals(2, s.ratingDistribution[8])
        assertEquals(1, s.ratingDistribution[10])
        // 分布表只建 1..10 这十个键,0(未评分)根本没有槽位
        assertNull("未评分不该在分布表里占一个键", s.ratingDistribution[0])
        assertEquals(10, s.ratingDistribution.size)       // 恰好 10 个档位
        assertEquals(3, s.ratedCount)                     // 未评分不算进均分
        assertEquals(26f / 3f, s.averageRating, 0.0001f)
    }

    private fun stats(minutes: Int) = StatsEngine.compute(
        listOf(LibraryEntry(gid = 1, name = "测试", playtimeMinutes = minutes))
    )
}
