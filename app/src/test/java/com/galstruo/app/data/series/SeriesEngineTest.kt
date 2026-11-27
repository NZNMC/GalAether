package com.galstruo.app.data.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 系列角色识别与日期排序单测。
 *
 * `SeriesRole.fromName` 原来用裸 `contains("HD")` / `contains("IF")` 判断版本后缀,
 * 于是 `LIFE`、`SHIFT`、`HDD` 全被认成「重制 / 外传」, 系列时间线里本篇排序错乱。
 * 这里把这几个真实误判钉死。
 */
class SeriesEngineTest {

    @Test
    fun `LIFE 不能被认成外传`() {
        // contains("IF") 时代的经典误判
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("LIFE"))
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("SHIFT"))
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("DIFFERENT"))
    }

    @Test
    fun `HDD 不能被认成重制`() {
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("HDD"))
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("HDMI"))
    }

    @Test
    fun `独立出现的 FD 应识别为附加盘`() {
        assertEquals(SeriesRole.FAN_DISC, SeriesRole.fromName("作品名 FD"))
        assertEquals(SeriesRole.FAN_DISC, SeriesRole.fromName("作品名FD"))
        assertEquals(SeriesRole.FAN_DISC, SeriesRole.fromName("作品名 ファンディスク"))
    }

    @Test
    fun `独立出现的 HD 应识别为重制`() {
        assertEquals(SeriesRole.REMAKE, SeriesRole.fromName("作品名 HD"))
        assertEquals(SeriesRole.REMAKE, SeriesRole.fromName("作品名 完全版"))
        assertEquals(SeriesRole.REMAKE, SeriesRole.fromName("作品名 リメイク"))
    }

    @Test
    fun `括号里的 IF 应识别为外传`() {
        assertEquals(SeriesRole.SIDE_STORY, SeriesRole.fromName("作品名(IF)"))
        assertEquals(SeriesRole.SIDE_STORY, SeriesRole.fromName("作品名 外伝"))
    }

    @Test
    fun `紧贴中文标题的后缀也要能识别`() {
        // 这条是真实漏判:中日文标题常把后缀直接贴在标题后面,没有空格或括号。
        // 早期正则只把标点当边界,于是「ネコぱらFD」被判成本篇。
        assertEquals(SeriesRole.FAN_DISC, SeriesRole.fromName("ネコぱらFD"))
        assertEquals(SeriesRole.REMAKE, SeriesRole.fromName("作品名HD"))
        assertEquals(SeriesRole.SIDE_STORY, SeriesRole.fromName("作品名IF"))
    }

    @Test
    fun `普通作品名默认是本篇`() {
        // 旧实现兜底返回 UNKNOWN,导致正常本篇全被标"未定"
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("恋×シンアイ彼女"))
        assertEquals(SeriesRole.MAIN, SeriesRole.fromName("ネコぱら"))
    }

    // ---- 日期排序 ----

    @Test
    fun `发售日缺失返回 0`() {
        assertEquals(0, releaseSortKey(null))
        assertEquals(0, releaseSortKey(""))
        assertEquals(0, releaseSortKey("   "))
        assertEquals(0, releaseSortKey("不是日期"))
    }

    @Test
    fun `发售日按年月日递增`() {
        val y = releaseSortKey("2024")
        val ym = releaseSortKey("2024-05")
        val ymd = releaseSortKey("2024-05-13")
        assertTrue("同年内先粗后细: 2024 < 2024-05", y < ym)
        assertTrue("2024-05 < 2024-05-13", ym < ymd)
    }

    @Test
    fun `跨年比较正确`() {
        assertTrue(releaseSortKey("2023-12-31") < releaseSortKey("2024-01-01"))
    }

    @Test
    fun `空日期在升序里应排在最后而不是最前`() {
        // 旧实现把 null 当 "" 直接比字符串,导致无发售日的条目占据系列开头。
        // 现在的约定是 releaseSortKey 返回 0,调用方据此把它后置。
        val dates = listOf(null, "2020-01-01", "2024-05-13")
        val sorted = dates.sortedWith(
            compareBy<String?> { if (releaseSortKey(it) == 0) 1 else 0 }
                .thenBy { releaseSortKey(it) }
        )
        assertEquals(listOf("2020-01-01", "2024-05-13", null), sorted)
    }
}
