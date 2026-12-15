package com.galstruo.app.core

/**
 * 详情页标题的取法（v1.7.5，问题 2 选「乙」：详情页标题跟着点进来的卡片走）。
 *
 * ## 用户报的现象
 * > 首页精品 galgame 区块点命运石之门，外面是「命运石之门」，点进去变成「STEINS;GATE」
 *
 * 原因：卡片的名字来自 NextMoe 或列表接口，详情页的名字来自月幕详情接口，
 * 两边给的「主名」不一样（简体 / 繁体 / 英文原名）。数据本身没错，
 * 但用户看到的就是「点进去换了个游戏」。
 *
 * ## 做法
 * 点卡片时把卡片上的名字通过路由参数 `title` 带进详情页：
 * - 有 `title` → 主标题用它，详情接口给的名字（不同时）放副标题
 * - 没有 `title`（分享链接、旧入口）→ 和以前完全一样
 * - 开了「显示日文原名」→ 照旧用日文原名，不受影响
 */
object DetailTitle {

    /** 卡片上显示的名字（与 GameItem.displayName 同序，但全空时返回 null 而不是「未知游戏」）。 */
    fun cardTitleOf(mainName: String?, chineseName: String?, name: String?): String? =
        listOf(mainName, chineseName, name)
            .firstOrNull { !it.isNullOrBlank() }
            ?.trim()

    /**
     * @param titleOverride 卡片带进来的名字（路由参数 title），可为空
     * @param displayName 月幕详情给的显示名（中文名优先）
     * @param jpName 月幕详情给的原名
     * @param useJp 用户是否开了「显示日文原名」
     * @return 主标题 to 副标题（副标题为空串表示不显示）
     */
    fun resolve(
        titleOverride: String?,
        displayName: String,
        jpName: String?,
        useJp: Boolean,
    ): Pair<String, String> {
        val jp = jpName?.trim().orEmpty()
        val card = titleOverride?.trim().orEmpty()
        if (useJp && jp.isNotEmpty()) return jp to displayName
        if (card.isEmpty()) return displayName to jp
        val sub = if (!same(card, displayName)) displayName else jp
        return card to (if (same(sub, card)) "" else sub)
    }

    private fun same(a: String, b: String): Boolean = norm(a) == norm(b)

    private fun norm(s: String): String = s.filterNot { it.isWhitespace() }.lowercase()
}
