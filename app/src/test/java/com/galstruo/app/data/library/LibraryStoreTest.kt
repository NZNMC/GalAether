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

    // ============================================================
    // 1.7.5「改成正确的游戏」合并规则（LibraryStore.mergeRekey）
    // ============================================================

    private fun le(
        gid: Long,
        name: String = "",
        cover: String? = null,
        status: Int = PlayStatus.NONE,
        playtime: Int = 0,
        rating: Int = 0,
        note: String = "",
        route: String = "",
        finishedAt: Long = 0,
        lastPlayedAt: Long = 0,
        addedAt: Long = 1000,
        userTags: List<String> = emptyList(),
        removedTags: List<String> = emptyList(),
        path: String? = null,
        engine: String? = null,
    ) = LibraryEntry(
        gid = gid, name = name, coverUrl = cover, status = status,
        playtimeMinutes = playtime, rating = rating, note = note, route = route,
        finishedAt = finishedAt, lastPlayedAt = lastPlayedAt,
        addedAt = addedAt, updatedAt = addedAt,
        userTags = userTags, removedTags = removedTags,
        localPath = path, localEngine = engine,
    )

    @Test
    fun `rekey 未识别条目换成正确游戏 用户数据全保留`() {
        val old = le(
            gid = -5, name = "某文件夹", status = PlayStatus.PLAYING, playtime = 120,
            rating = 8, note = "好玩", route = "真结局", userTags = listOf("纯爱"),
            path = "/sdcard/Galgame/sg", engine = "ONS", addedAt = 1000,
        )
        val target = le(gid = 11843, name = "命运石之门", cover = "https://c/sg.jpg")
        val m = LibraryStore.mergeRekey(old, null, target, now = 5000)
        assertEquals(11843L, m.gid)
        assertEquals("命运石之门", m.name)
        assertEquals("https://c/sg.jpg", m.coverUrl)
        assertEquals(PlayStatus.PLAYING, m.status)
        assertEquals(120, m.playtimeMinutes)
        assertEquals(8, m.rating)
        assertEquals("好玩", m.note)
        assertEquals("真结局", m.route)
        assertEquals(listOf("纯爱"), m.userTags)
        assertEquals("/sdcard/Galgame/sg", m.localPath)
        assertEquals("ONS", m.localEngine)
        assertEquals(1000L, m.addedAt)
        assertEquals(5000L, m.updatedAt)
    }

    @Test
    fun `rekey 目标已在库里 两条合并成一条`() {
        val old = le(gid = -7, playtime = 30, path = "/a", engine = "KRKR", addedAt = 1000)
        val existing = le(
            gid = 200, name = "サクラノ詩", cover = "c1", status = PlayStatus.DONE,
            playtime = 200, rating = 9, note = "神作", finishedAt = 500, addedAt = 300,
            path = "/b", engine = "ONS",
        )
        val target = le(gid = 200, name = "サクラノ詩")
        val m = LibraryStore.mergeRekey(old, existing, target, now = 9000)
        assertEquals(200L, m.gid)
        // 旧条目是空的 → 用库里已有条目的进度
        assertEquals(PlayStatus.DONE, m.status)
        assertEquals(200, m.playtimeMinutes)
        assertEquals(9, m.rating)
        assertEquals("神作", m.note)
        assertEquals(500L, m.finishedAt)
        // 加入时间取更早的
        assertEquals(300L, m.addedAt)
        // 目标没给封面 → 用库里已有的
        assertEquals("c1", m.coverUrl)
        // 本地目录：用户就是从旧条目的目录来改的 → 用旧的
        assertEquals("/a", m.localPath)
        assertEquals("KRKR", m.localEngine)
    }

    @Test
    fun `rekey 旧条目没有目录时 保留已有条目的目录`() {
        val old = le(gid = 3, status = PlayStatus.PAUSED)
        val existing = le(gid = 4, path = "/games/x", engine = "SIGLUS")
        val m = LibraryStore.mergeRekey(old, existing, le(gid = 4, name = "X"), now = 1)
        assertEquals("/games/x", m.localPath)
        assertEquals("SIGLUS", m.localEngine)
        // 旧条目有进度 → 旧条目优先
        assertEquals(PlayStatus.PAUSED, m.status)
    }

    @Test
    fun `rekey 被用户否掉的标签不会因为合并又冒出来`() {
        val old = le(gid = -1, removedTags = listOf("百合"))
        val existing = le(gid = 9, userTags = listOf("百合", "纯爱"))
        val m = LibraryStore.mergeRekey(old, existing, le(gid = 9, name = "Y"), now = 1)
        assertEquals(listOf("纯爱"), m.userTags)
        assertTrue(m.removedTags.contains("百合"))
    }

    @Test
    fun `rekey 首次通关取更早 最近游玩取更晚 时长不重复累加`() {
        val old = le(gid = -2, finishedAt = 900, lastPlayedAt = 100, playtime = 50)
        val existing = le(gid = 8, finishedAt = 400, lastPlayedAt = 700, playtime = 60)
        val m = LibraryStore.mergeRekey(old, existing, le(gid = 8, name = "Z"), now = 1)
        assertEquals(400L, m.finishedAt)
        assertEquals(700L, m.lastPlayedAt)
        assertEquals(60, m.playtimeMinutes)
    }}
