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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.home.NextMoeChannels
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 会社作品页。
 *
 * ## 为什么需要这个页面
 * 用户报的 bug：
 * > 点进会社卡片后不出游戏，没有任何 gal
 *
 * 之前会社卡的 `onClick` 是 `onOpen(house.localWorks.first())` ——
 * 直接打开"该社的第一部作品"。用户以为自己会看到这个会社的作品列表，
 * 结果跳进了一个具体游戏的详情页，感觉就是"没反应"。
 *
 * 现在：点会社卡 → 进入这个页面 → 列出该社全部作品。
 *
 * ## 数据从哪来
 * 两条路：
 * 1. **当前已加载的作品里该社的部分**（即时可用，不用等网络）
 * 2. **`/v2/catalog/works?company_id=`** 拿完整列表（需要会社 id）
 *
 * 先用 1 立刻显示，同时用 2 补全 —— 这样点进来不会白屏。
 */
@Composable
fun HouseDetailScreen(
    houseName: String,
    pool: List<NextMoeWork>,
    onBack: () -> Unit,
    onOpenWork: (NextMoeWork) -> Unit,
) {
    // ---- 先用本地已有数据显示 ----
    val local = remember(pool, houseName) {
        pool.filter { it.companyName == houseName }
    }

    // ---- 再尝试从接口拉完整列表 ----
    var remote by remember(houseName) { mutableStateOf<List<NextMoeWork>?>(null) }
    var loading by remember(houseName) { mutableStateOf(false) }

    val companyId = remember(local) {
        local.firstNotNullOfOrNull { it.companyId }
    }
    val logoUrl = remember(local) {
        local.firstNotNullOfOrNull { it.companyLogoUrl }
    }
    val totalCount = remember(local) {
        local.maxOfOrNull { it.companyWorkCount } ?: 0
    }

    LaunchedEffect(houseName, companyId) {
        if (companyId.isNullOrBlank()) return@LaunchedEffect
        loading = true
        remote = runCatching {
            // byCompany 返回 WorkPage（含分页游标），这里只要 items
            NextMoeRepository.byCompany(companyId, nsfw = true, limit = 60).items
        }.getOrNull()
        loading = false
    }

    // 合并：远端优先（更全），去重后按发售日倒序
    val works = remember(local, remote) {
        (remote ?: emptyList())
            .plus(local)
            .distinctBy { it.id }
            .sortedByDescending { it.releaseDate.orEmpty() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            item(key = "title") {
                ScrollTitle(
                    title = houseName,
                    subtitle = when {
                        totalCount > 0 -> "共 $totalCount 部作品"
                        works.isNotEmpty() -> "${works.size} 部"
                        else -> null
                    },
                    onBack = onBack,
                )
            }

            // ---- 会社信息头 ----
            item(key = "header") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.wide, vertical = Sp.item),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!logoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = houseName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(9.dp),
                            )
                        } else {
                            Text(
                                houseName.take(1),
                                style = AppText.pageTitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(Sp.base))
                    Column(Modifier.weight(1f)) {
                        Text(
                            houseName,
                            style = AppText.section,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (loading) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "正在加载完整列表…",
                                style = AppText.metaTiny,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }

            when {
                works.isEmpty() && loading -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) { PlayLoadingIndicator() }
                }

                works.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = androidx.compose.material.icons.Icons.Rounded.Search,
                        title = "没有找到这个会社的作品",
                        subtitle = "NextMoe 上可能还没收录，或者会社名有变体",
                    )
                }

                else -> items(works, key = { it.id }) { work ->
                    HouseWorkRow(
                        work = work,
                        onClick = { onOpenWork(work) },
                    )
                }
            }
        }
    }
}

/** 会社页里的一部作品 */
@Composable
private fun HouseWorkRow(
    work: NextMoeWork,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .springClickable(pressScale = 0.975f, onClick = onClick)
            .padding(horizontal = Sp.wide, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = work.thumbUrl,
            contentDescription = work.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(48.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.width(Sp.base))
        Column(Modifier.weight(1f)) {
            Text(
                work.displayName,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                buildString {
                    work.releaseDate?.take(4)?.let { append("$it · ") }
                    append(if (work.isAdult) "限制级" else "全年龄")
                    if (!work.localizedName.isNullOrBlank()) append(" · 有中文名")
                },
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
