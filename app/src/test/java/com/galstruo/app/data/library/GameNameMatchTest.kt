package com.galstruo.app.data.library

import com.galstruo.app.data.library.GameNameMatch.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameNameMatchTest {

    private val steinsGate = listOf("STEINS;GATE/シュタインズ・ゲート", "命运石之门", null, "")

    @Test fun sameName_plainArchive() =
        assertEquals(Verdict.SAME, GameNameMatch.decide("命运石之门.7z", steinsGate))

    @Test fun sameName_withNoiseAndVolume() {
        assertEquals(Verdict.SAME, GameNameMatch.decide("命运石之门PC版汉化.part1.rar", steinsGate))
        assertEquals(Verdict.SAME, GameNameMatch.decide("【KRKR】命运石之门 硬盘版.zip", steinsGate))
        assertEquals(Verdict.SAME, GameNameMatch.decide("Steins Gate.7z.001", steinsGate))
    }

    @Test fun traditionalChinese_isSame() =
        assertEquals(Verdict.SAME, GameNameMatch.decide("命運石之門.zip", steinsGate))

    @Test fun sequel_isPartial() =
        assertEquals(Verdict.PARTIAL, GameNameMatch.decide("命运石之门0.zip", steinsGate))

    @Test fun otherGame_isDifferent() =
        assertEquals(Verdict.DIFFERENT, GameNameMatch.decide("【ons】女装山脉(1).zip", steinsGate))

    @Test fun genericNames_areUnsure() {
        for (f in listOf("data.zip", "汉化补丁.rar", "1234567.7z", "a3f9c0de12.zip", "setup.exe", "ons.zip")) {
            assertEquals(f, Verdict.UNSURE, GameNameMatch.decide(f, steinsGate))
        }
    }

    @Test fun noPageNames_isUnsure() =
        assertEquals(Verdict.UNSURE, GameNameMatch.decide("女装山脉.zip", listOf(null, " ")))

    @Test fun differentScript_isUnsure() =
        assertEquals(Verdict.UNSURE, GameNameMatch.decide("女装山脉.zip", listOf("シュタインズ・ゲート")))

    @Test fun traditionalCharsMissingFromTable_notDifferent() =
        assertNotEquals(Verdict.DIFFERENT, GameNameMatch.decide("女裝山脈.zip", listOf("女装山脉")))

    @Test fun fileTitle_stripsEverything() {
        assertEquals("女装山脉", GameNameMatch.fileTitle("【ons】女装山脉(1).zip"))
        assertEquals("命运石之门", GameNameMatch.fileTitle("命运石之门.part2.rar"))
        assertEquals("Summer Pockets", GameNameMatch.fileTitle("Summer Pockets.7z.001"))
    }

    @Test fun localOnlyGid_negativeAndStable() {
        val a = GameNameMatch.localOnlyGid("女装山脉")
        assertTrue(a < 0)
        assertTrue(GameNameMatch.isLocalOnly(a))
        assertEquals(a, GameNameMatch.localOnlyGid("女装山脉"))
        assertEquals(a, GameNameMatch.localOnlyGid(" 女裝山脈 ".replace('裝', '装').replace('脈', '脉')))
        assertNotEquals(a, GameNameMatch.localOnlyGid("命运石之门"))
        assertTrue(GameNameMatch.localOnlyGid("") < 0)
    }

    @Test fun similarity_bounds() {
        assertEquals(1.0, GameNameMatch.similarity("abc", "abc"), 0.0)
        assertEquals(0.0, GameNameMatch.similarity("", "abc"), 0.0)
        assertTrue(GameNameMatch.similarity("abcd", "wxyz") < 0.1)
    }
}