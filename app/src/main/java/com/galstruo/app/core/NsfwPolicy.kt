package com.galstruo.app.core

/**
 * 限制级（NSFW）内容的**年龄门禁策略** —— 全应用唯一的判据来源。
 *
 * ============================================================
 * 一、为什么「成年人豁免」这个说法不成立
 * ============================================================
 *
 * 作者原话：「nsfw 在法律中也要处理，不是说成年人就完了」。
 * 这句话在三个层面上都成立：
 *
 * ### 1. 平台方有**主动治理义务**，不因使用者自认成年而免除
 *
 * 《网络信息内容生态治理规定》（国家互联网信息办公室令第 5 号，2020-03-01 施行）
 * 第八条规定，网络信息内容**服务平台**应当履行信息内容管理主体责任，
 * 加强本平台网络信息内容生态治理，培育积极健康、向上向善的网络文化。
 * 第六条把「散布淫秽、色情」列为违法信息。
 *
 * 关键在于义务主体是**平台/提供者**，不是用户。符合下面的情形时，
 * 「用户已成年」不构成免责事由：
 * - 应用主动**展示**、**索引**、**荐示**（"推荐"）限制级内容；
 * - 应用未做分级提示，使内容与全年龄内容混在同一个流里；
 * - 应用不区分使用者年龄即可访问。
 *
 * 也就是说：义务是「平台没有做该做的事」，而不是「用户是否成年」。
 * 用户成年只是**允许你看**的一个前提，它不免除平台**做区分和提示**的义务。
 *
 * ### 2. 未成年人可能使用同一台设备
 *
 * 这是本条最实际的理由。galgame 类应用的使用场景里，
 * 手机/平板是**家庭共用设备**的概率不低（学生用家长的手机、
 * 兄弟姐妹共用一台平板）。「这台设备的持有者点过成年确认」
 * 和「此刻正在用这台设备的人是成年人」在事实层面就是两件事。
 *
 * 《中华人民共和国未成年人保护法》（2020-10-17 修订，2021-06-01 施行）
 * 「网络保护」专章的核心思路正是这个：
 *
 * - **第七十五条**：网络游戏服务提供者应当按照国家有关规定和标准，
 *   对游戏产品进行分类，作出适龄提示，并采取技术措施，
 *   不得让未成年人接触不适宜的游戏或者游戏功能。
 *
 *   → 三个动作缺一不可：**分类**（我们标 R18 徽章）、**适龄提示**
 *     （详情页顶部与列表徽章）、**技术措施**（默认屏蔽 + 年龄门禁）。
 *     本文件与 `NsfwMarks.kt` 一起落地这三件事。
 *
 * - **第七十四条**：网络产品和服务提供者不得向未成年人提供诱导其沉迷的
 *   产品和服务……应当针对未成年人使用其服务设置相应的时间管理、
 *   权限管理、消费管理等功能。
 *
 *   → 「权限管理」是明写的。默认屏蔽 + 主动解锁就是权限管理的实现。
 *
 * ### 3. 各地区对**成人内容本身**还有独立的年龄验证要求
 *
 * 「成年人之间可以」不等于「任何渠道向任何人提供都可以」。举两个
 * 影响国内开发者较多的：
 *
 * - **欧盟 AVMSD**（Directive 2010/13/EU，经 (EU) 2018/1808 修订）
 *   Article 6a：成员国应确保点播视听媒体服务中「可能严重损害未成年人
 *   身心发展」的内容，只在确保未成年人通常不会听到或看到的条件下提供。
 *   → 落地方式是分级 + 家长控制/年龄门，不是"标一句 18+ 就完"。
 *   *（具体条次与各成员国转化立法有差异，商用前需律师确认）*
 *
 * - **英国 Online Safety Act 2023**：Part 3 对用户对用户服务设定
 *   children's safety duties；Part 5（Providers of pornographic content）
 *   对提供色情内容的服务设定年龄验证义务，相关义务自 2025-07 起分阶段生效。
 *   → 判据是「是否可能被未成年人访问」，不是「是否声明仅限成人」。
 *   *（OSA 的适用阈值与条次较复杂，商用前需律师确认）*
 *
 * 结论：本项目采取**最保守的交集**——
 * 默认屏蔽 + 明确分级 + 主动年龄确认 + 可随时关闭 + 确认记录只留本机。
 * 这个交集在任何一种监管口径下都不会更差。
 *
 * ============================================================
 * 二、这套策略具体是什么
 * ============================================================
 *
 * ```
 *   NSFW 内容默认不显示（showNsfw = false）
 *        │
 *        ├─ 用户在设置里尝试打开 ──► 弹年龄确认（18+，含地区法律声明）
 *        │                              │
 *        │                              ├─「取消」→ 什么都不变
 *        │                              └─「我已满 18 岁」→ 写时间戳 + 版本号
 *        │                                                     │
 *        └─────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *                           showNsfw = true（真正开始显示）
 *                           + 列表/详情全部打 R18 徽章
 *                           + 首次看到时给一次性提示（可随时关回去）
 *
 *   用户关掉开关 → showNsfw = false，**不清除**时间戳
 *                 （下次开启不用重复确认，除非 CONFIRM_VERSION 变了）
 * ```
 *
 * ============================================================
 * 三、本文件与其它模块的分工
 * ============================================================
 *
 * - **本文件**：[CONFIRM_VERSION] 与三个纯函数判据。无 Android 依赖，
 *   可以直接在单元测试里跑（见 `NsfwPolicyTest`）。
 * - `SettingsStore`：持久化 `nsfwAgeConfirmedAt` / `nsfwAgeConfirmVersion`，
 *   **不进备份白名单**（本机事实，见那边的注释）。
 * - `ui/components/NsfwMarks.kt`：R18 徽章、详情页顶部条、遮罩、一次性提示。
 * - `ThemeSettingsScreen`：年龄确认对话框与开关接线。
 *
 * ============================================================
 * 四、⚠ 需律师确认的部分
 * ============================================================
 *
 * 上面引用的条款，**条号与现行文本以官方发布为准**，落地前请让律师复核：
 * 1. 《网络信息内容生态治理规定》第六条中「淫秽、色情」对应的**具体项次**
 *    （本文只写到"第六条"，未写第几项 —— 项次容易记错，宁可不写）。
 * 2. AVMSD Article 6a 在**目标发行国**的转化立法（各国宽严不同）。
 * 3. 英国 OSA 2023 的适用阈值（用户数/内容类型）与 Part 5 的条次。
 * 4. 若将来上架应用商店，商店自身的成人内容政策可能比法律更严 ——
 *    那一层不在本文件的判据里。
 *
 * 本文件的作用是**工程实现层面的保守默认**，不构成法律意见。
 */
object NsfwPolicy {

    /**
     * 当前需要用户确认的**年龄告知文本**版本。
     *
     * 与 `UiSettings.nsfwAgeConfirmVersion` 比较，落后就要求重新确认。
     *
     * ## 什么情况下必须 +1
     *
     * **必须**（用户义务或免责范围实质变化）：
     * - 告知文本新增了用户的义务（例如"不得向未成年人传播"）
     * - 新增了地区的法律声明
     * - 分级判据变化（例如从只看 `content_limit` 改为同时看 `content_rating`）
     * - 确认后可访问的内容范围扩大（例如从"列表可见"扩到"附带下载链接"）
     *
     * **不必**（可以只更新文案、不动版本号）：
     * - 错别字、排版
     * - 按钮文案微调（「我已满 18 岁，继续」→「确认成年，继续」这类）
     *
     * ## 历史
     * - `1`（首版）：引入年龄门禁。默认屏蔽 + 主动确认 + R18 标记 +
     *   详情页遮罩 + 一次性提示。告知文本见
     *   `ThemeSettingsScreen` 的 `NSFW_CONFIRM_TEXT`。
     */
    const val CONFIRM_VERSION: Int = 2

    /**
     * 用户是否已经确认过**当前版本**的年龄告知。
     *
     * 逻辑刻意做得很窄，和 `Legal.isAccepted` 保持同一形状：
     * - 时间戳为 0 → 没确认过（新装 / 清数据 / 从旧版本升级上来）
     * - 版本落后 → 需要重新确认（告知文本升级过）
     *
     * @param confirmedAt 本机记录的确认时间戳，0 = 从未确认
     * @param confirmedVersion 本机记录的确认版本号
     */
    fun isAgeConfirmed(confirmedAt: Long, confirmedVersion: Int): Boolean =
        confirmedAt > 0L && confirmedVersion >= CONFIRM_VERSION

    /**
     * **实际**能不能显示限制级内容。
     *
     * 这是全应用唯一的判据 —— 列表过滤、详情页遮罩、徽章展示都该问它，
     * 而不是直接读 `uiSettings.showNsfw`。
     *
     * 为什么要把两个条件绑在一起：
     * `showNsfw` 是 DataStore 里的一个布尔，它可能以三种方式变成 true：
     * 1. 用户走了正常流程（点开关 → 确认 → 写入两者）
     * 2. 用户导入了**别人的**备份（`showNsfw` 在白名单里，会跟着备份走；
     *    但确认时间戳不在白名单里，会保持 0）
     * 3. 用户手工编辑了 DataStore 文件
     *
     * 情形 2 是**真实会发生的**，而且正是这套机制要防的：
     * 备份可以把"我想看限制级内容"这个偏好带过来（那是偏好），
     * 但**不能**把"这台设备的使用者确认过成年"带过来（那是事实）。
     * 所以这里必须两条都满足。
     *
     * @param requested 用户设置里的 `showNsfw`
     * @param confirmedAt 本机的年龄确认时间戳
     * @param confirmedVersion 本机确认的版本号
     */
    fun canShowNsfw(requested: Boolean, confirmedAt: Long, confirmedVersion: Int): Boolean =
        requested && isAgeConfirmed(confirmedAt, confirmedVersion)

    /**
     * 是否需要**重新**确认（而不是首次确认）。
     *
     * 只用于文案分流：
     * - 首次确认 →「我已满 18 岁，继续」
     * - 重新确认 →「告知已更新，请再确认一次」
     *
     * 两种情况都必须带用户走完整对话框 —— 不能因为"他以前确认过"就跳过，
     * 那正是版本号存在的意义。
     */
    fun needsReconfirm(confirmedAt: Long, confirmedVersion: Int): Boolean =
        confirmedAt > 0L && confirmedVersion < CONFIRM_VERSION

    // ============================================================
    // 分级文案（分类 + 适龄提示，对未保法第七十五条的"分类/适龄提示"）
    // ============================================================

    /**
     * 列表与卡片上的徽章文字。
     *
     * 用 `R18` 而不是 `18+`：`18+` 在不同语境里既可读作"适合 18 岁以上"
     * 也可读作"18 岁以上才可"，而 `R18` 是日本映伦/软件伦理机构
     * 使用了几十年的**成文分级记号**，galgame 用户一眼就懂，不会误读。
     */
    const val GRADE_BADGE: String = "R18"

    /** 详情页顶部条的主标题 */
    const val GRADE_TITLE: String = "限制级内容 · R18"

    /** 详情页顶部条的一句话解释（分类 + 适龄提示） */
    const val GRADE_DETAIL: String =
        "本作含成人向内容，仅限年满 18 周岁者查看。未满 18 周岁请勿继续浏览。"

    /** 遮罩上的行动提示（C：未解锁时进入详情页） */
    const val MASK_HINT: String = "本作含限制级内容"
    const val MASK_ACTION: String = "点击了解"

    /** 一次性提示（D：已解锁用户首次看到限制级内容时） */
    const val FIRST_SEEN_HINT: String =
        "正在显示限制级内容（已用 R18 标记）。可随时在「设置 → 内容」里关闭。"

    /**
     * 年龄确认对话框的**正文全文** —— 这是整套门禁的核心告知文本。
     *
     * ## 为什么文本放在 core 而不是 UI 层
     * 它要同时被**两处**使用：
     * 1. `ThemeSettingsScreen` 里拨开关时的确认对话框
     * 2. `GameDetailScreen` 里点遮罩时的页内解锁对话框
     *
     * 如果两处各写一份，就必然漂移：一处改了另一处没改，
     * 那么「用户同意的是哪一版告知」就无法回答 —— 而这正是
     * [CONFIRM_VERSION] 要解决的问题。所以文本只有一个来源。
     *
     * ## 为什么拆成三条独立陈述
     * 每一句对应一个**独立的**事实，用户需要分别理解：
     * 1. 会发生什么（应用将展示成人内容）
     * 2. 用户需要是什么（已满 18 周岁）
     * 3. 有什么外部限制（地区法律差异）
     *
     * 旧版把 2 和 3 揉进一个问句（「确认已年满 18 且遵守当地法律吗」），
     * 用户只能整体回答"是"，无法对任一条单独表达"我不确定"。
     *
     * ## 为什么第 3 条要写明"某些地区完全禁止"
     * 「遵守当地法律」这句话对用户没有信息量 —— 他不知道自己所在地
     * 到底是什么规定。写清"有些地区完全禁止该类内容"，至少给了他
     * **去查证的理由**。这不是免责声明，是把判断权交回去。
     *
     * ## ⚠ 修改这段文字时
     * 如果改动涉及**用户义务**或**免责范围**（不是错别字/排版），
     * 必须同时提升 [CONFIRM_VERSION] —— 否则老用户不会被要求重新确认，
     * 他们同意的是旧文本。判定标准见 `CONFIRM_VERSION` 的注释。
     */
    val CONFIRM_BODY: String =
        "1. 继续后，应用会开始显示被标记为 R18（限制级）的作品，其中可能包含成人向的" +
            "文字、图像与情节描述。这些内容默认是隐藏的，现在需要你主动开启。\n\n" +
            "2. 你需要确认自己已满 18 周岁。如果你未满 18 周岁，请不要继续。\n\n" +
            "3. 这类内容在不同国家和地区的法律地位差别很大：有的地区要求年龄验证，" +
            "有的地区对其传播有严格限制，也有地区完全禁止。请自行确认你所在地区的规定，" +
            "并自行承担相应后果。\n\n" +
            "你可以随时在「设置 → 内容」里关掉这个开关，限制级内容会立即重新隐藏。"

    /**
     * 确认后的透明度说明：把「记录了什么、存在哪里」明确告诉用户。
     *
     * 这是最少见的透明度，也是这套机制唯一能被用户审计的地方。
     * 附带把"不同步到其它设备"讲清楚 —— 那不是技术细节，
     * 是用户应当知道的行为（换手机后需要重新确认）。
     *
     * 用于**确认对话框内部**（用户点确认之前读到的说明）。
     */
    val CONFIRM_RECORD_NOTE: String =
        "确认后会在这台设备上记录确认时间（版本 v$CONFIRM_VERSION）。" +
            "该记录只保存在本机，不会随账号或备份同步到其它设备。"

    // ============================================================
    // NextMoe 分级判据
    // ============================================================

    /**
     * NextMoe 作品是否需要打 R18 标记。
     *
     * ## 为什么把判据收到这里，而不是留在 UI 里各写一份
     * NextMoe 有两套相关字段，语义不同（见 [com.galstruo.app.data.nextmoe.NextMoeApi]
     * 的注释）：
     *
     * - `contentRating`：`all_ages` / `sensitive` / `r18` —— **事实分级**
     * - `contentLimit`：`sfw` / `nsfw` —— **展示轴**
     *
     * `NextMoeApi.works()` 的过滤用的是 `contentLimit`（那是服务端参数），
     * 但**标记**必须比过滤更保守：`sensitive` 的作品可能只是暴力/猎奇，
     * 也可能是成人向 —— 从分级名上看不出来。
     *
     * 判断方向刻意不对称：
     * - **漏标** → 未成年人可能在无提示下看到成人内容（法律后果）
     * - **多标**  → 全年龄作品多了个徽章（体验损失）
     *
     * 两者量级差太远，所以任一项命中就标。
     *
     * ## 为什么这个函数不叫 isNsfw
     * 它回答的是"要不要打 R18 标记"，不是"是不是色情内容"——
     * `sensitive` 被算进来是**标记策略**，不是内容判定。
     * 这个名字防止有人把它当成"内容分级"去用在别处。
     */
    fun needsGradeMark(
        contentRating: String?,
        contentLimit: String?,
    ): Boolean =
        contentRating.equals("r18", ignoreCase = true) ||
            contentRating.equals("sensitive", ignoreCase = true) ||
            contentLimit.equals("nsfw", ignoreCase = true)

    // ============================================================
    // 分级文案（问题 10a 的修复）
    // ============================================================

    /**
     * 月幕 `restricted=true` 时该显示什么。
     *
     * ## 为什么不是"限制级"三个字
     * 用户报：
     * > 有些首页显示全年龄但是点进去却显示 R18，例如命运石之门
     *
     * 实测（2026-12，直连月幕开放接口）之后发现**接口没有不一致**：
     * `gid=11843 命运石之门` 的列表接口和详情接口都返回 `restricted=true`。
     *
     * 真正的原因是 `restricted` 的**语义比我们以为的宽**：
     * 它表示「这个作品条目关联的发行版里**存在**限制级版本」，
     * 而不是「这一条是限制级的」。命运石之门在月幕关联了 103 个发行版
     * （PC 初回 / PSP / PS3 / Xbox360 / Steam / 各种廉价版 / 各平台汉化版），
     * 里面既有全年龄的主机版，也有 R18 的 PC 版，所以聚合出来就是 true。
     *
     * 而 NextMoe 收录的是主机版，`content_rating` 是 `all_ages`。
     * **两边都对**，只是回答的问题不同。
     *
     * ## 所以首页标记必须改文案
     * 写「R18」是一个**断言**：断言这条内容是成人内容。
     * 对命运石之门这种条目，这个断言是错的 —— 用户点进去看到的分级是 R15+。
     * 写「含 R18 版本」才是事实陈述，而且它比「R18」包含更多信息：
     * 用户知道"这部作品有成人版"，同时知道"未必是我看到的这版"。
     *
     * ## 为什么这也不违反未保法第七十五条
     * 那条要求的是「分类 + 适龄提示 + 技术措施」。这条文案比原来更**准确**，
     * 而且过滤方向没变（默认仍然屏蔽，仍然需要年龄确认）——
     * 保守过滤 + 准确标注，是三个动作里最好的那个组合。
     * 反过来，把一部全年龄作品标成 R18 才是真的提示错误。
     */
    const val BADGE_HAS_ADULT_RELEASE: String = "含 R18 版"

    /**
     * 详情页用的分级文案 —— 优先用**具体发行版**的分级。
     *
     * @param restrictionLevel 来自 `releases[].restrictionLevel`（如 `R18+` / `全年龄` / `R15+`）
     * @param restricted 月幕的聚合布尔
     * @return 给用户看的分级文字；两者都没有信息时返回 null（不编造）
     *
     * ## 为什么详情页要优先用 restrictionLevel
     * 详情页是**用户已经点进来**的地方，他要的是"我下载的这一版是什么分级"。
     * `releases[].restrictionLevel` 直接给了这个答案（`R15+`），
     * 而聚合布尔只能回答"这个系列有没有成人版"——那是首页要的信息。
     *
     * 实测命运石之门：`restricted=true` 但 restrictionLevel 里第一条是 `R15+`。
     * 详情页显示 `R15+` 是准确的；显示 `R18` 会让用户误以为下载到的是成人版。
     */
    fun detailGradeLabel(
        restrictionLevel: String?,
        restricted: Boolean,
    ): String? {
        val lv = restrictionLevel?.trim()
        if (!lv.isNullOrEmpty() && lv != "未分级") return lv
        // 没有具体分级时退回聚合标记，但用准确措辞
        return if (restricted) BADGE_HAS_ADULT_RELEASE else null
    }

    // ============================================================
    // 详情页分级：按日文 / 中文发行版来算（v1.7.5，用户决定 Q1 = A）
    // ============================================================
    //
    // 用户报：首页精品区命运石之门是全年龄，点进去却挂 R18。
    // 月幕 gid=11843 的发行版里，日文最高 R17+、中文最高 R17+，
    // 只有两条韩文 PS3/PS4 版是 R18+。旧逻辑取「第一条非空分级」，
    // 遮罩/红条又直接看聚合布尔 restricted，于是整页按成人作品处理。
    //
    // 新规则：
    // 1. 只看 Japanese / Chinese / 多语言 发行版，取其中**最高**的分级；
    // 2. 这几种语言一条有效分级都没有时，退回看全部发行版；
    // 3. 全部发行版都没有有效分级时，退回聚合布尔 restricted（保守）。
    // 首页过滤**不走这里**，仍然用 restricted，保持严格（未保法第七十五条）。

    /** 详情页分级的计算结果 */
    data class DetailGrade(
        /** 徽章文字，如 `R17+`；没有任何信息时为 null（不编造） */
        val label: String?,
        /** 是否按成人内容处理：遮封面、红色告知条、封面角标 */
        val adult: Boolean,
        /** 徽章旁的小字补充，如「部分海外版为 R18」；没有时为 null */
        val note: String?,
    )

    const val NOTE_OVERSEAS_ADULT: String = "部分海外版为 R18"
    const val NOTE_SOME_ADULT: String = "部分版本为 R18"

    /**
     * 把分级文字换成年龄数字，方便比大小。
     * `R18+` → 18，`R17+` → 17，`全年龄` → 0，`未分级` / 空 → null（等于没有信息）。
     */
    fun gradeAge(level: String?): Int? {
        val s = level?.trim().orEmpty()
        if (s.isEmpty() || s == "未分级" || s.equals("unrated", true)) return null
        if (s.contains("全年龄") || s.contains("all age", true) || s.equals("all", true)) return 0
        Regex("[0-9]{1,2}").find(s)?.let { return it.value.toInt() }
        if (s.contains("成人") || s.contains("限制级") || s.contains("adult", true)) return 18
        return null
    }

    /** 这条分级是不是成人级（18 岁及以上） */
    fun isAdultLevel(level: String?): Boolean = (gradeAge(level) ?: -1) >= 18

    /** 是不是日文 / 中文 / 多语言发行版 */
    fun isPrimaryLanguage(language: String?): Boolean {
        val s = language?.trim().orEmpty()
        if (s.isEmpty()) return false
        return s.contains("Japanese", true) || s.contains("日") ||
            s.contains("Chinese", true) || s.contains("中") ||
            s.contains("多语言") || s.contains("Multi", true)
    }

    /**
     * 详情页分级。
     *
     * @param releases 每个发行版的 (releaseLanguage, restrictionLevel)
     * @param restricted 月幕的聚合布尔，只在完全没有分级信息时兜底
     */
    fun detailGrade(
        releases: List<Pair<String?, String?>>,
        restricted: Boolean,
    ): DetailGrade {
        fun rated(list: List<Pair<String?, String?>>) =
            list.mapNotNull { r -> gradeAge(r.second)?.let { age -> age to r.second!!.trim() } }

        val primaryRated = rated(releases.filter { isPrimaryLanguage(it.first) })
        val usedPrimary = primaryRated.isNotEmpty()
        val pool = if (usedPrimary) primaryRated else rated(releases)

        if (pool.isEmpty()) {
            return DetailGrade(
                label = if (restricted) BADGE_HAS_ADULT_RELEASE else null,
                adult = restricted,
                note = null,
            )
        }

        val top = pool.maxByOrNull { it.first }!!
        val adult = top.first >= 18
        val adultSomewhere = releases.any { isAdultLevel(it.second) }
        val note = when {
            adult -> null
            usedPrimary && adultSomewhere -> NOTE_OVERSEAS_ADULT
            adultSomewhere || restricted -> NOTE_SOME_ADULT
            else -> null
        }
        return DetailGrade(label = top.second, adult = adult, note = note)
    }
}
