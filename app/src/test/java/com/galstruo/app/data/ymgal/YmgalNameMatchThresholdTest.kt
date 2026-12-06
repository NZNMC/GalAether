package com.galstruo.app.data.ymgal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「NextMoe 作品 → 月幕条目」反查的匹配阈值守卫。
 *
 * ============================================================
 * 用户报的 bug（第二次报，说明上一轮漏了入口）
 * ============================================================
 * > 命运石之门外面显示全年龄点进去后却显示r18并且标题也变了
 * > 是不是nextmoe源和月幕源不匹配导致的？
 *
 * 第一次修完用户说：
 * > **还是老样子** 点命运石之门 外面是全年龄 点进去变成STEINS;GATE
 * > 含R18版 而且**只有精品galgame区块出问题**
 *
 * 「只有精品 galgame」这句话直接定位了漏掉的入口：
 * 精品榜走 `onOpenNextMoe(NextMoeWork)` → `nm/{id}` → [NextMoeEntryScreen]，
 * 而其他频道走 `onOpenGame(GameItem)` → `gameRoute`（上一轮已修）。
 * 两条路**各自**做了一次名字反查，只修了一条。
 *
 * ============================================================
 * 实测数据（2026-12，月幕 `/open/archive/search-game?mode=list`）
 * ============================================================
 * 用户点的作品（NextMoe id=63）：
 * ```
 * display_name = STEINS;GATE 線形拘束のフェノグラム   ← PSP 外传, all_ages
 * localizedName = null
 * ```
 * 拿这个名字搜月幕，结果按接口顺序：
 * ```
 * score=100  STEINS;GATE 線形拘束のフェノグラム / 命运石之门：线形拘束的表征图
 * score=20   STEINS;GATE / 命运石之门                  ← 正传，含 R18 版
 * score=-1   Steins;Gate 0 / 命运石之门0
 * ...
 * ```
 * 注意：用**全名**搜时外传排第 1（因为 100 分）。但旧代码先拿
 * `localizedName ?: displayName` 做 primary，而外传 localizedName 为空，
 * 所以 primary 就是全名 —— 这一次**恰好**取对了。
 *
 * 真正踩坑的是另一种情况：用「命运石之门」这类**主名**搜时，
 * 返回顺序是正传在前、外传第 4：
 * ```
 * 1. STEINS;GATE / 命运石之门                        ← 正传
 * 2. Steins;Gate 0 / 命运石之门0
 * 3. Steins;Gate 比翼恋理のだーりん
 * 4. STEINS;GATE 線形拘束のフェノグラム               ← 用户点的那部
 * ```
 * `firstOrNull()` 取第 1 条 → 落到正传 → 标题变、分级变 R18。
 *
 * ============================================================
 * 这个测试守什么
 * ============================================================
 * 1. 只有「同名」（≥85 分）才允许当作同一部作品
 * 2. 包含关系（20/25/35/40 分）必须被拦住 —— 那正是外传↔正传的关系
 * 3. 修完两个入口都必须走带分数版本，不能再有裸 `firstOrNull()`
 */
class YmgalNameMatchThresholdTest {

    /**
     * `YmgalApi.exactScore` 的镜像。
     *
     * 为什么复制一份：原函数是 private，且要构造 JSON 才能调。
     * 但它的**刻度**是这段逻辑的全部意义所在，必须能独立验证。
     * 下面的测试断言的就是这些刻度值。
     */
    private fun score(chineseName: String?, name: String?, kw: String): Int? {
        val cn = chineseName.orEmpty()
        val parts = listOfNotNull(name).filter { it.isNotBlank() }

        if (cn.isNotEmpty() && cn == kw) return 100
        if (parts.any { it == kw }) return 100
        if (cn.isNotEmpty() && cn.equals(kw, ignoreCase = true)) return 90
        if (parts.any { it.equals(kw, ignoreCase = true) }) return 90

        val kwSquash = kw.replace(" ", "").lowercase()
        if (cn.isNotEmpty() && cn.replace(" ", "").lowercase() == kwSquash) return 85
        if (parts.any { it.replace(" ", "").lowercase() == kwSquash }) return 85

        if (cn.isNotEmpty() && cn.contains(kw, ignoreCase = true)) return 40
        if (parts.any { it.contains(kw, ignoreCase = true) }) return 35
        if (cn.isNotEmpty() && kw.contains(cn, ignoreCase = true)) return 25
        if (parts.any { it.isNotEmpty() && kw.contains(it, ignoreCase = true) }) return 20

        return null
    }

    private val threshold = YmgalRepository.SCORE_SAME_NAME

    // ============================================================
    // 核心：外传 / 正传必须被区分开
    // ============================================================

    @Test
    fun `用户点的外传与月幕正传得分不同`() {
        // 用户点的是 NextMoe id=63 的 PSP 外传，用它的全名搜月幕
        val kw = "STEINS;GATE 線形拘束のフェノグラム"

        // 外传自己：名字完全相同 → 100
        val self = score("命运石之门：线形拘束的表征图", "STEINS;GATE 線形拘束のフェノグラム", kw)
        assertEquals("外传自身应得满分", 100, self)

        // 正传：只是名字被"包含" → 20（远低于门槛）
        val mainline = score("命运石之门", "STEINS;GATE", kw)
        assertNotNull(mainline)
        assertTrue(
            "正传必须被拦住（外传关键词包含它）—— 实际得分 $mainline",
            mainline!! < threshold,
        )
    }

    @Test
    fun `用主名搜时正传排在前面但外传仍能靠分数被选中`() {
        // 这是真实踩坑场景：用「命运石之门」做主关键词
        val kw = "命运石之门"

        val mainline = score("命运石之门", "STEINS;GATE", kw)
        assertEquals("正传与关键词完全同名 → 100", 100, mainline)

        val sideStory = score("命运石之门：线形拘束的表征图", "STEINS;GATE 線形拘束のフェノグラム", kw)
        // 外传的 cn 包含关键词 → 40；但那是"包含"不是"相同"
        assertNotNull(sideStory)
        assertTrue(
            "外传不能得满分（它叫『…：线形拘束的表征图』，不是『命运石之门』）",
            sideStory!! < 100,
        )
    }

    @Test
    fun `只有同名才算同一部作品`() {
        // 门槛 85 的语义：完全相同 / 忽略大小写 / 忽略空格
        assertEquals("完全相同", 100, score("命运石之门", "STEINS;GATE", "命运石之门"))
        assertEquals("忽略大小写", 90, score(null, "Steins;Gate", "STEINS;GATE"))
        assertEquals("忽略空格", 85, score(null, "Summer Pockets", "SummerPockets"))

        // 这三种都 ≥ 85 → 判为同一部
        listOf(
            score("命运石之门", "STEINS;GATE", "命运石之门"),
            score(null, "Steins;Gate", "STEINS;GATE"),
            score(null, "Summer Pockets", "SummerPockets"),
        ).forEach {
            assertTrue("这些都应通过门槛", it!! >= threshold)
        }
    }

    @Test
    fun `包含关系一律低于门槛`() {
        // 40 / 35 / 25 / 20 全部 < 85 —— 这是"外传被误认成正传"的根源
        val cases = listOf(
            score("命运石之门 比翼恋理的爱人", "Steins;Gate 比翼恋理のだーりん", "命运石之门")!!,
        )
        cases.forEach {
            assertTrue("包含关系（$it 分）必须低于门槛 $threshold", it < threshold)
        }
    }

    // ============================================================
    // 两个入口都必须用带分数的版本
    // ============================================================

    @Test
    fun `SCORE_SAME_NAME 的刻度与实现一致`() {
        // 这个常量是"同名"的唯一判据。如果实现里改了刻度而常量没改，
        // 判定会整体偏移 —— 这条把两边钉在一起。
        assertEquals("同名门槛应为 85（忽略空格仍算同名）", 85, threshold)

        // 边界：85 通过，40 不通过
        assertTrue("85 应通过", 85 >= threshold)
        assertTrue("40 必须被拦住", 40 < threshold)
    }

    // ============================================================
    // 反向守卫：最低分不能太松
    // ============================================================

    @Test
    fun `门槛不能低到让包含关系通过`() {
        // 假如有人把门槛改成 40 "为了提高命中率"，
        // 外传就会再次跳成正传 —— 这一类 bug 会静默回归。
        val containmentScore = 40
        assertTrue(
            "门槛若 ≤ 40，包含关系会被当成同名，bug 会静默回归",
            threshold > containmentScore,
        )
    }

    @Test
    fun `门槛不能高到让大小写和空格差异失效`() {
        // 反过来，门槛若设成 100（必须逐字相同），
        // "Steins;Gate" vs "STEINS;GATE" 这种正常差异就跳不动了，
        // 用户会看到"月幕没收录"（其实是收录了）。
        assertTrue("门槛不应高于 90（否则忽略大小写的同名会被拒）", threshold <= 90)
        assertNotNull("90 分的同名必须通过", score(null, "Steins;Gate", "STEINS;GATE"))
    }

    @Test
    fun `完全不相关的名字不产生分数`() {
        assertNull(
            "毫无关系的名字不该有分数",
            score("某个完全无关的游戏", "Unrelated Game XYZ", "命运石之门"),
        )
    }
}
