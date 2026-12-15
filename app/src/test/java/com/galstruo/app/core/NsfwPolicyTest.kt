package com.galstruo.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NSFW 年龄门禁的**判据守卫**。
 *
 * ## 这个测试在守什么
 *
 * `NsfwPolicy` 里那四个纯函数是整套门禁的**唯一**判据来源。
 * 它们本身很短，短到"看起来不需要测试" —— 但正因为短，
 * 任何一处逻辑写反都不会被发现：
 *
 * ```
 *   fun canShowNsfw(requested, at, ver) = requested && isAgeConfirmed(at, ver)
 *                                              ↑ 少写这半个条件
 * ```
 *
 * 少了 `requested &&` → 用户关掉开关，内容依然显示。
 * 少了 `isAgeConfirmed(...)` → **整套门禁完全失效**，
 * 而且从代码上看起来"逻辑还在"。
 *
 * 上面第二种是最危险的：它不会崩溃、不会报错、UI 也"正常"，
 * 只是年龄确认从没被检查过。所以这组测试的核心就是
 * **逐个组合地把两个条件的四种状态都钉死**。
 *
 * ## 为什么放在 core 包而不是 data 包
 * `NsfwPolicy` 在 `core`，而且**不依赖 Android**（没有 Context / DataStore）。
 * 这是刻意的：判据必须能在纯 JVM 单元测试里跑，
 * 否则就只能靠 instrumentation test，那在 CI 里既慢又常被跳过。
 */
class NsfwPolicyTest {

    // ============================================================
    // isAgeConfirmed：确认与否
    // ============================================================

    @Test
    fun `时间戳为 0 表示从未确认`() {
        // 新装应用 / 清数据 / 从旧版本升级上来 —— 都落在这个状态
        assertFalse(
            NsfwPolicy.isAgeConfirmed(0L, NsfwPolicy.CONFIRM_VERSION),
        )
    }

    @Test
    fun `时间戳非 0 且版本一致表示已确认`() {
        assertTrue(
            NsfwPolicy.isAgeConfirmed(1_756_000_000_000L, NsfwPolicy.CONFIRM_VERSION),
        )
    }

    @Test
    fun `版本落后要求重新确认`() {
        // 告知文本升级过：老用户点过的那一版已经不作数了
        assertFalse(
            NsfwPolicy.isAgeConfirmed(
                1_756_000_000_000L,
                NsfwPolicy.CONFIRM_VERSION - 1,
            ),
        )
    }

    @Test
    fun `版本高于当前也算已确认`() {
        // 用户曾用过更高版本的应用、又降级回来。
        // 他确认过的告知比当前这份**更新**，没有理由要求他再确认一次旧的。
        // 这条是刻意的前向兼容，不是笔误。
        assertTrue(
            NsfwPolicy.isAgeConfirmed(
                1_756_000_000_000L,
                NsfwPolicy.CONFIRM_VERSION + 1,
            ),
        )
    }

    @Test
    fun `版本再高但时间戳为 0 仍然算未确认`() {
        // 时间戳是"真的点过确认"的唯一证据。版本号单独存在没有意义 ——
        // 它可能来自一份手工伪造的备份 JSON。
        assertFalse(
            NsfwPolicy.isAgeConfirmed(0L, NsfwPolicy.CONFIRM_VERSION + 5),
        )
    }

    // ============================================================
    // canShowNsfw：**这套机制的核心**
    // ============================================================

    /**
     * 四种组合必须只有一种通过。
     *
     * ```
     *   requested | confirmed | 期望
     *   ----------|-----------|------
     *   false     | false     | false   ← 默认状态
     *   false     | true      | false   ← 确认过但关掉了开关
     *   true      | false     | false   ← ★ 关键：想开但没确认过
     *   true      | true      | true    ← 唯一允许显示的状态
     * ```
     *
     * 第三行是**整套门禁存在的理由**。它对应的真实场景是：
     * 用户导入了别人的备份（`showNsfw` 在白名单里，会跟着过来），
     * 而这台设备从没做过年龄确认（时间戳不在白名单里，保持 0）。
     */
    @Test
    fun `四种组合里只有 已请求且已确认 才允许显示`() {
        val at = 1_756_000_000_000L
        val ver = NsfwPolicy.CONFIRM_VERSION

        assertFalse(
            "没请求、没确认 —— 默认状态，必须不显示",
            NsfwPolicy.canShowNsfw(requested = false, confirmedAt = 0L, confirmedVersion = 0),
        )
        assertFalse(
            "确认过但用户关掉了开关 —— 必须不显示",
            NsfwPolicy.canShowNsfw(requested = false, confirmedAt = at, confirmedVersion = ver),
        )
        assertFalse(
            "★ 想开但本机没确认过 —— 必须是 false。" +
                "这一条就是整套门禁的核心：若要它变 true，" +
                "「从别人备份里继承 showNsfw=true」就能直接绕过年龄确认。",
            NsfwPolicy.canShowNsfw(requested = true, confirmedAt = 0L, confirmedVersion = 0),
        )
        assertTrue(
            "已请求且已确认 —— 唯一允许显示的状态",
            NsfwPolicy.canShowNsfw(requested = true, confirmedAt = at, confirmedVersion = ver),
        )
    }

    @Test
    fun `请求为真但确认版本落后时不显示`() {
        // 告知文本升级：用户之前确认过，但确认的是旧文本。
        // 必须重新走一次确认流程，期间不显示。
        assertFalse(
            NsfwPolicy.canShowNsfw(
                requested = true,
                confirmedAt = 1_756_000_000_000L,
                confirmedVersion = NsfwPolicy.CONFIRM_VERSION - 1,
            ),
        )
    }

    /**
     * 从**别人的备份**恢复设置之后的状态。
     *
     * 这个场景要单独写一条测试，因为它是现实中唯一会自然产生
     * "requested=true 且 confirmedAt=0" 的路径，而它恰好是最危险的那条：
     *
     * ```
     *   A 手机：成年确认过 → 打开限制级 → 云同步/导出备份
     *   新手机：登录同一账号恢复备份
     *          → showNsfw 从备份里带过来 = true（它在白名单里，这是对的）
     *          → nsfwAgeConfirmedAt 没跟过来 = 0（它不在白名单里，这也是对的）
     *          → canShowNsfw 必须返回 false
     * ```
     *
     * 若这条变红，说明年龄门禁可以被一次云同步直接绕过。
     */
    @Test
    fun `从他人备份继承 showNsfw 但本机无确认记录时不得显示`() {
        val restoredFromBackup = com.galstruo.app.data.UiSettings(
            showNsfw = true,              // ← 备份带来的偏好
            nsfwAgeConfirmedAt = 0L,      // ← 本机事实，备份带不过来
            nsfwAgeConfirmVersion = 0,
        )
        assertFalse(
            "备份里的 showNsfw=true 与本机的「没确认过」组合，必须判为不可显示",
            restoredFromBackup.nsfwAllowed,
        )
        assertFalse(
            "只问确认状态也必须是否",
            restoredFromBackup.nsfwAgeConfirmed,
        )
    }

    // ============================================================
    // needsReconfirm：文案分流
    // ============================================================

    @Test
    fun `从未确认时不是重新确认`() {
        // 首次确认用「我已满 18 岁，继续」
        assertFalse(NsfwPolicy.needsReconfirm(0L, 0))
    }

    @Test
    fun `确认过旧版本时是重新确认`() {
        assertTrue(
            NsfwPolicy.needsReconfirm(
                1_756_000_000_000L,
                NsfwPolicy.CONFIRM_VERSION - 1,
            ),
        )
    }

    @Test
    fun `确认过当前版本时不需要重新确认`() {
        assertFalse(
            NsfwPolicy.needsReconfirm(
                1_756_000_000_000L,
                NsfwPolicy.CONFIRM_VERSION,
            ),
        )
    }

    // ============================================================
    // 分级文案的完整性
    // ============================================================

    @Test
    fun `分级徽章用的是 R18 而不是 18+`() {
        // 这是产品决策，但需要一个守卫：
        // `18+` 在不同语境里既可读作"适合 18 岁以上"也可读作"18 岁以上才可"，
        // 而 `R18` 是成文分级记号，不会误读。
        // 若有人"顺手改回 18+"，这条会红 —— 那时应该是有意的决策，不是手滑。
        assertEquals("R18", NsfwPolicy.GRADE_BADGE)
    }

    @Test
    fun `告知文案都不为空且含关键信息`() {
        // 空字符串会让详情页顶部条变成一条空红框 —— 比不显示更糟。
        listOf(
            "GRADE_TITLE" to NsfwPolicy.GRADE_TITLE,
            "GRADE_DETAIL" to NsfwPolicy.GRADE_DETAIL,
            "MASK_HINT" to NsfwPolicy.MASK_HINT,
            "MASK_ACTION" to NsfwPolicy.MASK_ACTION,
            "FIRST_SEEN_HINT" to NsfwPolicy.FIRST_SEEN_HINT,
        ).forEach { (name, text) ->
            assertTrue("$name 不能为空", text.isNotBlank())
        }

        // 适龄提示必须写明年龄门槛 —— 只写"限制级内容"不构成提示
        assertTrue(
            "GRADE_DETAIL 必须写明 18 周岁的门槛（未保法第七十五条的「适龄提示」）",
            NsfwPolicy.GRADE_DETAIL.contains("18"),
        )
        // 一次性提示必须告诉用户**怎么关回去**，否则它只是噪音
        assertTrue(
            "FIRST_SEEN_HINT 必须提供关闭路径",
            NsfwPolicy.FIRST_SEEN_HINT.contains("设置"),
        )
    }

    @Test
    fun `确认版本号是正数`() {
        // 0 与「从未确认」的默认值撞车：若 CONFIRM_VERSION 被写成 0，
        // 那么 confirmedAt=0 / confirmedVersion=0 会通过 isAgeConfirmed
        // （因为 0 >= 0）—— 门禁在最开始就失效。
        assertTrue(
            "CONFIRM_VERSION 必须 >= 1，否则与「从未确认」的默认值无法区分",
            NsfwPolicy.CONFIRM_VERSION >= 1,
        )
    }

    @Test
    fun `版本号为 0 的默认设置不会被误判为已确认`() {
        // 直接验证上面那条风险：UiSettings 的默认值必须是「未确认」
        val defaults = com.galstruo.app.data.UiSettings()
        assertFalse(
            "默认 UiSettings 必须判为未确认 —— 否则新装应用直接可以看限制级内容",
            defaults.nsfwAgeConfirmed,
        )
        assertFalse(
            "默认 UiSettings 的 nsfwAllowed 必须是 false",
            defaults.nsfwAllowed,
        )
    }

    // ============================================================
    // 问题 10a：分级文案的准确度
    // ============================================================

    @Test
    fun `月幕聚合标记不直接断言 R18`() {
        // 月幕的 restricted 表示「这个作品存在限制级发行版」，
        // 不是「这一条是限制级」。命运石之门就是例子：
        // restricted=true，而 releases 里第一条分级是 R15+。
        //
        // 所以默认徽章文字必须是**事实陈述**而不是断言。
        assertNotEquals(
            "默认徽章不能直接写 R18 —— 那会把全年龄作品误标成成人内容",
            "R18",
            NsfwPolicy.BADGE_HAS_ADULT_RELEASE,
        )
        assertTrue(
            "徽章要说明「含」成人版本，而不是断言这一版就是成人内容",
            NsfwPolicy.BADGE_HAS_ADULT_RELEASE.contains("含"),
        )
    }

    @Test
    fun `详情页优先用具体发行版分级`() {
        // 用户点进详情页，要看的是「我下载的这一版是什么分级」。
        // 具体分级存在时必须用它，不能退回到聚合标记。
        assertEquals(
            "R15+",
            NsfwPolicy.detailGradeLabel(restrictionLevel = "R15+", restricted = true),
        )
        assertEquals(
            "R18+",
            NsfwPolicy.detailGradeLabel(restrictionLevel = "R18+", restricted = true),
        )
        assertEquals(
            "全年龄",
            NsfwPolicy.detailGradeLabel(restrictionLevel = "全年龄", restricted = false),
        )
    }

    @Test
    fun `详情页没有具体分级时退回准确措辞`() {
        // 没有 releases 数据（有些老条目就是空的）→ 只能说清"含成人版本"
        assertEquals(
            NsfwPolicy.BADGE_HAS_ADULT_RELEASE,
            NsfwPolicy.detailGradeLabel(restrictionLevel = null, restricted = true),
        )
        // "未分级"是同义词，等于没有信息
        assertEquals(
            NsfwPolicy.BADGE_HAS_ADULT_RELEASE,
            NsfwPolicy.detailGradeLabel(restrictionLevel = "未分级", restricted = true),
        )
    }

    @Test
    fun `全年龄且无具体分级时不显示任何徽章`() {
        // 不能编造分级。全年龄作品顶部挂一个分级徽章是噪音，
        // 而且会让「有徽章 = 有限制级内容」这个视觉语言失效。
        assertNull(NsfwPolicy.detailGradeLabel(restrictionLevel = null, restricted = false))
        assertNull(NsfwPolicy.detailGradeLabel(restrictionLevel = "", restricted = false))
    }

    // ============================================================
    // v1.7.5 详情页分级：按日文 / 中文 / 多语言发行版的最高分级
    // ============================================================

    /** 月幕 gid=11843 命运石之门的真实发行版分级分布 */
    private val steinsGateReleases: List<Pair<String?, String?>> =
        listOf("Japanese" to "未分级") +
            List(21) { "Japanese" to "R15+" } +
            List(5) { "Japanese" to "R17+" } +
            listOf("Chinese" to "R12+") +
            List(6) { "Chinese" to "R15+" } +
            List(2) { "Chinese" to "R17+" } +
            listOf("多语言" to "R15+") +
            List(2) { "Korean" to "R18+" }

    @Test
    fun `命运石之门详情页显示 R17+ 不按成人作品处理`() {
        val g = NsfwPolicy.detailGrade(steinsGateReleases, restricted = true)
        assertEquals("R17+", g.label)
        assertFalse("只有韩文主机版是 R18，详情页不能遮封面、不能挂红条", g.adult)
        assertEquals(NsfwPolicy.NOTE_OVERSEAS_ADULT, g.note)
    }

    @Test
    fun `日文版本身是 R18 时照旧按成人作品处理`() {
        val g = NsfwPolicy.detailGrade(
            listOf("Japanese" to "R18+", "Chinese" to "R15+"),
            restricted = true,
        )
        assertEquals("R18+", g.label)
        assertTrue(g.adult)
        assertNull("已经是 R18 了，不需要再补一句「部分版本为 R18」", g.note)
    }

    @Test
    fun `中文版是 R18 也按成人作品处理`() {
        val g = NsfwPolicy.detailGrade(
            listOf("Japanese" to "R15+", "Chinese" to "R18+"),
            restricted = true,
        )
        assertEquals("R18+", g.label)
        assertTrue(g.adult)
    }

    @Test
    fun `没有日中版分级时退回看全部发行版`() {
        val g = NsfwPolicy.detailGrade(
            listOf("Japanese" to "未分级", "Korean" to "R18+"),
            restricted = true,
        )
        assertEquals("R18+", g.label)
        assertTrue("兜底要保守：只剩海外 R18 分级时照旧遮罩", g.adult)
    }

    @Test
    fun `完全没有分级信息时退回聚合布尔`() {
        val adult = NsfwPolicy.detailGrade(emptyList(), restricted = true)
        assertEquals(NsfwPolicy.BADGE_HAS_ADULT_RELEASE, adult.label)
        assertTrue(adult.adult)

        val clean = NsfwPolicy.detailGrade(emptyList(), restricted = false)
        assertNull(clean.label)
        assertFalse(clean.adult)
        assertNull(clean.note)
    }

    @Test
    fun `全年龄作品没有补充说明`() {
        val g = NsfwPolicy.detailGrade(
            listOf("Japanese" to "全年龄", "Chinese" to "全年龄"),
            restricted = false,
        )
        assertEquals("全年龄", g.label)
        assertFalse(g.adult)
        assertNull(g.note)
    }

    @Test
    fun `分级文字换算年龄`() {
        assertEquals(18, NsfwPolicy.gradeAge("R18+"))
        assertEquals(17, NsfwPolicy.gradeAge("R17+"))
        assertEquals(15, NsfwPolicy.gradeAge(" R15+ "))
        assertEquals(0, NsfwPolicy.gradeAge("全年龄"))
        assertNull(NsfwPolicy.gradeAge("未分级"))
        assertNull(NsfwPolicy.gradeAge(""))
        assertNull(NsfwPolicy.gradeAge(null))
        assertFalse(NsfwPolicy.isPrimaryLanguage("Korean"))
        assertTrue(NsfwPolicy.isPrimaryLanguage("Japanese"))
        assertTrue(NsfwPolicy.isPrimaryLanguage("多语言"))
    }
}
