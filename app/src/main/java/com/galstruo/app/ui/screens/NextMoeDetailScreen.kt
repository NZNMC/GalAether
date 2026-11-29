package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.nextmoe.NextMoeApi
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.WorkDetail
import com.galstruo.app.ui.components.OverlayTopBarWithBack
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * NextMoe 作品详情页。
 *
 * ## 为什么不复用 GameDetailScreen
 * 两个数据源的详情结构差别太大：
 * - 月幕：单一来源，有完整简介、角色、staff
 * - NextMoe：六源对齐，有**正典标签**、**多源评分**（各自刻度）、banner、发行版本
 *
 * 硬塞进一个页面会变成一堆 `if (source == ...)`。分开更干净。
 *
 * ## 这个页面现在做了什么
 * 1. **banner 大图**打头 —— 它比竖版封面更能"一眼认出这是什么游戏"
 * 2. **标签** —— 这是 NextMoe 最有价值的部分，直接告诉你这是什么类型
 * 3. **多源评分并列** —— 分开展示，不归一化
 * 4. **发售版本** —— 平台 / 语言 / 日期
 *
 * 简介这块要说明：列表接口不返回简介，详情接口的 `intro` 字段在部分作品上
 * 也是空的（六源对齐不等于每个字段都有）。空的时候如实不显示，不编造。
 */
@Composable
fun NextMoeDetailScreen(
    workId: String,
    onBack: () -> Unit,
) {
    var detail by remember(workId) { mutableStateOf<WorkDetail?>(null) }
    var loading by remember(workId) { mutableStateOf(true) }
    var error by remember(workId) { mutableStateOf<String?>(null) }

    LaunchedEffect(workId) {
        loading = true
        error = null
        val r = runCatching { NextMoeRepository.detail(workId) }
        detail = r.getOrNull()
        error = r.exceptionOrNull()?.message
        loading = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navBarTotalHeight),
        ) {
            item(key = "bar") {
                OverlayTopBarWithBack(
                    title = detail?.work?.title ?: "作品详情",
                    onBack = onBack,
                )
            }

            when {
                loading -> item(key = "loading") {
                    Box(
                        // 整屏居中 —— 用户要求加载动画在屏幕最中央。
                        // 之前只给 180dp 高，动画落在偏上位置，像"这里有个洞"
                        Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            message = "正在加载作品详情…",
                            size = 52.dp,
                        )
                    }
                }

                detail == null -> item(key = "error") {
                    Text(
                        error ?: "加载失败",
                        style = AppText.body,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(Sp.gutter),
                    )
                }

                else -> {
                    val d = detail!!

                    // ---- banner 大图 ----
                    val hero = d.work.heroUrl
                    if (!hero.isNullOrBlank()) {
                        item(key = "hero") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Sp.gutter)
                                    .height(172.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            ) {
                                AsyncImage(
                                    model = hero,
                                    contentDescription = d.work.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    // ---- 标题区 ----
                    item(key = "title") {
                        Column(Modifier.padding(horizontal = Sp.gutter, vertical = Sp.item)) {
                            Text(
                                d.work.title,
                                style = AppText.pageTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            // 原名（和显示名不同才显示，避免重复）
                            if (d.work.displayName != d.work.title) {
                                Spacer(Modifier.height(Sp.tight))
                                Text(
                                    d.work.displayName,
                                    style = AppText.meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(Sp.base))
                            Text(
                                buildMetaLine(d),
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // ---- 标签 ----
                    if (d.tags.isNotEmpty()) {
                        item(key = "tags") {
                            Column(Modifier.padding(horizontal = Sp.gutter)) {
                                SectionLabel("标签")
                                Spacer(Modifier.height(Sp.base))
                                FlowRowSimple(d.tags.map { it.name })
                            }
                        }
                    }

                    // ---- 多源评分 ----
                    if (d.ratings.isNotEmpty()) {
                        item(key = "ratings") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("评分（各源刻度不同，分开看）")
                                Spacer(Modifier.height(Sp.base))
                                d.ratings.forEach { r ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            r.source,
                                            style = AppText.meta,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(110.dp),
                                        )
                                        Text(
                                            r.score?.let { fmtScore(it) } ?: "—",
                                            style = AppText.rowTitle,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        r.count?.let {
                                            Spacer(Modifier.width(Sp.snug))
                                            Text(
                                                "($it 人)",
                                                style = AppText.metaTiny,
                                                color = MaterialTheme.colorScheme.outline,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---- 发行版本 ----
                    if (d.releases.isNotEmpty()) {
                        item(key = "releases") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("发行版本")
                                Spacer(Modifier.height(Sp.base))
                                d.releases.take(8).forEach { rel ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            rel.releaseDate ?: "—",
                                            style = AppText.metaTiny,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(88.dp),
                                        )
                                        Text(
                                            listOfNotNull(rel.platform, rel.language)
                                                .joinToString(" · ")
                                                .ifBlank { "—" },
                                            style = AppText.meta,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ---- 简介 ----
                    if (!d.intro.isNullOrBlank()) {
                        item(key = "intro") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("简介")
                                Spacer(Modifier.height(Sp.base))
                                Text(
                                    d.intro,
                                    style = AppText.body,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    item(key = "footer") {
                        Spacer(Modifier.height(Sp.chunk))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = AppText.section,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * 简易流式布局。
 *
 * 用 `Column` + 手动分行而不是官方 `FlowRow`（它是 experimental，
 * 在不同 Compose 版本间 API 会变）。这里只需要"能换行"这一件事。
 */
@Composable
private fun FlowRowSimple(items: List<String>) {
    // 每行最多 4 个，按序号分组。简单但对标签这种短文本足够。
    val rows = remember(items) { items.chunked(4) }
    Column(verticalArrangement = Arrangement.spacedBy(Sp.snug)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.snug)) {
                row.forEach { tag ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            tag,
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 一行元信息：发售日 · 会社 · 尺度 */
private fun buildMetaLine(d: WorkDetail): String {
    val parts = mutableListOf<String>()
    d.work.releaseDate?.let { parts.add(it) }
    d.work.companyName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    parts.add(
        when (d.work.contentRating) {
            "r18" -> "R18"
            "sensitive" -> "敏感内容"
            else -> "全年龄"
        }
    )
    return parts.joinToString(" · ")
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
