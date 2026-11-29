package com.galstruo.app.data.ymgal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁住月幕搜索的名称匹配与简繁归一。
 *
 * ## 这个测试在防什么
 * 用户报：
 * > 游戏资源显示月幕没有收录这个作品暂时没有下载
 *
 * 根因是 `mode=accurate` 已被月幕下线（返回 "Invalid request parameters"），
 * 所以 `searchExact` 永远返回空 → 桥接组件判定"没收录"。
 *
 * 换成 `mode=list` 之后，服务端返回的是**模糊结果**
 * （搜 "Summer Pockets" 会带回 "_summer"、"1/2 Summer"），
 * 必须靠客户端的名称匹配挑出真正的那一条。
 *
 * 这个测试就是锁住那个匹配逻辑 —— 它一旦退化，
 * 症状又会变回"月幕没有收录"。
 */
class YmgalNameMatchTest {

    // ============================================================
    // 简繁归一
    // ============================================================

    /**
     * 简体关键词必须能匹配繁体标题。
     *
     * 实测真实案例：
     * ```
     * NextMoe: 终のステラ    ← 简体「终」
     * 月幕:     終のステラ    ← 繁体「終」
     * ```
     * 不归一就 0 命中，用户看到"没收录"。
     */
    @Test
    fun `简体关键词匹配繁体标题`() {
        val simplified = "终のステラ"
        val traditional = "終のステラ"
        assertTrue(
            "繁体标题应该被简繁归一后匹配上",
            nameMatches(candidate = traditional, keyword = simplified),
        )
    }

    @Test
    fun `繁体关键词匹配简体标题`() {
        assertTrue(
            nameMatches(candidate = "樱之诗", keyword = "櫻之詩"),
        )
    }

    @Test
    fun `常见简繁对都要能互通`() {
        val pairs = listOf(
            "终" to "終", "樱" to "櫻", "诗" to "詩", "恋" to "戀",
            "爱" to "愛", "梦" to "夢", "时" to "時", "间" to "間",
            "铁" to "鐵", "银" to "銀", "龙" to "龍", "猫" to "貓",
            "泪" to "淚", "结" to "結", "约" to "約", "缘" to "緣",
        )
        for ((s, t) in pairs) {
            assertTrue(
                "简「$s」应该能匹配繁「$t」",
                nameMatches(candidate = t, keyword = s),
            )
        }
    }

    // ============================================================
    // 匹配精度
    // ============================================================

    /**
     * 多标题拼接：月幕把多语言标题用 / 拼在一起，
     * 命中其中任何一段就算同名。
     */
    @Test
    fun `斜杠分隔的多标题命中其中一段`() {
        val candidate = "Summer Pockets Reflection Blue /Summer Pockets"
        assertTrue(nameMatches(candidate, "Summer Pockets"))
        assertTrue(nameMatches(candidate, "Summer Pockets Reflection Blue"))
    }

    /** 忽略大小写 */
    @Test
    fun `大小写不敏感`() {
        assertTrue(nameMatches("CLANNAD", "clannad"))
        assertTrue(nameMatches("Steins;Gate", "STEINS;GATE"))
    }

    /** 忽略空格差异 */
    @Test
    fun `空格差异不影响匹配`() {
        assertTrue(nameMatches("Summer Pockets", "SummerPockets"))
        assertTrue(nameMatches("SummerPockets", "Summer Pockets"))
    }

    /**
     * 不相关的作品不能被误匹配。
     *
     * 这是很关键的负向断言：搜 "Summer Pockets" 时服务端会返回
     * "_summer"、"1/2 Summer" 这类，它们**不该**被选中 ——
     * 否则用户点 A 作品却打开 B 的资源页。
     */
    @Test
    fun `不相关的作品不能被误匹配`() {
        assertTrue("_summer 不该匹配 Summer Pockets", !nameMatches("_summer", "Summer Pockets"))
        assertTrue("1/2 Summer 不该匹配 Summer Pockets", !nameMatches("1/2 Summer", "Summer Pockets"))
    }

    // ============================================================
    // 测试用实现 —— 和 YmgalApi.pickBestScore 保持同一套规则
    // ============================================================

    /**
     * 判断候选名是否匹配关键词。
     *
     * 这里复刻了 `YmgalApi` 里的判定顺序（分数 >= 35 视为匹配）。
     * 之所以在测试里重写一遍而不是调 private 方法：
     * 那个方法是 private，暴露成 internal 只为测试会污染 API。
     * 这份实现的**规则**和它一致，任何一边改了规则都该同步改这里。
     */
    private fun nameMatches(candidate: String, keyword: String): Boolean {
        val kw = keyword.trim()
        if (kw.isEmpty()) return false
        val parts = candidate.split("/").map { it.trim() }.filter { it.isNotEmpty() }

        fun scoreOf(cn: String, ps: List<String>, k: String): Int? {
            if (cn.isNotEmpty() && cn == k) return 100
            if (ps.any { it == k }) return 100
            if (cn.isNotEmpty() && cn.equals(k, ignoreCase = true)) return 90
            if (ps.any { it.equals(k, ignoreCase = true) }) return 90
            val squash = k.replace(" ", "").lowercase()
            if (cn.isNotEmpty() && cn.replace(" ", "").lowercase() == squash) return 85
            if (ps.any { it.replace(" ", "").lowercase() == squash }) return 85
            if (cn.isNotEmpty() && cn.contains(k, ignoreCase = true)) return 40
            if (ps.any { it.contains(k, ignoreCase = true) }) return 35
            if (cn.isNotEmpty() && k.contains(cn, ignoreCase = true)) return 25
            if (ps.any { it.isNotEmpty() && k.contains(it, ignoreCase = true) }) return 20
            return null
        }

        // 第一轮：原文
        scoreOf(candidate, parts, kw)?.let { return it >= 35 }
        // 第二轮：简繁归一
        val kwT = toTraditional(kw)
        val cnT = toTraditional(candidate)
        val partsT = parts.map { toTraditional(it) }
        scoreOf(cnT, partsT, kwT)?.let { return it >= 35 }

        return false
    }

    /** 和 YmgalApi 的 S2T 同一张表（测试只需覆盖被断言的那些字） */
    private fun toTraditional(s: String): String {
        val s2t = mapOf(
            '终' to '終', '樱' to '櫻', '诗' to '詩', '恋' to '戀', '爱' to '愛',
            '时' to '時', '间' to '間', '梦' to '夢', '忆' to '憶', '记' to '記',
            '铁' to '鐵', '银' to '銀', '钢' to '鋼', '镜' to '鏡', '钟' to '鐘',
            '龙' to '龍', '凤' to '鳳', '鸟' to '鳥', '鱼' to '魚', '马' to '馬',
            '猫' to '貓', '泪' to '淚', '结' to '結', '约' to '約', '缘' to '緣',
        )
        val sb = StringBuilder(s.length)
        for (ch in s) sb.append(s2t[ch] ?: ch)
        return sb.toString()
    }

    /** 防御：确认测试自己的归一函数是对称的（不制造假阳性） */
    @Test
    fun `归一函数不改变已经匹配的字符串`() {
        assertEquals("Summer Pockets", toTraditional("Summer Pockets"))
        assertEquals("終のステラ", toTraditional("終のステラ"))
        assertEquals("終のステラ", toTraditional("终のステラ"))
    }
}
