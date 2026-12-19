package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.OverlayTopBarWithBack
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 法律与许可页面。
 *
 * ## 为什么需要这个页面
 *
 * 应用要发布到 Bilibili 和 GitHub，必须把法律文本放在**用户能找到的地方**。
 * 之前在设置页弹一个 Dialog 塞一段摘要 —— 那不够：
 *
 * 1. **GPL-2.0 要求分发时提供完整许可文本**，摘要不满足
 * 2. HarmonyOS Sans 的字体许可明确要求「在软件内以显著方式声明」
 * 3. 隐私政策按各地法规应在应用内可查
 *
 * ## 设计
 *
 * 两级结构：
 * ```
 * 一级：五份文档的列表（标题 + 一句话说明）
 * 二级：单份文档的阅读页（可滚动纯文本）
 * ```
 *
 * 内容从 `assets/legal/` 下的 `*.md` 读取 —— **不硬编码成 Kotlin 常量**。
 * 硬编码会导致代码与文档漂移（之前 `LICENSE_TEXT` 就写错成 MIT，
 * 而实际是 GPL-2.0）。
 *
 * ## 为什么不渲染完整 Markdown
 *
 * 这几份文档的主要结构是标题、段落、列表、表格。完整 Markdown 渲染器
 * 要引入额外依赖（约 200KB），而我们的需求只有：
 * - 标题加粗放大
 * - 列表加圆点
 * - 表格降级成「列1 · 列2 · 列3」的纯文本行
 *
 * 用 [plainNotes] 那套轻量转换就够了，且不增加 APK 体积。
 * 表格降级会导致一点可读性损失，但内容完整。
 */

/** 一份法律文档的元信息 */
private data class LegalDoc(
    /** assets/legal/ 下的文件名 */
    val fileName: String,
    /** 列表里显示的标题 */
    val title: String,
    /** 列表里的一句话说明 */
    val subtitle: String,
    val icon: ImageVector,
)

private val LEGAL_DOCS = listOf(
    LegalDoc(
        fileName = "DISCLAIMER.md",
        title = "免责声明",
        subtitle = "本应用是工具，不提供任何游戏内容",
        icon = Icons.Rounded.Gavel,
    ),
    LegalDoc(
        fileName = "TERMS.md",
        title = "用户协议",
        subtitle = "使用本应用即表示同意这些条款",
        icon = Icons.Rounded.Article,
    ),
    LegalDoc(
        fileName = "PRIVACY.md",
        title = "隐私政策",
        subtitle = "哪些数据只存本地，哪些会发到外部",
        icon = Icons.Rounded.Lock,
    ),
    LegalDoc(
        fileName = "DMCA.md",
        title = "权利人投诉指引",
        subtitle = "如果你是权利人：如何投诉、需要什么材料、多久处理",
        icon = Icons.Rounded.Gavel,
    ),
    LegalDoc(
        fileName = "THIRD_PARTY_LICENSES.md",
        title = "第三方开源许可",
        subtitle = "192 个依赖构件与原生库的许可清单",
        icon = Icons.Rounded.Description,
    ),
    LegalDoc(
        fileName = "OPEN_SOURCE.md",
        title = "开源说明",
        subtitle = "GPL-2.0 赋予你的权利与再分发义务",
        icon = Icons.Rounded.Code,
    ),
)

/**
 * 法律与许可总览页。
 *
 * @param onBack 返回上一页
 */
@Composable
fun LegalScreen(onBack: () -> Unit) {
    var opened by remember { mutableStateOf<LegalDoc?>(null) }

    if (opened != null) {
        LegalDocScreen(doc = opened!!, onBack = { opened = null })
        return
    }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = com.galstruo.app.ui.components.contentBottomInset(),
            ),
        ) {
            item { com.galstruo.app.ui.kit.ScrollTitle("法律与许可", onBack = onBack) }
            items(LEGAL_DOCS, key = { it.fileName }) { doc ->
                LegalRow(doc = doc, onClick = { opened = doc })
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    modifier = Modifier.padding(horizontal = Sp.gutter),
                )
            }

            // 末尾补一段说明：为什么这里只是摘要入口
            item(key = "footer") {
                Spacer(Modifier.height(Sp.section))
                Text(
                    "以上文本同样随源码仓库的 docs/legal/ 目录分发。" +
                        "如果你是通过第三方渠道获得本应用，建议核对 " +
                        "github.com/NZNMC/GalAether 上的原文。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Sp.gutter),
                )
            }
        }

    }
}

@Composable
private fun LegalRow(doc: LegalDoc, onClick: () -> Unit) = com.galstruo.app.ui.SizedPart("许可列表") {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.gutter, vertical = Sp.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            doc.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = Sp.base),
        )
        Column(Modifier.weight(1f)) {
            Text(
                doc.title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                doc.subtitle,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 单份文档的阅读页。
 *
 * 内容从 assets 异步读取 —— 最大的一份 39KB，主线程同步读会有轻微卡顿，
 * 而且 IO 应该走 Dispatchers.IO。
 */
@Composable
private fun LegalDocScreen(doc: LegalDoc, onBack: () -> Unit) {
    val context = LocalContext.current
    var content by remember(doc.fileName) { mutableStateOf<String?>(null) }
    var error by remember(doc.fileName) { mutableStateOf<String?>(null) }

    LaunchedEffect(doc.fileName) {
        withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("legal/${doc.fileName}")
                    .bufferedReader()
                    .use { it.readText() }
            }.onSuccess { content = mdToPlain(it) }
                .onFailure { error = it.message ?: "读取失败" }
        }
    }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        when {
            error != null -> Box(
                Modifier.fillMaxSize().padding(Sp.gutter),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "无法读取「${doc.title}」：$error\n\n" +
                        "完整文本见源码仓库 docs/legal/${doc.fileName}",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            content == null -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text("读取中…", style = AppText.meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = scrollTitleTopPadding(),
                    start = Sp.gutter,
                    end = Sp.gutter,
                    bottom = com.galstruo.app.ui.components.contentBottomInset(),
                ),
            ) {
                item { com.galstruo.app.ui.kit.ScrollTitle(doc.title, onBack = onBack) }
                item {
                    Text(
                        content!!,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (content == null) OverlayTopBarWithBack(title = doc.title, onBack = onBack)
    }
}

/**
 * 极简 Markdown → 纯文本。
 *
 * ## 只做四件事
 * 1. `# 标题` → `▍标题`（视觉上像个标题，不需要额外 style）
 * 2. `**粗体**` → 去掉星号
 * 3. `- 列表` / `* 列表` → `· 列表`
 * 4. `| 表格 | 行 |` → `列1 · 列2`（去掉分隔行）
 *
 * ## 为什么不做真渲染
 * 引入 Markdown 渲染库约 200KB，而这几份文档的排版需求就这么点。
 * 表格降级会损失对齐美感，但内容一字不少 —— 法律文本的**准确性**
 * 比排版重要。
 */
private fun mdToPlain(md: String): String {
    val sb = StringBuilder()
    var inCodeBlock = false

    for (rawLine in md.lines()) {
        val line = rawLine.trimEnd()

        // 代码块：去掉围栏，保留内容（原文缩进已经表达了结构）
        if (line.trimStart().startsWith("```")) {
            inCodeBlock = !inCodeBlock
            continue
        }
        if (inCodeBlock) {
            sb.append("    ").append(line).append('\n')
            continue
        }

        // 空行保留（段落分隔）
        if (line.isBlank()) {
            sb.append('\n')
            continue
        }

        // 表格分隔行 |---|---| 直接丢掉
        if (line.trimStart().startsWith("|") &&
            line.replace(Regex("""[\s|:\-]"""), "").isEmpty()
        ) {
            continue
        }

        var out = line

        // 表格数据行 → 「a · b · c」
        if (out.trimStart().startsWith("|")) {
            val cells = out.trim().trim('|').split('|').map { it.trim() }
            out = cells.filter { it.isNotEmpty() }.joinToString(" · ")
        }

        // 标题
        out = when {
            out.startsWith("######") -> "▸ " + out.removePrefix("######").trim()
            out.startsWith("#####") -> "▸ " + out.removePrefix("#####").trim()
            out.startsWith("####") -> "▸ " + out.removePrefix("####").trim()
            out.startsWith("###") -> "▍" + out.removePrefix("###").trim()
            out.startsWith("##") -> "▍" + out.removePrefix("##").trim()
            out.startsWith("#") -> "██ " + out.removePrefix("#").trim()
            else -> out
        }

        // 列表
        out = out.replace(Regex("""^(\s*)[-*+]\s+"""), "$1· ")
        // 有序列表保留数字但统一缩进
        out = out.replace(Regex("""^(\s*)(\d+)\.\s+"""), "$1$2. ")

        // 粗体/斜体/行内代码
        out = out.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        out = out.replace(Regex("""__(.+?)__"""), "$1")
        out = out.replace(Regex("""`([^`]+)`"""), "$1")

        // 引用块
        if (out.trimStart().startsWith(">")) {
            out = "  " + out.trimStart().removePrefix(">").trim()
        }

        sb.append(out).append('\n')
    }

    // 连续 3 个以上空行压成 1 个（Markdown 里常见）
    return sb.toString()
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()
}
