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
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel = viewModel(),
) {
    // ---- 数据 ----
    val latest = if (uiSettings.showNsfw) homeViewModel.latest
    else homeViewModel.latest.filterNot { it.restricted }

    LaunchedEffect(uiSettings.showNsfw) { homeViewModel.rollDaily(uiSettings.showNsfw) }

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
    val channels = remember(latest, libMap, uiSettings.showNsfw) {
        HomeChannelBuilder.build(
            latest = latest,
            library = libMap,
            showNsfw = uiSettings.showNsfw,
        )
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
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
                )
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
                    // ============ 今日推荐（大卡片）============
                    if (uiSettings.showHomeDaily && homeViewModel.daily.isNotEmpty()) {
                        item(key = "daily_header") {
                            HomeSectionTitle(
                                title = "今日推荐",
                                badge = "算法",
                                action = "换一批",
                                onAction = { homeViewModel.rollDaily(uiSettings.showNsfw) },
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
                                            onClick = { onOpenGame(game) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ============ 13 个细分频道 ============
                    // 由 HomeChannelBuilder 按算法规则产出，空频道自动不渲染
                    channels.forEach { channel ->
                        item(key = "ch_${channel.key}_header") {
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
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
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
