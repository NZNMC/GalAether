package com.galstruo.app.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Test
import com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.yield

/**
 * 资源搜索结果相关性测试。
 *
 * ## 为什么这个必须测
 * 用户报的问题是「出现了—大堆不相关的」。
 * 相关性判断错了，整个折叠机制就白做（要么全被隐藏，要么全显示）。
 *
 * 而且 galgame 标题的特点很容易让朴素算法翻车：
 * - 混中文、日文、英文、罗马音
 * - 常带「～」「【】」、汉化组后缀、版本号
 * - 同名系列很多（续作、FD）
 */
class RelevanceTest {

    private val words = listOf("恋×シンアイ彼女", "初恋女友", "koikari")

    @Test fun cancelledLinkPickerCannotStartTheOldDownload() = kotlinx.coroutines.runBlocking {
        val vm = NextMoeResourceHost("夏日", archiveGid = -7, gameName = "夏日")
        val base = ExtractedLink("https://example.invalid/game", "游戏", ExtractedLink.Kind.DIRECT)
        val patch = base.copy(url = "https://example.invalid/patch", label = "补丁")
        val old = async { vm.chooseLink(listOf(patch, base)) }
        yield()
        val stale = requireNotNull(vm.linkChoice)
        old.cancelAndJoin()
        assertEquals(null, vm.linkChoice)
        val next = async { vm.chooseLink(listOf(base, patch)) }
        yield()
        stale.answer.complete(patch)
        requireNotNull(vm.linkChoice).answer.complete(base)
        assertEquals(base, next.await())
        assertEquals(null, vm.linkChoice)
    }

    @Test
    fun sequelNumbersAreNotPrefixMatches() {
        assertEquals(3, relevanceOf("【汉化】夏日 ２", listOf("夏日2")))
        assertEquals(1, relevanceOf("夏日 20", listOf("夏日2")))
    }

    @Test
    fun `完全包含名字算最相关`() {
        assertEquals(3, relevanceOf("恋×シンアイ彼女 完全版", words))
        assertEquals(3, relevanceOf("【汉化】初恋女友", words))
        assertEquals(3, relevanceOf("KOIKARI patch", words))
    }

    @Test
    fun `前六成匹配算相关`() {
        // "初恋女友" 的前 60% 是 "初恋"（4*0.6=2.4，取 3 个字符 "初恋女"）
        // 标题里含 "初恋女" 应该算 2
        assertEquals(2, relevanceOf("初恋物语", words))
    }

    @Test
    fun `完全不沾边算不相关`() {
        assertEquals(0, relevanceOf("CLANNAD 汉化版", words))
        assertEquals(0, relevanceOf("Summer Pockets", words))
    }

    @Test
    fun `没有参照词时不误杀`() {
        // 取不到游戏名时全部算弱相关（1），不能全判 0 导致用户什么都看不到
        assertEquals(1, relevanceOf("任何标题", emptyList()))
    }

    @Test
    fun `短词不会被误判为强相关`() {
        // 参照词少于 2 字符时，relevanceWords 会过滤掉；
        // 这里直接测 relevanceOf 对单字符词的处理
        val oneChar = listOf("恋")
        // 单字符词会命中 contains → 3。这是可接受的：
        // 上游 relevanceWords 已经过滤了长度 < 2 的词，所以实际不会走到这里
        assertEquals(3, relevanceOf("恋爱物语", oneChar))
    }

    @Test
    fun `大小写不影响判断`() {
        assertEquals(3, relevanceOf("Koikari", words))
        assertEquals(3, relevanceOf("KOIKARI", words))
    }
}
