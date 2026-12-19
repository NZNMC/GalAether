package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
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
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 会社作品页。
 *
 * ## 修了什么（用户报的 bug）
 * > 会社页面随便点进一个会社显示没有找到这个会社的作品
 *
 * ## 之前为什么必然失败
 * 旧实现靠"已加载作品里 `companyName == houseName` 过滤"。
 * 但通往这个页面只有一条路：首页/发现页的会社卡，而那里传的是**会社名**。
 *
 * 三个断点：
 * 1. 名字里可能有变体（`Key` vs `key`、简繁、空格），字符串比较一定漏
 * 2. 首页只加载了 240 部作品，绝大多数会社根本不在里面
 * 3. `byCompany` 需要 `companyId`，而旧代码拿着名字找不到 id，直接跳过请求
 *
 * ## 现在怎么修
 * 路由改成传 **`companyId`**（会社名录里给的真实 id），
 * 直接调 `GET /v2/catalog/works?company_id=<id>` 拿完整列表。
 * 名字只用来显示标题，不参与任何匹配。
 */
@Composable
fun HouseDetailScreen(
    companyId: String,
    houseName: String,
    onBack: () -> Unit,
    onOpenWork: (NextMoeWork) -> Unit,
) {
    var works by remember(companyId) { mutableStateOf<List<NextMoeWork>>(emptyList()) }
    var loading by remember(companyId) { mutableStateOf(true) }
    var error by remember(companyId) { mutableStateOf<String?>(null) }

    LaunchedEffect(companyId) {
        if (companyId.isBlank()) {
            error = "会社 id 缺失，无法查询作品"
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching {
            // 拉两页（每页 100），galgame 会社很少有超过 200 部作品的
            val first = NextMoeRepository.byCompany(companyId, nsfw = true, limit = 100)
            val all = first.items.toMutableList()
            if (!first.nextCursor.isNullOrBlank()) {
                runCatching {
                    NextMoeRepository.byCompanyPage(
                        companyId = companyId,
                        nsfw = true,
                        limit = 100,
                        cursor = first.nextCursor,
                    )
                }.getOrNull()?.let { all += it.items }
            }
            all.distinctBy { it.id }
                // 按发售日倒序：新作在前，符合"看这个会社最近出了什么"的意图
                .sortedByDescending { it.releaseDate.orEmpty() }
        }.onSuccess {
            works = it
            if (it.isEmpty()) error = "NextMoe 上这个会社还没有收录作品"
        }.onFailure {
            error = it.message ?: "加载失败"
        }
        loading = false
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
                bottom = com.galstruo.app.ui.components.contentBottomInset(),
            ),
        ) {
            item(key = "title") {
                ScrollTitle(
                    title = houseName.ifBlank { "会社作品" },
                    subtitle = when {
                        works.isNotEmpty() -> "${works.size} 部作品"
                        loading -> "加载中…"
                        else -> null
                    },
                    onBack = onBack,
                )
            }

            when {
                loading && works.isEmpty() -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            size = 52.dp,
                        )
                    }
                }

                works.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = androidx.compose.material.icons.Icons.Rounded.Search,
                        title = error ?: "没有找到作品",
                        subtitle = "会社 id：$companyId",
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
) = com.galstruo.app.ui.SizedPart("作品列表") {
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
                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 8.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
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
                    work.localizedName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                },
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
