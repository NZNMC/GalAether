package com.galstruo.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryScanner
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 搜索弹层的几种状态 */
private sealed interface RekeyState {
    object Idle : RekeyState
    object Loading : RekeyState
    object Empty : RekeyState
    class Failed(val message: String) : RekeyState
    class Results(val items: List<GameItem>) : RekeyState
}

/**
 * 「改成正确的游戏」弹层。
 *
 * ## 解决什么问题
 * 扫描 / 下载时自动认游戏，偶尔会认错（或者月幕上没认出来，变成「未识别」条目）。
 * 用户在这里搜一下月幕，点正确的那一个，库条目就换成那部游戏。
 *
 * ## 换了之后保留什么
 * 见 [LibraryStore.rekey]：游玩时长、状态、评分、笔记、标签、本地文件夹都保留，
 * 只换「这是哪部游戏」（名字、封面、发售日、会社）。
 * 挂在旧 gid 上的下载记录也一起改过去（[DownloadManager.rekeyGame]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryRekeySheet(
    target: LibraryEntry,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keyword by rememberSaveable(target.gid) { mutableStateOf(target.name) }
    var state by remember(target.gid) { mutableStateOf<RekeyState>(RekeyState.Idle) }

    fun runSearch() {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        state = RekeyState.Loading
        scope.launch {
            state = try {
                val page = YmgalRepository.search(kw, 1)
                val list = page.result.orEmpty()
                    .filter { LibraryScanner.gidOf(it) > 0 }
                    .distinctBy { LibraryScanner.gidOf(it) }
                if (list.isEmpty()) RekeyState.Empty else RekeyState.Results(list)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RekeyState.Failed("搜索失败，检查一下网络后再点「搜索」。")
            }
        }
    }

    fun apply(item: GameItem) {
        val newGid = LibraryScanner.gidOf(item)
        if (newGid == target.gid) {
            Toast.makeText(context, "已经是这个游戏了", Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }
        val name = listOf(item.chineseName, item.name, item.mainName)
            .firstOrNull { !it.isNullOrBlank() } ?: target.name
        val entry = LibraryEntry(
            gid = newGid,
            name = name,
            coverUrl = item.mainImg,
            releaseDate = item.releaseDate,
            orgName = item.orgName,
        )
        val merged = LibraryStore.rekey(target.gid, entry)
        if (merged == null) {
            Toast.makeText(context, "没改成，请再试一次", Toast.LENGTH_SHORT).show()
            return
        }
        DownloadManager.rekeyGame(target.gid, merged.gid, merged.name, merged.coverUrl)
        Toast.makeText(context, "已改成「${merged.name}」", Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    // 一打开就按当前名字搜一次，大多数时候正确答案就在第一屏
    LaunchedEffect(target.gid) { runSearch() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(bottom = Sp.chunk)) {
            Column(Modifier.padding(horizontal = Sp.wide, vertical = Sp.item)) {
                Text(
                    "改成正确的游戏",
                    style = AppText.section,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "在月幕上搜一下，点正确的那一个。游玩时长、状态、评分、笔记和本地文件夹都会保留。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.wide),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    singleLine = true,
                    placeholder = { Text("输入游戏名") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { runSearch() },
                    enabled = keyword.isNotBlank() && state !is RekeyState.Loading,
                ) { Text("搜索") }
            }

            when (val s = state) {
                RekeyState.Idle -> Unit
                RekeyState.Loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                RekeyState.Empty -> RekeyHint("没搜到。试试换个叫法，比如日文原名、英文名或者去掉副标题。")
                is RekeyState.Failed -> RekeyHint(s.message)
                is RekeyState.Results -> LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .padding(top = Sp.item),
                ) {
                    items(s.items, key = { LibraryScanner.gidOf(it) }) { item ->
                        GameListRow(
                            item = item,
                            onClick = { apply(item) },
                            showRadar = false,
                            showLibraryMeta = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RekeyHint(text: String) {
    Text(
        text,
        style = AppText.metaTiny,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Sp.wide, vertical = 24.dp),
    )
}