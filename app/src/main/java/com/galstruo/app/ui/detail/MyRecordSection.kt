package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 「我的记录」—— 本页最私人的部分,也是「收藏和进度无处统一」痛点的正面回答。
 *
 * 四块内容,全部即时写入本地(没有"保存"按钮 —— 多一个按钮多一次犹豫):
 * 1. **状态**:未开始 / 在玩 / 搁置 / 已通关 / 弃坑,五态 chip;
 * 2. **计时**:在玩时自动学时;也允许手动加 15/30/60 分钟(计时器不可靠,必须能补);
 * 3. **评分**:1–10 十颗星,再点一次清空;
 * 4. **路线 + 一句话备注**:自由文本,用于"我玩到哪了"。
 *
 * 为什么只有一维评分:多维度(剧情/画风/音乐/系统)听起来专业,
 * 单用户根本打不满,最后全是留空 —— 那不如只留一个总分让人愿意填。
 */
@Composable
fun MyRecordSection(
    gid: Long,
    vm: GameDetailViewModel,
    entry: LibraryEntry?,
    onOpenLibrary: (() -> Unit)?,
) {
    val currentStatus = entry?.status ?: PlayStatus.NONE
    val playing = currentStatus == PlayStatus.PLAYING
    var noteText by rememberSaveable(gid) { mutableStateOf(entry?.note.orEmpty()) }
    var routeText by rememberSaveable(gid) { mutableStateOf(entry?.route.orEmpty()) }
    var noteExpanded by rememberSaveable(gid) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        SectionHeader("我的记录") {
            if (onOpenLibrary != null) {
                TextButton(onClick = onOpenLibrary) {
                    Text("游戏库", style = AppText.chip)
                }
            }
        }
        Spacer(Modifier.height(Sp.base))

        // ---- 状态五态 ----
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            StatusChip("未开始", currentStatus == PlayStatus.NONE, Icons.Rounded.Block) {
                vm.setStatus(PlayStatus.NONE)
            }
            StatusChip("在玩", playing, Icons.Rounded.PlayCircle) {
                vm.setStatus(if (playing) PlayStatus.NONE else PlayStatus.PLAYING)
            }
            StatusChip("已通关", currentStatus == PlayStatus.DONE, Icons.Rounded.CheckCircle) {
                vm.setStatus(if (currentStatus == PlayStatus.DONE) PlayStatus.NONE else PlayStatus.DONE)
            }
        }
        Spacer(Modifier.height(Sp.base))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            StatusChip("搁置", currentStatus == PlayStatus.PAUSED, Icons.Rounded.PauseCircle) {
                vm.setStatus(if (currentStatus == PlayStatus.PAUSED) PlayStatus.NONE else PlayStatus.PAUSED)
            }
            StatusChip("弃坑", currentStatus == PlayStatus.DROPPED, Icons.Rounded.Block) {
                vm.setStatus(if (currentStatus == PlayStatus.DROPPED) PlayStatus.NONE else PlayStatus.DROPPED)
            }
        }

        // ---- 计时 ----
        Spacer(Modifier.height(Sp.item))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Timer,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(Sp.base))
            Text(
                if (entry == null || entry.playtimeMinutes == 0) "还没记录时长"
                else "已记录 ${entry.playtimeMinutes / 60}h${entry.playtimeMinutes % 60}m",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (playing && (entry?.timerStartedAt ?: 0L) > 0L) {
                Text(
                    "计时中",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(Sp.base))
                TextButton(onClick = { vm.stopTimer() }) {
                    Text("停止", style = AppText.chip)
                }
            }
            listOf(15, 30, 60).forEach { min ->
                TextButton(onClick = { vm.addPlaytime(min) }) {
                    Text("+${min}m", style = AppText.chip)
                }
            }
        }

        // ---- 评分 ----
        Spacer(Modifier.height(Sp.item))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "我的评分",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(64.dp),
            )
            (1..10).forEach { score ->
                val filled = (entry?.rating ?: 0) >= score
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = "$score 分",
                    modifier = Modifier
                        .size(22.dp)
                        .clickable {
                            vm.setRating(if (entry?.rating == score) 0 else score)
                        },
                    tint = if (filled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }

        // ---- 路线 + 备注 ----
        Spacer(Modifier.height(Sp.item))
        Column(Modifier.padding(horizontal = Sp.gutter)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = routeText,
                    onValueChange = {
                        routeText = it
                        vm.setRoute(it)
                    },
                    placeholder = { Text("当前路线(如 Aoi 线 / 真结局)", style = AppText.meta) },
                    singleLine = true,
                    textStyle = AppText.meta,
                    shape = Radius.chipShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Sp.base))
                TextButton(onClick = { noteExpanded = !noteExpanded }) {
                    Text(if (noteExpanded) "收起" else "备注", style = AppText.chip)
                }
            }
            if (noteExpanded) {
                Spacer(Modifier.height(Sp.base))
                OutlinedTextField(
                    value = noteText,
                    onValueChange = {
                        noteText = it.take(500)
                        vm.setNote(noteText)
                    },
                    placeholder = { Text("一句话备注,例如:第二章开始崩,慎入", style = AppText.meta) },
                    textStyle = AppText.meta,
                    shape = Radius.chipShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(Sp.section))
    }
}

/** 状态 chip:选中时带图标 + primary 色;未选透明底 + outlineVariant 描边 */
@Composable
private fun StatusChip(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(Sp.chipHeight)
            .clip(Radius.chipShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(Sp.tight))
        Text(
            label,
            style = AppText.chip,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
