package com.galstruo.app.data.home

import com.galstruo.app.data.ymgal.GameItem
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelExpansionTest {
    @Test fun previewLimitsStayOnHomeAndMissingCoversDoNotHideMatches() {
        val games = (1L..23L).map { GameItem(id = it, name = "作品 $it", haveChinese = true, mainImg = "cover.jpg") }
        val home = HomeChannelBuilder.build(games, emptyMap(), false).single { it.key == "localized" }
        assertEquals(12, home.slides.flatten().size)
        val extra = listOf(games.first(), GameItem(id = 24, name = "无图", haveChinese = true),
            GameItem(id = 25, name = "无中文"), GameItem(id = 26, name = "限制级", restricted = true, haveChinese = true))
        val full = HomeChannelBuilder.allGames("localized", games + extra, emptyMap(), false)
        assertEquals((1L..24L).toSet(), full.map { it.gameId }.toSet())
        assertEquals(24, full.size)
        assertTrue(HomeChannelBuilder.allGames("localized", extra, emptyMap(), true).any { it.gameId == 26L })
    }

    @Test fun genreSelectionUsesTheCorrespondingTagAndRespectsExclusions() {
        val games = listOf(GameItem(id = 1, name = "校园日常"), GameItem(id = 2, name = "纯愛物语"),
            GameItem(id = 3, name = "学園ミステリ"), GameItem(id = 4, name = "悬疑", restricted = true))
        fun ids(key: String, vetoed: Set<String> = emptySet()) =
            HomeChannelBuilder.allGames(key, games, emptyMap(), false, vetoed).map { it.gameId }.toSet()
        assertEquals(setOf(1L, 3L), ids("school"))
        assertEquals(setOf(2L), ids("purelove"))
        assertEquals(setOf(3L), ids("mystery"))
        assertTrue(ids("mystery", setOf("学园")).isEmpty())
    }

    @Test fun earlierMonthsCrossYearWithoutMissingOrRepeatingDates() = runBlocking {
        val months = mutableListOf<YearMonth>()
        val records = ChannelPoolLoader.loadQuarter(YearMonth.of(2026, 1)) { month ->
            months += month
            listOf(GameItem(id = 40L), GameItem(id = month.monthValue.toLong()))
        }
        assertEquals(listOf("2026-01", "2025-12", "2025-11"), months.map { it.toString() })
        assertEquals(listOf(40L, 1L, 12L, 11L), records.map { it.gameId })
    }
}
