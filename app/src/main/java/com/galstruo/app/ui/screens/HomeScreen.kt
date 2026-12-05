package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.home.HomeChannelBuilder
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import com.galstruo.app.ui.kit.GameHeroCard
import com.galstruo.app.ui.kit.GameItemData
import com.galstruo.app.ui.kit.GameItemSlide
import com.galstruo.app.ui.kit.HomeHeader
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import coil.compose.AsyncImage
import com.galstruo.app.ui.kit.springClickable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import com.galstruo.app.ui.components.NsfwFirstEncounterNotice
import com.galstruo.app.ui.components.overscrollBounce
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 首页。
 *
 * ## 布局结构（定稿）
 * ```
 * ┌ 大标题 GalAether + 收录数 + 鲲头像   ← 是列表第 0 项，会滚走
 * ├ 今日推荐        大卡片横滑（封面+渐变+介绍+连体标题条）
 * ├ 猜你喜欢        条目组横滑（每组 3 条，无外框）
 * ├ 热门经典        ┐
 * ├ 一晚就能通关     │
 * ├ 值得通宵的长篇   │
 * ├ 纯爱至上         ├ 同一规格：区块标题 + 条目组横滑
 * ├ 催泪预警         │
 * ├ 全年龄 · 安心玩  │
 * ├ 悬疑 · 推理      │
 * ├ 学园日常         │
 * ├ 已汉化 · 开箱即玩│
 * ├ 第一次玩从这里   │
 * └ 最近收录        ┘
 * ```
 *
 * ## 三条硬约束
 * 1. **顶部没有任何背景条** —— 大标题就是列表项，靠滚动自然收回
 * 2. **底部没有任何背景条** —— 只有悬浮胶囊，胶囊两侧透明
 * 3. **条目组没有外框** —— 容器完全透明，3 条直接排在页面上
 *
 * ## 为什么区块要抽成 [HomeSection] 数据
 * 13 个频道如果每个都手写一遍 `item { ... }`，首页会变成 800 行的巨型函数。
 * 抽成数据 + 一个渲染循环后，加/减频道只需要动数据列表。
 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    onOpenKungalLogin: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenStats: () -> Unit,
    /**
     * 打开某个频道的完整列表。
     *
     * 参数是 (channelKey, channelTitle) —— 首页每个频道的「全部」按钮都会调它。
     * 之前所有频道都复用 onOpenSearch，导致点「全部」跳到搜索页，
     * 语义完全不对（搜索是"我要找某个东西"，这里是"我想看这个频道的更多"）。
     */
    onOpenChannel: (key: String, title: String) -> Unit,
    /**
     * 打开一部 NextMoe 作品。
     *
     * 为什么和 [onOpenGame] 分开：NextMoe 的 id 是十进制字符串，
     * 而现有详情页吃的是月幕的 Long gid。两者的详情页是两个不同的实现
     * （NextMoe 有标签、有 banner、有多源评分，比月幕的丰富得多）。
     * 混成一个入口会让详情页必须同时处理两种 id，得不偿失。
     */
    onOpenNextMoe: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel = viewModel(),
) {
    // ---- 数据 ----
    // ★ showNsfw → nsfwAllowed：读合并判据（showNsfw && 本机确认过成年）。
    // 见 UiSettings.nsfwAllowed 的注释 —— 裸 showNsfw 可能从别人的备份里带过来，
    // 直接用它过滤等于门禁在首页就失效了。
    val latest = if (uiSettings.nsfwAllowed) homeViewModel.latest
    else homeViewModel.latest.filterNot { it.restricted }

    // ============================================================
    // 数据池窗口必须跟着 NSFW 开关走
    // ============================================================
    //
    // ## 用户报的问题
    // > 首页关闭 nsfw 作品就没剩几个了
    //
    // ## 根因
    // `HomeViewModel.init { refresh() }` 用的是默认参数（nsfwAllowed = true），
    // 也就是固定按 3 年窗口加载。而实测月幕**限制级占 75%**
    // （4 个 50 天区间共 87 条，其中 66 条 restricted），
    // 于是首页这行 `filterNot { it.restricted }` 一执行，池子只剩 1/4。
    // 再按 19 个频道去分，每个频道就剩几条。
    //
    // ## 修法
    // NSFW 关闭时让 VM 用 8 年窗口重新加载（见 HomeViewModel.refresh 的注释），
    // 用更大的原始池抵消 75% 的折损。
    //
    // ============================================================
    // 数据加载：状态全部存在 VM 里，不靠 Compose 的 remember
    // ============================================================
    //
    // ## 用户报的问题
    // > 首页的分类会重复加载，从另一个页面切回来，那个gal就刷新一次
    //
    // ## 根因
    // 之前这里用的是「Compose 局部状态 + LaunchedEffect 依赖」：
    // ```kotlin
    // var lastNsfwForPool by remember { mutableStateOf<Boolean?>(null) }
    // LaunchedEffect(uiSettings.nsfwAllowed) { ... }
    // ```
    // `remember` 的生命周期是**这个 composable 在组合树里存在的时间**。
    // 从首页跳到别的页面时导航会销毁 HomeScreen 的组合，
    // `remember` 全部丢失；切回来时是**全新的组合**，于是：
    // - `lastNsfwForPool` 变回 null → 又被当作"首次" → 触发 refresh
    // - 三个 `LaunchedEffect` 全部重新执行 → rollDaily / loadNextMoe 再跑一遍
    // 而 `HomeViewModel` 是 activity 级的（`viewModel()`），数据其实还在 ——
    // 所以表现出来就是"数据本来有，但又重新加载了一次"，列表闪一下。
    //
    // ## 修法
    // 判断依据从「Compose 记得什么」改成「VM 里已经加载过什么」——
    // VM 不会随页面销毁，它的状态才是真正的"是否已加载"。
    //
    // 这样切回来时这三个 effect 虽然还会执行，但每个都会立刻命中
    // 已经加载过的判断然后 return，**不会触发任何网络请求**。
    LaunchedEffect(uiSettings.nsfwAllowed) {
        // 首次进入：poolWindowFor 为 null 表示还没按任何窗口加载过。
        // init 里的 refresh() 用默认 true（3 年窗口），如果用户是关着
        // NSFW 的，那次窗口不对，必须补一次 8 年的。
        val loadedFor = homeViewModel.poolWindowFor
        if (loadedFor == null || loadedFor != uiSettings.nsfwAllowed) {
            homeViewModel.refresh(uiSettings.nsfwAllowed)
        }
    }

    LaunchedEffect(uiSettings.nsfwAllowed) {
        // rollDaily 内部已有「已加载则不重复请求」的判断（见它的 KDoc），
        // 但那个判断是按 nsfw 状态记的 —— 页面重建后仍然有效，因为它在 VM 里。
        homeViewModel.rollDaily(uiSettings.nsfwAllowed)
    }

    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val kungalUser by KungalAuth.user.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { KungalAuth.refresh() }

    val libMap = remember(library) { library.associateBy { it.gid } }

    // 继续游玩：在玩/搁置的，按最近活动排
    val resume = remember(library) {
        library.filter { it.status == PlayStatus.PLAYING || it.status == PlayStatus.PAUSED }
            .sortedByDescending { it.lastPlayedAt }
            .take(3)
    }

    // ---- 滚动进度（用于标题/头像收回）----
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }

    // ---- 13 个细分频道 ----
    // 必须在 LazyColumn 之外计算：LazyColumn 的 lambda 不是 @Composable 作用域，
    // 里面不能调 remember。而且放在外面也避免每次滚动重算。
    val channels = remember(latest, libMap, uiSettings.nsfwAllowed) {
        HomeChannelBuilder.build(
            latest = latest,
            library = libMap,
            showNsfw = uiSettings.nsfwAllowed,
        )
    }

    // ---- NextMoe 频道加载 ----
    // 这是题材频道（纯爱/催泪/悬疑）能成立的前提：标签来自 NextMoe 的正典词表，
    // 不靠从简介里猜。首次进入和 NSFW 开关变化时加载。
    LaunchedEffect(uiSettings.nsfwAllowed) {
        if (!homeViewModel.nmLoaded) {
            homeViewModel.loadNextMoe(uiSettings.nsfwAllowed)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            // 触底触顶回弹 —— 用户要求上下滑动要有回弹，不要生硬
            modifier = Modifier
                .fillMaxSize()
                .overscrollBounce(),
            contentPadding = PaddingValues(
                // 状态栏高度必须由列表自己让出来。
                // 删掉固定顶栏后，Scaffold 的 contentWindowInsets 只负责底部导航栏，
                // 状态栏这一段没人消费 → 标题和头像会顶到刘海/时钟下面。
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            // ============ 第 0 项：大标题 + 头像（会滚走）============
            item(key = "header") {
                HomeHeader(
                    scrollOffset = collapse,
                    totalCount = latest.size.coerceAtLeast(homeViewModel.daily.size),
                    loggedInAvatar = kungalUser?.avatar,
                    loginState = when {
                        kungalUser == null -> 0
                        kungalUser!!.id > 0 -> 1
                        else -> 2
                    },
                    onAvatarClick = onOpenKungalLogin,
                    // 搜索按钮（在头像左侧，随头像和标题一起上滑隐藏）
                    onSearchClick = onOpenSearch,
                )
            }

            // ============ 首次遇到限制级内容的一次性告知 ============
            //
            // ## 为什么放在这一项（「继续游玩」之后、主内容之前）
            // 它必须在**任何限制级内容出现之前**，否则用户先看到了内容、
            // 再看到"你可以在设置里关掉" —— 那是事后告知，
            // 与未保法第七十五条要的「适龄提示」不是一回事。
            //
            // ## 为什么是一行窄条而不是对话框
            // 用户刚刚在设置里主动确认过成年、主动开了开关。再用弹窗拦一次
            // 是在为"他刚要求的事"再要一次确认 —— 那是骚扰不是保护。
            // 而且对话框属于「打断」，这条信息属于「补充说明」，量级不匹配。
            //
            // ## 什么时候不出现
            // - 没解锁限制级内容（nsfwAllowed=false）→ 没有可提示的对象
            // - 本页确实没有限制级内容可见 → 没内容可提示的时候弹提示是噪音
            // - 本次会话已经说过一次 → 每次都说会被学会无视
            //
            // 副作用是**布局多了一行**。这是有意的：
            // 告知条出现在「继续游玩」与「近期发售」之间，属于内容区顶部，
            // 不影响首页顶栏（用户在改那一块），也不改变任何区块的相对顺序。
            if (uiSettings.nsfwAllowed && latest.any { it.restricted }) {
                item(key = "nsfw_notice") {
                    NsfwFirstEncounterNotice(
                        nsfwVisible = true,
                        showSnackbar = null,
                        modifier = Modifier.padding(bottom = Sp.base),
                    )
                }
            }

            // ============ 继续游玩（有记录才显示）============
            if (uiSettings.showHomeResume && resume.isNotEmpty()) {
                item(key = "resume_header") {
                    HomeSectionTitle(
                        title = "继续游玩",
                        action = "全部",
                        onAction = onOpenLibrary,
                    )
                }
                item(key = "resume_list") {
                    Column(Modifier.padding(horizontal = Sp.wide)) {
                        resume.forEach { entry ->
                            com.galstruo.app.ui.components.ResumeRowLite(
                                entry = entry,
                                onClick = { onOpenGame(entry.toGameItem()) },
                            )
                        }
                    }
                }
            }

            // ============ 加载 / 错误 ============
            when {
                homeViewModel.loading -> item(key = "skeleton") {
                    com.galstruo.app.ui.components.ListSkeleton(
                        rows = 8,
                        topPadding = Sp.item,
                    )
                }

                homeViewModel.error != null -> item(key = "error") {
                    com.galstruo.app.ui.components.ErrorState(
                        message = homeViewModel.error.orEmpty(),
                        onRetry = homeViewModel::refresh,
                    )
                }

                else -> {
                    // ============ 近期发售（大卡片）============
                    //
                    // ## 标题为什么从「今日推荐」改成「近期发售」
                    //
                    // 这是**产品层的风险控制**，不是文案洁癖。
                    //
                    // 「推荐」是一个有方向的动词：应用在替用户挑选、
                    // 并暗示"这个值得玩"。如果被推荐的条目点进去就是
                    // 第三方分享的资源链接，那么「推荐」这个词就把应用
                    // 从"中立的检索工具"变成了"主动引导用户去取某个内容"。
                    // 在帮助侵权的判断里，「明知 + 提供实质性帮助」中的
                    // 「明知」更容易因为这种主动推荐而成立。
                    //
                    // 「近期发售」是**客观事实陈述**：这些作品确实在近期发售，
                    // 数据来自月幕的公开接口，与应用是否建议你玩无关。
                    // 同样，「热门经典」→「社区关注」、「猜你喜欢」→「随机看看」
                    // 都是同一个方向：把主观推荐改成客观描述。
                    //
                    // 注意这不影响功能本身 —— 仍然会随机挑一批作品展示，
                    // 只是不再宣称这是"应用推荐给你的"。
                    //
                    // 用户报：「首页有很大几率加载不出大卡片」。
                    //
                    // 修了时序问题（rollDaily 抢跑，池子空着就摇）之后，
                    // 这里再补一层**视觉兜底**：
                    //
                    // 之前 `daily.isNotEmpty()` 为 false 时**整块消失** ——
                    // 页面上突然少一块，用户会以为"这个功能没了"。
                    // 现在分三种状态：
                    //   - 有数据 → 正常显示卡片
                    //   - 正在加载 → 显示一个大卡形状的占位，位置不跳
                    //   - 加载完但确实空 → 显示一行说明 + 重试
                    if (uiSettings.showHomeDaily && homeViewModel.daily.isNotEmpty()) {
                        item(key = "daily_header") {
                            HomeSectionTitle(
                                title = "近期发售",
                                badge = "月幕数据",
                                action = "换一批",
                                // 必须用 rerollDaily 而不是 rollDaily。
                                //
                                // rollDaily 首行是
                                // `if (daily.isNotEmpty() && lastShowNsfw == showNsfw) return`
                                // —— 数据已经有了就直接返回，什么都不做。那是给「首次加载」
                                // 用的幂等守卫，绑到按钮上就变成"点了没反应"。
                                // rerollDaily 没有守卫，强制重新随机。
                                onAction = { homeViewModel.rerollDaily(uiSettings.nsfwAllowed) },
                            )
                        }
                        item(key = "daily_list") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = Sp.wide),
                                horizontalArrangement = Arrangement.spacedBy(Sp.item),
                            ) {
                                homeViewModel.daily.forEach { game ->
                                    item(key = "d_${game.gameId}") {
                                        GameHeroCard(
                                            title = game.displayName,
                                            // 必须用 coverUrl 而不是 mainImg：
                                            // mainImg 是接口原始值，可能是相对路径（如 "abc/def.png"），
                                            // 直接丢给 Coil 会加载失败 → 卡片是空的、取色也拿不到。
                                            // coverUrl 这个 getter 会补上 cdn.ymgal.games 域名。
                                            coverUrl = game.coverUrl,
                                            intro = buildIntro(game),
                                            duration = durationOf(game.gameId, libMap),
                                            tagLabel = tagLabelOf(game),
                                            // ★ 限制级标记：大卡片没有标记就等于
                                            // "混同展示"，见 GameHeroCard.restricted 的注释
                                            restricted = game.restricted,
                                            onClick = { onOpenGame(game) },
                                        )
                                    }
                                }
                            }
                        }
                    } else if (uiSettings.showHomeDaily && homeViewModel.dailyLoading) {
                        // ---- 加载中：占位，位置不跳 ----
                        item(key = "daily_header") {
                            HomeSectionTitle(
                                title = "近期发售",
                                badge = null,
                                action = null,
                                onAction = {},
                            )
                        }
                        item(key = "daily_loading") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .padding(horizontal = Sp.wide),
                                contentAlignment = Alignment.Center,
                            ) {
                                com.galstruo.app.ui.components.CenteredLoading(
                                    message = "正在读取近期发售列表…",
                                    size = 40.dp,
                                )
                            }
                        }
                    } else if (uiSettings.showHomeDaily) {
                        // ---- 摇完了但一条都没有 ----
                        // 之前这种情况整块消失，用户以为功能没了。
                        item(key = "daily_empty") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Sp.wide, vertical = Sp.item),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "暂时没有可展示的条目，点右边重试",
                                    style = AppText.meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "重试",
                                    style = AppText.meta,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .springClickable(pressScale = 0.92f) {
                                            homeViewModel.rerollDaily(uiSettings.nsfwAllowed)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    // ============ 会社区（NextMoe 唯一的用途）============
                    //
                    // ## 为什么只在这里用 NextMoe
                    // 它的匿名限流是 30 次/分（硬限制，只有申请 nmk_ 密钥能提到 60 次/分）。
                    // 而加载一整套频道需要「3 页列表 + N 次详情」，很容易打满。
                    //
                    // 会社数据是它唯一**月幕给不了**的东西：
                    // 月幕列表接口只有 orgName 字符串，没有 orgId、没有作品数、没有 logo。
                    // 所以 NextMoe 只负责会社墙这一个频道，其余全部走月幕 —— 
                    // ============================================================
                    // 会社入口 —— 只有一行文字按钮，**不显示会社 logo**
                    // ============================================================
                    //
                    // 用户要求：
                    // > 会社 logo 不在首页显示
                    //
                    // 之前这里有 6 个圆形 logo 卡片（HomeHouseChip）。
                    // 问题不只是"丑"：会社 logo 大多是正方形/长横幅，
                    // 塞进 56dp 圆形里四角文字全被切掉，而且首页的
                    // 视觉重心被这些"小圆片"抢走了 —— 用户来首页是看游戏的。
                    //
                    // 现在只留一个纯文字入口，会社墙（带方形 logo）在发现页。
                    if (homeViewModel.nmRecent.isNotEmpty()) {
                        item(key = "houses_entry") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .springClickable(pressScale = 0.985f) {
                                        onOpenChannel("houses", "按会社浏览")
                                    }
                                    .padding(horizontal = Sp.wide, vertical = Sp.item),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "按会社浏览",
                                        style = AppText.rowTitle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        // 会社数量来自已加载作品的分组数，
                                        // 给个量级让用户知道值不值得点进去
                                        "${homeViewModel.nmRecent.mapNotNull { it.companyName }.distinct().size} 个会社 · 按作品数排",
                                        style = AppText.metaTiny,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // ============================================================
                    // 精品 galgame —— 放在所有频道**最前面**
                    // ============================================================
                    //
                    // 用户要求：
                    // > 我觉得首页不该只放近年的，要放精品 galgame
                    //
                    // 之前首页的分组逻辑是「按题材/年代切月幕数据」，
                    // 全是近几年新作，而且**没有任何质量筛选** ——
                    // 月幕接口不返回评分，根本没法判断好坏。
                    //
                    // 这个频道的数据来自 NextMoe 的多源评分
                    // （VNDB / Bangumi / ErogameScape / DLsite 加权，
                    // 见 NextMoeWork.qualityScore）：
                    // - 门槛：加权评分 ≥ 7.5
                    // - 门槛：发售满 3 年（"精品"要经得起时间）
                    // 所以它是首页唯一一个**按质量排**的区块。
                    //
                    // 放在最前面是因为用户打开应用最想看的是"有什么值得玩"，
                    // 而不是"最近发了什么"。后者的价值随时间衰减，
                    // 前者的价值不会。
                    if (homeViewModel.nmMustPlay.isNotEmpty()) {
                        item(key = "mustplay_header") {
                            val glowColor = com.galstruo.app.ui.kit.rememberCoverGlow(
                                imageUrl = homeViewModel.nmMustPlay.firstOrNull()?.coverUrl,
                            )
                            Box {
                                com.galstruo.app.ui.kit.CoverGlow(
                                    color = glowColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp),
                                    intensity = 0.22f,
                                )
                                HomeSectionTitle(
                                    title = "精品 galgame",
                                    badge = "按评分",
                                    // 「全部」进去是按评分排的完整列表。
                                    // 注意：这里**不**跳月幕频道（那边没有评分数据），
                                    // 而是复用 houses 之外的独立 key，由 ChannelScreen 处理。
                                    action = "全部",
                                    onAction = { onOpenChannel("mustplay", "精品 galgame") },
                                )
                            }
                        }
                        item(key = "mustplay_list") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = Sp.wide),
                                horizontalArrangement = Arrangement.spacedBy(26.dp),
                            ) {
                                // 每 3 个一组竖排，与月幕频道的排布一致
                                homeViewModel.nmMustPlay.chunked(3)
                                    .forEachIndexed { i, group ->
                                        item(key = "mustplay_slide_$i") {
                                            GameNmSlide(
                                                works = group,
                                                onClick = onOpenNextMoe,
                                            )
                                        }
                                    }
                            }
                        }
                    }

                    // ============ 月幕频道（保留作兜底）============
                    // NextMoe 挂了也不至于首页全空
                    channels.forEach { channel ->
                        item(key = "ch_${channel.key}_header") {
                            // ============================================================
                            // 区块光晕 —— 让首页"有颜色"
                            // ============================================================
                            //
                            // 用户说「首页的颜色不够多，莫奈取色基本没派上用场」。
                            //
                            // 之前取色只用于大卡片的底部渐变和标题条，
                            // 而这两处必须压暗才能压住白字 —— 结果取出来的颜色
                            // 全被拉到接近黑色，在浅色页面上根本看不出色彩。
                            //
                            // 这里换个用法：拿这个频道**第一张封面**的主色，
                            // 亮度拉到 0.55（不承载文字所以不必压暗），
                            // 铺成一片从顶部向外淡出的径向光晕。
                            //
                            // 于是每个频道下方带一点不同的色温，滚过首页时
                            // 颜色是在变的 —— 这才是"内容有颜色"而不是"换了个主题"。
                            val glowColor = com.galstruo.app.ui.kit.rememberCoverGlow(
                                imageUrl = channel.slides.firstOrNull()
                                    ?.firstOrNull()
                                    ?.let { (it.payload as? GameItem)?.coverUrl },
                            )
                            Box {
                                com.galstruo.app.ui.kit.CoverGlow(
                                    color = glowColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp),
                                    intensity = 0.22f,
                                )
                                HomeSectionTitle(
                                    title = channel.title,
                                    badge = channel.badge,
                                    action = "全部",
                                    // 每个频道的「全部」跳到自己对应的列表页，
                                    // 而不是全部跳搜索 —— 搜索是"我要找某个东西"，
                                    // 而这里是"我想看这个频道的更多"，语义完全不同。
                                    onAction = { onOpenChannel(channel.key, channel.title) },
                                )
                            }
                        }
                        item(key = "ch_${channel.key}_list") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = Sp.wide),
                                horizontalArrangement = Arrangement.spacedBy(26.dp),
                            ) {
                                channel.slides.forEachIndexed { i, slide ->
                                    item(key = "ch_${channel.key}_slide_$i") {
                                        GameItemSlide(
                                            items = slide,
                                            onClick = { data ->
                                                (data.payload as? GameItem)?.let(onOpenGame)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ============ 全空兜底 ============
                    if (channels.isEmpty() && latest.isEmpty()) {
                        item(key = "empty") {
                            com.galstruo.app.ui.components.EmptyState(
                                icon = androidx.compose.material.icons.Icons.Rounded.Search,
                                title = "当前列表为空",
                                subtitle = "可能已按设置隐藏限制级内容，可在设置里打开",
                            )
                        }
                    }

                    // ============ 页脚 ============
                    item(key = "footer") {
                        Text(
                            "游戏信息来自月幕Galgame（ymgal.games）· 资源版权归原作者所有，请支持正版",
                            style = AppText.statLabel,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.wide, vertical = Sp.section),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 区块标题 —— **所有 13 个频道用完全同一规格**。
 *
 * 17sp Medium 标题 + 可选的灰底小徽章 + 可选右侧文字按钮。
 * 不做卡内大字、不做彩色、不做图标 —— 标题只是标题。
 */
@Composable
private fun HomeSectionTitle(
    title: String,
    badge: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Sp.wide, end = Sp.wide, top = 19.dp, bottom = Sp.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    badge,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (!action.isNullOrBlank() && onAction != null) {
            Text(
                action,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 6.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

// ============================================================
// 内容构造辅助
// ============================================================

/**
 * 大卡片上的介绍文字。
 *
 * 优先用作品简介的第一句（到第一个句号为止），
 * 因为这正好是"一句话说清这是什么"的位置。
 * 简介为空时退回类型描述，都没有就留空 —— 不编造。
 */
private fun buildIntro(game: GameItem): String {
    val raw = game.mainName.orEmpty().replace("\r", "").replace("\n", " ").trim()
    if (raw.isEmpty()) return ""
    // 取第一句
    val end = raw.indexOfFirst { it == '。' || it == '！' || it == '？' || it == '.' }
    val first = if (end > 0) raw.substring(0, end + 1) else raw
    return if (first.length > 46) first.take(45) + "…" else first
}

/** 时长：优先取本地记录的游玩时长，没有就显示总时长，都没有则留空 */
private fun durationOf(gid: Long, libMap: Map<Long, com.galstruo.app.data.library.LibraryEntry>): String {
    val entry = libMap[gid] ?: return ""
    val minutes = entry.playtimeMinutes
    if (minutes <= 0) return ""
    return if (minutes < 60) "${minutes}m" else "%.1fh".format(minutes / 60.0).replace(".0h", "h")
}

/** 大卡片的小标签：优先显示雷点，其次显示题材 */
private fun tagLabelOf(game: GameItem): String? {
    val radar = com.galstruo.app.data.tags.RadarEngine.fromItem(game)
    val warnings = radar.effective.filter {
        it.group == com.galstruo.app.data.tags.TagGroup.WARNING
    }
    if (warnings.isNotEmpty()) {
        return warnings.take(2).joinToString(" · ") { it.label }
    }
    val flavors = radar.effective.filter {
        it.group == com.galstruo.app.data.tags.TagGroup.FLAVOR
    }
    if (flavors.isNotEmpty()) {
        return flavors.take(2).joinToString(" · ") { it.label }
    }
    return null
}

private fun com.galstruo.app.data.library.LibraryEntry.toGameItem(): GameItem = GameItem(
    gid = this.gid,
    mainName = this.name,
    mainImg = this.coverUrl,
)

// ============================================================
// NextMoe 相关组件与辅助
// ============================================================

/**
 * NextMoe 作品的一组（竖排 3 条）。
 *
 * 与 [GameItemSlide] 的区别：那个吃的是月幕的 GameItemData（已经拍平的标签），
 * 这个直接吃 NextMoeWork —— 因为它还带着 banner，将来要做大卡列表时会用到。
 */
@Composable
private fun GameNmSlide(
    works: List<com.galstruo.app.data.nextmoe.NextMoeWork>,
    onClick: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
) {
    Column(Modifier.width(296.dp)) {
        works.forEach { w ->
            val tags = remember(w) { nmTagsOf(w) }
            com.galstruo.app.ui.kit.GameItemRow(
                title = w.title,
                // 条目卡用竖版封面（cover），不是 banner —— 42×56 的竖条配竖图
                coverUrl = w.thumbUrl,
                intro = nmMetaLine(w),
                duration = "",
                tags = tags,
                onClick = { onClick(w) },
            )
        }
    }
}

/**
 * 一条作品的元信息行。
 *
 * 只用**真实字段**拼：评分、发售日、是否全年龄、有没有中文名。
 * 不猜题材（那需要标签，条目卡上没加载）。
 *
 * ## 评分放第一位
 * 「精品」榜里评分是用户最关心的判断依据 —— 放在最前面，
 * 一眼扫过去就能看出为什么这部被推荐。
 * 没有评分的作品（NextMoe 未收录评分）不显示这一项，不编造。
 */
private fun nmMetaLine(w: com.galstruo.app.data.nextmoe.NextMoeWork): String {
    val parts = mutableListOf<String>()
    // 评分：保留一位小数。qualityScore 是 0~10 的多源加权值
    w.qualityScore?.let { s ->
        parts.add("%.1f 分".format(s))
    }
    w.releaseDate?.take(7)?.let { parts.add(it) }
    parts.add(if (w.isAdult) "限制级" else "全年龄")
    if (!w.localizedName.isNullOrBlank()) parts.add("有中文名")
    return parts.joinToString(" · ")
}

/**
 * 条目卡的标签 pills
 *
 * ## 为什么 R18 文字引用 NsfwPolicy.GRADE_BADGE 而不是写字面量
 * 分级标记是**合规标记**，不是装饰文案。它的措辞必须全应用一致 ——
 * 详情页写 `R18`、首页卡片写 `18+`、设置里写 `限制级`，用户无法把这些
 * 对应到同一件事上，标记就失去了"分类"的作用（未保法第七十五条）。
 *
 * 所以文字只有一个来源：`NsfwPolicy.GRADE_BADGE`。
 * 这里保留颜色硬编码（这个 pill 是 GameItemTag 自己的色板，
 * 与 Badge 组件的 tone 通道不是同一套），只统一**文字**。
 */
private fun nmTagsOf(w: com.galstruo.app.data.nextmoe.NextMoeWork): List<com.galstruo.app.ui.kit.GameItemTag> {
    val out = mutableListOf<com.galstruo.app.ui.kit.GameItemTag>()
    out.add(
        com.galstruo.app.ui.kit.GameItemTag(
            text = if (w.isAdult) com.galstruo.app.core.NsfwPolicy.GRADE_BADGE else "全年龄",
            background = if (w.isAdult) {
                androidx.compose.ui.graphics.Color(0xFFFBE9E7)
            } else {
                androidx.compose.ui.graphics.Color(0xFFEFEEF4)
            },
            foreground = if (w.isAdult) {
                androidx.compose.ui.graphics.Color(0xFFA63A28)
            } else {
                androidx.compose.ui.graphics.Color(0xFF5E5E6A)
            },
        )
    )
    if (!w.localizedName.isNullOrBlank()) {
        out.add(
            com.galstruo.app.ui.kit.GameItemTag(
                text = "有中文名",
                background = androidx.compose.ui.graphics.Color(0xFFEDEEF8),
                foreground = androidx.compose.ui.graphics.Color(0xFF3B4A80),
            )
        )
    }
    return out
}

/**
 * 大卡片上的介绍。
 *
 * NextMoe 的列表接口不带简介，所以这里只用**能确认的事实**拼一句：
 * 发售年 + 会社 + 尺度。这不是假简介，每件事都真实且对判断有用。
 */
private fun buildNmIntro(w: com.galstruo.app.data.nextmoe.NextMoeWork): String {
    val parts = mutableListOf<String>()
    w.releaseYear?.let { parts.add("${it} 年") }
    w.companyName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    parts.add(if (w.isAdult) "限制级" else "全年龄")
    if (!w.localizedName.isNullOrBlank() && w.localizedName != w.displayName) {
        parts.add(w.localizedName!!)
    }
    return parts.joinToString(" · ")
}

/**
 * 首页的会社区块。
 *
 * ## 修了什么
 * 用户说「按会社分类的这个小卡片做的有点丑 太生硬」。
 *
 * 之前是 140dp 宽的方块，里头塞三张封面拼贴 + TOP 角标 + 两行文字。
 * 问题在于：三张封面拼贴在 140dp 里根本看不清，反而变成一堆色块；
 * TOP 角标又硬生生压在右上角，视觉上很挤。
 *
 * 现在换成**圆形 logo + 名字 + 作品数**，和发现页会社墙同一套语言：
 *
 * ```
 * ┌──────────────┐
 * │   ╭───╮      │
 * │   │logo│     │
 * │   ╰───╯      │
 * │   Key        │
 * │   17 部      │
 * └──────────────┘
 * ```
 *
 * 圆形 logo 在小尺寸下最耐看，而且 NextMoe 给的就是方 logo，圆角裁切天然合适。
 */
@Composable
private fun HomeHouseChip(
    name: String,
    works: List<com.galstruo.app.data.nextmoe.NextMoeWork>,
    rank: Int,
    onClick: () -> Unit,
) {
    val logo = remember(works) { works.firstNotNullOfOrNull { it.companyLogoUrl } }
    val total = remember(works) { works.maxOfOrNull { it.companyWorkCount } ?: works.size }

    Column(
        Modifier
            .width(88.dp)
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 14.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .springClickable(pressScale = 0.95f, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ---- 圆形 logo ----
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (!logo.isNullOrBlank()) {
                AsyncImage(
                    model = logo,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(9.dp),
                )
            } else {
                Text(
                    name.take(1),
                    style = AppText.section,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            name,
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$total 部",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
