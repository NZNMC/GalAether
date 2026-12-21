package com.galstruo.app.engine

import com.galstruo.app.data.library.StoryCheckpoint
import com.galstruo.app.ui.screens.routeNotes
import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    @Test fun offlineDialogueReordersObjectsAndKeepsUnknownTextAndGameCommands() {
        val engine = OfflineJapanese { java.io.File("src/main/assets/ja", it).inputStream() }
        assertEquals("「我喜欢你。」", engine.translate("「私は君のことが好きです。」"))
        assertEquals("她昨天在教室读了书。", engine.translate("彼女は昨日教室で本を読んだ。"))
        assertEquals("不想和你一起去图书馆。", engine.translate("君と一緒に図書館に行きたくない。"))
        assertEquals("明天，一起去学校吧！\n早上好，前辈！", engine.translate("明日、一緒に学校に行こう！\nおはよう、先輩！"))
        assertEquals("我想见小凛。",engine.translate("私は凛に会いたい。",mapOf("凛" to "小凛")))
        assertEquals("我想见凛子。",engine.translate("私は凛に会いたい。",mapOf("凛" to "凛子")))
        for (line in listOf("既有中文。", "XQ987ふぉ未知", "\\V[1]おはよう", "<b>ありがとう</b>", "あ".repeat(3001))) {
            assertEquals(line, engine.translate(line))
        }
    }

    @Test fun stableReleaseCanReplaceBetaWithoutOfferingDowngrades() {
        val checker = com.galstruo.app.data.update.UpdateChecker
        assertTrue(checker.isNewer("v1.9","1.9-beta1"))
        assertFalse(checker.isNewer("v1.8.1","1.9-beta1"))
        assertFalse(checker.isNewer("v1.9","1.9"))
    }

    @Test fun recapStaysOnChosenBranchEvenWithCycles() {
        val root = StoryCheckpoint(id = "root", parent = "b", route = "共通", choice = "出发")
        val other = StoryCheckpoint(id = "a", parent = "root", choice = "另一结局")
        val selected = StoryCheckpoint(id = "b", parent = "root", choice = "去车站", next = "未读剧情")
        assertEquals("共通 · 出发\n去车站", routeNotes(listOf(selected, other, root)))
        assertEquals("去车站",routeNotes(listOf(selected,other)))
    }

    @Test fun modelAndChatRoutesUseSameProviderPrefix() {
        val profile = TranslationProfile("https://provider.invalid:8443/api/v1/chat/completions/")
        assertEquals("https://provider.invalid:8443/api/v1/models",profile.endpoint(true).toString())
        assertEquals("https://provider.invalid:8443/api/v1/chat/completions",profile.endpoint().toString())
        for (invalid in listOf("http://provider.invalid","https://u@provider.invalid","https://provider.invalid?key=demo")) {
            assertTrue(runCatching { TranslationProfile(invalid).endpoint() }.isFailure)
        }
    }
}
