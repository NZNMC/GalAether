package com.galstruo.app.data.search

import com.galstruo.app.data.ymgal.ExtensionName
import com.galstruo.app.data.ymgal.GameDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 别名关键词生成器的契约测试。
 *
 * ## 为什么这个测试重要
 *
 * 用户报「很多 galgame 搜不到资源，每回点进去一个都搜不到」。
 * 根因是三处搜索（真红小站 / 鲲galgame / SearchGal）都只用
 * `chineseName` + `name` 两个名字，而 `extensionName` 里那张
 * 别名表从未被使用。
 *
 * 这个测试锁住两件事：
 * 1. **别名必须被用上** —— 否则回归到"只搜两个名字"
 * 2. **顺序必须对** —— 中文名优先（汉化站多）、日文原名其次（生肉站）
 *
 * 如果将来有人"优化"时把别名过滤掉，这里会立刻失败。
 */
class SearchKeywordsTest {

    private fun detail(
        name: String? = null,
        chineseName: String? = null,
        aliases: List<String?> = emptyList(),
    ) = GameDetail(
        name = name,
        chineseName = chineseName,
        extensionName = aliases.map { ExtensionName(name = it) },
    )

    // ============================================================
    // 核心：别名必须被用上
    // ============================================================

    @Test
    fun alternateTitlesFromManualQueryPreserveTheVolumeNumber() {
        val words = SearchKeywords.manual("夏日 ２ / Summer 2")
        assertEquals("夏日 ２ / Summer 2", words.first())
        org.junit.Assert.assertTrue("夏日 2" in words && "Summer 2" in words)
    }

    @Test
    fun `中文名排第一`() {
        val k = SearchKeywords.from(detail(name = "君と彼女と彼女の恋。", chineseName = "你和她和她的恋爱。"))
        assertEquals("你和她和她的恋爱。", k.first())
    }

    @Test
    fun `原名排第二`() {
        val k = SearchKeywords.from(
            detail(
                name = "君と彼女と彼女の恋。",
                chineseName = "你和她和她的恋爱。",
            )
        )
        assertEquals("君と彼女と彼女の恋。", k[1])
    }

    @Test
    fun `别名表里的英文名会被用上`() {
        val k = SearchKeywords.from(
            detail(
                name = "君と彼女と彼女の恋。",
                chineseName = "你和她和她的恋爱。",
                aliases = listOf("YOU and ME and HER: A Love Story"),
            )
        )
        assertTrue(
            "别名表里的英文名必须出现在候选里。实际：$k",
            k.any { it.contains("YOU and ME and HER") },
        )
    }

    @Test
    fun `别名表里的罗马字会被用上`() {
        val k = SearchKeywords.from(
            detail(
                name = "君と彼女と彼女の恋。",
                chineseName = "你和她和她的恋爱。",
                aliases = listOf("Kimi to Kanojo to Kanojo no Koi"),
            )
        )
        assertTrue(
            "别名表里的罗马字必须出现在候选里。实际：$k",
            k.any { it.contains("Kimi to Kanojo") },
        )
    }

    @Test
    fun `只有别名时也能生成候选`() {
        // 极端情况：接口只给了 extensionName，name/chineseName 都为 null
        val k = SearchKeywords.from(detail(aliases = listOf("某作品别名")))
        assertTrue("只有别名时不能返回空列表", k.isNotEmpty())
        assertTrue(k.any { it.contains("某作品别名") })
    }

    // ============================================================
    // 去重与上限
    // ============================================================

    @Test
    fun `重复的名字只保留一次`() {
        val k = SearchKeywords.from(
            detail(
                name = "同一个名字",
                chineseName = "同一个名字",
                aliases = listOf("同一个名字"),
            )
        )
        assertEquals("去重后应该只剩 1 个", 1, k.count { it == "同一个名字" })
    }

    @Test
    fun `不超过上限`() {
        val many = (1..20).map { "别名编号$it" }
        val k = SearchKeywords.from(
            detail(name = "原名", chineseName = "中文名", aliases = many)
        )
        assertTrue(
            "候选数不能超过 MAX_KEYWORDS=${SearchKeywords.MAX_KEYWORDS}，实际 ${k.size}",
            k.size <= SearchKeywords.MAX_KEYWORDS,
        )
    }

    // ============================================================
    // 清洗
    // ============================================================

    @Test
    fun `全角空格被规整`() {
        val k = SearchKeywords.from(detail(chineseName = "某　作品"))
        assertTrue("全角空格应变成普通空格。实际：$k", k.first().contains("某 作品"))
    }

    @Test
    fun `副标题的波浪号被剥掉`() {
        val k = SearchKeywords.from(detail(chineseName = "某作品 ～副标题～"))
        // 清洗阶段波浪号变空格，主名提取阶段会得到短名
        assertTrue(
            "不该保留连续波浪号。实际：$k",
            k.none { it.contains("～～") },
        )
    }

    @Test
    fun `极短名字被过滤`() {
        // 单字符名搜出来全是噪音，应该被丢掉
        val k = SearchKeywords.from(detail(name = null, chineseName = "恋"))
        assertTrue("单字名应被过滤。实际：$k", k.none { it == "恋" })
    }

    @Test
    fun `空详情返回空列表`() {
        assertTrue(SearchKeywords.from(null as GameDetail?).isEmpty())
    }

    // ============================================================
    // 裸名字列表入口（NextMoe 用）
    // ============================================================

    @Test
    fun `裸名字列表入口可用`() {
        val k = SearchKeywords.from(listOf("中文名", "原名", null, "  ", "别名"))
        assertEquals(3, k.size)
        assertEquals("中文名", k[0])
    }

    @Test fun pastedMultipartTitleFindsCleanAliases() {
        val terms = SearchKeywords.manual("【安卓汉化】青空列车｜Sky Train.part01.rar")
        assertTrue(terms.contains("青空列车"))
        assertTrue(terms.contains("Sky Train"))
    }
}
