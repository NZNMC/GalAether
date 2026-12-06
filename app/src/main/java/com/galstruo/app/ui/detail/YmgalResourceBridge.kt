package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import com.galstruo.app.ui.components.InlineLoading
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 把 NextMoe 的作品接到**月幕的资源体系**。
 *
 * ## 分工（用户明确要求）
 * > 只要 gal 会社用 NextMoe，游戏资源这些应该用月幕呀
 *
 * 所以整个 App 的数据分工是：
 *
 * | 数据 | 来源 | 理由 |
 * |---|---|---|
 * | 会社名录 / 会社 logo / 会社作品数 | **NextMoe** | 月幕没有独立的会社目录，只能从作品里反推 |
 * | 作品元数据（标题/封面/发售日/分级） | NextMoe 或月幕 | 两边都有，会社页用 NextMoe |
 * | **游戏资源（网盘/直链/下载）** | **月幕** | 资源在鲲galgame 上，跟着月幕 gid 走 |
 * | 评分 / 系列 / 内容雷达 | **月幕** | 都要 gid 才能查 |
 *
 * ## 这个组件的职责
 * NextMoe 的作品 id 是字符串（如 `"4"`），月幕是 `Long`，
 * **两套体系没有 id 映射**。所以只能**按作品名去月幕精确搜索**
 * （`YmgalApi.searchExact`，`mode=accurate`），拿到 gid 之后：
 *
 * - 找到 → 直接导航到月幕详情页，资源/评分/系列/雷达全部自动可用
 * - 找不到 → 明确告诉用户"月幕没收录这部"，而不是静默显示空白
 *
 * ## 为什么导航过去而不是把资源区嵌进来
 * 把 `ResourceSection` 嵌进来需要 `GameDetailViewModel`，而它要
 * `gid` + 一堆内部状态（netdiskResolving、pendingLoginPan、
 * 登录引导、下载任务表…）。在 NextMoe 页面里再建一个
 * `GameDetailViewModel` 等于把整个月幕详情页搬过来 ——
 * 那不如直接跳过去，还能顺便看到评分和系列。
 *
 * 这样 NextMoe 详情页保持"元数据视图"的定位，
 * 用户想看资源/评分时**一跳即达**，不是"点了没反应"。
 */
@Composable
fun YmgalResourceBridge(
    /** 中文名优先 */
    searchName: String,
    /** 原名，中文搜不到时兜底 */
    fallbackName: String? = null,
    /** 找到月幕条目后跳过去 */
    onOpenYmgalGame: (GameItem) -> Unit,
    /**
     * 找到后**自动跳转**，不显示"已收录，点进去"。
     *
     * ## 修了什么（用户报的 bug）
     * > 有时点首页的 gal 会出现两种样式的资源页面（从会社进入的那种）
     *
     * 根因：这个 App 有两个详情页同时存在
     * - `game/{gid}` → 月幕详情页，资源用 [ResourceSection]（网盘分组 + 直链）
     * - `nm/{id}`    → NextMoe 详情页，资源用本组件（只有一个"月幕已收录"跳转块）
     *
     * 用户从首页点（走月幕路由）看到 A 样式，
     * 从会社页点（走 NextMoe 路由）看到 B 样式 —— 同一个作品两种资源界面。
     *
     * ## 为什么用自动跳转而不是把 ResourceSection 嵌进来
     * 嵌进来要给 NextMoe 页建一个完整的 `GameDetailViewModel`，
     * 那等于把月幕详情页整个搬过去（评分/系列/雷达都要重做一遍）。
     *
     * 自动跳转只多一次网络查询，但**让用户永远只看到一种资源界面** ——
     * 这是"两种样式"问题最小代价的解法。
     *
     * 用户看到的流程：
     * 会社页点作品 → NextMoe 详情（会社/元数据）→ 自动滑到月幕详情（资源完整）
     *
     * @param autoNavigate false 时保持旧行为（显示"已收录，点进去"），
     *   用于调试或将来切换
     */
    autoNavigate: Boolean = true,
    /**
     * 月幕查询结果的回调。null = 没查到，非 null = 查到了（正在/已经跳走）。
     *
     * ## 为什么需要
     * NextMoe 详情页现在挂了两个资源区块：本组件（月幕）+
     * `NextMoeResourceSection`（鲲galgame 直搜）。
     *
     * 如果月幕查到了，本组件会立刻跳走 —— 但下面那块的网络请求已经发出去了，
     * 白白浪费一次（还多一次第三方请求）。
     *
     * 有了这个回调，父级可以知道「月幕命中」，从而把鲲galgame 那块
     * 跳过渲染（或者至少不发起请求）。
     */
    onResolved: ((GameItem?) -> Unit)? = null,
) {
    var looking by remember(searchName) { mutableStateOf(false) }
    var tried by remember(searchName) { mutableStateOf(false) }
    var match by remember(searchName) { mutableStateOf<GameItem?>(null) }
    var notFound by remember(searchName) { mutableStateOf(false) }

    /**
     * 搜到了但**名字不完全相同**的候选（只是包含关系）。
     *
     * ## 为什么要单独区分这一档（问题 10b 的修复核心）
     * 用户报：
     * > 有些 gal 在首页显示的封面和标题跟点进去的资源页不一样
     * > 有些首页显示全年龄但是点进去却显示 R18，例如命运石之门
     *
     * 实测一例（2026-12）：
     * ```
     * NextMoe  id=63   STEINS;GATE 線形拘束のフェノグラム  content_rating=all_ages
     * 月幕搜「命运石之门」→ gid=11843 命运石之门             restricted=true
     * ```
     * NextMoe 那部是 PSP 上的**外传**（全年龄），月幕命中的是**正传**（有 R18 发行版）。
     *
     * 旧代码拿到第一个搜索结果就自动跳转 → 用户点的是外传，落到正传，
     * 于是封面变了、标题变了、分级也从全年龄变成 R18。
     * **两个引擎都没错，它们说的不是同一部作品。**
     *
     * ## 修法
     * 只有分数 ≥ [YmgalRepository.SCORE_SAME_NAME]（同名）才自动跳。
     * 弱匹配不跳，而是把候选**列出来让用户自己确认** ——
     * "月幕上可能是这几部，点你要的那一个"。
     * 那既解决了错跳，也不至于让用户完全没路走。
     */
    var weakMatches by remember(searchName) { mutableStateOf<List<GameItem>>(emptyList()) }

    // 进页面自动查一次 —— 这个查询很轻（一次精确搜索），
    // 而且结果决定这个区块长什么样，所以不该等用户点。
    LaunchedEffect(searchName, fallbackName) {
        if (searchName.isBlank()) return@LaunchedEffect
        looking = true
        runCatching {
            // 先按中文名搜，没有把握时再按原名搜
            var scored = YmgalRepository.searchExactScored(searchName)
            val strong = scored.filter { it.second >= YmgalRepository.SCORE_SAME_NAME }
            if (strong.isNotEmpty()) {
                // 有同名结果：直接认
                strong to scored
            } else {
                if (!fallbackName.isNullOrBlank() && fallbackName != searchName) {
                    val scored2 = YmgalRepository.searchExactScored(fallbackName)
                    val strong2 = scored2.filter { it.second >= YmgalRepository.SCORE_SAME_NAME }
                    if (strong2.isNotEmpty()) strong2 to (scored + scored2)
                    else emptyList<Pair<GameItem, Int>>() to (scored + scored2)
                } else {
                    emptyList<Pair<GameItem, Int>>() to scored
                }
            }
        }.onSuccess { (strong, all) ->
            val best = strong.firstOrNull()?.first
            match = best
            // 没同名结果，但有包含关系的候选 → 列出来让用户挑
            weakMatches = if (best == null) {
                all.map { it.first }.distinctBy { it.gameId }.take(4)
            } else {
                emptyList()
            }
            notFound = best == null && weakMatches.isEmpty()
            onResolved?.invoke(best)
        }.onFailure {
            notFound = true
            onResolved?.invoke(null)
        }
        looking = false
        tried = true
    }

    // 找到就立刻跳 —— 用户永远只看到月幕那一种资源界面
    LaunchedEffect(match, autoNavigate) {
        if (autoNavigate) {
            match?.let { onOpenYmgalGame(it) }
        }
    }

    // 自动跳转模式下，跳之前显示一个短暂的加载态
    // （通常只闪一下，因为本地缓存命中时很快）
    if (autoNavigate && (looking || match != null)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = Sp.section),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InlineLoading(size = 16.dp)
                Spacer(Modifier.width(Sp.snug))
                Text(
                    "正在打开资源页…",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        return
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "游戏资源",
                style = AppText.section,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (looking) InlineLoading(size = 16.dp)
        }

        Spacer(Modifier.height(Sp.item))

        when {
            // ---- 查到了：一跳即达 ----
            match != null -> {
                val g = match!!
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter)
                        .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 14.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .springClickable(pressScale = 0.98f) { onOpenYmgalGame(g) }
                        .padding(horizontal = Sp.item, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "月幕已收录这部作品",
                            style = AppText.rowTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            buildString {
                                append("点进去看下载 / 评分 / 系列")
                                g.orgName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                            },
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(Sp.snug))
                    Icon(
                        Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // ---- 没同名命中，但有包含关系的候选 ----
            //
            // 不自动跳（那正是"封面标题不一致"的根因），
            // 而是列出来让用户自己认：「月幕上有这几部，你可能要的是其中一部」。
            tried && match == null && weakMatches.isNotEmpty() -> {
                Column(Modifier.padding(horizontal = Sp.gutter)) {
                    Text(
                        "月幕上找到这几部相近的作品，点你要的那一部",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Sp.base))
                    weakMatches.forEach { g ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = Sp.snug)
                                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 12.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .springClickable(pressScale = 0.98f) { onOpenYmgalGame(g) }
                                .padding(horizontal = Sp.item, vertical = Sp.base),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 封面：让用户一眼认出是哪一部 ——
                            // 名字相近的作品（正传/外传）只能靠封面区分
                            coil.compose.AsyncImage(
                                model = g.coverUrl,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 34.dp, height = 46.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)),
                            )
                            Spacer(Modifier.width(Sp.item))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    g.displayName,
                                    style = AppText.rowTitle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    buildString {
                                        g.releaseYear?.let { append(it) }
                                        g.orgName?.takeIf { it.isNotBlank() }?.let {
                                            if (isNotEmpty()) append(" · ")
                                            append(it)
                                        }
                                    },
                                    style = AppText.metaTiny,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(Sp.snug))
                            Icon(
                                Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(Sp.snug))
                    Text(
                        // 说清为什么没有直接跳过去 —— 否则用户会以为是应用不够聪明
                        "名字只是相近，可能不是同一部作品（正传 / 外传 / FD），所以没有直接跳转。",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            // ---- 没查到 ----
            tried && notFound -> {
                Column(Modifier.padding(horizontal = Sp.gutter)) {
                    Text(
                        "月幕还没收录这部作品，所以暂时没有下载",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        // 说明原因，避免用户以为是 bug
                        "资源在鲲galgame 上，跟着月幕的条目走。NextMoe 有这部但月幕没有时，就会出现这种情况。",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            // ---- 查询中 ----
            looking -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "正在月幕查这部作品…",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}
