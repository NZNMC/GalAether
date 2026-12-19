package com.galstruo.app.ui.screens

import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.nextmoe.NextMoeWork
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseTimelineTest {
    @Test fun keepsMonthsSeparateAndMergesDuplicateLocalizedReleases() {
        val month = YearMonth.of(2027, 1)
        fun game(day: String) = GameItem(chineseName = day, releaseDate = day)
        val games = listOf("2024-01-13", "2027-01-03", "2027-01-31", "2027", "2027-01-33", "2026-12-31").map(::game)
        val duplicate = NextMoeWork("42", "Original", "2027-01-03", "2027-01-03", "all_ages", "sfw",
            "game", null, null, null, null, null, null)
        val extra = duplicate.copy(id = "43", releaseDate = "2027-01-17", localizedName = "新作")
        val data = datedReleases(month, games, listOf(duplicate, extra), false)
        assertEquals(listOf(31, 17, 3), data.map { it.date.dayOfMonth })
        assertEquals(extra, data[1].work)
        assertEquals(listOf(31), datedReleases(month.minusMonths(1), games, emptyList(), false).map { it.date.dayOfMonth })
    }
}
