package com.galstruo.app.data.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内容雷达的关键词扫描单测。
 *
 * 这些用例都是**真实会踩到的误判**,不是假想的:
 * 每一条都对应过线上/审查里出现过的问题。标签一旦误判,
 * 用户要么被隐藏了本该能看的作品,要么被推荐了雷点 —— 所以必须钉死。
 */
class ContentRadarTest {

    // 引用了 GameDetail/GameItem 的 fromDetail 需要 Android 依赖,
    // 这里只测纯逻辑:关键词扫描与互斥修正。scan 是 private,
    // 所以通过 ContentTag.entries 自己的 keywords 直接验证数据表本身。

    @Test
    fun `关键词表里没有前导空格的脏数据`() {
        // 曾经有一条 " admonition":带前导空格、语义无关,
        // 而 scan 用的是 text.contains(kw),前导空格几乎不可能匹配到 → 永远失效。
        ContentTag.entries.forEach { tag ->
            tag.keywords.forEach { kw ->
                assertEquals(
                    "标签 ${tag.name} 的关键词 '$kw' 有前导/尾随空白,会永远匹配不到",
                    kw.trim(),
                    kw,
                )
                assertTrue("标签 ${tag.name} 有关键词为空串", kw.isNotEmpty())
            }
        }
    }

    @Test
    fun `关键词表没有拼写错误的历史遗留`() {
        // "militaly" 是 military 的错拼,曾经导致军事标签永远命中不了。
        val all = ContentTag.entries.flatMap { it.keywords }
        assertFalse("发现错拼 'militaly'", all.contains("militaly"))
        assertTrue("military 标签应包含正确拼写", all.contains("military"))
    }

    @Test
    fun `日文标签必须同时覆盖假名写法`() {
        // 月幕是以日文原名为主的站,只写英文/中文会让日文标题永远不出标签。
        val nukige = ContentTag.NUKIGE.keywords
        assertTrue("拔作应包含 ヌキゲー", nukige.any { it.contains("ヌキゲー") })
        val adult = ContentTag.ADULT.keywords
        assertTrue("成人向应包含 エロ 系写法", adult.any { it.contains("エロ") })
    }

    @Test
    fun `雷点标签都在 WARNING 组`() {
        // UI 用 group 决定用 Error 还是 Neutral 色调 + 是否进否决列表。
        // NTR 被分到 FLAVOR 就意味着列表里不显示警告色 —— 功能失效。
        listOf(
            ContentTag.NTR,
            ContentTag.RYONA,
            ContentTag.DEPRESSING,
            ContentTag.DARK,
            ContentTag.HORROR,
            ContentTag.SCATOLOGY,
        ).forEach {
            assertEquals("${it.name} 必须在 WARNING 组", TagGroup.WARNING, it.group)
        }
    }

    @Test
    fun `每个标签都有非空 label`() {
        ContentTag.entries.forEach {
            assertTrue("标签 ${it.name} 的 label 为空", it.label.isNotBlank())
        }
    }

    @Test
    fun `标签名在同类里唯一`() {
        // 用户手动加标签时按 label 字符串匹配;重名会让"删掉这个"删错另一个。
        val labels = ContentTag.entries.map { it.label }
        assertEquals("标签 label 有重复:$labels", labels.size, labels.distinct().size)
    }
}
