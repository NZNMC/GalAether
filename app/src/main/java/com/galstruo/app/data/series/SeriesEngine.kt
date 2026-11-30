package com.galstruo.app.data.series

import com.galstruo.app.core.JsonStore
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 系列里的条目类型 —— 决定排序与展示语气。
 *
 * 这个分类直接抄 VNDB 的 `relations` 语义(Sequel / Fandisc / Alternative version…),
 * 因为它是唯一被大量用户验证过的分法。月幕**没有**系列字段,
 * 所以这里的类型全部靠名称后缀推断 + 用户手改。
 */
enum class SeriesRole(val label: String) {
    /** 本篇 / 第一作 */
    MAIN("本篇"),

    /** 续作(名字带 2/3/4/続/Ⅱ…) */
    SEQUEL("续作"),

    /** FanDisk(名字带 FD/ファンディスク/Append) */
    FAN_DISC("FD"),

    /** 重制 / Remaster(リメイク/Remake/完全版/HD) */
    REMAKE("重制"),

    /** 外传 / 支线(side story/外伝/IF) */
    SIDE_STORY("外传"),

    /** 合集 / 完全版打包 */
    COLLECTION("合集"),

    /** 用户没指定 */
    UNKNOWN("未定"),
    ;

    companion object {
        /**
         * 从作品名推断它在系列里的角色。
         *
         * **必须用词边界匹配**,不能裸 `contains`:
         * 旧实现写 `name.contains("HD")` / `name.contains("IF")`,
         * 于是 "LIFE"、"SHIFT"、"HDD" 全被认成「重制 / 外传」。
         * 这里所有标记都要求前后是边界字符。
         */
        fun fromName(name: String): SeriesRole =
            PATTERNS.firstOrNull { (regex, _) -> regex.containsMatchIn(name) }?.second ?: MAIN

        /**
         * 边界 = 串首/串尾,或空白、连字符、波浪号、括号、书名号这类分隔符。
         * 中文标题常写成「ネコぱら Vol.2」/「恋×シンアイ彼女」,所以要允许点号与中文标点。
         */
        /**
         * 边界字符集 = 串首/串尾,或空白、连字符、波浪号、括号、书名号、中英标点,
         * **以及 CJK 字符**(汉字/平假名/片假名)。
         *
         * 为什么要包含 CJK:中日文标题经常把后缀**紧贴**在标题后面,
         * 例如「ネコぱらFD」「作品名HD」「作品名(IF)」。只认标点会漏掉前两种
         * (单测就是因为这一条失败的)。
         *
         * 为什么加了 CJK 仍然能排除误判:`LIFE` / `SHIFT` / `HDD` 这些是
         * 被**前一个拉丁字母**挡住的 —— `IF` 前面是 `L`、`H`,`HD` 后面是 `D`,
         * 都不在边界集里。所以放宽 CJK 不会让它们重新变成误判。
         */
        private const val CJK = "\u4e00-\u9fff\u3040-\u309f\u30a0-\u30ff"
        private const val B = """(?:^|[\s\-_~～〜【\[\(（「『·・.,、。:：$CJK])"""
        private const val E = """(?:$|[\s\-_~～〜】\]\)）」』·・.,、。:：$CJK])"""

        private val PATTERNS: List<Pair<Regex, SeriesRole>> = listOf(
            // FD / FanDisk / Append —— 明确的附加盘
            Regex(
                """$B(?:FD|F\.D\.|ファンディスク|ファンディスク版|Append(?:Disk)?|アペンド)${E}""",
                RegexOption.IGNORE_CASE,
            ) to SeriesRole.FAN_DISC,
            // 重制 / Remaster / 完全版
            Regex(
                """$B(?:HD|HD版|リメイク|Remake|Remaster(?:ed)?|重制|重製|完全版|決定版|コンプリート)${E}""",
                RegexOption.IGNORE_CASE,
            ) to SeriesRole.REMAKE,
            // 外传 / 支线
            Regex(
                """$B(?:IF|外伝|外传|サイドストーリー|Side\s*Story|番外編|番外篇|スピンオフ)${E}""",
                RegexOption.IGNORE_CASE,
            ) to SeriesRole.SIDE_STORY,
            // 合集
            Regex(
                """$B(?:合集|合輯|コレクション|Collection|COMPLETE\s*BOX|BOX|セット|Set)${E}""",
                RegexOption.IGNORE_CASE,
            ) to SeriesRole.COLLECTION,
            // 续作:明确的续作词,或末尾的罗马数字/阿拉伯数字序号
            Regex(
                """$B(?:続編|续作|續作|2nd|3rd|Ⅱ|Ⅲ|Ⅳ|Ⅰ|II|III|IV)${E}""",
                RegexOption.IGNORE_CASE,
            ) to SeriesRole.SEQUEL,
            Regex("""[\s\-_~～〜]*(?:[2-9]|[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ])\s*$""") to SeriesRole.SEQUEL,
        )
    }
}

/** 系列成员:一个 gid + 它在系列里的位置信息 */
data class SeriesMember(
    val gid: Long,
    val name: String,
    val coverUrl: String? = null,
    val releaseDate: String? = null,
    /** 用户手动指定的类型(空 = 用推断值) */
    val userRole: String = "",
    /** 用户手动排序位(0 = 未指定,按发售日自动排) */
    val userOrder: Int = 0,
    /** 用户手动加进系列的(自动推断不会生成) */
    val userAdded: Boolean = false,
) {
    val role: SeriesRole
        get() = SeriesRole.entries.firstOrNull { it.name == userRole }
            ?: SeriesRole.fromName(name)

    val year: String? get() = releaseDate?.take(4)?.takeIf { it.length == 4 }

    /**
     * 修掉 Gson Unsafe 分支留下的 JVM 默认值。
     *
     * ## 为什么必须逐个字段查,不能只查 name
     * Unsafe 分配的对象里,**所有**引用类型字段都是 `null` —— 包括
     * `userRole` 这种"看起来只是个备注字段"的非空 `String`。
     * 而 `copy()` 会执行 Kotlin 的参数非空校验:
     * ```
     * NullPointerException: Parameter specified as non-null is null:
     *     method SeriesMember.copy, parameter userRole
     * ```
     * 也就是说,在修好 `name` 之后调 `copy` 依然会炸 —— 只是换了个字段。
     * 必须先**读出所有非空字段的原始值**,判空之后再构造新对象。
     *
     * 幂等:正常构造的实例原样返回(所有字段都非 null)。
     */
    fun sanitized(): SeriesMember {
        @Suppress("UNCHECKED_CAST", "USELESS_CAST")
        val rawName = this.name as String?
        @Suppress("UNCHECKED_CAST", "USELESS_CAST")
        val rawRole = this.userRole as String?
        // 两个非空 String 字段都完好 → 正常数据,原样返回
        if (rawName != null && rawRole != null) return this
        return SeriesMember(
            gid = gid,
            name = rawName ?: "",
            coverUrl = coverUrl,
            releaseDate = releaseDate,
            userRole = rawRole ?: "",
            userOrder = userOrder,
            userAdded = userAdded,
        )
    }
}

/**
 * 一个系列。
 *
 * @param key 稳定标识。自动推断的用 "org:机构id:归一化名",用户自建的用 "user:时间戳"
 * @param autoGenerated 自动推断(true)/ 用户手建(false)
 * @param members 成员列表(展示前会按 order 排好)
 */
data class SeriesGroup(
    val key: String,
    val title: String,
    val orgName: String? = null,
    val autoGenerated: Boolean = true,
    val members: List<SeriesMember> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /**
     * 游玩顺序:用户手动排序优先,其次按发售日升序,
     * 且 FD / 外传 / 重制 永远排在本篇之后(同日期时用它做次序)。
     *
     * 发售日必须**解析成数字比较**,不能直接比字符串:
     * `"2024"` 与 `"2024-05"` 在字符串序里前者更小(短串是前缀),
     * 但语义上它们同一年;而 `null` → `""` 会排到最前面,
     * 于是"没有发售日期"的条目反而占据系列开头。
     */
    val ordered: List<SeriesMember>
        get() = members.sortedWith(
            compareBy(
                { if (it.userOrder > 0) 0 else 1 },              // 手动排过序的排前面
                { it.userOrder },
                { if (releaseSortKey(it.releaseDate) == 0) 1 else 0 },  // 无日期后置
                { releaseSortKey(it.releaseDate) },              // 然后按发售日
                { roleWeight(it.role) },                         // 同日按类型权重
            )
        )

    val isEmpty: Boolean get() = members.isEmpty()

    /**
     * 把 Gson 绕过构造器留下的 JVM 默认值(`null` / `false` / `0`)修回
     * 声明的 Kotlin 默认值。
     *
     * ## 为什么必须重建对象而不是 `copy()`
     * `copy()` 会执行 Kotlin 对**所有非空参数**的运行时校验。Unsafe 分支下
     * `key` / `title` 也是 `null`,所以 `copy(members = emptyList())` 会抛
     * ```
     * NullPointerException: Parameter specified as non-null is null:
     *     method SeriesGroup.copy, parameter key
     * ```
     * —— 修 null 的代码自己先 NPE,这个坑很容易踩。
     *
     * 必须:①先用可空引用读出原始值,②判空,③用**完整构造器**重建。
     *
     * 幂等:正常构造的实例(所有非空字段都非 null)原样返回。
     */
    fun sanitized(): SeriesGroup {
        @Suppress("UNCHECKED_CAST", "USELESS_CAST")
        val rawKey = this.key as String?
        @Suppress("UNCHECKED_CAST", "USELESS_CAST")
        val rawTitle = this.title as String?
        @Suppress("UNCHECKED_CAST", "USELESS_CAST")
        val rawMembers = this.members as List<SeriesMember>?

        val membersOk = rawMembers ?: emptyList()
        val membersClean = membersOk.map { it.sanitized() }

        // 全部非空字段都完好 → 正常数据,只递归清洗成员,不重建外层
        if (rawKey != null && rawTitle != null && rawMembers != null) {
            return if (membersClean == membersOk) this
            else SeriesGroup(rawKey, rawTitle, orgName, autoGenerated, membersClean, updatedAt)
        }

        // 缺键的异常输入:非空字段回退到声明的默认值。
        // autoGenerated 也回退成 true(声明值)—— 缺键时拿到的 false
        // 是 Unsafe 的产物,不是"用户手建"的真实意图。
        // updatedAt 同理:0 表示未知,用当前时间兜底避免排序错乱。
        return SeriesGroup(
            key = rawKey ?: "",
            title = rawTitle ?: "",
            orgName = orgName,
            autoGenerated = true,
            members = membersClean,
            updatedAt = if (updatedAt > 0L) updatedAt else System.currentTimeMillis(),
        )
    }

    /** 用户还没玩过的成员数(联动游戏库) */
    fun unplayedCount(doneGids: Set<Long>): Int = members.count { it.gid !in doneGids }

    private fun roleWeight(r: SeriesRole): Int = when (r) {
        SeriesRole.MAIN -> 0
        SeriesRole.SEQUEL -> 1
        SeriesRole.SIDE_STORY -> 2
        SeriesRole.FAN_DISC -> 3
        SeriesRole.REMAKE -> 4
        SeriesRole.COLLECTION -> 5
        SeriesRole.UNKNOWN -> 6
    }
}

/**
 * 把 `"2024-05-13"` / `"2024-05"` / `"2024"` / null 统一成可比较的整数。
 * 缺失返回 0(调用方据此把它排到最后)。
 *
 * 用 `year*10000 + month*100 + day`,这样 `2024`(→ 20240000)小于
 * `2024-05`(→ 20240500)小于 `2024-05-13`(→ 20240513),符合"同一年内先粗后细"的直觉。
 */
internal fun releaseSortKey(date: String?): Int {
    if (date.isNullOrBlank()) return 0
    val parts = date.trim().split('-', '/')
    val y = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return 0
    val m = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
    val d = parts.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
    return y * 10_000 + m * 100 + d
}

/**
 * 系列识别引擎 + 用户手动覆盖的持久化。
 *
 * ## 无系列字段情况下的三重线索(全部本地算)
 * 1. **同机构**:详情里的 `developerId` 相同 → 候选池;
 * 2. **名称归一化**:去掉 `～…～` 副标题、去掉 `2/3/4/Ⅱ/Ⅲ/FD/完全版/リメイク`、
 *    统一全半角与空白 → 得到"系列根名";
 * 3. **根名相等**:归一化后相同的,归为一组。
 *
 * 用户手动加/删/排序的结果存本地,**永远覆盖**引擎结果 —— 引擎只是给个起点,
 * 因为 `D.C.` / `9-nine-` / `WHITE ALBUM` 这类名字靠正则永远不可能全对。
 *
 * ## 持久化已并入 [JsonStore](修掉的真实缺陷)
 *
 * 旧实现和 `AttachmentStore` / `VetoStore` 是同一个手搓模式:
 * ```
 * runCatching {
 *     File(filesDir, FILE).writeText(gson.toJson(map.values.toList()))
 * }
 * ```
 * 三个问题:
 * 1. **非原子写** —— 直接覆盖。用户的系列排序/成员编辑是**手工整理出来的**,
 *    重建成本极高(要一个个重新加、重新排、重新指定本篇/FD)。
 *    进程在 writeText 中途被杀就留下截断 JSON,而 `load()` 的
 *    `runCatching{}.getOrDefault(emptyMap())` 会让整份系列数据**静默变空**。
 * 2. **异常静默丢失** —— `runCatching{}` 不接 `.onFailure`,磁盘满/权限全无声。
 * 3. **主线程写盘** —— 在 UI 回调里同步 IO。
 *
 * 现在:`persist()` 走 `.tmp` + rename、`Dispatchers.IO`、失败记日志并暴露
 * `lastWriteError`。`load()` 用 `parseList` 走 `TypeToken`,与其余 7 个 store 一致。
 */
object SeriesStore : JsonStore<SeriesGroup>("series_manual.json") {

    /** 用户改动过的系列(自动推断结果被用户编辑后整组落到这里,key 保持不变) */
    private val _manual = MutableStateFlow<Map<String, SeriesGroup>>(emptyMap())
    val manual: StateFlow<Map<String, SeriesGroup>> = _manual

    fun load() {
        // 磁盘上是 List<SeriesGroup>,内存里按 key 索引。
        //
        // ## 为什么这里必须逐个「补 null」
        //
        // Kotlin 的 `data class` 默认值**不是** Gson 的默认值。
        // Gson 选反序列化路径的规则:
        //   1. 有**无参构造器** → 调用它 → 字段初始化器跑 → 默认值生效
        //   2. 没有 → 用 `UnsafeAllocator` **绕过构造器直接分配对象**
        //      → 字段是 JVM 默认值(null / false / 0),Kotlin 默认值完全不生效
        //
        // `SeriesGroup` 的 `key` / `title` 没有默认值 → 不生成无参构造器
        // → 走分支 2。于是 JSON 里缺 `members` 键时,`members` 是 **null**
        // 而不是声明的 `emptyList()`;`autoGenerated` 是 **false** 而不是 `true`;
        // `updatedAt` 是 0。
        //
        // 这些 null 会在 `ordered` / `unplayedCount` / `addMember` /
        // `SeriesEngine` 的合并逻辑里直接 NPE —— 而 NPE 发生在
        // `runCatching` 外面(或根本没人 catch),表现为**系列页整页崩**。
        // 触发条件很现实:旧版本写入的文件、被外部工具精简过的备份、
        // 用户手工编辑过的 JSON。
        //
        // 有测试钉住这个行为:`GsonDataClassSemanticsTest`。
        // 如果哪天 Gson 换了策略(或给 key/title 加了默认值),
        // 那组测试会红,提示这里可以简化。
        _manual.value = parseList(readRaw(), SeriesGroup::class.java)
            .map { it.sanitized() }
            // 空 key 的条目会在 associateBy 时**互相覆盖** —— 几条残缺记录
            // 塌成一条,静默丢数据。丢掉它们比丢全部好,而且空 key 本来就
            // 无法定位(series 的 key 是 "org:机构id:名" 或 "user:时间戳")。
            .filter { it.key.isNotBlank() }
            .associateBy { it.key }
    }

    /**
     * 内存态立即生效,磁盘异步原子写。
     *
     * 注意不能叫 `persist` —— 会遮住 [JsonStore.persist] 变成无限递归。
     */
    private fun commit(map: Map<String, SeriesGroup>) {
        _manual.value = map
        persist(map.values.toList())
    }

    /** 备份导出 / 云同步推之前调用,把异步写落定 */
    fun flush() {
        persistNow(_manual.value.values.toList())
    }

    fun get(key: String): SeriesGroup? = _manual.value[key]

    /** 保存一组(用户编辑后整组落盘) */
    fun save(group: SeriesGroup) {
        // 入参可能来自 sanitized 前的解析结果,统一过一遍
        val clean = group.sanitized()
        commit(_manual.value + (clean.key to clean.copy(updatedAt = System.currentTimeMillis())))
    }

    /** 把一条游戏加进某个系列(手动) */
    fun addMember(key: String, title: String, member: SeriesMember, orgName: String? = null) {
        val existing = _manual.value[key] ?: SeriesGroup(
            key = key,
            title = title,
            orgName = orgName,
            autoGenerated = false,
        )
        if (existing.members.any { it.gid == member.gid }) return
        save(existing.copy(members = existing.members + member.copy(userAdded = true)))
    }

    fun removeMember(key: String, gid: Long) {
        val existing = _manual.value[key] ?: return
        save(existing.copy(members = existing.members.filterNot { it.gid == gid }))
    }

    /** 设置某成员的类型(本篇/FD/外传…) */
    fun setMemberRole(key: String, gid: Long, role: SeriesRole) {
        val existing = _manual.value[key] ?: return
        save(existing.copy(members = existing.members.map {
            if (it.gid == gid) it.copy(userRole = role.name) else it
        }))
    }

    /** 指定成员的顺序位(1 起;0 = 恢复自动排序) */
    fun setMemberOrder(key: String, gid: Long, order: Int) {
        val existing = _manual.value[key] ?: return
        save(existing.copy(members = existing.members.map {
            if (it.gid == gid) it.copy(userOrder = order) else it
        }))
    }

    fun remove(groupKey: String) {
        commit(_manual.value - groupKey)
    }

    fun replaceAll(groups: List<SeriesGroup>) {
        // 这里收到的可能是**别处反序列化**出来的对象:
        // 云同步的 Gist/WebDAV 备份、手动导入的 JSON 文件 —— 都经过
        // `SyncData.fromJson` → Gson → Unsafe 分支,同样会带 null。
        // 如果只加固 load(),这些路径进来的 null 会直接进内存,
        // 然后在下一次 read(ordered / unplayedCount)时 NPE。
        // 已有测试钉住:SeriesStoreDataTest 的 `replaceAll 过滤掉 null 成员`。
        // 同样过滤空 key —— 否则多条残缺记录会在 associateBy 时互相覆盖。
        commit(
            groups.map { it.sanitized() }
                .filter { it.key.isNotBlank() }
                .associateBy { it.key }
        )
    }
}

/** 系列识别引擎:纯函数,不碰 IO */
object SeriesEngine {

    /** 名称归一化:去掉副标题、序号、版本标记,统一全半角 */
    fun rootName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.lowercase()
        // 去掉 ～…～ / ~…~ / ―…― 这类副标题(月幕大量使用)
        s = s.replace(Regex("[～~〜].*?[～~〜]"), "")
        // 去掉 (…) / (…) 里的版本说明
        s = s.replace(Regex("[()].*?[)]"), "").replace(Regex("【.*?】"), "")
        // 去掉常见序号与版本词
        listOf(
            "ファンディスク", "fandisc", "fan disc", "append", "appenddisk",
            "完全版", "決定版", "廉価版", "リメイク", "remake", "remaster", "hd版", "hd",
            "コレクション", "collection", "the best", "外伝", "外传", "side story",
            "第[0-9一二三四五六七八九十]+[章話话作]", "vol\\.?\\s*[0-9]+",
            "chapter\\s*[0-9]+",
        ).forEach { s = s.replace(it, "") }
        // 去掉末尾的罗马数字/阿拉伯数字序号(但保留 D.C. 这类点号)
        s = s.replace(Regex("(?<=[\\p{L}\\p{Han}])\\s*(?:[0-9]+|[ⅰⅱⅲⅳⅴⅵⅶⅷⅸⅹⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ])\\s*$"), "")
        // 统一空白与标点
        s = s.replace(Regex("[\\s　・·\\-—_.,、,。:：!！?？'\"“”‘’]+"), "")
        return s.trim()
    }

    /**
     * 从"同机构作品列表"里找出与本作同系列的作品。
     *
     * @param self 当前作品(必须有 developerId 与名字)
     * @param siblings 同机构的作品列表(调用方用 developerId 查回来)
     */
    fun detectFor(self: GameDetail, siblings: List<GameItem>): SeriesGroup? {
        val root = rootName(self.chineseName ?: self.name)
        if (root.isBlank()) return null
        val candidates = siblings.filter { it.gameId != self.gid }
        val sameRoot = candidates.filter { rootName(it.mainName ?: it.chineseName ?: it.name) == root }
        if (sameRoot.isEmpty()) return null

        val members = (sameRoot + listOfNotNull(selfAsItem(self))).distinctBy { it.gameId }
            .map { item ->
                SeriesMember(
                    gid = item.gameId,
                    name = item.displayName,
                    coverUrl = item.coverUrl,
                    releaseDate = item.releaseDate,
                )
            }
        // 少于 2 部不叫系列
        if (members.size < 2) return null
        val key = "org:${self.developerId}:$root"
        return SeriesGroup(
            key = key,
            title = rootSeriesTitle(members, root),
            orgName = siblings.firstOrNull()?.orgName,
            autoGenerated = true,
            members = members,
        )
    }

    /**
     * 从作品名里提取一个更像"系列名"的展示标题。
     * 优先用最短的成员名(通常是本篇),避免标题变成"某某2"。
     */
    private fun rootSeriesTitle(members: List<SeriesMember>, fallback: String): String {
        val shortest = members.minByOrNull { it.name.length }?.name
        return shortest?.takeIf { it.length >= 2 } ?: fallback
    }

    /** 把详情转成列表条目(方便统一处理) */
    fun selfAsItem(d: GameDetail): GameItem = GameItem(
        gid = d.gid,
        name = d.name,
        chineseName = d.chineseName,
        mainName = d.displayName,
        mainImg = d.mainImg,
        releaseDate = d.releaseDate,
        haveChinese = d.haveChinese,
        restricted = d.restricted,
    )

    /**
     * 纯本地方案:给不到 developerId 时,从"搜索同根名"的结果里凑系列。
     * 用于详情页同机构查询失败时的降级路径。
     */
    fun detectFromSearch(self: GameDetail, results: List<GameItem>): SeriesGroup? {
        val root = rootName(self.chineseName ?: self.name)
        if (root.isBlank()) return null
        val sameRoot = results.filter {
            it.gameId != self.gid && rootName(it.mainName ?: it.chineseName ?: it.name) == root
        }
        if (sameRoot.isEmpty()) return null
        val members = (sameRoot + selfAsItem(self)).distinctBy { it.gameId }.map {
            SeriesMember(it.gameId, it.displayName, it.coverUrl, it.releaseDate)
        }
        if (members.size < 2) return null
        return SeriesGroup(
            key = "root:$root",
            title = rootSeriesTitle(members, root),
            autoGenerated = true,
            members = members,
        )
    }
}
