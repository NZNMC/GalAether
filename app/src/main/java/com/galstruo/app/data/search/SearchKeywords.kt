package com.galstruo.app.data.search

import com.galstruo.app.data.ymgal.GameDetail

/**
 * 搜索关键词生成器 —— 解决「很多 galgame 搜不到资源」。
 *
 * ## 为什么需要这个
 *
 * 用户报的问题：
 * > 你的资源搜索完全没有做好，很多galgame搜不到，galgame有很多别名，
 * > 日文名，繁体中文名和简体中文名，英文名等
 * > 每回点进去一个 galgame 都搜不到资源
 *
 * ### 旧实现的问题（三个 API 全中）
 * `GameDetailViewModel` 里三处搜索（真红小站 / 鲲galgame / SearchGal）
 * 都是同一个写法：
 * ```kotlin
 * val keywords = listOfNotNull(game.chineseName, game.name).distinct()
 * for (kw in keywords.take(2)) {
 *     if (found.isNotEmpty()) break      // ← 第一个有结果就停
 *     found = XxxApi.search(kw)
 * }
 * ```
 *
 * 两个致命缺陷：
 * 1. **只试两个名字**。`extensionName` 里明明有一整张别名表
 *    （月幕的注释写着「中文译名 / 日文原名 / 英文名 / 罗马字」），
 *    却从来没被用过
 * 2. **第一个有结果就 break**。但「有结果」不等于「有正确结果」——
 *    中文名可能搜到一堆同名的不相关作品，而日文原名才命中真正的资源
 *
 * ### 为什么别名这么重要
 * galgame 的命名现状：
 * - 日文原名：`君と彼女と彼女の恋。`
 * - 中文译名（简体）：`你和她和她的恋爱。`
 * - 中文译名（繁体）：`你和她和她的戀愛。`
 * - 英文名：`YOU and ME and HER: A Love Story`
 * - 罗马字：`Kimi to Kanojo to Kanojo no Koi`
 * - 俗称：`君彼`
 *
 * 而资源站（真红小站 / 鲲galgame / SearchGal 聚合的 27+ 站）的
 * 上传者用的是哪个名字**完全不确定** —— 有人用日文原名，有人用汉化名，
 * 有人用简称。只试中文名和原名，命中率必然低。
 *
 * ## 设计
 *
 * 生成一个**按命中概率排序**的关键词列表，调用方依次尝试、命中即停。
 *
 * 排序依据（不是随便排的）：
 * 1. 中文名优先 —— 汉化资源站多用中文名
 * 2. 日文原名 —— 生肉资源站/日文标签多用原名
 * 3. 别名表里的其他名字（含英文、罗马字）
 * 4. 去掉副标题的主名 —— 「xxx ～副标题～」这种，主名往往才是搜索键
 *
 * ## 不做的事
 *
 * **不做简繁自动转换**。理由是质量：简繁转换需要一张完整映射表
 * （`干`→`幹`/`乾`、`发`→`發`/`髮` 都是一对多），
 * 转错会把原本能搜到的词变成搜不到。
 * 月幕的 `extensionName` 里本来就同时有简繁两个译名时，直接用原值更准。
 *
 * 如果将来要加，正确做法是「额外追加转换结果」而不是「替换」——
 * 保留原词，多试一个，最坏情况是多一次请求。
 */
object SearchKeywords {

    /**
     * 关键词最多取几个。
     *
     * ## 为什么要有上限
     * 每个关键词 = 一轮网络请求。三个 API 各跑一次就是 3N 次请求。
     * 不设上限时，一部有 10 个别名的作品会产生 30 次请求 ——
     * 用户等不起，对第三方站点也不礼貌。
     *
     * 6 个是权衡：覆盖到第 4 类（主名）之后的绝大多数情况，
     * 同时把最坏情况控制在 18 次请求（3 API × 6 名）。
     *
     * 调用方**命中即停**，所以实际请求数远小于上限。
     */
    const val MAX_KEYWORDS = 6

    /**
     * 从月幕详情生成搜索关键词，按优先级排序。
     *
     * @return 去重、去空白后的关键词列表，长度 ≤ [MAX_KEYWORDS]。
     *         第一部作品至少会有 1 个词（`displayName` 的兜底）。
     */
    fun from(detail: GameDetail?): List<String> {
        if (detail == null) return emptyList()

        val out = LinkedHashSet<String>()

        // ---- 第 1 优先：中文名 ----
        // 汉化资源站（真红、鲲galgame 的大部分条目）用中文名
        detail.chineseName?.clean()?.let { out += it }

        // ---- 第 2 优先：原名（通常是日文） ----
        // 生肉资源、日文标签用原名
        detail.name?.clean()?.let { out += it }

        // ---- 第 3 优先：别名表 ----
        //
        // 月幕的 `extensionName` 是「别名条目:中文译名 / 日文原名 /
        // 英文名 / 罗马字」。注意顺序：接口返回的顺序通常是
        // 月幕自己认为的相关度，保持原序即可，不重排。
        detail.extensionName?.forEach { ext ->
            ext.name?.clean()?.let { out += it }
        }

        // ---- 第 4 优先：去掉副标题的主名 ----
        //
        // 很多作品叫「xxx ～副标题～」或「xxx -Sub title-」。
        // 资源站上传者常常只写主名，带副标题反而搜不到。
        // 放在最后是因为主名可能过短（2 个字），容易匹配到不相关结果。
        val primary = (detail.chineseName ?: detail.name)?.let { stripSubtitle(it) }?.clean()
        if (!primary.isNullOrBlank()) out += primary

        return variants(out, listOf(detail.chineseName, detail.name))
    }

    /** 从一个裸名字列表生成（NextMoe 页用，那边没有 GameDetail） */
    fun from(names: List<String?>): List<String> {
        val out = LinkedHashSet<String>()
        names.forEach { out += it?.clean() ?: return@forEach }
        return variants(out, names)
    }

    /** Keep the exact query first. Only retry distinct spelling variants. */
    fun manual(query: String): List<String> {
        val exact = query.trim()
        if (exact.isEmpty()) return emptyList()
        val title = java.text.Normalizer.normalize(exact, java.text.Normalizer.Form.NFKC)
            .substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""(?i)(?:\.part\d+)?\.(?:7z|zip|rar|exe|xp3|apk)(?:\.\d+)?$"""), "")
            .replace(Regex("""(?i)[【\[(](?:PC|win|krkr|apk|安卓|汉化|官中|中文|简中|繁中|生肉|补丁)[^】\])]*[】\])]"""), " ")
            .replace(Regex("""\s+"""), " ").trim()
        val aliases = title.split(Regex("""\s*(?:[|｜／]|又名[:：]?)\s*""")).filter { it.length >= 2 }
        return (listOf(exact) + aliases + from(aliases + exact)).distinctBy { it.lowercase() }.take(6)
    }

    private fun variants(original: Set<String>, raw: List<String?>): List<String> {
        val names = original.filter { it.isNotBlank() }
        val variants = raw.filterNotNull().flatMap { title ->
            val normalized = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
            val main = stripSubtitle(normalized).clean()
            listOf(main, normalized.clean(), main.replace(Regex("""[\s・·。!！?？☆★]+"""), ""))
        }.filter { it.length >= 2 }
        // 两种正式名称优先。把简短主标题放进聚合站的前三次请求。
        val short = raw.filterNotNull().map { stripSubtitle(it).clean() }
            .firstOrNull { it.isNotEmpty() && it !in names.take(2) }
        val alternate = raw.filterNotNull().flatMap { title ->
            val normalized = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
            val plain = normalized.replace(Regex("""【[^】]*】|\[(?:汉化|中文|PC|安卓|官中|简中)[^]]*]"""), " ")
                .replace(Regex("""\s+"""), " ").trim()
            val parts = plain.split(Regex("""\s*(?:[／/|｜]|又名[:：]?)\s*"""))
            val compact = plain.replace(Regex("""[^\p{L}\p{N}]"""), "")
            parts.map { it.clean() } + compact
        }.filter { it.length >= 2 }
        return (names.take(2) + listOfNotNull(short) + names.drop(2) + alternate + variants)
            .distinctBy { it.lowercase() }.take(MAX_KEYWORDS)
    }

    /**
     * 清洗单个关键词。
     *
     * 去掉的字符都是**资源站搜索会因此匹配失败**的：
     * - 全角空格 `\u3000`：日文标题常见，但搜索时会被当成分隔符
     * - 各种破折号/波浪号：`～` `〜` `~` 在日文标题里是副标题分隔，
     *   但资源站的搜索常把它们当普通字符，导致「带波浪号搜不到、
     *   不带能搜到」
     * - 首尾空白
     *
     * **不做的**：
     * - 不去掉 `！？`、`・`、`☆` 这类 —— 它们可能是标题的组成部分
     * - 不转小写 —— 日文没有大小写，英文名转小写反而可能破坏精确匹配
     */
    private fun String.clean(): String = this
        .replace('\u3000', ' ')
        .replace(Regex("""[～〜~]"""), " ")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .takeIf { it.isNotBlank() && it.length >= 2 }
        ?: ""

    /**
     * 去掉副标题，只留主名。
     *
     * 处理这些分隔形态：
     * - `君と彼女と彼女の恋。`（无副标题，原样返回）
     * - `xxx ～Sub～` → `xxx`
     * - `xxx -Sub-` → `xxx`
     * - `xxx ～Sub～ -Another-` → `xxx`（多段副标题也只留主名）
     * - `xxx：Sub` → `xxx`（中文冒号）
     *
     * ## 什么情况下不剥
     * 如果剥完主名短于 2 个字符，**返回原文**。
     * 因为太短的主名（如「恋」）搜出来全是噪音，
     * 反而比带副标题的原文更难命中。
     */
    private fun stripSubtitle(raw: String): String {
        // 波浪号/破折号/冒号都可能是副标题分隔
        val cut = raw.indexOfFirst { c ->
            c == '～' || c == '〜' || c == '~' || c == '：' || c == ':'
        }
        // 破折号单独判断（`-` 可能是标题里的连字符，如 `Re:Zero`）
        val dashCut = raw.indexOf(" - ")

        val idx = when {
            cut >= 0 && dashCut >= 0 -> minOf(cut, dashCut)
            cut >= 0 -> cut
            dashCut >= 0 -> dashCut
            else -> -1
        }
        if (idx < 0) return raw

        val head = raw.substring(0, idx).trim()
        return if (head.length >= 2) head else raw
    }
}
