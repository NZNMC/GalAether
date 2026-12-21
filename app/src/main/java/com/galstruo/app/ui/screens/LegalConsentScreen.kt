package com.galstruo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.galstruo.app.core.Legal
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 首次启动的**强制法律协议确认页**。
 *
 * ## 为什么必须是"强制 + 滑到底"
 *
 * 之前法律文本埋在「设置 → 法律与许可」里。问题不是用户能不能看到，
 * 而是**开发者无法证明用户看过**。一份藏在三级菜单里的免责声明，
 * 在争议中很难被认定为"已经向用户提示并取得同意"。
 *
 * 这一页要解决的就是这个问题，做法有三条硬要求：
 *
 * 1. **全屏、不可跳过** —— 应用启动时先于一切功能出现
 * 2. **必须滑到文档末尾** —— 「同意」按钮在滑到底之前是 disabled
 * 3. **同意动作要落盘** —— 写入时间戳 + 协议版本（见
 *    [com.galstruo.app.data.SettingsStore.acceptLegal]），
 *    这是事后唯一可查的证据
 *
 * ## 「滑到底」是怎么判定的
 *
 * 用 [rememberLazyListState] 的 `layoutInfo`：
 *
 * ```
 * lastVisibleIndex >= totalItems - 1
 * ```
 *
 * 注意**不能**用 `canScrollForward == false` 之类的滚动状态判断 ——
 * 那在内容不足一屏时也会成立/或不成立，行为不稳定。而
 * `visibleItemsInfo.lastOrNull()?.index` 直接回答"最后一项有没有出现过"，
 * 这在内容短于一屏时也正确（此时最后一项一开始就可见 → 视为已到底）。
 *
 * ## 为什么按文档分段，而不是一个超长文本
 *
 * 一次性把 4 份文档拼成一条 10000+ 字的 Text 会有两个问题：
 * - 单条 item 的测量/布局开销大，滚动会卡
 * - "第几项"没有语义，无法告诉用户"还剩几份没读"
 *
 * 拆成「每份文档一个 section」之后，进度可以真实反映"读了几份"。
 *
 * ## 不同意怎么办
 *
 * [onDecline] 由调用方决定。当前实现是显示一个说明页，然后
 * `finishAffinity()` 退出应用 —— 不是"点不同意也能继续用"。
 * 这一点很重要：**如果不同意也能用，那这次同意就没有意义**。
 */
@Composable
fun LegalConsentScreen(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    val context = LocalContext.current

    // ---- 文档内容：异步从 assets 读 ----
    var docs by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                Legal.CONSENT_DOCS.map { name ->
                    name to context.assets.open("legal/$name")
                        .bufferedReader()
                        .use { it.readText() }
                        .let(::mdToPlainForConsent)
                }
            }.onSuccess { docs = it }
                .onFailure { loadError = it.message ?: "读取失败" }
        }
    }

    val listState = rememberLazyListState()

    // ---- 是否滑到底 ----
    //
    // derivedStateOf 是必须的：直接读 layoutInfo 会让每次滚动都触发整页重组。
    val reachedEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = info.totalItemsCount
            total > 0 && last >= total - 1
        }
    }

    // 内容不足一屏时，reachedEnd 一开始就为 true —— 这是正确行为
    val canAgree = reachedEnd && docs != null

    val progress by animateFloatAsState(
        targetValue = if (docs == null) 0f else listState.layoutInfo.let { info ->
            val total = info.totalItemsCount
            if (total <= 0) 0f
            else ((info.visibleItemsInfo.lastOrNull()?.index ?: 0) + 1).toFloat() / total
        },
        label = "consentProgress",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {

            // ============ 顶部标题 ============
            Column(Modifier.padding(horizontal = Sp.wide, vertical = Sp.base)) {
                Text(
                    "使用前请阅读并同意",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(Sp.tight))
                Text(
                    "启动时联网检查更新。翻译、手账总结和存档接力仅在你确认或开启后发送内容。" +
                        "请滑动到全部内容末尾后勾选同意。",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Sp.item))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // ============ 文档正文 ============
            Box(Modifier.weight(1f)) {
                when {
                    loadError != null -> Box(
                        Modifier.fillMaxSize().padding(Sp.gutter),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "无法读取法律文本：$loadError\n\n" +
                                "请重新安装应用。若问题持续，法律文本全文见 " +
                                "github.com/NZNMC/GalAether 的 docs/legal/ 目录。",
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }

                    docs == null -> Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "正在载入条款…",
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = Sp.wide,
                            end = Sp.wide,
                            top = Sp.item,
                            bottom = com.galstruo.app.ui.components.contentBottomInset(),
                        ),
                    ) {
                        docs!!.forEachIndexed { index, (name, text) ->
                            item(key = "doc_$name") {
                                Column {
                                    Text(
                                        consentDocTitle(name),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(Sp.base))
                                    Text(
                                        text,
                                        style = AppText.meta,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(Sp.section))
                                }
                            }
                            // 最后一份文档之后再加一个"到底了"的结束块。
                            // 这一块的意义不只是视觉收尾：它保证"最后一项"
                            // 一定是一个**独立可测量**的 item，滑到底的判定
                            // 不会因为最后一份文档恰好很长而模糊。
                            if (index == docs!!.lastIndex) {
                                item(key = "consent_end") {
                                    ConsentEndMarker()
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // ============ 底部操作区 ============
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = Sp.wide, vertical = Sp.item),
            ) {
                // 未滑到底时的提示
                AnimatedVisibility(visible = !canAgree && docs != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = Sp.base),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(Sp.tight))
                        Text(
                            "请继续下滑，阅读到条款末尾",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    onClick = onAgree,
                    enabled = canAgree,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text(
                        if (canAgree) "我已阅读并同意" else "请先阅读到末尾",
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(Modifier.height(Sp.tight))

                TextButton(
                    onClick = onDecline,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "不同意",
                        style = AppText.chip,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(Sp.base))

                Text(
                    "本应用完全免费、无广告、无内购。不提供任何游戏文件，" +
                        "仅聚合第三方公开信息并启动你本机已有的游戏。" +
                        "完整法律文本（含第三方开源许可与开源说明）见设置 → 法律与许可。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * 列表末尾的「已到末尾」标记。
 *
 * 它存在的技术理由见 [LegalConsentScreen] 里的说明：给"滑到底"提供
 * 一个位置确定的最后一项。
 */
@Composable
private fun ConsentEndMarker() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Sp.section),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(Sp.base))
        Text(
            "以上是全部条款",
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Sp.tight))
        Text(
            "点击下方「我已阅读并同意」继续。\n" +
                "如果你不同意其中任何一项，请点「不同意」退出并卸载本应用。",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** 首启页里每份文档的标题（不读 md 里的一级标题，避免和页面标题打架） */
private fun consentDocTitle(fileName: String): String = when (fileName) {
    "DISCLAIMER.md" -> "一、免责声明"
    "TERMS.md" -> "二、用户协议"
    "PRIVACY.md" -> "三、隐私政策"
    "DMCA.md" -> "四、权利人投诉与下架处理指引"
    else -> fileName
}

/**
 * 首启页专用的 Markdown → 纯文本。
 *
 * 与 `LegalScreen.kt` 里的 `mdToPlain` 逻辑一致，但**独立一份**而不是共用：
 * 首启页的排版约束不同（页宽更窄、需要更紧凑的行距），而且
 * 首启页的文本一旦渲染错乱会直接影响"用户是否读完"的判断 ——
 * 这里宁可多一份代码，也不要让设置页的排版改动意外影响首启页。
 */
private fun mdToPlainForConsent(md: String): String {
    val sb = StringBuilder()
    var inCodeBlock = false

    for (rawLine in md.lines()) {
        val line = rawLine.trimEnd()

        if (line.trimStart().startsWith("```")) {
            inCodeBlock = !inCodeBlock
            continue
        }
        if (inCodeBlock) {
            sb.append("    ").append(line).append('\n')
            continue
        }
        if (line.isBlank()) {
            sb.append('\n')
            continue
        }

        // 表格分隔行 |---|---| 丢弃
        if (line.trimStart().startsWith("|") &&
            line.replace(Regex("""[\s|:\-]"""), "").isEmpty()
        ) {
            continue
        }

        var out = line

        // 表格行 → a · b · c
        if (out.trimStart().startsWith("|")) {
            val cells = out.trim().trim('|').split('|').map { it.trim() }
            out = cells.filter { it.isNotEmpty() }.joinToString(" · ")
        }

        out = when {
            out.startsWith("######") -> "▸ " + out.removePrefix("######").trim()
            out.startsWith("#####") -> "▸ " + out.removePrefix("#####").trim()
            out.startsWith("####") -> "▸ " + out.removePrefix("####").trim()
            out.startsWith("###") -> "▍" + out.removePrefix("###").trim()
            out.startsWith("##") -> "▍" + out.removePrefix("##").trim()
            // 一级标题在首启页不重复展示（页面自己已有标题），降级成普通强调
            out.startsWith("#") -> out.removePrefix("#").trim()
            else -> out
        }

        out = out.replace(Regex("""^(\s*)[-*+]\s+"""), "$1· ")
        out = out.replace(Regex("""^(\s*)(\d+)\.\s+"""), "$1$2. ")
        out = out.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        out = out.replace(Regex("""__(.+?)__"""), "$1")
        out = out.replace(Regex("""`([^`]+)`"""), "$1")
        out = out.replace(Regex("""\[([^\]]+)\]\(([^)]+)\)"""), "$1 ($2)")

        if (out.trimStart().startsWith(">")) {
            out = "  " + out.trimStart().removePrefix(">").trim()
        }

        sb.append(out).append('\n')
    }

    return sb.toString().replace(Regex("""\n{3,}"""), "\n\n").trim()
}

/**
 * 「不同意」之后显示的说明页。
 *
 * 目标不是把用户劝回来，而是**明确说明后果**并提供一个干净的出口：
 * - 说明为什么必须同意才能用（否则这次同意无意义）
 * - 说明卸载后本机数据会一并删除
 * - 提供「返回再看一次」的选项（用户可能是误触）
 */
@Composable
fun LegalDeclineScreen(
    onBackToConsent: () -> Unit,
    onExit: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Sp.wide),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "无法继续使用",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Sp.section))
            Text(
                "本应用的条款中包含对你责任的说明与开发者的免责范围。" +
                    "你选择不同意，应用就不能继续使用 —— " +
                    "如果「不同意也能用」，那这次确认就没有任何意义。",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Sp.item))
            Text(
                "应用将退出。本机已保存的设置与记录会随卸载一并删除，" +
                    "开发者无法访问也无法为你保留。",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Sp.chunk))

            Button(
                onClick = onExit,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("退出应用", fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(Sp.base))

            TextButton(onClick = onBackToConsent, modifier = Modifier.fillMaxWidth()) {
                Text("返回再看一次条款", style = AppText.chip)
            }
        }
    }
}
