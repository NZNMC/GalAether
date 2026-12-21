package com.galstruo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import com.galstruo.app.ui.theme.Motion
import com.galstruo.app.ui.theme.motionSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.*
import com.galstruo.app.ui.SizedPart
import com.galstruo.app.ui.components.PreferenceCard
import com.galstruo.app.ui.components.PreferenceDivider
import com.galstruo.app.ui.kit.SlidingTabs
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius

@Composable
internal fun LibraryGameOptions(
    game: LibraryEntry,
    onLaunch: (() -> Unit)?,
    onResumeLatest: () -> Unit,
    onAssistant: () -> Unit,
    onSpace: () -> Unit,
    onJournal: () -> Unit,
    onDetail: () -> Unit,
    onMatch: () -> Unit,
    onRemove: () -> Unit,
) = SizedPart("操作菜单") {
    var settings by rememberSaveable(game.gid) { mutableStateOf(false) }
    var removing by remember(game.gid) { mutableStateOf(false) }
    val local = !game.localPath.isNullOrBlank()
    val colors = MaterialTheme.colorScheme
    BackHandler(enabled = settings) { settings = false }
    val scroll = key(game.gid, settings) { rememberScrollState() }
    key(game.gid) {
        Column(
            Modifier.fillMaxWidth().animateContentSize(motionSpec(Motion.pageExit()))
                .verticalScroll(scroll).padding(16.dp, 8.dp, 16.dp, 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (settings) IconButton(onClick = { settings = false }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回游戏菜单")
                }
                Text(if (settings) "运行设置" else game.name.ifBlank { game.localPath?.substringAfterLast('/').orEmpty() },
                    Modifier.weight(1f).padding(horizontal = 6.dp), style = AppText.section,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
            }
            if (settings && local) {
                LaunchOptions(game)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (local && onLaunch != null) {
                        Button(onClick = onLaunch, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(8.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null)
                            Text("开始游戏", style = AppText.button)
                        }
                    }
                    FilledTonalButton(onClick = onJournal, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.AutoStories, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("回坑手账", style = AppText.button)
                    }
                }
                PreferenceCard {
                    if (local) {
                        if (game.localEngine in listOf("RPG_MV", "RPG_MZ") && game.runMode != RunMode.PC) {
                            OptionRow(Icons.Rounded.PlayArrow, "继续游戏", "读取最近存档", onClick = onResumeLatest)
                            OptionDivider()
                        }
                        OptionRow(Icons.Rounded.History, "游戏空间", "存档与接力", onClick = onSpace)
                        OptionDivider()
                        OptionRow(Icons.Rounded.HealthAndSafety, "兼容性助手") {
                            onAssistant()
                        }
                        OptionDivider()
                        OptionRow(Icons.Rounded.Tune, "运行设置", RunMode.label(game.runMode)) { settings = true }
                        OptionDivider()
                    }
                    OptionMenu(Icons.Rounded.Bookmark, "游玩状态", game.status, PlayStatus.filterable, PlayStatus::label) {
                        LibraryStore.setStatus(game.gid, it, game)
                    }
                }
                PreferenceCard {
                    if (game.gid > 0) {
                        OptionRow(Icons.Rounded.Info, "游戏详情", onClick = onDetail)
                        OptionDivider()
                    }
                    OptionRow(Icons.Rounded.Edit, if (game.gid > 0) "修正匹配" else "匹配游戏", onClick = onMatch)
                }
                TextButton(onClick = { removing = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("从游戏库移除", color = colors.error)
                }
            }
        }
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        shape = Radius.continuous(28.dp),
        title = { Text("从游戏库移除？") },
        text = { Text("这会移除该游戏的库内记录，保留本地游戏文件和时光机快照。卸载应用会清除内部存档，建议先导出。") },
        confirmButton = { TextButton(onClick = onRemove) { Text("移除", color = colors.error) } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("取消") } },
    )
}

@Composable
private fun LaunchOptions(game: LibraryEntry) {
    val mode = RunMode.normalize(game.runMode)
    val colors = MaterialTheme.colorScheme
    var pickingXp3 by rememberSaveable(game.gid) { mutableStateOf<Boolean?>(null) }
    SlidingTabs(
        count = RunMode.choices.size,
        current = RunMode.choices.indexOf(mode),
        onSelect = { LibraryStore.setRunMode(game.gid, RunMode.choices[it]) },
        modifier = Modifier.fillMaxWidth().clip(CircleShape)
            .background(colors.surfaceContainerHigh).padding(horizontal = 4.dp).height(48.dp),
    ) { index, _ ->
        Text(RunMode.label(RunMode.choices[index]), style = AppText.button, maxLines = 1, color = colors.onSurface)
    }
    if (mode != RunMode.PC) {
        PreferenceCard {
            OptionRow(Icons.Rounded.FolderOpen, "启动 XP3",
                if (mode == null) "自动" else game.krXp3?.substringAfterLast('/') ?: "自动") { pickingXp3 = true }
        }
    }
    if (mode != RunMode.ANDROID) {
        PreferenceCard {
            OptionRow(Icons.Rounded.Computer, "启动 EXE",
                if (mode == null) "自动" else game.pcExe?.substringAfterLast('/') ?: "自动") { pickingXp3 = false }
            OptionDivider()
            OptionMenu(Icons.Rounded.Translate, "电脑语言", PcLocale.normalize(game.pcLocale),
                PcLocale.choices, PcLocale::label) { LibraryStore.setPcLocale(game.gid, it) }
            OptionDivider()
            OptionMenu(Icons.Rounded.Window, "启动画面", game.pcWindowed, listOf(null, false, true),
                { when (it) { null -> "默认"; true -> "兼容窗口"; false -> "标准" } }) { value ->
                LibraryStore.find(game.gid)?.let { LibraryStore.upsert(it.copy(pcWindowed = value)) }
            }
            OptionDivider()
            val center = game.pcCenterScale != false
            OptionRow(Icons.Rounded.AspectRatio, "居中放大", checked = center) {
                LibraryStore.setPcCenterScale(game.gid, !center)
            }
        }
    }
    pickingXp3?.let { xp3 -> LaunchFilePicker(game, xp3) { pickingXp3 = null } }
}

@Composable
private fun OptionDivider() = PreferenceDivider(Modifier.padding(start = 52.dp))

@Composable
private fun <T> OptionMenu(
    icon: ImageVector, title: String, current: T, options: List<T>, label: (T) -> String, select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
        OptionRow(icon, title, label(current), dropdown = true) { expanded = true }
        Box {
            DropdownMenu(expanded, { expanded = false }, shape = Radius.continuous(20.dp)) {
                options.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(label(choice)) },
                        trailingIcon = { if (choice == current) Icon(Icons.Rounded.Check, null) },
                        onClick = { expanded = false; select(choice) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionRow(
    icon: ImageVector, title: String, value: String? = null,
    checked: Boolean? = null, dropdown: Boolean = false, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().springClickable(pressScale = 0.98f, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = colors.primary)
        Text(title, Modifier.padding(start = 12.dp), style = AppText.body, color = colors.onSurface)
        Spacer(Modifier.width(8.dp))
        if (value != null) {
            Text(value, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        } else Spacer(Modifier.weight(1f))
        if (checked != null) Switch(checked, onCheckedChange = null)
        else Icon(if (dropdown) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
            null, Modifier.size(20.dp), tint = colors.outline)
    }
}
