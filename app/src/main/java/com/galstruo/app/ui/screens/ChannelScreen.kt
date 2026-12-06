package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.home.HomeChannelBuilder
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.theme.Sp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText

/**
 * 频道列表页 —— 首页任意区块点「全部」后进入这里。
 *
 * ## 为什么单独做一个页面而不是复用 CategoryScreen
 * [CategoryScreen] 是「按分类浏览」的**入口页**（自己发网络请求、有自己的筛选状态）。
 * 而这里是「我已经选好了一个频道，给我看这个频道的全部」——
 * 数据已经在首页算好了，不需要再请求一次，进来就应该是满的。
 *
 * 复用 CategoryScreen 会带来两个问题：进去先转圈（重新请求）、
 * 而且筛选条件和首页频道的语义对不上（频道是"短篇+全年龄+中文"，不是"某个分类"）。
 *
 * ## 为什么重新算一遍而不是把结果传过来
 * 传 List 走 Compose Navigation 需要序列化，几十条作品的封面 URL 拼进去会撑爆路由。
 * 而且数据在内存里，重算一次是毫秒级的 —— 换来的是路由干净。
 */
@Composable
fun ChannelScreen(
    channelKey: String,
    channelTitle: String,
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel,
    /**
     * 打开 NextMoe 作品。
     *
     * 会社墙的数据来自 NextMoe（月幕没有 orgId / 作品数），
     * 所以会社频道里的条目走这条回调，而不是 [onOpenGame]。
     */
    onOpenNextMoe: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit = {},
) {
    // ============================================================
    // 会社墙：独立分支
    // ============================================================
    //
    // 为什么单独一条分支而不是塞进下面的月幕逻辑：
    // 它用的数据源、布局（2 列网格）、点击回调都不同。
    // 硬合并会让这个函数里全是 if (isHouse) 判断。
    if (channelKey == "houses") {
        HousesChannelScreen(
            title = channelTitle,
            onBack = onBack,
            onOpen = onOpenNextMoe,
            homeViewModel = homeViewModel,
            uiSettings = uiSettings,
        )
        return
    }

    // ============================================================
    // 精品 galgame：独立分支
    // ============================================================
    //
    // 为什么不能走下面的月幕逻辑：
    // 那个分支的数据源是 `HomeChannelBuilder.build(latest, ...)`，
    // 而 `latest` 是**月幕**数据 —— 月幕接口不返回评分，
    // 所以按评分排的精品榜在那边根本算不出来。
    //
    // 精品榜的数据在 `homeViewModel.nmMustPlay`（NextMoe 多源评分聚合）。
    if (channelKey == "mustplay") {
        MustPlayChannelScreen(
            title = channelTitle,
            onBack = onBack,
            onOpen = onOpenNextMoe,
            works = homeViewModel.nmMustPlay,
            // ============================================================
            // 问题 4：点「全部」先出现「暂无精品推荐」，点重试才出来
            // ============================================================
            //
            // ## 根因
            // 旧判断是：
            // ```kotlin
            // loading = nmLoading && nmMustPlay.isEmpty()
            // ```
            // 用户的时序是：首页刚打开 → 点了「全部」（此时 nmMustPlay 还空）
            // → 频道页创建。如果这瞬间 `nmLoading` 恰好是 false
            // （快速阶段刚结束、补数据阶段还没开始，或者根本没触发过加载），
            // 就得到 `loading = false && true = false`，
            // 加上 `works` 也是空 → 直接落到「暂无精品推荐」空态。
            //
            // 而空态里那个「重试」调 `loadNextMoe` → 数据来了 → 又出来了。
            // 这就是用户描述的「先出现暂无，点重试又出来了」。
            //
            // ## 修法
            // `loading` 不再只看 `nmLoading`（那个瞬时值不可靠），
            // 而是「**还没加载过** 或者 正在加载」——`nmLoaded` 是 VM 里的
            // 持久字段，页面重建不会丢，它才是"到底有没有试过加载"的真相。
            loading = !homeViewModel.nmLoaded || homeViewModel.nmLoading,
            // 频道页自己负责触发首次加载，不再依赖"首页是不是已经拉过"。
            // loadNextMoe 内部有幂等守卫，重复调用不会真的重复发请求。
            onRetry = { homeViewModel.loadNextMoe(uiSettings.nsfwAllowed, force = true) },
            onEnsureLoaded = { homeViewModel.loadNextMoe(uiSettings.nsfwAllowed) },
        )
        return
    }

    // ★ showNsfw → nsfwAllowed：必须读合并判据，见 UiSettings.nsfwAllowed 的注释。
    // 直接读裸 showNsfw 会在"从别人备份里继承了 showNsfw=true、本机没确认成年"
    // 的情况下把限制级内容放进频道页 —— 门禁在这一页就漏掉了。
    val latest = if (uiSettings.nsfwAllowed) homeViewModel.latest
    else homeViewModel.latest.filterNot { it.restricted }

    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val libMap = remember(library) { library.associateBy { it.gid } }

    // ============================================================
    // 数据没加载就自己拉一次
    // ============================================================
    //
    // ## 之前的 bug
    // > 学园日常等所有分类点全部按键全都加载不出游戏
    //
    // 频道页假设"首页已经加载好了数据"，但这个假设不成立：
    // 用户可能直接从通知/深链进来，或者首页还在加载中就点了"全部"。
    // 此时 `latest` 是空的，`HomeChannelBuilder.build()` 返回空列表，
    // 于是每个频道都显示"这个频道暂时没有内容"。
    //
    // 现在：进频道页时如果数据为空就主动拉一次，
    // 拉到之后再算这个频道。
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (homeViewModel.latest.isEmpty() && !homeViewModel.loading) {
            // 传当前 NSFW 状态：关闭时用 8 年窗口，否则频道页也会因为
            // 池子只有 1/4 而显得空（与首页同一个根因）。
            homeViewModel.refresh(uiSettings.nsfwAllowed)
        }
    }

    // ============================================================
    // 深度数据池 —— 频道页不只用首页那批
    // ============================================================
    //
    // ## 用户报的问题
    // > 那个全部键，我要的不是显示首页那个小组的那几个galgame，
    // > 我要的是显示所有的那个分类的galgame
    //
    // ## 根因
    // 上面 `latest` 只来自 `YmgalRepository.latest(30)` ——
    // 最近 30 天，实测 20~40 部。关掉 NSFW 后再少一半。
    //
    // 于是「全部」看到的是「首页那 10 部里符合该分类的 3 部」，
    // 而不是「月幕上所有符合该分类的作品」。
    //
    // ## 解法
    // 进频道页时额外调用 [ChannelPoolLoader.loadDeeper]，
    // 按 50 天一段向前扩到约 3 年，把候选池做到 300 条量级。
    //
    // 为什么是"扩时间窗"而不是"翻页"：月幕没有按标签分页的接口，
    // `searchGames(keyword, page)` 是关键词搜索，不是分类浏览。
    // 这是接口能力决定的。
    //
    // ## 为什么是 300 条
    // 每个频道显示 12 条，但稀有标签（如 HISTORICAL）命中率低，
    // 需要更大的基数才凑得出结果。
    var deepPool by remember(channelKey) { mutableStateOf<List<GameItem>>(emptyList()) }
    var deepLoading by remember(channelKey) { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(channelKey) {
        // 首页那批已经够多就不再拉 —— 省请求也省用户等待
        if (latest.size >= 120) return@LaunchedEffect
        deepLoading = true
        runCatching {
            com.galstruo.app.data.home.ChannelPoolLoader.loadDeeper(seed = latest)
        }.onSuccess { deepPool = it }
        deepLoading = false
    }

    // 合并：首页数据 + 深度池（去重，首页的优先因为它带本地库关联）
    val mergedPool = remember(latest, deepPool) {
        if (deepPool.isEmpty()) latest
        else {
            val seen = latest.map { it.gid }.toSet()
            latest + deepPool.filterNot { it.gid in seen }
        }
    }

    // ★ NSFW 过滤必须作用在**合并后**的池上。
    // 首页那批已经在 HomeViewModel 里过滤过，但 deepPool 是裸数据，
    // 不过滤会把限制级内容漏进频道页。
    val pool = if (uiSettings.nsfwAllowed) mergedPool
    else mergedPool.filterNot { it.restricted }

    // 只算这一个频道。build() 是纯函数，重算成本可忽略。
    val games = remember(pool, libMap, uiSettings.nsfwAllowed, channelKey) {
        val all = HomeChannelBuilder.build(pool, libMap, uiSettings.nsfwAllowed)
        all.firstOrNull { it.key == channelKey }
            ?.slides
            ?.flatten()
            ?.mapNotNull { it.payload as? GameItem }
            .orEmpty()
    }

    // 频道计算中（数据还在路上）—— 显示加载而不是"空"。
    // 这个区分很重要：用户看到"加载中"会等，看到"没有内容"会走。
    val stillLoading = games.isEmpty() && (latest.isEmpty() || deepLoading)

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = com.galstruo.app.ui.kit.scrollTitleTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            item(key = "bar") {
                com.galstruo.app.ui.kit.ScrollTitle(
                    title = channelTitle,
                    subtitle = if (games.isEmpty()) null else "${games.size} 部",
                    onBack = onBack,
                )
            }

            when {
                // ---- 数据还在路上 ----
                // 和"没有内容"区分开：用户看到加载中会等，看到空会走。
                stillLoading -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.PlayLoadingIndicator()
                    }
                }

                // ---- 真的空 ----
                games.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = "这个频道暂时没有内容",
                        subtitle = "这批 ${latest.size} 部里没有符合「$channelTitle」的作品。" +
                            "试试其他频道，或者下拉首页刷新。",
                    )
                }

                else -> items(games, key = { "ch_${it.gameId}" }) { game ->
                    GameListRow(
                        item = game,
                        onClick = { onOpenGame(game) },
                        entry = libMap[game.gameId],
                        modifier = Modifier.padding(horizontal = Sp.base),
                    )
                    RowDivider()
                }
            }
        }
    }
}

/**
 * 会社墙频道页。
 *
 * ## 为什么用 2 列网格而不是列表
 * 会社卡是「封面拼贴 + 名称 + 作品数」的方块，列表行会把它拉得很宽、
 * 拼贴的封面被压扁。网格才是方块的自然容器。
 *
 * ## 数据来源
 * 只用 NextMoe —— 月幕的列表接口没有 orgId、没有作品数，
 * 做不出"按会社聚合"这件事。
 */
@Composable
private fun HousesChannelScreen(
    title: String,
    onBack: () -> Unit,
    onOpen: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
    homeViewModel: HomeViewModel,
    uiSettings: UiSettings,
) {
    // 会社数据复用首页已经加载的 NextMoe 作品，不额外发请求
    LaunchedEffect(uiSettings.nsfwAllowed) {
        if (!homeViewModel.nmLoaded) homeViewModel.loadNextMoe(uiSettings.nsfwAllowed)
    }

    val pool = remember(homeViewModel.nmRecent, homeViewModel.nmThisMonth) {
        (homeViewModel.nmThisMonth + homeViewModel.nmRecent).distinctBy { it.id }
    }

    val houses = remember(pool) {
        pool.filter { !it.companyName.isNullOrBlank() }
            .groupBy { it.companyName!! }
            .entries
            .sortedByDescending { it.value.size }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = com.galstruo.app.ui.kit.scrollTitleTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            item(key = "title") {
                com.galstruo.app.ui.kit.ScrollTitle(
                    title = title,
                    subtitle = if (houses.isEmpty()) null else "共 ${houses.size} 个会社",
                    onBack = onBack,
                )
            }

            if (houses.isEmpty()) {
                item(key = "empty") {
                    com.galstruo.app.ui.components.EmptyState(
                        icon = androidx.compose.material.icons.Icons.Rounded.Search,
                        title = "暂时没有会社数据",
                        subtitle = "NextMoe 的会社信息加载中，稍后再看",
                    )
                }
            } else {
                // 两列手动排 —— LazyVerticalGrid 不能嵌在 LazyColumn 里
                houses.chunked(2).forEachIndexed { rowIdx, pair ->
                    item(key = "hrow_$rowIdx") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.wide)
                                .padding(bottom = Sp.base),
                            horizontalArrangement = Arrangement.spacedBy(Sp.base),
                        ) {
                            pair.forEachIndexed { colIdx, entry ->
                                ChannelHouseCard(
                                    name = entry.key,
                                    works = entry.value,
                                    rank = rowIdx * 2 + colIdx,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpen(entry.value.first()) },
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** 会社卡（频道页版本，比首页的横向 chip 更大） */
@Composable
private fun ChannelHouseCard(
    name: String,
    works: List<com.galstruo.app.data.nextmoe.NextMoeWork>,
    rank: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 16.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .springClickable(pressScale = 0.96f, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(88.dp)
        ) {
            if (works.size >= 3) {
                Row(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = works[0].thumbUrl,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxSize(),
                    )
                    Column(Modifier.weight(0.38f)) {
                        AsyncImage(
                            model = works[1].thumbUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                        AsyncImage(
                            model = works[2].thumbUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            } else {
                AsyncImage(
                    model = works.first().coverUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 渐变遮罩保证会社名可读
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0.4f to androidx.compose.ui.graphics.Color.Transparent,
                            1.0f to MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    )
            )

            if (rank < 3) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .background(
                            when (rank) {
                                0 -> androidx.compose.ui.graphics.Color(0xFFB8860B)
                                1 -> androidx.compose.ui.graphics.Color(0xFF8A6D3B)
                                else -> androidx.compose.ui.graphics.Color(0xFF4A5B96)
                            }
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        "TOP ${rank + 1}",
                        style = AppText.metaTiny,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = Sp.item, vertical = Sp.snug)) {
            Text(
                name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                "${works.size} 部作品",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ============================================================
// 精品 galgame 频道页
// ============================================================

/**
 * 「精品 galgame」的完整列表。
 *
 * ## 数据来源
 * `homeViewModel.nmMustPlay` —— NextMoe 多源评分聚合后按分排序。
 *
 * ## 为什么单独一个页面而不是复用月幕频道页
 * 月幕频道页的数据是 `GameItem`（月幕模型），点击走 `onOpenGame`
 * （月幕详情页路由 `game/{gid}`）。
 * 而精品榜是 `NextMoeWork`，点击必须走 `onOpenNextMoe`（路由 `nm/{id}`）——
 * 两套 ID 体系没有映射（NextMoe 的 refs 只有 vndb/dlsite，
 * 没有月幕 gid），所以点错路由会打开错误的作品。
 *
 * 列表行复用 [GameListRow]（和游戏库同一套行样式），
 * 保证"条目长什么样"全应用一致。
 */
@Composable
private fun MustPlayChannelScreen(
    title: String,
    onBack: () -> Unit,
    onOpen: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
    works: List<com.galstruo.app.data.nextmoe.NextMoeWork>,
    /** true = 数据还没到位（没加载过 / 正在加载），此时显示加载态而不是空态 */
    loading: Boolean,
    /** 「重试」按钮：强制重新拉 */
    onRetry: () -> Unit,
    /** 进入页面时的幂等补加载 */
    onEnsureLoaded: () -> Unit,
) {
    // ============================================================
    // 进页面就补一次加载（幂等）
    // ============================================================
    //
    // 用户可能从通知/深链直接进这个频道页，而首页那次 loadNextMoe 可能
    // 还没跑到精选那一步。这里补一脚，loadNextMoe 内部有幂等守卫，
    // 已经加载过就直接 return，不会多发请求。
    LaunchedEffect(Unit) { onEnsureLoaded() }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = com.galstruo.app.ui.kit.scrollTitleTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            item(key = "bar") {
                com.galstruo.app.ui.kit.ScrollTitle(
                    title = title,
                    subtitle = when {
                        works.isNotEmpty() -> "${works.size} 部 · 按多源评分排"
                        loading -> "正在读取评分数据…"
                        else -> null
                    },
                    onBack = onBack,
                )
            }

            when {
                // ---- 加载中（且还没数据）----
                // 关键：这一个分支必须排在"空"前面。旧代码在 loading 判断里
                // 混了瞬时值 nmLoading，导致"没加载过"也会落到空态。
                loading && works.isEmpty() -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            message = "正在读取多源评分…",
                            size = 36.dp,
                        )
                    }
                }

                // ---- 真的空（加载完了，就是没有达到 7.5 分的）----
                works.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Star,
                        title = "暂无精品推荐",
                        subtitle = "评分数据来自 NextMoe 多源聚合（VNDB / Bangumi / " +
                            "ErogameScape / DLsite 加权，门槛 7.5 分且发售满 3 年）。" +
                            "如果你的网络访问不了 NextMoe，这个榜单会是空的 —— " +
                            "其他频道不受影响。",
                        action = {
                            androidx.compose.material3.TextButton(onClick = onRetry) {
                                Text("重试")
                            }
                        },
                    )
                }

                else -> items(
                    items = works,
                    key = { "mp_${it.id}" },
                ) { w ->
                    // 用 GameItem 而不是自己拼行 —— 全应用的条目卡必须是
                    // 同一个组件，否则"点进列表"和"点进首页卡片"看到的
                    // 信息密度会不一致。
                    //
                    // 评分通过 toGameItem 带过去（那边已经从 qualityScore 映射）。
                    GameListRow(
                        item = com.galstruo.app.data.nextmoe.NextMoeRepository.toGameItem(w),
                        onClick = { onOpen(w) },
                    )
                    RowDivider()
                }
            }
        }
    }
}