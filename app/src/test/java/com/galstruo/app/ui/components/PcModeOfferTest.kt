package com.galstruo.app.ui.components

import com.galstruo.app.data.library.RunMode
import com.galstruo.app.engine.EngineDispatcher.LaunchOutcome
import com.galstruo.app.engine.EngineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.5「用电脑模式运行」提示的判断规则（纯函数）：
 * - [shouldOfferPcMode]：哪种失败 + 哪种运行方式下才弹「要不要用电脑模式试试」
 * - [pcModeReason]：对话框里那句失败原因
 */
class PcModeOfferTest {

    private val started = LaunchOutcome.Started
    private val unknown = LaunchOutcome.UnknownEngine
    private val unsupported = LaunchOutcome.Unsupported(EngineType.RENPY)
    private val failed = LaunchOutcome.Failed("boom-42")
    private val invalid = LaunchOutcome.InvalidPath("no dir")
    private val missing = LaunchOutcome.MissingRuntime("wine", "not found")

    private val all = listOf(started, unknown, unsupported, failed, invalid, missing)

    @Test
    fun pcMode_neverOffers() {
        for (o in all) assertFalse("PC + $o", shouldOfferPcMode(o, RunMode.PC))
    }

    @Test
    fun androidMode_offersOnUnknownUnsupportedFailed() {
        assertTrue(shouldOfferPcMode(unknown, RunMode.ANDROID))
        assertTrue(shouldOfferPcMode(unsupported, RunMode.ANDROID))
        assertTrue(shouldOfferPcMode(failed, RunMode.ANDROID))
        assertFalse(shouldOfferPcMode(started, RunMode.ANDROID))
        assertFalse(shouldOfferPcMode(invalid, RunMode.ANDROID))
        assertFalse(shouldOfferPcMode(missing, RunMode.ANDROID))
    }

    @Test
    fun autoMode_offersOnlyOnUnknownOrUnsupported() {
        assertTrue(shouldOfferPcMode(unknown, null))
        assertTrue(shouldOfferPcMode(unsupported, null))
        assertFalse(shouldOfferPcMode(failed, null))
        assertFalse(shouldOfferPcMode(started, null))
        assertFalse(shouldOfferPcMode(invalid, null))
        assertFalse(shouldOfferPcMode(missing, null))
    }

    @Test
    fun garbageMode_actsLikeAuto() {
        for (o in all) {
            assertEquals("$o", shouldOfferPcMode(o, null), shouldOfferPcMode(o, "whatever"))
            assertEquals("$o", shouldOfferPcMode(o, null), shouldOfferPcMode(o, ""))
        }
    }

    @Test
    fun reason_unsupported_namesEngine() {
        val r = pcModeReason(unsupported)
        assertTrue(r, r.contains("Ren'Py"))
        assertTrue(r, r.contains("不支持"))
    }

    @Test
    fun reason_failed_includesMessage() {
        val r = pcModeReason(failed)
        assertTrue(r, r.contains("boom-42"))
        assertTrue(r, r.contains("安卓引擎"))
    }

    @Test
    fun reason_unknown_saysNotRecognized() {
        assertTrue(pcModeReason(unknown).contains("没认出"))
    }

    @Test
    fun reason_neverBlank_noMarkdown() {
        for (o in all) {
            val r = pcModeReason(o)
            assertTrue("$o", r.isNotBlank())
            assertFalse("$o", r.contains("**"))
        }
    }
}