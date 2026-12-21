package com.galstruo.app.ui.detail

import androidx.compose.foundation.horizontalScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadState
import com.galstruo.app.data.download.DownloadTask
import com.galstruo.app.data.kungal.KungalApi
import com.galstruo.app.data.kungal.KungalResource
import com.galstruo.app.data.library.Attachment
import com.galstruo.app.data.library.AttachmentKind
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.searchgal.SearchGalItem
import com.galstruo.app.data.searchgal.SearchGalPlatform
import com.galstruo.app.data.shinnku.ShinnkuFile
import com.galstruo.app.data.shinnku.VersionType
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.components.FilledActionChip
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import com.galstruo.app.ui.kit.springClickable

/**
 * 资源区:三个来源 + 附属资源清单。
 *
 * ## 为什么三个来源放在一张卡里用 tab 切
 * 「资源散在 8 个站」是这个领域的第一个痛点。用户不该为了同一部游戏
 * 在三个入口之间来回翻。tab 让三种来源并存但只占一屏。
 *
 * ## 一键复制
 * 网盘资源最常见的真实动作是「复制链接 → 打开网盘 App → 粘贴 → 输提取码」。
 * 所以每条链接都把**链接 + 提取码 + 解压码**合成一段可一键复制的文本,
 * 而不是让用户分别复制三段。
 */

/**
 * 三个 tab 各自的数据来源站点名。
 *
 * ## 为什么要把来源写死在代码里、并在 UI 上展示
 *
 * 这不是装饰。它同时承担两件事：
 *
 * 1. **告知用户**：这条链接不是本应用提供的，是某个具体站点上的公开分享。
 * 2. **法律关系上区分"工具"与"内容提供者"**：应用展示的是"我替你查了
 *    X 站，X 站上有这条分享"，而不是"我这里有这个游戏"。
 *
 * 来源名必须**具体**（站点域名），不能只写"第三方" —— 具体来源能让
 * 用户自行核实，也让"本应用不生产内容"这一事实可被验证。
 */
private val RESOURCE_TAB_SOURCES = listOf(
    "真红小站（shinnku.com）",
    "鲲galgame（kungal.com）",
    "SearchGal 聚合接口及 20+ 个资源站",
)

/**
 * 资源列表上方的「不托管声明 + 来源标注」条。
 *
 * ## 文案为什么是这几句
 *
 * 「以下链接来自第三方公开分享」—— 说明链接的**出处**，不说"我们提供"。
 * 「本应用不存储、不分发任何文件」—— 说明技术上应用**没有**那些文件。
 * 「下载即表示你自行判断其合法性」—— 把判断责任明确交给用户，
 * 而不是暗示应用为内容的合法性背书。
 *
 * 三句话缺一不可：只有第一句会被理解成"我只是搬运"，
 * 只有第二句会被理解成"技术免责"，
 * 只有第三句会被理解成"甩锅"。三句连起来才是完整的事实陈述。
 */
@Composable
private fun SourceNoticeBar(source: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter)
            .clip(com.galstruo.app.ui.theme.Radius.continuous(Radius.chip))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
            .padding(horizontal = Sp.item, vertical = Sp.base),
    ) {
        Text(
            "以下链接来自第三方公开分享，本应用不存储、不分发任何文件。",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (source.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                "当前来源：$source。下载与使用由你自行判断其合法性，请支持正版。",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResourceSection(
    vm: ResourceSourceState,
    tasks: Map<String, DownloadTask>,
    /**
     * 打开某个网盘的登录页。
     *
     * 当用户点一条夸克/百度资源、而没登录时，
     * 资源区会显示圆角引导框，点"去登录"就调这个。
     *
     * 为什么由外面传进来而不是这里自己导航：
     * 这个 Composable 在详情页内部，拿不到 NavController。
     * 把导航能力当参数传进来比在内部持有一个全局导航器干净得多。
     */
    onOpenNetdiskLogin: (String) -> Unit = {},
    /**
     * 「补丁 / 存档 / 攻略」那一块 —— **只有月幕页给**。
     *
     * ## 为什么把它抽成槽位而不是留在函数体里（问题 9）
     *
     * 附件数据的主键是 `AttachmentStore.forGame(gid)`，而 NextMoe 页没有 gid。
     * 之前这一整块写死在 `ResourceSection` 里，导致整个组件无法在
     * NextMoe 页复用 —— 那正是问题 9「NextMoe 资源页什么都缺」的结构性原因。
     *
     * 现在资源区本体（三 tab + 不托管声明 + 搜索按钮）与附件区解耦：
     * - 月幕页传入原有的附件 UI（行为完全不变）
     * - NextMoe 页传入 null（先不显示，等身份映射做完再补）
     *
     * ## 为什么用 `@Composable () -> Unit` 而不是 `showAttachments: Boolean`
     * 布尔开关只能在"显示/不显示同一段内置 UI"之间选。
     * 而 NextMoe 页将来要显示的是**另一套键**的附件——
     * 用槽位就能各自渲染自己的实现，不用在这个函数里堆 if-else。
     */
    attachmentsSlot: (@Composable () -> Unit)? = null,
) = com.galstruo.app.ui.SizedPart("资源") {
    var tab by rememberSaveable { mutableStateOf(-1) }
    val ctx = LocalContext.current
    var prepare by remember { mutableStateOf(com.galstruo.app.data.archive.SmartArchive.autoPrepare(ctx)) }
    var typeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var linksFor by remember { mutableStateOf<KungalResource?>(null) }
    var customName by rememberSaveable { mutableStateOf("") }
    var draftName by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        val busy = vm.resourcesLoading || vm.kungalLoading || vm.sgLoading
        val searched = vm.resourcesSearched || vm.kungalSearched || vm.sgSearched
        val counts = listOf(vm.resources.size, vm.kungalResources.size, vm.sgPlatforms.sumOf { it.items.size })
        val submit = {
            typeFilter = null
            tab = -1
            editing = false
            customName = draftName.trim()
            vm.searchAll(customName)
        }
        SectionHeader("资源") {
            IconButton(onClick = { draftName = customName; editing = !editing }) {
                Icon(if (editing) Icons.Rounded.Close else Icons.Rounded.Edit,
                    if (editing) "收起关键词" else "用别名或简称搜索",
                    tint = MaterialTheme.colorScheme.primary)
            }
            if (busy) {
                Text("搜索中…", style = MaterialTheme.typography.labelMedium)
            } else if (!editing) {
                FilledActionChip(text = if (searched) "重新搜索" else "查找资源", onClick = submit)
            }
        }
        if (editing) {
            androidx.compose.material3.OutlinedTextField(
                value = draftName, onValueChange = { draftName = it.take(100) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Sp.gutter), singleLine = true,
                shape = com.galstruo.app.ui.theme.Radius.continuous(18.dp),
                label = { Text("别名或简称") }, placeholder = { Text("留空自动匹配") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submit() }),
                trailingIcon = { androidx.compose.material3.TextButton(onClick = submit) { Text("搜索") } },
            )
        } else if (customName.isNotBlank()) {
            Row(Modifier.padding(horizontal = Sp.gutter), verticalAlignment = Alignment.CenterVertically) {
                Text(customName, modifier = Modifier.weight(1f, fill = false), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { draftName = ""; submit() }) {
                    Icon(Icons.Rounded.Close, "恢复默认搜索", Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.height(Sp.base))

        // ---- 来源 tab ----
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = Sp.gutter),
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            FilterChip("汇总", tab == -1) { tab = -1 }
            listOf("直链下载", "网盘", "更多站").forEachIndexed { i, label ->
                val count = counts[i]
                FilterChip(if (count == 0) label else "$label $count", tab == i) {
                    tab = i
                }
            }
        }
        Spacer(Modifier.height(Sp.base))

        // ============================================================
        // ★ 不托管声明 + 当前来源标注
        // ============================================================
        //
        // ## 为什么要放在 tab 下面、列表上面
        // 这句话必须出现在**用户看到链接之前**，而不是藏在设置里的法律页。
        // 位置的语义是：「你即将看到的是第三方链接，不是本应用的内容」。
        //
        // 放在区块最底部或设置页里，用户点完下载才可能看到 —— 那时
        // 帮助侵权的「明知」判断已经发生，声明的事后补救效果有限。
        //
        // ## 三个 tab 的来源分别写清楚
        // 让用户明确知道每条链接**从哪个站来的**，而不是笼统的"第三方"。
        // 具体来源名比抽象声明更能说明"这不是本应用提供的"。
        if (searched || busy || counts.any { it > 0 }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Sp.gutter), verticalAlignment = Alignment.CenterVertically) {
                Text("新游戏下载后自动解压", modifier = Modifier.weight(1f), style = AppText.meta)
                androidx.compose.material3.Switch(checked = prepare, onCheckedChange = {
                    prepare = it
                    com.galstruo.app.data.archive.SmartArchive.setAutoPrepare(ctx, it)
                })
            }
        }
        SourceNoticeBar(source = RESOURCE_TAB_SOURCES.getOrNull(tab) ?: "真红小站、鲲 Galgame 和其他资源网站")
        Spacer(Modifier.height(Sp.base))

        when (tab) {
            -1 -> CombinedResults(vm, tasks, { linksFor = it }, onOpenNetdiskLogin)
            0 -> ShinnkuTab(vm, tasks, typeFilter) { typeFilter = it }
            1 -> KungalTab(
                    vm = vm,
                    onViewLinks = { linksFor = it },
                    onOpenNetdiskLogin = onOpenNetdiskLogin,
                )
            else -> SearchGalTab(vm, onOpenNetdiskLogin = onOpenNetdiskLogin)
        }

        // ---- 附属资源清单（由宿主注入）----
        //
        // 为什么是槽位而不是写死：附件的主键是 gid，NextMoe 页没有 gid。
        // 具体理由见 `attachmentsSlot` 参数的注释。
        attachmentsSlot?.invoke()
        Spacer(Modifier.height(Sp.section))
    }

    // ---- 网盘链接弹窗 ----
    vm.linkChoice?.let { prompt ->
        val cancel = { prompt.answer.complete(null); Unit }
        AlertDialog(
            onDismissRequest = cancel,
            shape = com.galstruo.app.ui.theme.Radius.continuous(28.dp),
            title = { Text("选择下载链接", style = AppText.section) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(prompt.options.size) { index ->
                        val option = prompt.options[index]
                        val path = option.url.substringBefore('?').substringBefore('#').removePrefix("https://").removePrefix("http://")
                        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .springClickable { prompt.answer.complete(option) }.padding(vertical = 10.dp)) {
                            Text("${index + 1} · ${option.kind.display}  ${option.label.takeUnless { it == option.url }.orEmpty()}",
                                style = AppText.body, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(path.takeLast(90), style = AppText.metaTiny,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = cancel) { Text("取消") } },
        )
    }
    linksFor?.let { res ->
        NetdiskLinksDialog(res = res, onDismiss = { linksFor = null })
    }
}

/**
 * 「补丁 / 存档 / 攻略」区块 —— 月幕页专用（键是 `gid`）。
 *
 * ## 为什么单独抽出来
 * 它原本内联在 [ResourceSection] 里，用 `AttachmentStore.forGame(gid)` 取数据。
 * 那个 gid 让整个 [ResourceSection] 无法在 NextMoe 页复用（问题 9 的结构性原因）。
 *
 * 抽出来之后：
 * - [ResourceSection] 只依赖 [ResourceSourceState]（无 gid）
 * - 这个区块独立依赖 gid，由月幕页通过 `attachmentsSlot` 注入
 *
 * 行为与抽取前**完全一致** —— 同样的文案、同样的 chip、同样的添加/删除弹窗。
 * 这不是重构优化，是解耦：不抽的话 NextMoe 页永远拿不到三 tab 资源区。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttachmentSection(vm: GameDetailViewModel) {
    var showAdd by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "补丁 / 存档 / 攻略",
                style = AppText.section,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { showAdd = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(Sp.tight))
                Text("添加", style = AppText.chip)
            }
        }
        if (vm.attachments.isEmpty()) {
            Text(
                "还没记录附属资源。把找到的汉化补丁、全 CG 存档、攻略链接加到这里,下次一眼就能找到 —— 而且会记下它适用于哪个版本",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
        } else {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                verticalArrangement = Arrangement.spacedBy(Sp.tight),
            ) {
                vm.attachments.forEach { a ->
                    AttachmentChip(a, onRemove = { vm.removeAttachment(a.id) })
                }
            }
        }
    }

    if (showAdd) {
        AddAttachmentDialog(
            onDismiss = { showAdd = false },
            onConfirm = { a ->
                vm.addAttachment(a)
                showAdd = false
            },
        )
    }
}

private val androidGameName = Regex("""安卓|移植|直装|android|apk|krkr|kirikiri|onscripter|\bons\b""", RegexOption.IGNORE_CASE)
private val windowsGameName = Regex("""电脑|電腦|免安装|windows|(?<![a-z])(?:pc|win|exe)(?![a-z])""", RegexOption.IGNORE_CASE)
private val localizedName = Regex("汉化|漢化|中文|简中|繁中|官中|机翻|機翻")

internal fun resourceKind(title: String): String = when {
    com.galstruo.app.data.archive.SmartArchive.isExtra(title) -> "补丁与附加内容"
    androidGameName.containsMatchIn(title) -> "安卓"
    windowsGameName.containsMatchIn(title) -> "PC"
    else -> "未标明平台"
}

private data class ResourceHit(
    val key: String, val title: String, val source: String, val score: Int, val kind: String,
    val direct: ShinnkuFile? = null, val drive: KungalResource? = null,
    val page: com.galstruo.app.data.searchgal.SearchGalItem? = null,
)

@Composable
private fun CombinedResults(vm: ResourceSourceState, tasks: Map<String, DownloadTask>,
    viewLinks: (KungalResource) -> Unit, login: (String) -> Unit) {
    val words = vm.relevanceWords
    val results = remember(vm.resources, vm.kungalResources, vm.sgPlatforms, words) {
        buildList {
            for (f in vm.resources) add(ResourceHit(f.downloadUrl(), f.fileName, "真红小站",
                relevanceOf(f.fileName, words), resourceKind(f.fileName + " " + f.type.label), direct = f))
            for (d in vm.kungalResources) {
                val platform = when {
                    "and" in d.platforms -> "安卓"
                    "win" in d.platforms -> "PC"
                    else -> ""
                }
                add(ResourceHit("https://www.kungal.com/galgame/resource/${d.id}",d.title,"鲲 Galgame",
                    relevanceOf(d.title, words), resourceKind(d.title + " " + platform), drive = d))
            }
            for (site in vm.sgPlatforms) for (item in site.items) {
                if (item.url.isBlank()) continue
                add(ResourceHit(item.url,item.name,site.name,relevanceOf(item.name,words),
                    resourceKind(item.name),page = item))
            }
        }.distinctBy { it.key.trim() }.sortedWith(compareByDescending<ResourceHit> { it.score }
            .thenBy { it.kind == "补丁与附加内容" }.thenBy { it.direct == null })
    }
    val busy = vm.resourcesLoading || vm.kungalLoading || vm.sgLoading
    val searched = vm.resourcesSearched || vm.kungalSearched || vm.sgSearched
    NetdiskFeedbackBlock(vm.pendingLoginPan, vm.netdiskResolving, vm.netdiskError, vm.netdiskMessage,
        { vm.clearPendingLogin(); login(it.panKey) }, vm::clearPendingLogin, vm::clearNetdiskMessage,
        Modifier.padding(horizontal = Sp.gutter))
    if (results.isEmpty()) {
        if (busy) RowInProgress("正在查找各来源的资源…")
        else HintText(when {
            !searched -> "点「查找资源」，同时搜索直链、网盘和其他站点。"
            vm.resourcesError != null || vm.kungalError != null || vm.sgError != null -> "暂无结果，部分来源可能没有响应。可换原名、别名或到各来源查看详情。"
            else -> "暂时没找到，试试原名或简称。"
        })
        return
    }
    var filter by remember(words) { mutableStateOf("全部") }
    var limit by remember(words, filter) { mutableStateOf(8) }
    val filtered = remember(results, filter) {
        results.filter { filter == "全部" || it.kind == filter ||
            filter == "中文" && localizedName.containsMatchIn(it.title) }
    }
    Column(Modifier.padding(horizontal = Sp.gutter)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Sp.base)) {
            listOf("全部","安卓","PC","中文","补丁与附加内容","未标明平台").forEach { kind ->
                FilterChip(kind, kind == filter) { filter = kind }
            }
        }
        if (filtered.isEmpty()) HintText("这个分类暂时没有结果，可查看「全部」或「未标明平台」。")
        filtered.take(limit).forEach { hit ->
            androidx.compose.runtime.key(hit.key) {
                Spacer(Modifier.height(Sp.base))
                Text(hit.source + " · " + hit.kind + if (hit.score < 2) " · 可能相关" else "",
                    style = AppText.meta, color = MaterialTheme.colorScheme.primary)
                val f = hit.direct
                val d = hit.drive
                val page = hit.page
                when {
                    f != null -> ShinnkuRow(f, vm, tasks[f.downloadUrl().hashCode().toString()])
                    d != null -> KungalRow(d, { viewLinks(d) }, { vm.downloadKungalResource(d) }, vm.netdiskResolving == d.title)
                    page != null -> SearchGalResultRow(page, hit.score) { vm.resolveAndDownload(page) }
                    else -> Unit
                }
            }
        }
        if (filtered.size > limit) androidx.compose.material3.TextButton(onClick = { limit += 12 }) {
            Text("再看 ${minOf(12, filtered.size - limit)} 条")
        }
    }
}

/** tab 0:真红小站直链(支持真实下载 + 断点续传) */
@Composable
private fun ShinnkuTab(
    vm: ResourceSourceState,
    tasks: Map<String, DownloadTask>,
    typeFilter: String?,
    onFilter: (String?) -> Unit,
) {
    val resources = vm.resources
    when {
        vm.resourcesLoading && resources.isEmpty() -> RowInProgress("正在搜索真红小站…")

        resources.isEmpty() && vm.resourcesSearched -> HintText(
            vm.resourcesError ?: "没有找到该游戏的直链资源",
        )

        resources.isEmpty() -> HintText("点右上角「查找资源」,会同时搜索直链、网盘与 27+ 个资源站")

        else -> {
            // 版本筛选
            val types = remember(resources) {
                resources.map { it.type }.distinct().sortedBy { it.ordinal }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.base),
            ) {
                FilterChip("全部", typeFilter == null) { onFilter(null) }
                types.forEach { t ->
                    FilterChip(t.label, typeFilter == t.name) { onFilter(t.name) }
                }
            }
            Spacer(Modifier.height(Sp.base))
            val shown = if (typeFilter == null) resources
            else resources.filter { it.type.name == typeFilter }
            Column(Modifier.padding(horizontal = Sp.gutter)) {
                shown.forEach { file ->
                    // 任务表的 key 是 record.id(= url.hashCode().toString()),**不是 url**。
                    // 旧实现用 file.downloadUrl() 查表恒为 null,于是按钮永远停在「下载」,
                    // 点了没反应、进度条也不动。同时用传入的 tasks(可观察的 map)而不是
                    // DownloadManager.tasks.value(非观察读取,进度更新不触发重组)。
                    val id = file.downloadUrl().hashCode().toString()
                    ShinnkuRow(file, vm, tasks[id])
                }
            }
        }
    }
}

/** 一条直链资源:文件名 + 类型/大小 + 下载按钮(带进度) */
@Composable
private fun ShinnkuRow(file: ShinnkuFile, vm: ResourceSourceState, task: DownloadTask?) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                file.fileName,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 来源标注：这条直链来自真红小站
                Badge("shinnku", BadgeTone.Neutral)
                Spacer(Modifier.width(Sp.tight))
                Badge(file.type.label, BadgeTone.Neutral)
                Spacer(Modifier.width(Sp.tight))
                Text(
                    formatSize(file.fileSize),
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task != null && (task.state == DownloadState.DOWNLOADING || task.state == DownloadState.QUEUED)) {
                Spacer(Modifier.height(Sp.base))
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(com.galstruo.app.ui.theme.Radius.continuous(2.dp)),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${(task.progress * 100).toInt()}%",
                    style = AppText.statLabel,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (task?.state == DownloadState.ERROR) {
                Text(
                    task.error.orEmpty(),
                    style = AppText.statLabel,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(Sp.base))
        when {
            task == null -> Button(
                onClick = { vm.startShinnkuDownload(file) },
                shape = Radius.chipShape,
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(Sp.tight))
                Text("下载", style = AppText.button)
            }

            task.archiving -> Text("正在归档", style = AppText.button)
            task.state == DownloadState.PAUSED -> androidx.compose.material3.TextButton(onClick = { DownloadManager.retry(task.id) }) {
                Text("继续", style = AppText.button)
            }
            task.state == DownloadState.DONE -> com.galstruo.app.ui.components.PreparedGameAction(task.id) {
                if (com.galstruo.app.data.archive.ArchiveNames.showsExtractButton(task.fileName))
                    com.galstruo.app.ui.components.ExtractButton(task.id)
                else Button(onClick = { vm.onDownloadDone(file, task) }, shape = Radius.chipShape) {
                    Text(if (file.type == VersionType.APK) "安装" else "已完成", style = AppText.button)
                }
            }

            task.state == DownloadState.ERROR -> Button(
                onClick = { DownloadManager.retry(task.id) },
                shape = Radius.chipShape,
            ) { Text("重试", style = AppText.button) }

            else -> IconButton(onClick = { DownloadManager.pause(task.id) }) {
                Icon(Icons.Rounded.Pause, contentDescription = "暂停下载")
            }
        }
    }
}

/**
 * tab 1：鲲galgame 网盘资源。
 *
 * ## 这一版的核心变化
 * 用户诉求：
 * > 在 gal 详情页点击查找资源后出现的网盘资源都一键解析
 * > 点击网盘资源后出现圆角框，如果需要登录就使用鲲galgame的登录方式登录
 *
 * 所以每条资源现在有两个动作：
 * - **下载** —— 直接解析成直链，进下载页（一键解析）
 * - **链接** —— 复制链接/提取码（保留旧行为，给想用官方 App 的人）
 *
 * 如果解析时发现需要登录，**不报错**，而是在资源列表上方出现
 * 一个圆角引导框（[NeedLoginCard]），点一下就进登录页。
 */
@Composable
private fun KungalTab(
    vm: ResourceSourceState,
    onViewLinks: (KungalResource) -> Unit,
    onOpenNetdiskLogin: (String) -> Unit = {},
) {
    val resources = vm.kungalResources
    when {
        vm.kungalLoading && resources.isEmpty() -> RowInProgress("正在搜索鲲galgame…")

        resources.isEmpty() && vm.kungalSearched -> HintText(
            vm.kungalError ?: "鲲galgame 没有找到网盘资源",
        )

        resources.isEmpty() -> HintText("点右上角「查找资源」,会同时搜索直链、网盘与 27+ 个资源站")

        else -> Column(Modifier.padding(horizontal = Sp.gutter)) {
            // ============================================================
            // ★ 解析结果反馈（用户报「加载完后什么反应都没有」）
            // ============================================================
            //
            // ViewModel 里 `netdiskError` / `netdiskMessage` 都认真赋值了：
            // ```
            // netdiskError = "这条资源没有可用的下载链接（可能已被删除…）"
            // netdiskError = "拿不到这条资源的下载链接：$e"
            // netdiskMessage = "开始下载 $name"
            // ```
            // 但**UI 层从来没读它们** —— 只有 `pendingLoginPan` 被消费了。
            //
            // 于是：点下载 → loading 转 → 解析失败 → 状态写进 netdiskError
            // → **屏幕上什么都没有** → 用户看到"转完了没反应"。
            //
            // 现在把三种反馈都显出来：
            //   pendingLoginPan → 登录引导框（已有）
            //   netdiskError    → 红/中性色错误条
            //   netdiskMessage  → 成功提示（"开始下载 xxx"）
            vm.pendingLoginPan?.let { pan ->
                NeedLoginCard(
                    pan = pan,
                    onLogin = {
                        vm.clearPendingLogin()
                        onOpenNetdiskLogin(pan.panKey)
                    },
                    onDismiss = { vm.clearPendingLogin() },
                    modifier = Modifier.padding(horizontal = 0.dp),
                )
                Spacer(Modifier.height(Sp.base))
            }

            vm.netdiskError?.takeIf { it.isNotBlank() }?.let { err ->
                NetdiskSimpleBar(
                    text = err,
                    actionLabel = "知道了",
                    container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    content = MaterialTheme.colorScheme.onErrorContainer,
                    onAction = { vm.clearNetdiskMessage() },
                )
                Spacer(Modifier.height(Sp.base))
            }

            vm.netdiskMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                NetdiskSimpleBar(
                    text = msg,
                    actionLabel = "看下载",
                    container = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    onAction = { vm.clearNetdiskMessage() },
                )
                Spacer(Modifier.height(Sp.base))
            }

            Text(
                if (vm.kungalOfficial) {
                    "找到 ${resources.size} 个资源(官方接口,含提取码/解压密码)"
                } else {
                    "找到 ${resources.size} 个资源。登录鲲galgame 账号可拿到更全的官方数据(含提取码),在「我的」页登录"
                },
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Sp.base))
            resources.forEach { res ->
                KungalRow(
                    res = res,
                    onViewLinks = { onViewLinks(res) },
                    // 一键解析：点「下载」直接把这条资源解析成直链
                    onDownload = {
                        // ============================================================
                        // 为什么不能直接 res.links.firstOrNull()
                        // ============================================================
                        //
                        // `KungalResource.links` 默认是 `emptyList()` ——
                        // 列表接口**不返回**具体链接，只有点「查看链接」时才去
                        // `KungalApi.resourceLinks(id)` 现拉。
                        //
                        // 旧代码是 `res.links.firstOrNull()?.let { ... }`，
                        // 列表里 links 为空 → 整个 let 被跳过 → **什么都不发生**。
                        // 这就是用户说的「点击下载键什么反应都没有」。
                        //
                        // 修法：交给 ViewModel 异步拉链接，拉到再解析。
                        // 拉取期间显示 loading，失败给明确错误。
                        vm.downloadKungalResource(res)
                    },
                    resolving = vm.netdiskResolving == res.title,
                )
            }
        }
    }
}

/**
 * 一条网盘资源：标题 + 来源/大小 + 提取码 + 「下载」+ 「链接」
 *
 * ## 修了什么（用户诉求）
 * > 在 gal 详情页点击查找资源后出现的网盘资源都一键解析
 *
 * 之前这里只有一个「链接」按钮 —— 点了弹窗让你**复制**，
 * 然后自己打开网盘 App 粘贴，再自己输提取码。
 * 那等于什么都没做，只是把字符串拼好了。
 *
 * 现在多一个「下载」按钮：
 * - ✅ 能解析（123 / 阿里 / 蓝奏，以及已登录的夸克/百度等）
 *   → 直接解析成直链，交给下载管理器，进下载页
 * - 🔒 需要登录（夸克/百度等未登录）
 *   → 弹出圆角登录框，点一下去登录，回来再点就成功
 */
@Composable
private fun KungalRow(
    res: KungalResource,
    onViewLinks: () -> Unit,
    onDownload: (() -> Unit)? = null,
    resolving: Boolean = false,
) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                res.title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 来源标注：这条资源来自哪个站。
                //
                // 放在 Badge 位置而不是标题里，是因为标题常常是
                // 「[汉化] ネコぱら Vol.4 ～猫姉妹の日常～」这种长串，
                // 再塞来源会把标题挤成每行四五个字。
                // 用小号 Badge 与"官方"/类型标签并排，信息密度不变。
                Badge("kungal", BadgeTone.Neutral)
                Spacer(Modifier.width(Sp.tight))
                if (res.official) {
                    Badge("官方", BadgeTone.Tertiary)
                    Spacer(Modifier.width(Sp.tight))
                }
                // ============================================================
                // ★ 引擎 / 平台标注（问题 6）
                // ============================================================
                //
                // 用户要求：
                // > 资源页的下载的网盘分类（鲲galgame）没有标注游戏是哪个版本的，
                // > 例如 krkr pc ons 等
                //
                // 数据来自 [EngineTagParser]：优先用鲲galgame 载荷里的结构化字段
                // （resource_runtimes / resource_platforms），字段缺失时退回标题正则。
                //
                // ## 为什么用两种色调
                // 「PC / 安卓直装」= 原生包，点开就能装；
                // 「KRKR / TY / ONS / Winlator」= 模拟器包，还要在 App 里配引擎。
                // 这个区别决定了用户**现在能不能玩**，所以视觉上必须分开：
                // 原生用 Neutral（安静），模拟器用 Primary（提示"这条要多走一步"）。
                //
                // ## 为什么最多放 2 个标签
                // 这一行里已经有「kungal」+ 可能的「官方」+ 大小文字，
                // 再加 3 个引擎标签会把资源标题挤成每行 4~5 个字（见下方按钮区注释）。
                // 实测一条资源最多 5 个 runtime，但真正需要用户知道的不会超过 2 个
                // —— 一个平台 + 一个引擎。剩下的信息在他的下载决策里价值很低。
                val engineTags = remember(res.id) {
                    com.galstruo.app.data.kungal.EngineTagParser.tagsOf(res)
                }
                engineTags.take(2).forEach { tag ->
                    Badge(
                        tag.text,
                        if (tag.isEmulator) BadgeTone.Primary else BadgeTone.Neutral,
                    )
                    Spacer(Modifier.width(Sp.tight))
                }
                // 合集标记：合子里有多个游戏，体积和内容都不是"一个作品"
                if (com.galstruo.app.data.kungal.EngineTagParser.isCollection(res)) {
                    Badge("合集", BadgeTone.Tertiary)
                    Spacer(Modifier.width(Sp.tight))
                }
                if (res.size.isNotBlank()) {
                    Text(
                        res.size,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (res.code.isNotBlank() || res.password.isNotBlank()) {
                Spacer(Modifier.height(Sp.tight))
                Text(
                    buildString {
                        if (res.code.isNotBlank()) append("提取码 ${res.code}")
                        if (res.code.isNotBlank() && res.password.isNotBlank()) append(" · ")
                        if (res.password.isNotBlank()) append("解压码 ${res.password}")
                    },
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.width(Sp.base))

        // ============================================================
        // ★ 修：右侧两个 Button + loading 点没有宽度保护
        // ============================================================
        //
        // 旧写法是裸的 `if (resolving) PlayLoadingIndicator() else Button("下载")`
        // 后跟 `Button("链接")`。两个 M3 Button 的固有宽：
        //   「下载」= 2 字(28dp) + 左右内容内边距 24dp×2 = 76dp
        //   「链接」= 同上 = 76dp
        // 中间 Spacer(Sp.snug=6dp) → 右侧固定吃 158dp。
        // 左侧 `Column(weight(1f))` 在 328dp 可用宽下只剩 170dp，
        // 而资源标题常常是「[汉化] ネコぱら Vol.4 ～猫姉妹の日常～」这种长串 ——
        // 因为 maxLines=2，它会换行，但 minHeight 仍可能不够：
        // 一旦标题占满两行 + 下面「提取码」那行，Row 的高度被左侧撑高，
        // 两个按钮因为 `verticalAlignment = CenterVertically` 居中 —— 不会破。
        // 真正破的是**字体放大**后：按钮宽 76→96dp，两个 192dp，
        // 左侧只剩 136dp，标题挤成每行 5 个字，读不下去。
        //
        // 这里没有改成横滑（下载/链接是并排的两个主操作，横滑会藏掉一个），
        // 而是让按钮组整体 `softWrap=false` 不被压、并把间距收紧成 Sp.tight，
        // 给标题多让出 6dp。真正的兜底是下面的 `maxLines=2` + `Ellipsis`，
        // 保证再窄也不会把按钮挤没。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Sp.tight),
        ) {
            if (onDownload != null) {
                if (resolving) {
                    PlayLoadingIndicator()
                } else {
                    Button(
                        onClick = onDownload,
                        shape = Radius.chipShape,
                        // 内容内边距收紧：默认 24dp/侧 在窄行里太奢侈
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = Sp.item,
                            vertical = Sp.base,
                        ),
                    ) {
                        Text("下载", style = AppText.button, maxLines = 1, softWrap = false)
                    }
                }
            }

            Button(
                onClick = onViewLinks,
                shape = Radius.chipShape,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = Sp.item,
                    vertical = Sp.base,
                ),
            ) {
                Text("链接", style = AppText.button, maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * 网盘链接弹窗:**一键复制 链接 + 提取码 + 解压码**。
 *
 * 这是本页被用得最多的按钮。真实操作链路是
 * 「复制 → 打开网盘 App → 粘贴 → 输提取码」,
 * 所以把三段合成一段文本,一次复制就够;同时保留「只复制链接」给习惯分开输的人。
 */
@Composable
private fun NetdiskLinksDialog(res: KungalResource, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var links by remember { mutableStateOf<List<String>>(res.links) }
    var loading by remember { mutableStateOf(res.links.isEmpty()) }

    androidx.compose.runtime.LaunchedEffect(res.id) {
        if (res.links.isEmpty()) {
            links = runCatching { KungalApi.resourceLinks(res.id) }.getOrDefault(emptyList())
            loading = false
        }
    }

    fun copyAll(link: String) {
        val text = buildString {
            append(link)
            if (res.code.isNotBlank()) append("  提取码:${res.code}")
            if (res.password.isNotBlank()) append("  解压密码:${res.password}")
        }
        copyToClipboard(context, text)
        Toast.makeText(context, "已复制链接与提取码", Toast.LENGTH_SHORT).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(res.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if (res.code.isNotBlank() || res.password.isNotBlank()) {
                    Text(
                        buildString {
                            if (res.code.isNotBlank()) append("提取码:${res.code}")
                            if (res.code.isNotBlank() && res.password.isNotBlank()) append("    ")
                            if (res.password.isNotBlank()) append("解压密码:${res.password}")
                        },
                        style = AppText.metaNumber,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(Sp.base))
                }
                when {
                    loading -> RowInProgress("正在获取链接…")
                    links.isEmpty() -> Text(
                        "公开页面里没有提取到链接,请在浏览器打开资源页查看",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    else -> links.forEach { link ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = Sp.tight),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                link,
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { copyAll(link) }) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "复制链接与提取码",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                                }.onFailure {
                                    Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Icon(
                                    Icons.Rounded.OpenInNew,
                                    contentDescription = "打开",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (links.isNotEmpty()) {
                TextButton(onClick = { copyAll(links.first()) }) { Text("复制第一个") }
            } else {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.kungal.com/galgame/resource/${res.id}"),
                        )
                    )
                }
                onDismiss()
            }) { Text("打开资源页") }
        },
    )
}

/** tab 2:SearchGal 聚合(27+ 站) */
@Composable
private fun AttachmentChip(a: Attachment, onRemove: () -> Unit) {
    val context = LocalContext.current
    // ============================================================
    // ★ 修：固定 width(120.dp) + 24dp 删除按钮
    // ============================================================
    //
    // 旧写法里标题是 `Modifier.width(120.dp)` 硬写死的：
    // - 中文标题平均 4~5 个字就填满（12sp ≈ 12dp/字），
    //   超过就 "汉化补丁…"，用户看不出是 v1.2 还是 v1.3 的那个补丁；
    // - 反过来短标题（「存档」）也占满 120dp，白扔 90dp。
    //
    // 固定宽用在「需要纵向对齐的列」上才对；这里是 FlowRow 里的自适应 chip，
    // 应该用 `widthIn(max = …)` 给它一个上限、让它按内容收缩。
    // 上限仍然要留 —— 不加限制的话一个超长标题会占满整行，
    // 把 FlowRow 挤成一行只放一个 chip。
    //
    // 同时 `IconButton(modifier = Modifier.size(24.dp))` 的命中区只有 24dp，
    // 远低于 48dp。这里换成 32dp 的紧凑按钮（`chipHeight=30` 的容器塞不下 48dp，
    // 32dp 是这个高度下的物理上限），并在外层加 `heightIn(min = Sp.chipHeight)`。
    Row(
        Modifier
            .heightIn(min = Sp.chipHeight)
            .clip(Radius.chipShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable {
                if (a.url.isNotBlank()) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url)))
                    }.onFailure {
                        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sp.tight),
    ) {
        Text(
            a.kindEnum.label,
            style = AppText.badge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            a.title,
            style = AppText.chip,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // 自适应 + 上限，替代原来的硬 width(120.dp)
            modifier = Modifier.widthIn(max = 160.dp),
        )
        if (a.targetVersion.isNotBlank()) {
            Text(
                "v${a.targetVersion}",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
        // 32dp 命中区（在 30dp 高的 chip 里是能给出的最大值）
        Box(
            Modifier
                .size(32.dp)
                .clip(Radius.circle)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "删除附属资源",
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 添加附属资源的弹窗:类型 + 标题 + 链接 + 适用版本 + 剧透级别 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddAttachmentDialog(
    onDismiss: () -> Unit,
    onConfirm: (Attachment) -> Unit,
) {
    var kind by remember { mutableStateOf(AttachmentKind.CHINESE_PATCH) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var targetVersion by remember { mutableStateOf("") }
    var spoiler by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加附属资源") },
        text = {
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                    verticalArrangement = Arrangement.spacedBy(Sp.tight),
                ) {
                    AttachmentKind.entries.forEach { k ->
                        FilterChip(k.label, kind == k) { kind = k }
                    }
                }
                Spacer(Modifier.height(Sp.base))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("标题,例如「汉化补丁 v1.2」", style = AppText.meta) },
                    singleLine = true,
                    textStyle = AppText.meta,
                    shape = Radius.chipShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Sp.base))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = { Text("链接(可留空)", style = AppText.meta) },
                    singleLine = true,
                    textStyle = AppText.meta,
                    shape = Radius.chipShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Sp.base))
                OutlinedTextField(
                    value = targetVersion,
                    onValueChange = { targetVersion = it },
                    placeholder = { Text("适用本体版本(如 1.02)", style = AppText.meta) },
                    singleLine = true,
                    textStyle = AppText.meta,
                    shape = Radius.chipShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == AttachmentKind.GUIDE) {
                    Spacer(Modifier.height(Sp.base))
                    Text("攻略会含剧透,选一个级别:", style = AppText.statLabel)
                    Spacer(Modifier.height(Sp.tight))
                    Row(horizontalArrangement = Arrangement.spacedBy(Sp.base)) {
                        listOf(0 to "无剧透", 1 to "轻微", 2 to "严重").forEach { (lvl, label) ->
                            FilterChip(label, spoiler == lvl) { spoiler = lvl }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    onConfirm(
                        Attachment(
                            kind = kind.name,
                            title = title.trim(),
                            url = url.trim(),
                            targetVersion = targetVersion.trim(),
                            spoilerLevel = spoiler,
                        )
                    )
                },
            ) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ---- 小工具 ----

@Composable
internal fun RowInProgress(label: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter, vertical = Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayLoadingIndicator(dotSize = 5.dp, gap = 4.dp)
        Spacer(Modifier.width(Sp.base))
        Text(label, style = AppText.meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun HintText(text: String) {
    Text(
        text,
        style = AppText.statLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Sp.gutter, vertical = Sp.base),
    )
}

/** 复制到剪贴板(统一入口,避免每处重复拿 ClipboardManager) */
internal fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("GalAether", text))
    android.widget.Toast.makeText(context, "链接已复制", android.widget.Toast.LENGTH_SHORT).show()
}

/** SearchGal 平台标签转中文 */
internal fun tagLabel(tag: String): String = when (tag) {
    "NoReq" -> "免登录"
    "Login" -> "需登录"
    "LoginPay" -> "需登录付费"
    "magic" -> "魔法"
    "SuDrive" -> "快速网盘"
    "MixDrive" -> "混合网盘"
    else -> tag
}

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
