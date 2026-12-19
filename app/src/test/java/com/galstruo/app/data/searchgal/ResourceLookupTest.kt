package com.galstruo.app.data.searchgal

import com.galstruo.app.data.search.SearchKeywords
import com.galstruo.app.ui.detail.relevanceOf
import org.junit.Assert.*
import org.junit.Test

class ResourceLookupTest {
    @Test fun shortAndNormalizedTitlesAreUsableAcrossSources() {
        val terms = SearchKeywords.from(listOf("月色 ～后日谈～", "Ｍｏｏｎ　Ｌｉｇｈｔ"))
        assertTrue("月色" in terms.take(3))
        assertTrue("MoonLight" in terms)
        assertEquals(3, relevanceOf("【汉化】Moon-Light v2", listOf("Ｍｏｏｎ　Ｌｉｇｈｔ")))
    }

    @Test fun readsSseAndPlainJsonAndIgnoresHeartbeat() {
        val data = """{"result":{"name":"Example","items":[]}}"""
        assertEquals(data, SearchGalApi.streamPayload("data: $data"))
        assertEquals(data, SearchGalApi.streamPayload(data))
        assertEquals("""{"done":true}""", SearchGalApi.streamPayload("data: [DONE]"))
        assertNull(SearchGalApi.streamPayload(": keep-alive"))
    }

    @Test fun fileLinksAndEmbeddedMetadataComplementEachOther() {
        val files = com.galstruo.app.data.shinnku.ShinnkuApi.parseFiles("""
            <a href="/files/shinnku/PC/A%2BB.zip">A</a>
            <a href="/files/shinnku/PC/D.zip">D</a>
            <script>[{\"file_size\":123,\"file_path\":\"PC/A+B.zip\"},{\"file_path\":\"PC/C.zip\"}]</script>
        """)
        assertEquals(setOf("PC/A+B.zip", "PC/D.zip", "PC/C.zip"), files.map { it.filePath }.toSet())
        assertEquals(123L, files.single { it.fileName == "A+B.zip" }.fileSize)
    }

    @Test fun recognizesAlternateScriptsAndSeparatorsInLoadedGames() {
        val item = com.galstruo.app.data.ymgal.GameItem(gid = 11, name = "Ｍｏｏｎ・Light", chineseName = "月光")
        val list = listOf(item)
        assertEquals(list, com.galstruo.app.ui.search.catalogMatches("moon light", list))
        assertEquals(list, com.galstruo.app.ui.search.catalogMatches("月光", list))
        assertTrue(com.galstruo.app.ui.search.catalogMatches("...", list).isEmpty())
    }

    @Test fun ranksExactNamesAndCombinesCompanyYearWithTitle() {
        val exact = com.galstruo.app.data.ymgal.GameItem(gid = 12, name = "Moon", orgName = "星空社", releaseDate = "2026-12-10")
        val other = exact.copy(gid = 13, name = "Moonlight", releaseDate = "2022-11-01")
        val items = listOf(other, exact, exact)
        assertEquals(listOf(exact, other), com.galstruo.app.ui.search.catalogMatches("moon", items))
        assertEquals(listOf(exact), com.galstruo.app.ui.search.catalogMatches("星空 2026 Moon", items))
        assertTrue(com.galstruo.app.ui.search.catalogMatches("星空 2024", items).isEmpty())
    }
}
