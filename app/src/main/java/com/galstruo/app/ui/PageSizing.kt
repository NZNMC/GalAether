package com.galstruo.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.galstruo.app.ui.screens.GenreLabel
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlin.math.roundToInt

private val pages = linkedMapOf(
    "home" to "首页", "discover" to "发现", "downloads" to "下载", "library" to "游戏库",
    "profile" to "我的", "theme" to "设置", "search" to "搜索", "game" to "游戏详情",
    "nmraw" to "NextMoe 详情", "androidGames" to "安卓游戏", "androidNews" to "移植资讯",
    "channel" to "推荐频道", "house" to "会社详情", "history" to "历史", "favorites" to "收藏",
    "category" to "分类", "stats" to "统计", "githubSync" to "GitHub 同步", "webdavSync" to "WebDAV 同步",
    "netdiskAccount" to "网盘账号", "kungalLogin" to "鲲账号登录", "netdiskLogin" to "网盘登录",
    "legal" to "法律与许可", "developer" to "开发者",
)

private val parts = mapOf(
    "home" to "标题,头像,分区标题,类型卡片,发售卡片,继续游玩,作品列表",
    "discover" to "标题,搜索按钮,安卓入口,分类滑块,月份选择,时间线,会社列表,随机推荐",
    "downloads" to "标题,分区标题,下载任务,失败记录,已下载,筛选",
    "library" to "标题,手账入口,筛选,作品列表,海报,操作菜单,回坑手账",
    "profile" to "标题,账号卡片,统计数字,快捷入口,账号与同步,数据,其他",
    "stats" to "标题,统计数字,状态分布,评分分布,标签,通关统计",
    "theme" to "标题,快捷操作,设置分类,分组,开关,操作按钮,网盘列表",
    "search" to "搜索框,筛选,作品列表",
    "game" to "标题,封面,我的记录,资源,分区标题",
    "nmraw" to "标题,封面,资源,分区标题",
    "androidGames" to "标题,发行卡片", "androidNews" to "标题,发行卡片",
    "history" to "标题,历史记录", "favorites" to "标题,筛选,收藏列表",
    "category" to "标题,筛选,作品列表", "channel" to "标题,作品列表,会社列表",
    "house" to "标题,作品列表", "developer" to "标题,开发者卡片,信息卡片",
    "netdiskAccount" to "标题,网盘列表", "legal" to "标题,许可列表",
    "githubSync" to "标题,同步设置", "webdavSync" to "标题,同步设置",
)

private val LocalSizes = compositionLocalOf { emptyMap<String, Int>() }
private val LocalPage = compositionLocalOf { "" }
private const val PAGE = "整页"
private fun defaultSize(part: String) = if (part == PAGE) 95 else 100

@Composable
internal fun PageSizing(route: String?, sizes: Map<String, Int>, content: @Composable () -> Unit) {
    val page = route.orEmpty().substringBefore('/').substringBefore('?').let { if (it == "nm") "nmraw" else it }
    CompositionLocalProvider(LocalSizes provides sizes, LocalPage provides page) {
        SizedPart(PAGE, content)
    }
}

@Composable
internal fun partScale(part: String): Float =
    (LocalSizes.current[LocalPage.current + "/" + part] ?: defaultSize(part)) / 100f

@Composable
internal fun SizedPart(part: String, content: @Composable () -> Unit) {
    val scale = partScale(part)
    val base = LocalDensity.current
    val density = if (scale == 1f) base else Density(base.density * scale, base.fontScale)
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

@Composable
internal fun SizeEditor(sizes: Map<String, Int>, dismiss: () -> Unit, save: (Map<String, Int>) -> Unit) {
    var page by rememberSaveable { mutableStateOf("home") }
    var expanded by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(HashMap(sizes)) }
    var part by rememberSaveable(page) { mutableStateOf(PAGE) }
    val choices = remember(page) { listOf(PAGE) + (parts[page]?.split(',') ?: listOf("标题")) }
    val sizeKey = "$page/$part"
    val value = draft[sizeKey] ?: defaultSize(part)
    fun change(percent: Int) {
        if (percent != value) draft = HashMap(draft).apply { put(sizeKey, percent.coerceIn(80, 115)) }
    }

    // 编辑器本身不跟随「设置」页缩放，预览只叠加目标页面与组件的倍率。
    val base = LocalDensity.current
    val editorDensity = Density(base.density / partScale(PAGE), base.fontScale)
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides editorDensity) {
            Surface(
                Modifier.padding(16.dp).widthIn(max = 440.dp).fillMaxWidth(),
                shape = Radius.continuous(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("大小预览", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            Box {
                                FilledTonalButton(onClick = { expanded = true },
                                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                                    Text(pages.getValue(page), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Icon(Icons.Rounded.ArrowDropDown, null)
                                }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                                    modifier = Modifier.heightIn(max = 320.dp)) {
                                    pages.forEach { (id, title) ->
                                        DropdownMenuItem(text = { Text(title) }, onClick = { page = id; expanded = false })
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().heightIn(min = 142.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, Radius.continuous(18.dp))
                            .padding(14.dp), contentAlignment = Alignment.Center) {
                            PageSizing(page, draft) { SizePreview(page, part) }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(part, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text("$value%", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(onClick = { change(value - 5) }, enabled = value > 80) {
                                Icon(Icons.Rounded.Remove, "缩小$part", Modifier.size(18.dp))
                            }
                            Slider(value = value.toFloat(), valueRange = 80f..115f, steps = 6,
                                onValueChange = { change((it / 5f).roundToInt() * 5) },
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                                    .semantics { contentDescription = "$part 大小 $value%" })
                            FilledTonalIconButton(onClick = { change(value + 5) }, enabled = value < 115) {
                                Icon(Icons.Rounded.Add, "放大$part", Modifier.size(18.dp))
                            }
                        }
                        val chips: @Composable () -> Unit = {
                            choices.forEach { choice ->
                                FilterChip(selected = part == choice, onClick = { part = choice },
                                    label = { Text(choice) }, shape = Radius.continuous(12.dp))
                            }
                        }
                        val strip = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        val spacing = Arrangement.spacedBy(8.dp)
                        if (LocalConfiguration.current.screenHeightDp < 650) {
                            key(page) {
                                Row(strip.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = spacing) { chips() }
                            }
                        } else {
                            FlowRow(strip, horizontalArrangement = spacing) { chips() }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { draft = HashMap(draft.filterKeys { !it.startsWith("$page/") }) }) {
                            Text("重置本页")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = dismiss) { Text("取消") }
                        Button(onClick = { save(draft) }) { Text("保存") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SizePreview(page: String, part: String) {
    val colors = MaterialTheme.colorScheme
    val pageTitle = if (page == "home") "GalAether" else pages.getValue(page)
    val example = when {
        part != PAGE -> part
        page == "theme" -> "开关"
        page == "profile" -> "账号卡片"
        page == "search" -> "搜索框"
        page == "stats" -> "统计数字"
        page == "downloads" -> "下载任务"
        page == "legal" -> "许可列表"
        page == "developer" -> "开发者卡片"
        page == "netdiskAccount" -> "网盘列表"
        page.endsWith("Sync") -> "同步设置"
        page.endsWith("Login") -> "登录"
        else -> "作品列表"
    }
    @Composable fun cover(modifier: Modifier) {
        Box(modifier.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)),
            Radius.thumbShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Landscape, null, Modifier.size(24.dp), tint = colors.primary)
        }
    }
    @Composable fun sampleRow() {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (example) {
                "账号卡片", "账号与同步", "同步设置", "网盘列表", "开发者卡片", "登录" ->
                    Icon(Icons.Rounded.Person, null, Modifier.size(42.dp)
                        .background(colors.primaryContainer, Radius.circle).padding(8.dp), tint = colors.primary)
                "许可列表", "数据", "分组", "其他", "设置分类" -> Unit
                else -> cover(Modifier.size(Sp.rowCoverWidth, Sp.rowCoverHeight))
            }
            Column {
                Text(if (example == "作品列表") "夏日手札" else example,
                    style = AppText.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                if (example == "下载任务") {
                    LinearProgressIndicator(progress = { 0.62f }, modifier = Modifier.width(112.dp))
                } else {
                    Spacer(Modifier.width(96.dp).height(6.dp).background(colors.primaryContainer, Radius.circle))
                    Spacer(Modifier.height(4.dp))
                    Spacer(Modifier.width(64.dp).height(6.dp).background(colors.secondaryContainer, Radius.circle))
                }
            }
        }
    }
    Column(
        modifier = if (part == PAGE) Modifier.fillMaxWidth() else Modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (part == PAGE && page != "search") {
            SizedPart("标题") { Text(pageTitle, style = AppText.pageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        SizedPart(example) {
            when (example) {
                "标题" -> Text(pageTitle, style = AppText.pageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                "分区标题" -> Text(if (page == "home") "精品 galgame" else part, style = AppText.section, fontSize = 16.sp)
                "头像", "搜索按钮" -> Icon(if (part == "头像") Icons.Rounded.Person else Icons.Rounded.Search,
                    null, Modifier.size(44.dp).background(colors.primaryContainer, Radius.circle).padding(10.dp),
                    tint = colors.onPrimaryContainer)
                "海报", "封面" -> cover(Modifier.size(68.dp, 84.dp))
                "发售卡片" -> cover(Modifier.size(164.dp, 99.dp))
                "发行卡片", "安卓入口" -> cover(Modifier.size(164.dp, 86.dp))
                "类型卡片" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GenreLabel("学园", Modifier.width(78.dp))
                    GenreLabel("纯爱", Modifier.width(78.dp))
                }
                "搜索框" -> Row(Modifier.background(colors.surfaceContainerHigh, Radius.circle)
                    .padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("搜索游戏", style = MaterialTheme.typography.bodyMedium)
                }
                "开关" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("界面动画", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = true, onCheckedChange = null)
                }
                "操作按钮", "快捷操作", "手账入口", "筛选", "月份选择", "分类滑块" ->
                    Text(part, Modifier.background(colors.primaryContainer, Radius.circle)
                        .padding(horizontal = 18.dp, vertical = 10.dp), color = colors.onPrimaryContainer,
                        style = MaterialTheme.typography.labelLarge)
                "统计数字" -> Text("128", style = MaterialTheme.typography.headlineLarge, color = colors.primary)
                else -> sampleRow()
            }
        }
    }
}
