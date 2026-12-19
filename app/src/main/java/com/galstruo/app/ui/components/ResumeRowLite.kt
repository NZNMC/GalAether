package com.galstruo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 「继续游玩」的单行。
 *
 * ## 与 [com.galstruo.app.ui.kit.GameItemRow] 的区别
 * 那个是**推荐位**，需要简介和标签来帮用户判断"要不要玩"。
 * 这个是**已玩列表**，用户已经知道这是什么了 —— 他需要的是
 * 「我玩到哪了 / 多久没动了」，所以元信息换成状态 · 路线 · 时长 · 停滞天数。
 *
 * ## 停滞天数只陈述事实，不催促
 * 显示「2 天前」而不是「已经 2 天没玩了！」，也不用红色。
 * 库是给人放松的地方，不是待办清单。
 */
@Composable
fun ResumeRowLite(
    entry: LibraryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = com.galstruo.app.ui.SizedPart("继续游玩") {
    // 停滞天数：0 = 今天玩过，-1 = 没有记录
    val staleDays = if (entry.lastPlayedAt > 0) {
        ((System.currentTimeMillis() - entry.lastPlayedAt) / 86_400_000L).toInt()
    } else {
        -1
    }

    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Sp.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entry.coverUrl,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(Sp.rowCoverWidth)
                .height(Sp.rowCoverHeight)
                .clip(Radius.thumbShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                buildResumeMeta(entry, staleDays),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 状态点：在玩 = 主色，搁置 = 灰
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (entry.status == PlayStatus.PLAYING) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
        )
    }
}

/** 状态 · 路线 · 时长 · 停滞天数，用 · 连接 */
private fun buildResumeMeta(entry: LibraryEntry, staleDays: Int): String {
    val parts = mutableListOf<String>()

    parts.add(PlayStatus.label(entry.status))

    if (entry.route.isNotBlank()) parts.add(entry.route)

    if (entry.playtimeMinutes > 0) {
        parts.add(
            if (entry.playtimeMinutes < 60) "${entry.playtimeMinutes}m"
            else "%.1fh".format(entry.playtimeMinutes / 60.0)
        )
    }

    when {
        staleDays == 0 -> parts.add("今天")
        staleDays > 0 -> parts.add("$staleDays 天前")
        // staleDays == -1（没有记录）就不显示时间，不编造
    }

    return parts.joinToString(" · ")
}
