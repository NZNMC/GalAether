package com.galstruo.app.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.SpoilerGate
import com.galstruo.app.data.library.SpoilerText
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.LocalSpoilerGate
import com.galstruo.app.ui.components.SectionGap
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 简介 + 制作人员 + 官网链接 + 同会社作品。
 *
 * ## 剧透闸门在这里真正生效
 * 安全模式下简介只显示前 ~120 字并停在句末,后面一条「展开(含剧透)」按钮。
 * 这不是设置项藏起来就完事 —— 它必须在**读到正文的地方**出现,
 * 否则用户根本不知道自己在读被截断的东西。
 *
 * 角色信息(声优/主角配角)也受同一闸门控制:安全模式下不展开次要角色。
 */
@Composable
fun InfoSection(
    detail: GameDetail,
    orgName: String?,
    orgGames: List<GameItem>,
    onOpenGame: (GameItem) -> Unit,
) {
    val context = LocalContext.current
    val gate = LocalSpoilerGate.current
    var expanded by rememberSaveable(detail.gid) { mutableStateOf(false) }
    var staffExpanded by rememberSaveable(detail.gid) { mutableStateOf(false) }

    val intro = detail.introduction.orEmpty()
    val (shownText, truncated) = remember(intro, gate, expanded) {
        if (expanded || gate == SpoilerGate.FULL) intro to false
        else SpoilerText.truncate(intro, gate)
    }

    Column(Modifier.fillMaxWidth()) {
        // ---- 简介 ----
        SectionHeader("简介")
        Spacer(Modifier.height(Sp.base))
        if (intro.isBlank()) {
            Text(
                "这部作品还没有简介",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
        } else {
            Text(
                shownText,
                style = AppText.body,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
            if (truncated) {
                Spacer(Modifier.height(Sp.base))
                Row(
                    Modifier.padding(horizontal = Sp.gutter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { expanded = true }) {
                        Text("展开全文", style = AppText.chip)
                    }
                    Spacer(Modifier.width(Sp.base))
                    Text(
                        "安全模式已截断,避免剧透 · 可在设置里调整",
                        style = AppText.statLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ---- 制作人员 ----
        val staff = detail.staffByJob()
        if (staff.isNotEmpty()) {
            Spacer(Modifier.height(Sp.section))
            SectionHeader("制作人员") {
                Text(
                    if (staffExpanded) "收起" else "展开",
                    style = AppText.chip,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable { staffExpanded = !staffExpanded }
                        .padding(horizontal = Sp.base, vertical = Sp.tight),
                )
            }
            Spacer(Modifier.height(Sp.base))
            val jobs = if (staffExpanded) staff else staff.entries.take(3).associate { it.key to it.value }
            Column(Modifier.padding(horizontal = Sp.gutter)) {
                jobs.forEach { (job, names) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = Sp.tight),
                    ) {
                        Text(
                            job,
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(64.dp),
                        )
                        Text(
                            names.joinToString("、"),
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // ---- 官网 / 商店链接 ----
        val websites = detail.website.orEmpty().filter { !it.link.isNullOrBlank() }
        if (websites.isNotEmpty()) {
            Spacer(Modifier.height(Sp.section))
            SectionHeader("相关链接")
            Spacer(Modifier.height(Sp.base))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.base),
            ) {
                websites.forEach { w ->
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(w.link)))
                        }
                    }) {
                        Text(w.title ?: "链接", style = AppText.chip)
                    }
                }
            }
        }

        // ---- 同会社作品 ----
        if (orgGames.isNotEmpty()) {
            Spacer(Modifier.height(Sp.section))
            SectionHeader("同会社作品") {
                orgName?.let {
                    Text(
                        it,
                        style = AppText.statLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(Sp.base))
            LazyRow(
                contentPadding = PaddingValues(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.item),
            ) {
                items(orgGames, key = { it.gameId }) { game ->
                    Column(
                        Modifier
                            .width(96.dp)
                            .clickable { onOpenGame(game) },
                    ) {
                        coil.compose.AsyncImage(
                            model = game.coverUrl,
                            contentDescription = game.displayName,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(128.dp)
                                .androidxClip(),
                        )
                        Spacer(Modifier.height(Sp.snug))
                        Text(
                            game.displayName,
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.height(32.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Sp.section))
    }
}

/** 海报圆角裁剪(避免长链 import) */
private fun Modifier.androidxClip(): Modifier = this.clip(Radius.posterShape)