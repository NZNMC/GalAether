package com.galstruo.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.ui.theme.Radius
import java.time.Instant
import java.time.Year
import java.time.ZoneId

@Composable
internal fun MemoryGallery(library: List<LibraryEntry>) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val grouped = remember(library) {
        library.filter { it.finishedAt > 0 }.sortedByDescending { it.finishedAt }
            .groupBy { Instant.ofEpochMilli(it.finishedAt).atZone(ZoneId.systemDefault()).year }
    }
    val years = grouped.keys.toList()
    var year by rememberSaveable { mutableIntStateOf(years.firstOrNull() ?: Year.now().value) }
    val actual = year.takeIf { it in years } ?: years.firstOrNull()
    val entries = actual?.let(grouped::get).orEmpty()
    if (entries.isEmpty()) return
    val favorite = entries.filter { it.rating > 0 }.maxByOrNull { it.rating }
    val studio = entries.mapNotNull { it.orgName?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount()
        .maxByOrNull { it.value }?.takeIf { it.value > 1 }
    val summary = listOfNotNull("$actual 年首次通关 ${entries.size} 部作品",
        favorite?.let { "年度最高分 · ${it.name}  ${it.rating}/10" },
        studio?.let { "最常遇见 · ${it.key}  ${it.value} 部" }).joinToString("\n")
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp),verticalAlignment = Alignment.CenterVertically) {
            Text("通关博物馆",Modifier.weight(1f),style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    "我的 GalAether 年鉴\n$summary\n" + entries.take(12).joinToString(" · ") { it.name })
                context.startActivity(Intent.createChooser(send,"分享通关年鉴"))
            }) { Icon(Icons.Rounded.Share,"分享通关年鉴") }
        }
        if (years.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(years) { y -> FilterChip(selected = y == actual,onClick = { year = y },label = { Text(y.toString()) }) }
        }
        Text(summary,Modifier.padding(horizontal=18.dp,vertical=8.dp),style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp),contentPadding = PaddingValues(horizontal = 18.dp)) {
            items(entries,key = { it.gid }) { game ->
                Column(Modifier.width(100.dp),verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(137.dp).clip(Radius.continuous(18.dp)).background(colors.primaryContainer),
                        contentAlignment = Alignment.Center) {
                        if (game.coverUrl.isNullOrBlank()) Text(game.name.take(2),style = MaterialTheme.typography.headlineSmall,
                            color=colors.onPrimaryContainer)
                        else AsyncImage(game.coverUrl,null, Modifier.fillMaxSize(), contentScale=ContentScale.Crop)
                    }
                    Text(game.name, maxLines = 1, overflow = TextOverflow.Ellipsis,style = MaterialTheme.typography.labelLarge)
                    val date = Instant.ofEpochMilli(game.finishedAt).atZone(ZoneId.systemDefault())
                    Text("${date.monthValue} 月 ${date.dayOfMonth} 日",style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }
        }
    }
}