package com.galstruo.app.data.archive

import com.galstruo.app.data.download.*
import com.galstruo.app.ui.detail.resourceKind
import org.junit.Assert.*
import org.junit.Test

class PrepareGameTest {
    private fun item(name: String) = DownloadRecord("https://local.invalid/$name", name, "测试", gid = 125)
    @Test fun laterVolumeWaitsForTheFirstAndDoesNotMixGames() {
        val first = item("列车.7z.001")
        val next = item("列车.7z.002")
        val running = DownloadTask(first.id, first.fileName, first.typeLabel, first.url)
        assertNull(SmartArchive.readyArchive(next, listOf(next), emptyList()))
        assertNull(SmartArchive.readyArchive(next, listOf(first,next), listOf(running)))
        assertNull(SmartArchive.readyArchive(next, listOf(first.copy(gid=12), next), emptyList()))
        assertEquals(first, SmartArchive.readyArchive(next, listOf(first,next), emptyList()))
    }
    @Test fun additionsNeverReplaceAnInstalledGame() {
        for (name in listOf("汉化补丁.zip", "游戏 Patch1.7z", "游戏-DLC.rar", "特典.zip")) {
            val part = item(name)
            assertNull(SmartArchive.readyArchive(part,listOf(part),emptyList()))
            assertEquals("补丁与附加内容",resourceKind(name))
        }
        assertEquals("安卓",resourceKind("夜行列车 [KRKR]"))
        assertEquals("PC",resourceKind("[PC]夜行列车"))
        val game = item("夜行列车.7z")
        assertEquals(game, SmartArchive.readyArchive(game,listOf(game),emptyList()))
    }
}
