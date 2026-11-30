package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.defaultMinSize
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
import com.galstruo.app.ui.components.FilledActionChip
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
        //
        // ============================================================
        // ★ 修：以前这一整块挤在一个 Row 里
        // ============================================================
        //
        // 旧写法（用户报的「文字按钮挤在一坨」就是这个）：
        // ```
        // Row {
        //     Icon(Timer); Text(weight(1f));            // 已记录 12h34m
        //     Text("计时中"); TextButton(停止);          // 计时中才有
        //     TextButton(+15m); TextButton(+30m); TextButton(+60m);
        // }
        // ```
        // Row 会把**非 weight 子项**先按原始尺寸量完，剩下的才给 weight 子项。
        // 4 个 `TextButton`（每个 12sp 文字 + 左右各 12dp 内边距）+ 一段
        // 「计时中」在最窄的 320dp 屏上就已经超过可用宽度（328dp），
        // 于是：① 状态文字被压成 0 宽看不见；② 最后的「+60m」溢出屏幕被裁掉，
        // 点不到；③ 按钮之间没有任何视觉分隔，看起来糊成一坨。
        //
        // 现在拆成两层：
        //   第 1 行：图标 + 状态文字（独占整行，永远不会被挤）
        //   第 2 行：所有动作按钮放 `horizontalScroll` 里
        //           —— 宽度不够时可以横滑，不会裁切、不会压扁文字
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
        ) {
            Row(
                Modifier.fillMaxWidth(),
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
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (playing && (entry?.timerStartedAt ?: 0L) > 0L) {
                    Text(
                        "计时中",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(Sp.tight))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
            ) {
                if (playing && (entry?.timerStartedAt ?: 0L) > 0L) {
                    TextButton(onClick = { vm.stopTimer() }) {
                        Text("停止", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                }
                listOf(15, 30, 60).forEach { min ->
                    TextButton(onClick = { vm.addPlaytime(min) }) {
                        Text("+${min}m", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // ---- 评分 ----
        //
        // ============================================================
        // ★ 修：10 颗星的可点区域从 22dp 扩到「整条等分 + 40dp 高」
        // ============================================================
        //
        // 旧写法是 `Icon(modifier = Modifier.size(22.dp).clickable {...})`：
        // 可点区域就是 22×22dp，远低于 Material 要求的 48dp 触控目标，
        // 手指很难点中第 7 颗还是第 8 颗（而评分恰恰要求精确）。
        //
        // 现在每颗星外面套一个 `Box(weight(1f).height(40.dp))`：
        // - 横向按等分吃满整行（360dp 屏上 ≈ 26dp/颗，比 26 更宽的表也行）
        // - 纵向 40dp —— 这个方向不受 10 颗星的限制，直接给足
        // - 视觉星仍是 20dp，视觉密度不变，只是命中区变大
        //
        // 为什么不在横向上也做到 48dp：10 颗 × 48dp = 480dp，
        // 比任何手机屏都宽，物理上不可能。真要 48dp 就得改成 2 行 5 颗
        // （已记录在 audit 报告的「需真机确认」里，等用户选）。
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
                maxLines = 1,
            )
            Spacer(Modifier.width(Sp.base))
            Row(Modifier.weight(1f)) {
                (1..10).forEach { score ->
                    val filled = (entry?.rating ?: 0) >= score
                    Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(Radius.chipShape)
                            .clickable {
                                vm.setRating(if (entry?.rating == score) 0 else score)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = "$score 分",
                            modifier = Modifier.size(20.dp),
                            tint = if (filled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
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

        // ============================================================
        // 本地游戏（Tyranor 引擎）
        // ============================================================
        //
        // 用户把游戏下载并解压到手机后，在这里关联目录。
        // 关联后游戏库里那一项就会出现「开始」按钮。
        //
        // 为什么放在「我的记录」最底部而不是页面顶部：
        // 关联是一次性配置动作，用户装完就不管了；
        // 而状态/评分/计时是日常要动的。常用在上，一次性在下。
        LocalGameBlock(
            gid = gid,
            entry = entry,
            vm = vm,
        )
    }
}

/**
 * 本地游戏关联块。
 *
 * 三种状态：
 * 1. 未关联 → 显示「关联本地文件」
 * 2. 已关联但目录没了 → 显示警告 + 重新关联
 * 3. 已关联且可启动 → 显示路径 + 引擎名 + 「开始游戏」+「解除」
 */
@Composable
private fun LocalGameBlock(
    gid: Long,
    entry: LibraryEntry?,
    vm: GameDetailViewModel,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var pendingUri by remember { mutableStateOf<android.net.Uri?>(null) }

    // SAF 目录选择器
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingUri = uri
        // 复用 LocalGamesScreen 里的路径解析逻辑
        val resolved = com.galstruo.app.ui.screens.resolveTreeUri(context, uri)
        if (resolved != null) {
            vm.attachLocalGame(resolved)
            android.widget.Toast.makeText(
                context,
                "已关联：${resolved.name}",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        } else {
            android.widget.Toast.makeText(
                context,
                "拿不到这个目录的真实路径，请换个文件夹或用系统「文件」应用选择",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    val canLaunch = entry?.canLaunch == true
    val hasPath = !entry?.localPath.isNullOrBlank()

    Column(Modifier.fillMaxWidth().padding(horizontal = Sp.gutter)) {
        // ============================================================
        // ★ 修：这里原来是「左侧一列文字 + 右侧最多 3 个 TextButton」同一个 Row
        // ============================================================
        //
        // 旧写法：
        // ```
        // Row {
        //     Column(weight(1f)) { Text("本地游戏"); Text(长路径 + 引擎名) }
        //     if (canLaunch) TextButton("开始游戏")     // 4 个字
        //     TextButton("重新选择")                     // 4 个字
        //     if (hasPath) TextButton("解除")            // 2 个字
        // }
        // ```
        //
        // M3 `TextButton` 的固有宽度 = 文字宽 + 左右各 12dp 内容内边距
        // + 左右各 8dp 的 minimumInteractiveComponentSize 外扩。
        // 「开始游戏」实测约 76dp，「重新选择」约 76dp，「解除」约 52dp
        // → 三个按钮合计 ≈ 204dp，加上按钮间距已经吃掉 200dp+。
        // 详情页可用内容宽（360dp 屏 − 左右 16dp gutter）只有 328dp，
        // 于是左侧的 `Column(weight(1f))` 只剩下 ~120dp：
        //   - 「本地游戏」4 字（12sp）约 52dp，勉强放下
        //   - 第二行的路径（可能长到 `/storage/emulated/0/Games/xxx`）被压到
        //     很窄，`maxLines = 2` 又不够，最终显示成两行残缺的省略号
        //   - 320dp 的小屏上三个按钮直接超出屏幕右边界，**「解除」点不到**
        //
        // 现在改成上下两段：
        //   上：标题 + 状态说明（占满宽度，路径能完整显示两行）
        //   下：动作按钮放 `horizontalScroll` 里 —— 窄屏横滑，永不裁切
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "本地游戏",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    when {
                        canLaunch -> {
                            val engineName = entry?.localEngine
                                ?.let { runCatching { com.galstruo.app.engine.EngineType.valueOf(it) }.getOrNull() }
                                ?.displayName
                            buildString {
                                append(entry?.localPath?.substringAfterLast('/') ?: "")
                                if (!engineName.isNullOrBlank()) append(" · $engineName")
                            }
                        }
                        hasPath -> "目录已失效，可能游戏文件被删了"
                        else -> "关联后可以在游戏库里直接启动"
                    },
                    style = AppText.metaTiny,
                    color = if (hasPath && !canLaunch) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(Sp.tight))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Sp.tight),
        ) {
            if (canLaunch) {
                // 主按钮给实心色：三个同款 TextButton 并排时看不出哪个是主动作
                FilledActionChip(text = "开始游戏") {
                    val path = entry?.localPath ?: return@FilledActionChip
                    val outcome = com.galstruo.app.engine.EngineDispatcher.scanAndLaunch(
                        context = context,
                        gameDir = java.io.File(path),
                        rootUri = android.net.Uri.fromFile(java.io.File(path)).toString(),
                    )
                    if (outcome !is com.galstruo.app.engine.EngineDispatcher.LaunchOutcome.Started) {
                        android.widget.Toast.makeText(
                            context,
                            com.galstruo.app.ui.screens.describeLaunchOutcome(outcome),
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }

            TextButton(onClick = { picker.launch(null) }) {
                Text(
                    if (hasPath) "重新选择" else "关联本地文件",
                    style = AppText.chip,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            if (hasPath) {
                TextButton(onClick = { vm.detachLocalGame() }) {
                    Text("解除", style = AppText.chip, maxLines = 1, softWrap = false)
                }
            }
        }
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
    // ============================================================
    // ★ 修：可点区域从 30dp 扩到 48dp（视觉仍是 30dp）
    // ============================================================
    //
    // 旧写法把 `.clickable` 直接挂在 `height(Sp.chipHeight)`（30dp）的 Row 上，
    // 于是**触控目标只有 30dp 高**，低于 Material 规范的 48dp。
    // 这排 chip 是详情页最常点的东西（改状态），30dp 意味着拇指要很准。
    //
    // 现在：外层 48dp 只做命中区（透明、无背景），内层 30dp 才画视觉。
    // 视觉完全不变，手指的容错从 30dp 变成 48dp。
    // 横向也补 `widthIn(min = 48.dp)` —— 两字 chip 本来约 62dp 够，
    // 但「弃坑」在字体放大到 LARGE 时会更宽，min 只是兜底。
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(Radius.chipShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .height(Sp.chipHeight)
                .clip(Radius.chipShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else Color.Transparent
                )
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
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}