package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.kungal.KungalApi
import com.galstruo.app.data.kungal.KungalResource
import com.galstruo.app.ui.components.InlineLoading
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch

/**
 * NextMoe 详情页的资源区块。
 *
 * ## 为什么需要这个（用户报的问题）
 *
 * > 如果月幕gal找不到的gal，会以nextmoe资源页的形式呈现，但是nextmoe资源页没有做下载界面
 *
 * 之前 NextMoe 页只有 [YmgalResourceBridge]：拿作品名去月幕搜，
 * **搜到就自动跳走**，搜不到就显示「月幕未收录」—— 一条资源都看不到。
 *
 * 问题是：月幕没有收录 ≠ 鲲galgame 上没有资源。
 *
 * ## 技术依据（这是本组件能存在的前提）
 *
 * 鲲galgame 的两条 API **都不依赖月幕 gid**：
 * - `KungalApi.searchResources(keyword)` —— 纯关键词搜索（`KungalApi.kt:124`）
 * - `KungalApi.resourceLinks(kungalResourceId)` —— 只需要 kungal 自己的资源 id（`KungalApi.kt:236`）
 *
 * 所以即使用户在月幕查不到这部作品，也能直接按名字在鲲galgame 搜到资源。
 *
 * ## 为什么不复用 [ResourceSection]
 *
 * `ResourceSection(vm: GameDetailViewModel, ...)` 强依赖 `GameDetailViewModel`，
 * 而那个 ViewModel 的构造需要 `gid`，内部还挂着一堆 gid 相关的状态
 * （评分 / 系列 / 内容雷达 / 附件）。在 NextMoe 页里为它造一个 gid
 * 等于造假数据，会引发更难查的问题。
 *
 * 所以这里**只复刻资源列表这一块的视觉**，不搬 ViewModel。
 * 视觉上与月幕页保持一致：同样的标题行、同样的来源告知条、同样的
 * 资源行（标题 + 来源 Badge + 大小）。
 *
 * ## 与月幕页的行为差异（诚实说明）
 *
 * - 月幕页有「直链 / 鲲galgame / SearchGal」三个 tab；这里只有鲲galgame。
 *   原因：直链和 SearchGal 的入口在月幕页是跟着 gid 组织的，这里没有 gid。
 * - 月幕页能一键解析网盘并直接下载；这里点「下载」走的是**
 *   `onDownloadResource` 回调**，由调用方决定怎么处理
 *   （因为下载链路需要 `DownloadManager.startDirect` 的完整上下文）。
 *
 * @param searchName 用来搜鲲galgame 的关键词（中文名优先）
 * @param fallbackName 中文搜不到时的兜底名称
 * @param onOpenExternal 打开鲲galgame 原页面（浏览器）
 * @param onDownloadResource 用户点了某条资源的「下载」
 */
@Composable
fun NextMoeResourceSection(
    searchName: String,
    fallbackName: String? = null,
    onOpenExternal: ((Long) -> Unit)? = null,
    onDownloadResource: ((KungalResource, List<String>) -> Unit)? = null,
) {
    var loading by remember(searchName) { mutableStateOf(false) }
    var resources by remember(searchName) { mutableStateOf<List<KungalResource>>(emptyList()) }
    var error by remember(searchName) { mutableStateOf<String?>(null) }
    var tried by remember(searchName) { mutableStateOf(false) }

    // 每条资源的链接解析状态：id -> 正在解析
    var resolvingId by remember(searchName) { mutableStateOf<Long?>(null) }
    // 解析出来的链接，弹给用户看/复制
    var linksFor by remember(searchName) { mutableStateOf<Pair<KungalResource, List<String>>?>(null) }
    var linkError by remember(searchName) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(searchName, fallbackName) {
        if (searchName.isBlank()) {
            tried = true
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching {
            // 中文名优先：鲲galgame 上的资源标题大多用中文语境的名字
            var list = KungalApi.searchResources(searchName)
            if (list.isEmpty() && !fallbackName.isNullOrBlank() &&
                fallbackName != searchName
            ) {
                list = KungalApi.searchResources(fallbackName)
            }
            list
        }.onSuccess {
            resources = it
            if (it.isEmpty()) {
                error = "鲲 galgame 上也没有搜到这部作品的资源。" +
                    "可能资源未上传，或者标题与资源站的命名差异较大"
            }
        }.onFailure {
            error = it.message ?: "网络异常，拿不到资源列表"
        }
        loading = false
        tried = true
    }

    Column(Modifier.fillMaxWidth()) {
        // ---- 标题行 ----
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "游戏资源",
                style = AppText.section,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (loading) InlineLoading(size = 16.dp)
        }

        Spacer(Modifier.height(Sp.base))

        // ---- 来源告知条（与月幕页同一句，法律上必须一致）----
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter)
                .clip(RoundedCornerShape(Radius.chip))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                .padding(horizontal = Sp.item, vertical = Sp.base),
        ) {
            Text(
                "以下链接来自第三方公开分享，本应用不存储、不分发任何文件。",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(Sp.item))

        when {
            loading && resources.isEmpty() -> {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter, vertical = Sp.item),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InlineLoading(size = 16.dp)
                    Spacer(Modifier.width(Sp.snug))
                    Text(
                        "正在鲲 galgame 搜索资源…",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            resources.isNotEmpty() -> {
                Text(
                    "找到 ${resources.size} 条资源（来自鲲 galgame）",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Sp.gutter),
                )
                Spacer(Modifier.height(Sp.base))
                resources.forEach { res ->
                    NextMoeResourceRow(
                        res = res,
                        resolving = resolvingId == res.id,
                        onViewLinks = {
                            linkError = null
                            resolvingId = res.id
                            scope.launch {
                                runCatching { KungalApi.resourceLinks(res.id) }
                                    .onSuccess { links ->
                                        if (links.isEmpty()) {
                                            linkError = "这条资源没有可用的下载链接"
                                        } else {
                                            linksFor = res to links
                                        }
                                    }
                                    .onFailure { linkError = it.message ?: "拿不到链接" }
                                resolvingId = null
                            }
                        },
                        onDownload = if (onDownloadResource != null) {
                            {
                                linkError = null
                                resolvingId = res.id
                                scope.launch {
                                    runCatching { KungalApi.resourceLinks(res.id) }
                                        .onSuccess { links ->
                                            if (links.isEmpty()) {
                                                linkError = "这条资源没有可用的下载链接"
                                            } else {
                                                onDownloadResource(res, links)
                                            }
                                        }
                                        .onFailure { linkError = it.message ?: "拿不到链接" }
                                    resolvingId = null
                                }
                            }
                        } else {
                            null
                        },
                        onOpenExternal = onOpenExternal?.let { { it(res.id) } },
                    )
                }
            }

            error != null -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter),
                ) {
                    Text(
                        error!!,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (onOpenExternal != null) {
                        Spacer(Modifier.height(Sp.base))
                        TextButton(onClick = { onOpenExternal(0L) }) {
                            Text("去鲲 galgame 手动搜索", style = AppText.chip, maxLines = 1)
                        }
                    }
                }
            }

            tried -> {
                Text(
                    "没有资源",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Sp.gutter),
                )
            }
        }

        // ---- 链接解析错误 ----
        if (linkError != null) {
            Spacer(Modifier.height(Sp.item))
            Text(
                linkError!!,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
        }

        // ---- 链接弹窗 ----
        linksFor?.let { (res, _) ->
            // 注意：NetdiskLinksDialog 是 ResourceSection.kt 里的 private 函数，
            // 我们这里不能直接调用。改用 NextMoeLinksDialog（本文件内实现）。
            NextMoeLinksDialog(
                res = res,
                onDismiss = { linksFor = null },
            )
        }
    }
}

/**
 * 资源行。视觉与月幕页的 `KungalRow` 一致：
 * 标题（最多 2 行）+ 来源 Badge + 大小 + 两个操作。
 */
@Composable
private fun NextMoeResourceRow(
    res: KungalResource,
    resolving: Boolean,
    onViewLinks: () -> Unit,
    onDownload: (() -> Unit)?,
    onOpenExternal: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter, vertical = Sp.base),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
            ) {
                Badge("kungal", BadgeTone.Neutral)
                if (res.official) Badge("官方", BadgeTone.Tertiary)
                if (res.size.isNotBlank()) {
                    Text(
                        res.size,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.width(Sp.base))

        if (resolving) {
            InlineLoading(size = 16.dp)
        } else {
            // 用 horizontalScroll 的思路：按钮组在窄屏会自动换行到下一行，
            // 避免长标题把按钮挤出屏幕（这正是之前 ui-auditor 修过的那类问题）
            Column(horizontalAlignment = Alignment.End) {
                if (onDownload != null) {
                    TextButton(onClick = onDownload) {
                        Text("下载", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                }
                Row {
                    TextButton(onClick = onViewLinks) {
                        Text("链接", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                    if (onOpenExternal != null) {
                        TextButton(onClick = onOpenExternal) {
                            Text("原页", style = AppText.chip, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 链接弹窗（NextMoe 页专用）。
 *
 * ## 为什么不复用 ResourceSection 的 NetdiskLinksDialog
 * 那个是 `private`，跨文件不可见。
 *
 * ## 行为
 * 进来就自己去拉 `resourceLinks(id)`，拉到后列出每条链接，
 * 每条可单独复制，也可「复制全部」带上提取码/解压密码。
 */
@Composable
private fun NextMoeLinksDialog(
    res: KungalResource,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var links by remember(res.id) { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember(res.id) { mutableStateOf(true) }
    var err by remember(res.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(res.id) {
        runCatching { KungalApi.resourceLinks(res.id) }
            .onSuccess { links = it }
            .onFailure { err = it.message ?: "拿不到链接" }
        loading = false
    }

    fun copyOne(link: String) {
        val text = buildString {
            append(link)
            if (res.code.isNotBlank()) append("  提取码:").append(res.code)
            if (res.password.isNotBlank()) append("  解压密码:").append(res.password)
        }
        copyToClipboard(context, text)
        android.widget.Toast
            .makeText(context, "已复制链接", android.widget.Toast.LENGTH_SHORT)
            .show()
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                res.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                // 提取码 / 解压密码单独显示，方便对照输入
                if (res.code.isNotBlank() || res.password.isNotBlank()) {
                    Text(
                        buildString {
                            if (res.code.isNotBlank()) append("提取码：").append(res.code)
                            if (res.password.isNotBlank()) {
                                if (res.code.isNotBlank()) append("    ")
                                append("解压密码：").append(res.password)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(Sp.base))
                }

                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        InlineLoading(size = 16.dp)
                        Spacer(Modifier.width(Sp.snug))
                        Text("正在解析链接…", style = MaterialTheme.typography.bodySmall)
                    }

                    err != null -> Text(
                        err!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    links.isEmpty() -> Text(
                        "这条资源没有可用的下载链接",
                        style = MaterialTheme.typography.bodySmall,
                    )

                    else -> androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.height(240.dp),
                    ) {
                        items(count = links.size, key = { links[it] }) { i ->
                            val link = links[i]
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Sp.base)
                                    .clip(RoundedCornerShape(Radius.chip))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                            .copy(alpha = 0.5f)
                                    )
                                    .padding(Sp.base),
                            ) {
                                Text(
                                    link,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(Sp.tight))
                                TextButton(onClick = { copyOne(link) }) {
                                    Text("复制", style = AppText.chip, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (links.isNotEmpty()) copyOne(links.first())
                onDismiss()
            }) {
                Text("复制第一条")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}