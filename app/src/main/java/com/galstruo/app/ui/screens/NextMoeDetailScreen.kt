package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.galstruo.app.core.NsfwPolicy
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.nextmoe.NextMoeApi
import com.galstruo.app.data.nextmoe.NextMoeRating
import com.galstruo.app.data.nextmoe.NextMoeRelease
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeTag
import com.galstruo.app.data.nextmoe.WorkDetail
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.CollapsibleRow
import com.galstruo.app.ui.components.LocalShowNsfw
import com.galstruo.app.ui.components.MoreSectionHeader
import com.galstruo.app.ui.detail.ResourceSection
import com.galstruo.app.ui.components.NsfwTextMask
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.OverlayTopBarWithBackNav
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overscrollBounce
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch

/**
 * NextMoe 作品详情页 —— **排版完全照搬月幕详情页**。
 *
 * ## 用户的要求（原话）
 * > 如果月幕 galgame 没有收录这件作品，就会使用 nextmoe 资源页，
 * > 但是 nextmoe 资源页做的特别丑，使用月幕资源页的排版
 *
 * 之前这个页面的顺序是「banner 大图 → 标题 → 标签 → 多源评分 → 发售版本 →
 * 简介 → 资源」，和月幕页（[GameDetailScreen]）几乎是两套设计语言：
 * 两个页面之间跳转时，用户会明显感到"这是另一个应用"。
 *
 * ## 现在的首屏顺序（与 [GameDetailScreen] 逐项对齐）
 * ```
 * NextMoeHeroSection        封面 96×128 + 标题 + 副标题 + 徽章行（月幕 HeroSection 的复刻）
 * NextMoeSummarySection     简介（受限时换成遮罩，与月幕 InfoSection 同一策略）
 * YmgalResourceBridge       月幕反查：命中就跳走，跳走前不白查鲲galgame
 * NextMoeResourceSection    鲲galgame 直搜（只在月幕没收录时渲染）
 * MoreSectionHeader         「更多」小标题
 * CollapsibleRow 标签        折进「更多」，带摘要
 * CollapsibleRow 多源评分    折进「更多」，带摘要
 * CollapsibleRow 发售版本    折进「更多」，带摘要
 * CollapsibleRow 作品信息    折进「更多」，带摘要
 * footer                    区块间距
 * ```
 *
 * ## 「藏」和「缺」的区别
 * 标签 / 多源评分 / 发售版本是 NextMoe 相对月幕**多出来的**内容，
 * 一条都没删 —— 它们被折进「更多」，并且每一项都带一句摘要
 * （`12 个标签 · 恋爱 / 学园 / 奇幻`）。摘要不是装饰：
 * 一个只有标题的折叠行，用户不知道里面有没有东西，所以不会点，
 * 看起来就和"这个功能不存在"一样。
 *
 * ## 简介为空时不显示
 * 列表接口不返回简介，详情接口的 `intro` 在部分作品上也是空的
 * （六源对齐不等于每个字段都有）。空的时候如实不显示，不编造 ——
 * 这比显示"暂无简介"好，因为后者会让用户以为"加载失败可以重试"。
 *
 * @param onOpenYmgalGame 打开月幕详情页。资源 / 评分 / 系列都跟着月幕 gid 走，
 *   所以必须有一条能跳过去的通道。
 * @param nsfwUnlocked 是否已通过年龄确认并开启「显示限制级内容」。
 *   默认读 [LocalShowNsfw] —— 那是 [com.galstruo.app.ui.GalStoreApp] 下发的
 *   `uiSettings.nsfwAllowed`（= 想显示 **且** 本机确认过成年，见
 *   [NsfwPolicy.canShowNsfw]），不是裸的 `showNsfw`。
 * @param settings 传了才能在**本页内**完成「解锁限制级内容」。
 *   和月幕页一样：点遮罩 → 弹确认 → 留在当前页。
 *   没有它时遮罩退化为静态（宁可不给入口，也不给一个点了没反应的入口）。
 */
@Composable
fun NextMoeDetailScreen(
    workId: String,
    onBack: () -> Unit,
    onOpenYmgalGame: (com.galstruo.app.data.ymgal.GameItem) -> Unit = {},
    nsfwUnlocked: Boolean = LocalShowNsfw.current,
    settings: SettingsStore? = null,
    /** 点「去登录」时打开对应网盘的登录页（与月幕页同一个入口） */
    onOpenNetdiskLogin: (String) -> Unit = {},
) {
    var detail by remember(workId) { mutableStateOf<WorkDetail?>(null) }
    var loading by remember(workId) { mutableStateOf(true) }
    var error by remember(workId) { mutableStateOf<String?>(null) }
    // 重试计数器：+1 就重新触发 LaunchedEffect
    var reloadKey by remember(workId) { mutableStateOf(0) }

    /**
     * 资源宿主 —— 三个数据源的搜索/解析/下载都在这里（问题 9）。
     *
     * ## 为什么 `remember(detail?.work?.id)` 而不是 `remember(workId)`
     * 它需要作品**名字**才能搜资源，而名字要等 `detail` 加载完才有。
     * 用 `workId` 做 key 时它会在 detail 还是 null 的那一刻就被创建，
     * 名字是空串 —— 之后 detail 到了也不会重建，于是永远搜不到东西。
     *
     * 用 `detail?.work?.id` 做 key：detail 到齐后 key 从 null 变成真实 id，
     * 宿主随之重建，名字也就对了。
     *
     * ## 为什么 `archiveGid` 传负数
     * NextMoe 的真实 id 实测全是正整数（4 ~ 21606），月幕 gid 也是这个量级。
     * 用负数段给下载记录做标签，保证不会和月幕的 `LibraryEntry.gid` 撞。
     * 它**只**用于下载记录关联，不参与 `LibraryStore` 主键 ——
     * 见 NextMoeResourceHost 类注释第三节。
     */
    val host = remember(detail?.work?.id) {
        val w = detail?.work
        com.galstruo.app.ui.detail.NextMoeResourceHost(
            primaryName = w?.localizedName?.takeIf { it.isNotBlank() }
                ?: w?.displayName
                ?: "",
            fallbackName = w?.displayName,
            // 负数段：`-(id + 1)` 保证 id=0 时也不会得到 0
            archiveGid = -((w?.id?.toLongOrNull() ?: 0L) + 1L),
            gameName = w?.title.orEmpty(),
            gameCover = w?.coverUrl,
        )
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    /**
     * 下载任务表 —— 资源区靠它显示进度/已完成状态。
     *
     * 与月幕页 `GameDetailScreen` 完全同一数据源（`DownloadManager.tasks`
     * 是全局 StateFlow），所以：
     * - 在月幕页开始的下载，在这里能看到进度
     * - 在这里开始的下载，回月幕页也能看到
     *
     * 用 `collectAsStateWithLifecycle` 而不是 `collectAsState`：
     * 页面退到后台时自动停止收集，避免不必要的重组。
     */
    val downloadTasks by
        com.galstruo.app.data.download.DownloadManager.tasks.collectAsStateWithLifecycle()

    // ---- 页内解锁（与月幕页 GameDetailScreen 完全同一套流程）----
    var showInlineNsfwConfirm by remember { mutableStateOf(false) }
    val onRevealNsfw: (() -> Unit)? = if (settings != null) {
        { showInlineNsfwConfirm = true }
    } else {
        null
    }

    LaunchedEffect(workId, reloadKey) {
        loading = true
        error = null
        val r = runCatching { NextMoeRepository.detail(workId) }
        detail = r.getOrNull()
        // ============================================================
        // 错误原因从哪来
        // ============================================================
        //
        // 用户报的 bug：
        // > 从会社页面点进会社作品再点进作品详情，一些作品会显示加载失败
        //
        // 这里原来只读 `r.exceptionOrNull()?.message`，
        // 但 `NextMoeApi.work()` 出错时是**返回 null 而不是抛异常** ——
        // 所以 exceptionOrNull() 永远是 null，error 也是 null，
        // 界面只能显示笼统的"加载失败"。
        //
        // 现在 `work()` 会把原因写进 `NextMoeApi.lastDetailError`
        // （区分"被限流了"和"网络不好"和"404"），这里读它。
        error = r.exceptionOrNull()?.message
            ?: if (r.getOrNull() == null) {
                NextMoeApi.lastDetailError ?: "加载失败"
            } else null
        loading = false
    }

    // 顶栏随滚动淡入 / 收起 —— 与月幕页同一套（详情页顶栏不垫底色，
    // 返回键浮在内容上，所以滚动时必须能收起来，否则一直挡住封面）。
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                Sp.topBarHeight.value
            } else {
                (listState.firstVisibleItemScrollOffset / 3f)
                    .coerceIn(0f, Sp.topBarHeight.value)
            }
        }
    }

    // 限制级判据走 core 里的唯一来源（NextMoe 的 contentRating + contentLimit）
    val restricted = detail?.work?.let {
        NsfwPolicy.needsGradeMark(it.contentRating, it.contentLimit)
    } ?: false
    val masked = restricted && !nsfwUnlocked

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // 触底回弹 —— 与月幕页一致（用户要求过上下滑动要有回弹）
                .overscrollBounce(),
            contentPadding = PaddingValues(
                // top = 0：封面自己用「屏高 1/8」留白给顶栏让位，
                // 这里再留一份就会变成月幕页修过的那条"白条"
                bottom = contentBottomInset(),
            ),
        ) {
            when {
                loading -> item(key = "loading") {
                    Box(
                        // 加载动画要在**屏幕最中央**（用户明确要求）。
                        // 用 fillParentMaxSize 而不是给一个固定高度：
                        // 固定 180dp 时动画落在偏上位置，看起来像"这里有个洞"；
                        // 写死 420dp 又会在小屏（640dp 高）上略微偏下。
                        // 填满列表可视区 + 居中，在任何屏高上都正好在屏幕中央。
                        Modifier
                            .fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            message = "正在加载作品详情…",
                            // 52dp = Sp.chunk(32) + Sp.wide(20)，用 token 相加
                            // 而不是写死，改间距体系时会跟着走
                            size = Sp.chunk + Sp.wide,
                        )
                    }
                }

                detail == null -> item(key = "error") {
                    // ============================================================
                    // 错误态：说人话 + 给个重试按钮
                    // ============================================================
                    //
                    // 用户报「一些作品会显示加载失败」。查下来最可能的原因是
                    // NextMoe 的 30 次/分限流（会社页一次拉 100 部，
                    // 再点进作品就超了）。这种情况**重试一下通常就好了**，
                    // 所以必须给按钮，不能让用户只能干看着。
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(Sp.gutter),
                    ) {
                        Text(
                            error ?: "加载失败",
                            style = AppText.body,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(Sp.base))
                        Text(
                            // 提示重试是有效的，避免用户以为这部作品坏了
                            "如果一直失败，可能是 NextMoe 暂时限流了，过一会儿再点重试。",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(Sp.item))
                        Row(
                            Modifier
                                .clip(Radius.circle)
                                .background(MaterialTheme.colorScheme.primary)
                                .springClickable(pressScale = 0.93f) {
                                    reloadKey++
                                }
                                .padding(horizontal = Sp.wide, vertical = Sp.base),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "重试",
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                else -> {
                    val d = detail!!

                    // ---- 1. 封面 + 标题 + 徽章行（月幕 HeroSection 的复刻）----
                    item(key = "hero") {
                        com.galstruo.app.ui.detail.NextMoeHeroSection(
                            detail = d,
                            nsfwUnlocked = nsfwUnlocked,
                            onReveal = onRevealNsfw,
                        )
                    }

                    // ---- 2. 简介 ----
                    //
                    // 限制级 + 未解锁时**不把简介交给 NextMoeSummarySection** ——
                    // 那个组件没有遮罩能力（签名只有 intro: String?），
                    // 而月幕页在这一层用的是 NsfwTextMask（见 InfoSection）。
                    // 所以这里在调用点分流：遮罩由本页给出，语义与月幕一致
                    // （"连有没有简介都不透露"）。
                    item(key = "summary") {
                        // 遮罩能力现在收在组件内部（NextMoeSummarySection
                        // 的 nsfwMasked 参数）—— 调用方只需传对参数，
                        // 不可能出现"忘了分流导致简介泄露"。
                        com.galstruo.app.ui.detail.NextMoeSummarySection(
                            intro = d.intro,
                            nsfwMasked = masked,
                            onReveal = onRevealNsfw,
                        )
                    }

                    // ============================================================
                    // 3. 游戏资源 —— 与月幕页**同一份实现**（问题 9）
                    // ============================================================
                    //
                    // ## 用户要的原文
                    // > nextmoe的资源页面没有月幕资源页那种资源下载，而且还显示
                    // > 月幕还没收录这件作品，所以暂时没有下载。我需要直链 网盘
                    // > 更多站这三种下载方式**和月幕资源页一样的排版（照搬）**
                    // > 出现在 nextmoe 资源页面
                    //
                    // ## 现在的做法：真·照搬，不是仿制
                    // 这里调用的是**月幕页同一个** ResourceSection，
                    // 所以三个 tab、来源告知条、「查找资源」按钮、引擎标注、
                    // 一键解析下载、登录引导 —— 全部自动一致，
                    // 因为它就是同一段代码，不存在"两边实现漂移"的可能。
                    //
                    // ## 前提条件（本轮做掉的）
                    // `ResourceSection` 原本硬依赖 `GameDetailViewModel`，
                    // 而那个 VM 的构造需要月幕 gid —— NextMoe 作品没有 gid，
                    // 所以**物理上无法复用**。这是问题 9 的结构性原因，不是"忘了写"。
                    //
                    // 解法：抽出 `ResourceSourceState` 接口，由 `NextMoeResourceHost`
                    // 用**作品名**驱动三个数据源。依据是三个 API 的入参逐个查过：
                    // ```
                    // ShinnkuApi.searchFiles(kw)          → 关键词
                    // KungalApi.searchResources(kw)       → 关键词
                    // SearchGalApi.searchGal(kw)          → 关键词
                    // KungalApi.resourceLinks(resourceId) → kungal 自己的 id
                    // ```
                    // 全部与月幕 gid 无关。
                    //
                    // ## 顺序为什么改成「资源在上、月幕反查在下」
                    // 旧顺序是：先查月幕 → 没收录 → 才露出鲲galgame。
                    // 于是用户先看到「月幕还没收录这件作品」，那句话在
                    // "没有资源"时是解释，在"有资源"时就是**误导** ——
                    // 它让人以为这部作品下不了（这正是用户报的原话）。
                    //
                    // 现在资源区自己就能工作，所以放最上面；月幕反查移到下面，
                    // 命中就「点进去看评分/系列」，没命中就不说话。
                    item(key = "resources") {
                        Column(Modifier.padding(top = Sp.section)) {
                            ResourceSection(
                                vm = host,
                                // ============================================================
                                // ★ 必须传真实的下载任务表（排查发现的 bug）
                                // ============================================================
                                //
                                // 上一版这里写的是 `tasks = emptyMap()`。后果：
                                // NextMoe 页的直链/网盘资源能下载（三条路都通了），
                                // 但**下载进度条永远不显示** ——
                                // 因为 `ShinnkuRow` 靠 `tasks[id]` 查当前任务，
                                // 传空表就永远查不到，按钮永远停在「下载」。
                                //
                                // 表现是：点了下载 → 有 Toast「开始下载」→
                                // 按钮不变、没有进度、没有「已完成」 →
                                // 用户以为没下成，实际文件已经在下了。
                                //
                                // 与月幕页同一数据源（`DownloadManager.tasks` 是全局的），
                                // 所以两页进度一致、互相可见。
                                tasks = downloadTasks,

                                onOpenNetdiskLogin = { panKey ->
                                    onOpenNetdiskLogin(panKey)
                                },
                                // 附件区（补丁/存档/攻略）的键是 gid，NextMoe 没有 gid。
                                // 传 null = 不显示。**不做** id 映射 ——
                                // `w.id.hashCode()` 只有 32 位还取绝对值，
                                // 让两部作品共享一份记录比没有记录更糟。
                                // 详见 NextMoeResourceHost 类注释第三节。
                                attachmentsSlot = null,
                            )
                        }
                    }

                    // ============================================================
                    // 3b. 月幕反查（保留，但不再是"看到资源的前提"）
                    // ============================================================
                    item(key = "resources_ymgal") {
                        Column(Modifier.padding(top = Sp.section)) {
                            com.galstruo.app.ui.detail.YmgalResourceBridge(
                                // 中文名优先：月幕收录的是中文语境下的名字，
                                // 用英文原名搜命中率明显低
                                searchName = d.work.localizedName?.takeIf { it.isNotBlank() }
                                    ?: d.work.displayName,
                                fallbackName = d.work.displayName,
                                onOpenYmgalGame = onOpenYmgalGame,
                                // autoNavigate = false：不再自动跳走。
                                //
                                // 这是本轮的第二个关键改动。原来命中后自动跳，
                                // 用户点进来的目的是「看这部作品的资源」，
                                // 却突然被换到另一部作品的页面（而且名字只是相近时
                                // 还可能跳错，见问题 10b）。
                                // 现在是「月幕已收录，点进去看评分/系列」—— 用户自己决定。
                                autoNavigate = false,
                            )
                        }
                    }

                    // ============================================================
                    // 4b. 数据分析（问题 9 第二半：用 NextMoe 字段重算）
                    // ============================================================
                    //
                    // 用户要的功能逐项：引擎显示 / 长篇还是短篇 / 有无汉化 / 数据分析。
                    // 月幕页对应的是 RadarSection + InfoSection，那些吃 `GameDetail`，
                    // NextMoe 页造不出来 —— 所以按用户答复「用 NextMoe 字段重算」，
                    // 另写了一套判据（见 NextMoeAnalysis 的实测表）。
                    //
                    // ## 为什么放在「更多」之前，而不是折进「更多」
                    // 「更多」那一组的设计意图是"次要信息折起来"（标签/多源评分/
                    // 发售版本/作品信息）。但这四项是用户**点名要的**功能，
                    // 折起来会让他以为没做。
                    //
                    // 而且它只有 5 行、密度低，不占首屏 ——
                    // 不像月幕页那样已经堆了 hero + summary + 我的记录 + 三 tab。
                    item(key = "analysis") {
                        Column(Modifier.padding(top = Sp.section)) {
                            com.galstruo.app.ui.detail.NextMoeAnalysisSection(
                                work = d.work,
                                tags = d.tags,
                                releases = d.releases,
                            )
                        }
                    }

                    // ---- 5. 「更多」：折起的功能，每项带摘要 ----
                    //
                    // 与月幕页完全同一个结构（MoreSectionHeader + CollapsibleRow），
                    // 用的也是同一个组件 —— 不在这里另写一套折叠逻辑。
                    item(key = "more_header") {
                        MoreSectionHeader()
                    }

                    // ---- 标签 ----
                    //
                    // 这是 NextMoe 相对月幕最有价值的部分（月幕开放接口没有 tags 字段），
                    // 所以不能删，只能折起来 + 摘要。
                    if (d.tags.isNotEmpty()) {
                        item(key = "more_tags") {
                            CollapsibleRow(
                                title = "标签",
                                summary = tagsSummary(d.tags),
                            ) {
                                TagsContent(d.tags)
                            }
                        }
                    }

                    // ---- 多源评分 ----
                    if (d.ratings.isNotEmpty()) {
                        item(key = "more_ratings") {
                            CollapsibleRow(
                                title = "多源评分",
                                summary = ratingsSummary(d.ratings),
                            ) {
                                RatingsContent(d.ratings)
                            }
                        }
                    }

                    // ---- 发售版本 ----
                    if (d.releases.isNotEmpty()) {
                        item(key = "more_releases") {
                            CollapsibleRow(
                                title = "发售版本",
                                summary = releasesSummary(d.releases),
                            ) {
                                ReleasesContent(d.releases)
                            }
                        }
                    }

                    // ---- 会社 / 分级 / 媒介等元信息 ----
                    item(key = "more_info") {
                        CollapsibleRow(
                            title = "作品信息",
                            summary = infoSummary(d),
                        ) {
                            InfoContent(d)
                        }
                    }

                    item(key = "footer") {
                        Spacer(Modifier.height(Sp.chunk))
                    }
                }
            }
        }

        // 顶栏浮在内容上（不参与列表布局）—— 与月幕页一致。
        // 之前它是 LazyColumn 的第一个 item，会跟着内容滚走，
        // 而且把封面推下去，等于凭空多出一条白条。
        OverlayTopBar(
            title = detail?.work?.let { it.localizedName?.takeIf { n -> n.isNotBlank() } ?: it.displayName }
                ?: "作品详情",
            scrollOffset = collapse,
            showTitle = false,
            hideOnScroll = true,
            navigationIcon = { OverlayTopBarWithBackNav(onBack) },
        )
    }

    // ============================================================
    // 页内解锁确认（点遮罩时弹出）—— 与月幕页同一份告知
    // ============================================================
    //
    // 文本、版本号全部来自 NsfwPolicy，不在这里另写一份：
    // 告知文本是法律文件，两处各写一份就必然漂移。
    if (showInlineNsfwConfirm && settings != null) {
        AlertDialog(
            onDismissRequest = { showInlineNsfwConfirm = false },
            title = { Text("开启限制级内容前请确认") },
            text = {
                Column {
                    Text(
                        NsfwPolicy.CONFIRM_BODY,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(Sp.item))
                    Text(
                        NsfwPolicy.CONFIRM_RECORD_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showInlineNsfwConfirm = false
                    scope.launch {
                        // 顺序与设置页 / 月幕详情页一致：先落确认记录，再开开关。
                        // 反过来会在中间态里出现"开关开了但内容不出"。
                        settings.confirmNsfwAge(NsfwPolicy.CONFIRM_VERSION)
                        settings.setShowNsfw(true)
                    }
                }) {
                    Text("我已满 18 岁，继续")
                }
            },
            dismissButton = {
                TextButton(onClick = { showInlineNsfwConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}

// ============================================================
// 「更多」里的内容
// ============================================================
//
// 这些内容都活在 CollapsibleRow 的内容区里，而那个区已经有一层
// padding(start = Sp.item, end = Sp.gutter)（见 CollapsibleRow.kt）。
// 折叠行标题在 Sp.gutter（16dp），内容从 Sp.item（12dp）起笔 ——
// 差 4dp 会让展开后的文字比标题"探出去"一点。
// 所以下面每个内容都补一个 Sp.tight，让第一列与标题左边缘严格对齐。

/** 折叠内容与折叠行标题的左边缘对齐量（见上方说明） */
private val ContentAlign = Sp.tight

/** 标签：与月幕页「内容雷达」同一套徽章（Badge），不另画 chip */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsContent(tags: List<NextMoeTag>) {
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
        horizontalArrangement = Arrangement.spacedBy(Sp.tight),
        verticalArrangement = Arrangement.spacedBy(Sp.tight),
    ) {
        tags.forEach { tag ->
            tag.name.takeIf { it.isNotBlank() }?.let { Badge(it) }
        }
    }
}

/**
 * 多源评分。
 *
 * **不做归一化** —— VNDB 是 10 分制、ErogameScape 是 100 分制，
 * 归一化会让两个源都不认这个数。所以按原值显示，并在末尾说明这一点
 * （不说明的话用户会以为 VNDB 的 8.6 比 ErogameScape 的 86 低）。
 *
 * 布局沿用旧实现里修过的那个约束：源名 `weight(1f)` + Ellipsis 吃剩余宽度，
 * 分数与人数 `softWrap = false` 保证绝不折行 ——
 * 源名可以省，数字不能省（数字才是这一行的信息）。
 */
@Composable
private fun RatingsContent(ratings: List<NextMoeRating>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        ratings.forEach { r ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = Sp.tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    r.source,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Sp.base))
                Text(
                    r.score?.let { fmtScore(it) } ?: "—",
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (r.count != null) {
                    Spacer(Modifier.width(Sp.snug))
                    Text(
                        "(${r.count} 人)",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Spacer(Modifier.height(Sp.tight))
        Text(
            "各源刻度不同（10 分制 / 百分制），这里按原值显示，不做归一化",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/** 折叠区里最多列几个发售版本；超出的用一句"还有 N 个"交代，不静默丢弃 */
private const val RELEASES_PREVIEW = 8

/**
 * 发售版本：日期 · 平台 · 语言，一行一条。
 *
 * 为什么不是"日期左列 + 平台右列"的表格样式：
 * 那种样式需要一个固定宽度的日期列，而日期宽度（`2019-03-29` vs `2019`）
 * 差别很大 —— 写死宽度要么切字、要么留一大块空白。
 * 这里用单行自然拼接，信息一个不丢，也不受宽度影响。
 */
@Composable
private fun ReleasesContent(releases: List<NextMoeRelease>) {
    val shown = releases.take(RELEASES_PREVIEW)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        shown.forEach { rel ->
            Text(
                releaseLine(rel),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = Sp.tight),
            )
        }
        if (releases.size > shown.size) {
            Text(
                "还有 ${releases.size - shown.size} 个版本未列出",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** 会社 / 发售日 / 分级 / 媒介 / 原名 —— 月幕页「作品信息」那一套的对应物 */
@Composable
private fun InfoContent(d: WorkDetail) {
    val rows = buildList {
        d.work.companyName?.takeIf { it.isNotBlank() }?.let { add("会社" to it) }
        d.work.releaseDate?.takeIf { it.isNotBlank() }?.let { add("发售日" to it) }
        add("分级" to gradeLabel(d.work.contentRating, d.work.contentLimit))
        // medium 是非空 String（见 NextMoeWork），空串表示服务端没给
        d.work.medium.takeIf { it.isNotBlank() }?.let { add("媒介" to it) }
        if (d.work.displayName.isNotBlank() && d.work.displayName != d.work.localizedName) {
            add("原名" to d.work.displayName)
        }
        if (d.work.companyWorkCount > 0) {
            add("会社作品" to "共 ${d.work.companyWorkCount} 部")
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        rows.forEach { (label, value) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = Sp.tight),
            ) {
                Text(
                    label,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // 标签列宽 = Sp.gutter 的四倍（64dp），与月幕页
                    // InfoSection 里制作人员那一列的列宽一致。
                    // 用 token 相乘而不是写死 64.dp，改间距体系时一起跟着走。
                    modifier = Modifier.width(Sp.gutter * 4),
                )
                Text(
                    value,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 限制级 + 未解锁时的简介区：给遮罩，与月幕页 InfoSection 的处理一致 */
@Composable
private fun MaskedIntro(onReveal: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter)
            .padding(top = Sp.section),
    ) {
        Text(
            "简介",
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Sp.base))
        NsfwTextMask(onReveal = onReveal)
    }
}

// ============================================================
// 摘要文案（折叠行的"里面确实有东西"证明）
// ============================================================

/** 例：`12 个标签 · 恋爱 / 学园 / 奇幻` */
private fun tagsSummary(tags: List<NextMoeTag>): String = buildString {
    append("${tags.size} 个标签")
    val head = tags.asSequence()
        .map { it.name }
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(" / ")
    if (head.isNotBlank()) append(" · ").append(head)
}

/** 例：`3 个来源 · VNDB 8.6` */
private fun ratingsSummary(ratings: List<NextMoeRating>): String = buildString {
    append("${ratings.size} 个来源")
    ratings.firstOrNull()?.let { r ->
        val score = r.score?.let { fmtScore(it) }
        if (score != null) append(" · ").append(r.source).append(' ').append(score)
    }
}

/** 例：`共 5 个版本 · 最早 2019-03-29` */
private fun releasesSummary(releases: List<NextMoeRelease>): String = buildString {
    append("共 ${releases.size} 个版本")
    // 日期是 ISO 形态（yyyy-MM-dd），字符串比较即可取最早
    releases.mapNotNull { it.releaseDate?.takeIf { d -> d.isNotBlank() } }
        .minOrNull()
        ?.let { append(" · 最早 ").append(it) }
}

/** 例：`NekoNeko Soft · R18（成人向）· 2019` */
private fun infoSummary(d: WorkDetail): String = listOfNotNull(
    d.work.companyName?.takeIf { it.isNotBlank() },
    gradeLabel(d.work.contentRating, d.work.contentLimit),
    d.work.releaseDate?.take(4)?.takeIf { it.length == 4 },
).joinToString(" · ")

/** 一个发售版本的单行形态：`2019-03-29 · PC · 日语` */
private fun releaseLine(rel: NextMoeRelease): String = buildString {
    append(rel.releaseDate?.takeIf { it.isNotBlank() } ?: "日期未知")
    val tail = listOfNotNull(
        rel.platform?.takeIf { it.isNotBlank() },
        rel.language?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    if (tail.isNotBlank()) append(" · ").append(tail)
}

/**
 * NextMoe 的分级字段转人话。
 *
 * 判据与 [NsfwPolicy.needsGradeMark] 同源（那边决定"要不要打标记"，
 * 这里决定"标记上写什么"），但**不要**把两者合并：
 * 一个是保守的展示策略，一个是如实描述事实分级。
 */
private fun gradeLabel(contentRating: String, contentLimit: String): String = when {
    contentRating.equals("r18", ignoreCase = true) -> "${NsfwPolicy.GRADE_BADGE}（成人向）"
    contentRating.equals("sensitive", ignoreCase = true) -> "敏感内容"
    contentLimit.equals("nsfw", ignoreCase = true) -> "含限制级内容"
    contentRating.equals("all_ages", ignoreCase = true) -> "全年龄"
    contentRating.isBlank() -> "分级未知"
    else -> contentRating
}

/**
 * 评分格式化。
 *
 * **不做归一化** —— VNDB 是 10 分制、ErogameScape 是 100 分制。
 * 直接把原始值按它自己的精度显示：≥20 的当百分制取整，否则一位小数。
 */
private fun fmtScore(v: Double): String {
    return if (v >= 20) v.toInt().toString() else "%.1f".format(v)
}
