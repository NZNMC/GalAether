package com.galstruo.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 问题 2（乙）：详情页标题跟着卡片走。 */
class DetailTitleTest {

    @Test
    fun noOverrideKeepsOldBehaviour() {
        assertEquals("命運石之門" to "STEINS;GATE", DetailTitle.resolve(null, "命運石之門", "STEINS;GATE", false))
    }

    @Test
    fun blankOverrideIgnored() {
        assertEquals("命運石之門" to "STEINS;GATE", DetailTitle.resolve("   ", "命運石之門", "STEINS;GATE", false))
    }

    @Test
    fun cardTitleWinsAndDetailNameBecomesSubtitle() {
        assertEquals("命运石之门" to "命運石之門", DetailTitle.resolve("命运石之门", "命運石之門", "STEINS;GATE", false))
    }

    @Test
    fun overrideSameAsDisplayNameFallsBackToJpSubtitle() {
        assertEquals("命运石之门" to "STEINS;GATE", DetailTitle.resolve("命运石之门", "命运石之门", "STEINS;GATE", false))
    }

    @Test
    fun subtitleHiddenWhenSameIgnoringCaseAndSpace() {
        assertEquals("steins;gate" to "", DetailTitle.resolve("steins;gate", "STEINS;GATE", "Steins ;Gate", false))
    }

    @Test
    fun japaneseModeUnaffected() {
        assertEquals("STEINS;GATE" to "命運石之門", DetailTitle.resolve("命运石之门", "命運石之門", "STEINS;GATE", true))
    }

    @Test
    fun japaneseModeWithoutJpNameUsesCard() {
        assertEquals("命运石之门" to "命運石之門", DetailTitle.resolve("命运石之门", "命運石之門", null, true))
    }

    @Test
    fun cardTitleOrder() {
        assertEquals("A", DetailTitle.cardTitleOf("A", "B", "C"))
        assertEquals("B", DetailTitle.cardTitleOf(" ", "B", "C"))
        assertEquals("C", DetailTitle.cardTitleOf(null, null, " C "))
        assertNull(DetailTitle.cardTitleOf(null, "", "  "))
    }
}
