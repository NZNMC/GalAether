package com.galstruo.app.data.library

import com.galstruo.app.data.library.GameNameMatch.Verdict
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.ExtensionName
import com.galstruo.app.data.ymgal.GameItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadGameResolverTest {

    private val sgGid = 11843L
    private val sgNames = listOf<String?>("STEINS;GATE", "命运石之门", "シュタインズ・ゲート")

    private fun resolver(
        lookup: suspend (String) -> GameItem? = { null },
        names: suspend (Long) -> List<String?> = { sgNames },
    ) = DownloadGameResolver(pageNames = names, lookup = lookup)

    private fun item(gid: Long, name: String) =
        GameItem(gid = gid, chineseName = name, mainImg = "https://cdn.example/" + gid + ".jpg", orgName = "Org")

    private fun resolve(r: DownloadGameResolver, file: String, gid: Long? = sgGid) =
        runBlocking { r.resolve(file, gid, "命运石之门", "https://cdn.example/sg.jpg") }

    @Test fun unknownSource_isNotAdded() {
        assertNull(resolve(resolver(), "女装山脉.zip", gid = null))
        assertNull(resolve(resolver(), "女装山脉.zip", gid = 0L))
    }

    @Test fun sameName_keepsPage() {
        val r = resolve(resolver(), "命运石之门PC版汉化.7z")!!
        assertEquals(sgGid, r.gid)
        assertEquals(ResolvedGame.Source.PAGE, r.source)
        assertEquals("https://cdn.example/sg.jpg", r.coverUrl)
    }

    @Test fun genericFileName_keepsPage_withoutLookup() {
        var looked = false
        val r = resolve(resolver(lookup = { looked = true; null }), "data.zip")!!
        assertEquals(sgGid, r.gid)
        assertEquals(Verdict.UNSURE, r.verdict)
        assertTrue(!looked)
    }

    @Test fun differentGame_foundOnYmgal_switches() {
        val r = resolve(resolver(lookup = { item(9999L, "女装山脉") }), "【ons】女装山脉(1).zip")!!
        assertEquals(9999L, r.gid)
        assertEquals("女装山脉", r.name)
        assertEquals(ResolvedGame.Source.LOOKUP, r.source)
        assertEquals("https://cdn.example/9999.jpg", r.coverUrl)
        assertEquals("Org", r.toEntry().orgName)
    }

    @Test fun differentGame_notFound_isLocalOnly() {
        val r = resolve(resolver(), "【ons】女装山脉(1).zip")!!
        assertTrue(r.gid < 0)
        assertTrue(r.isLocalOnly)
        assertEquals("女装山脉", r.name)
        assertNull(r.coverUrl)
        assertEquals(ResolvedGame.Source.LOCAL_ONLY, r.source)
        // 同名文件再下一次，落到同一个条目
        assertEquals(r.gid, resolve(resolver(), "女装山脉.7z")!!.gid)
    }

    @Test fun differentGame_lookupReturnsPageGame_keepsPage() {
        val r = resolve(resolver(lookup = { item(sgGid, "命运石之门") }), "女装山脉.zip")!!
        assertEquals(sgGid, r.gid)
        assertEquals(ResolvedGame.Source.PAGE, r.source)
    }

    @Test fun partial_foundOtherGame_switches() {
        val r = resolve(resolver(lookup = { item(22222L, "命运石之门0") }), "命运石之门0.zip")!!
        assertEquals(22222L, r.gid)
        assertEquals(ResolvedGame.Source.LOOKUP, r.source)
    }

    @Test fun partial_notFound_keepsPage() {
        val r = resolve(resolver(), "命运石之门0.zip")!!
        assertEquals(sgGid, r.gid)
        assertEquals(Verdict.PARTIAL, r.verdict)
        assertEquals(ResolvedGame.Source.PAGE, r.source)
    }

    @Test fun lookupError_isTreatedAsNotFound() {
        val r = resolve(resolver(lookup = { throw RuntimeException("no network") }), "女装山脉.zip")!!
        assertTrue(r.isLocalOnly)
    }

    @Test fun pageNamesError_stillUsesShownName() {
        val r = resolve(resolver(names = { throw RuntimeException("cache broken") }), "命运石之门.zip")!!
        assertEquals(sgGid, r.gid)
        assertEquals(Verdict.SAME, r.verdict)
    }

    @Test fun negativePageGid_isKept() {
        val local = GameNameMatch.localOnlyGid("女装山脉")
        val r = runBlocking { resolver().resolve("女装山脉.zip", local, "女装山脉", null) }!!
        assertEquals(local, r.gid)
        assertEquals(ResolvedGame.Source.LOCAL_ONLY, r.source)
    }

    @Test fun blocking_slowLookup_fallsBackOffline() {
        val slow = resolver(lookup = { delay(10_000); item(9999L, "女装山脉") })
        val start = System.currentTimeMillis()
        val r = slow.resolveBlocking("女装山脉.zip", sgGid, "命运石之门", null, timeoutMs = 200)!!
        assertTrue(System.currentTimeMillis() - start < 5_000)
        assertTrue(r.isLocalOnly)
    }

    @Test fun blocking_sameName_keepsPage() {
        val r = resolver().resolveBlocking("命运石之门.zip", sgGid, "命运石之门", null)!!
        assertEquals(sgGid, r.gid)
        assertNull(resolver().resolveBlocking("命运石之门.zip", null, "命运石之门", null))
    }

    @Test fun namesOf_collectsAllNames() {
        val d = GameDetail(
            gid = sgGid, name = "STEINS;GATE", chineseName = "命运石之门",
            extensionName = listOf(ExtensionName(name = "シュタインズ・ゲート"), ExtensionName(name = null)),
        )
        assertEquals(listOf("STEINS;GATE", "命运石之门", "シュタインズ・ゲート", null), DownloadGameResolver.namesOf(d))
        assertTrue(DownloadGameResolver.namesOf(null).isEmpty())
    }
}