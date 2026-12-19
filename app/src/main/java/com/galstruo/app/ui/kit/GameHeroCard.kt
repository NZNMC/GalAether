package com.galstruo.app.ui.kit

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galstruo.app.ui.theme.AppText
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.theme.Radius

@Composable
fun GameHeroCard(game: GameItem, width: Dp, duration: String, tag: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val url = game.coverUrl
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(context, url) {
        ImageRequest.Builder(context).data(url).allowHardware(false).size(960).build()
    }
    var extracted by remember(url) { mutableStateOf<Color?>(null) }
    val source = extracted ?: colors.primary
    val tint = if (source.luminance() > 0.18f) lerp(source, Color.Black, 0.52f) else source
    val title = game.chineseName?.takeIf { it.isNotBlank() } ?: game.displayName
    val original = game.name?.takeIf { it.isNotBlank() } ?: game.displayName
    Column(Modifier.width(width).springClickable(pressScale = 0.985f, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.92f).clip(Radius.continuous(18.dp))
            .background(colors.primaryContainer)) {
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(), onSuccess = {
                    val image = (it.result.drawable as? BitmapDrawable)?.bitmap
                    if (image != null) extracted = CoverColor.cached(url, image, colors.primary)
                })
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0.27f to Color.Transparent, 0.55f to tint.copy(alpha = 0.24f),
                0.82f to tint.copy(alpha = 0.94f), 1f to tint)))
            Text(title, Modifier.align(Alignment.BottomStart).padding(horizontal = 15.dp, vertical = 12.dp),
                color = Color.White, style = AppText.rowTitle.copy(fontSize = 18.sp, lineHeight = 23.sp), fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (game.restricted) {
                Text("R18", Modifier.align(Alignment.TopEnd).padding(10.dp)
                    .background(colors.error, Radius.continuous(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall, color = colors.onError)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(Radius.continuous(13.dp)).background(colors.primaryContainer))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(original, style = AppText.rowTitle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val meta = listOfNotNull(game.orgName, duration.takeIf { it.isNotBlank() } ?: game.releaseDate, tag)
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, Modifier.weight(1f, fill = false),
                        style = AppText.metaTiny, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    game.scoreValue?.let { score ->
                        Row(Modifier.background(colors.surfaceContainerHigh, Radius.continuous(9.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(score.toString(), style = MaterialTheme.typography.labelSmall)
                            Icon(Icons.Rounded.Star, null, Modifier.size(12.dp), tint = colors.primary)
                        }
                    }
                }
            }
            Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 17.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 36.dp)) { Text("查看", style = AppText.meta, maxLines = 1) }
        }
    }
}
