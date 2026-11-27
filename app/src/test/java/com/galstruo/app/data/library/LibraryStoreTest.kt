package com.galstruo.app.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 游戏库状态机的单测。
 *
 * [LibraryStore] 本身依赖 Android Context(JsonStore.file() 用 appContext.filesDir),
 * 普通 JVM 单测跑不起来,所以这里测的是**不依赖存储的纯逻辑**:
 * [PlayStatus] 的取值契约与 [LibraryEntry] 的展示派生。
 *
 * 存储层的行为(原子写、异步落盘)由 `JsonStore` 的实现保证,
 * 关键风险点已在代码注释里写清;真机验证时看"杀进程后数据还在"即可。
 */
class LibraryStoreTest {

    @Test
    fun `PlayStatus 取值写死且不可变`() {
        // 这些数字会进本地 JSON,以后只能加不能改号 —— 改了等于把用户的库洗掉
        assertEquals(0, PlayStatus.NONE)
        assertEquals(1, PlayStatus.PLAYING)
        assertEquals(2, PlayStatus.PAUSED)
        assertEquals(3, PlayStatus.DONE)
        assertEquals(4, PlayStatus.DROPPED)
    }

    @Test
    fun `PlayStatus label 覆盖所有取值`() {
        assertEquals("未开始", PlayStatus.label(PlayStatus.NONE))
        assertEquals("在玩", PlayStatus.label(PlayStatus.PLAYING))
        assertEquals("搁置", PlayStatus.label(PlayStatus.PAUSED))
        assertEquals("已通关", PlayStatus.label(PlayStatus.DONE))
        assertEquals("弃坑", PlayStatus.label(PlayStatus.DROPPED))
        // 未知值不能崩,应回退
        assertEquals("未开始", PlayStatus.label(99))
    }

    @Test
    fun `filterable 不含未开始`() {
        // 未开始不该单独占一个筛选 chip,它归在「全部」里
        assertFalse(PlayStatus.filterable.contains(PlayStatus.NONE))
        assertTrue(PlayStatus.filterable.contains(PlayStatus.PLAYING))
        assertEquals(4, PlayStatus.filterable.size)
    }

    @Test
    fun `isTracked 只对非未开始为真`() {
        assertFalse(entry(status = PlayStatus.NONE).isTracked)
        assertTrue(entry(status = PlayStatus.PLAYING).isTracked)
        assertTrue(entry(status = PlayStatus.DONE).isTracked)
        assertTrue(entry(status = PlayStatus.DROPPED).isTracked)
    }

    @Test
    fun `时长展示分档正确`() {
        assertEquals("", entry(playtime = 0).playtimeLabel)
        assertEquals("45m", entry(playtime = 45).playtimeLabel)
        assertEquals("1h", entry(playtime = 60).playtimeLabel)
        assertEquals("2h", entry(playtime = 120).playtimeLabel)
        // 90 分钟 = 1 小时 30 分 → "1.5h"
        assertEquals("1.5h", entry(playtime = 90).playtimeLabel)
    }

    @Test
    fun `hasRating 与 hasPlaytime 的边界`() {
        assertFalse(entry(rating = 0).hasRating)
        assertTrue(entry(rating = 1).hasRating)
        assertTrue(entry(rating = 10).hasRating)

        assertFalse(entry(playtime = 0).hasPlaytime)
        assertTrue(entry(playtime = 1).hasPlaytime)
    }

    private fun entry(
        status: Int = PlayStatus.NONE,
        rating: Int = 0,
        playtime: Int = 0,
    ) = LibraryEntry(
        gid = 1L,
        name = "测试作品",
        status = status,
        rating = rating,
        playtimeMinutes = playtime,
    )
}
