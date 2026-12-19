package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.kit.springClickable
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun MonthSelector(month: YearMonth, select: (YearMonth) -> Unit) = com.galstruo.app.ui.SizedPart("月份选择") {
    var year by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { select(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上个月")
        }
        TextButton(onClick = { year = month.year }) {
            Text(month.year.toString() + " 年 " + month.monthValue + " 月")
            Icon(Icons.Rounded.ArrowDropDown, "选择年月")
        }
        IconButton(onClick = { select(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下个月")
        }
        Spacer(Modifier.weight(1f))
        if (month != YearMonth.now()) TextButton(onClick = { select(YearMonth.now()) }) { Text("本月") }
    }
    year?.let { y ->
        AlertDialog(
            onDismissRequest = { year = null },
            title = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { year = y - 1 }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上一年") }
                    Text("$y 年")
                    IconButton(onClick = { year = y + 1 }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下一年") }
                }
            },
            text = {
                Column {
                    (1..12).chunked(3).forEach { row ->
                        Row {
                            row.forEach { m ->
                                val target = YearMonth.of(y, m)
                                TextButton(onClick = { select(target); year = null }, modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = if (target == month) MaterialTheme.colorScheme.primaryContainer
                                            else androidx.compose.ui.graphics.Color.Transparent)) { Text("$m 月") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { select(YearMonth.now()); year = null }) { Text("回到本月") } },
            dismissButton = { TextButton(onClick = { year = null }) { Text("取消") } },
        )
    }
}

internal data class DatedRelease(
    val date: LocalDate,
    val title: String,
    val cover: String?,
    val studio: String?,
    val game: GameItem? = null,
    val work: NextMoeWork? = null,
)

internal fun datedReleases(
    month: YearMonth,
    games: List<GameItem>,
    works: List<NextMoeWork>,
    original: Boolean,
): List<DatedRelease> {
    fun dateOf(raw: String?): LocalDate? {
        if (raw == null || !raw.startsWith(month.toString())) return null
        return runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()?.takeIf { YearMonth.from(it) == month }
    }
    val rows = games.mapNotNull { game ->
        val date = dateOf(game.releaseDate) ?: return@mapNotNull null
        val title = if (original) game.name?.takeIf { it.isNotBlank() } ?: game.displayName else game.displayName
        DatedRelease(date, title, game.coverUrl, game.orgName, game = game)
    }
    val names = rows.flatMap { row ->
        listOfNotNull(row.title, row.game?.name, row.game?.chineseName).map { row.date to it.trim().lowercase() }
    }.toSet()
    val extra = works.mapNotNull { work ->
        val date = dateOf(work.releaseDate) ?: return@mapNotNull null
        if (listOf(work.displayName, work.title).any { (date to it.trim().lowercase()) in names }) return@mapNotNull null
        DatedRelease(date, if (original) work.displayName else work.title, work.thumbUrl, work.companyName, work = work)
    }
    return (rows + extra).distinctBy { it.date to it.title.trim().lowercase() }
        .sortedWith(compareByDescending<DatedRelease> { it.date }.thenBy { it.title })
}

internal fun LazyListScope.timelineMonth(
    month: YearMonth, games: List<GameItem>?, works: List<NextMoeWork>, completed: Boolean, original: Boolean,
    open: (GameItem) -> Unit, openWork: (NextMoeWork) -> Unit, retry: () -> Unit,
) {
    val releases = datedReleases(month, games.orEmpty(), works, original)
    item(key = "month_$month") {
        if (releases.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(month.year.toString() + " 年 " + month.monthValue + " 月", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(releases.size.toString() + " 部",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        when {
            !completed -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            games == null -> TextButton(onClick = retry, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(if (releases.isEmpty()) "$month · 重新加载" else "更新失败 · 重试")
            }
            releases.isEmpty() -> Text("$month · 暂无发售记录",
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
    items(releases, key = { "release_" + it.date + "_" + it.title }) { release ->
        ReleaseLine(release, release === releases.first()) {
            release.game?.let(open) ?: release.work?.let(openWork)
        }
    }
}

@Composable
private fun ReleaseLine(entry: DatedRelease, first: Boolean, click: () -> Unit) = com.galstruo.app.ui.SizedPart("时间线") {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().springClickable(pressScale = 0.98f, onClick = click)
            .padding(horizontal = 18.dp)
            .drawBehind {
                val x = 39.dp.toPx()
                drawLine(colors.primary.copy(alpha = 0.27f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawCircle(colors.primary, if (first) 4.dp.toPx() else 2.5.dp.toPx(), Offset(x, size.height / 2))
            }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (first) entry.date.monthValue.toString() + "月" else "", modifier = Modifier.width(51.dp),
            style = MaterialTheme.typography.labelMedium, color = colors.primary)
        AsyncImage(entry.cover, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(34.dp, 45.dp).clip(com.galstruo.app.ui.theme.Radius.continuous(7.dp)).background(colors.primaryContainer))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(entry.date.dayOfMonth.toString() + " 日", entry.studio).joinToString("  ·  "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
