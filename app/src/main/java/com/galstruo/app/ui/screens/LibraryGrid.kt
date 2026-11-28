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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 游戏库的 2 列网格（封面墙）。
 *
 * ## 为什么是网格而不是列表
 * 游戏库的内容是**封面**。列表行里封面只有 42×56dp，
 * 一屏能看到 8 部但认不出是哪部（封面太小）。
 *
 * 网格里封面是 3:4 的大图，一屏 6 部，但每部都一眼认得出来。
 * 游戏库的使用场景是"我要找我玩过的那个"，认封面比读标题快得多。
 *
 * ## 进度条压在封面底边
 * 不占额外高度。列表行里进度是单独一行文字，网格里没这个空间，
 * 压在封面上反而是最自然的处理 —— 就像视频 App 的封面进度。
 */
@Composable
fun LibraryGrid(
    entries: List<LibraryEntry>,
    onOpen: (LibraryEntry) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /** 头条（标题块），跨两列 */
    header: (@Composable () -> Unit)? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (header != null) {
            item(
                span = { GridItemSpan(maxLineSpan) },
                key = "grid_header",
            ) { header() }
        }

        items(entries, key = { it.gid }) { entry ->
            LibraryGridCell(
                entry = entry,
                onClick = { onOpen(entry) },
            )
        }
    }
}

/** 网格里的一格 */
@Composable
private fun LibraryGridCell(
    entry: LibraryEntry,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .springClickable(pressScale = 0.965f, onClick = onClick)
    ) {
        // ---- 封面 ----
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            AsyncImage(
                model = entry.coverUrl,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            // ---- 底部渐变，保证进度条在浅色封面上也看得见 ----
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.55f),
                        )
                    )
            )

            // ---- 状态标签（左上角）----
            val status = entry.status
            if (status != PlayStatus.NONE) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when (status) {
                                PlayStatus.DONE -> Color(0xFF3A6449).copy(alpha = 0.92f)
                                PlayStatus.PLAYING -> Color(0xFF3A4D8F).copy(alpha = 0.92f)
                                else -> Color.White.copy(alpha = 0.9f)
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        PlayStatus.label(status),
                        style = AppText.metaTiny,
                        color = if (status == PlayStatus.DONE || status == PlayStatus.PLAYING) {
                            Color.White
                        } else {
                            Color(0xFF2A3A6B)
                        },
                    )
                }
            }

            // ---- 播放进度（底边细条）----
            val total = entry.playtimeMinutes
            if (total > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.28f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(
                                // 有通关时长就按比例；没有就按状态给个大致值
                                fraction = when (status) {
                                    PlayStatus.DONE -> 1f
                                    PlayStatus.PLAYING -> 0.45f
                                    else -> 0.12f
                                }
                            )
                            .fillMaxSize()
                            .background(Color.White)
                    )
                }
            }
        }

        // ---- 标题 ----
        Spacer(Modifier.height(6.dp))
        Text(
            entry.name,
            style = AppText.meta,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // ---- 时长 ----
        Text(
            buildString {
                if (entry.playtimeMinutes > 0) {
                    val h = entry.playtimeMinutes / 60
                    val m = entry.playtimeMinutes % 60
                    if (h > 0) append("${h}h")
                    if (m > 0) append("${m}m")
                    append(" · ")
                }
                append(entry.orgName?.takeIf { it.isNotBlank() } ?: "未知会社")
            },
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
