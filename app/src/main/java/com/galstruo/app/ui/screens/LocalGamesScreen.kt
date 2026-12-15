package com.galstruo.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.galstruo.app.engine.EngineDispatcher
import java.io.File

/**
 * 引擎启动的共享工具。
 *
 * ## 这个文件为什么只放两个函数
 *
 * 最初这里是一个完整的「本地游戏」页面（独立入口 + SAF 选择器 + 列表）。
 * 但用户明确要求：
 * > 本地游戏启动直接放在游戏库
 *
 * 于是独立页面不需要了 —— 游戏库每一项直接带「开始」按钮，
 * 详情页的「我的记录」里有关联本地文件的入口。
 *
 * ## 保留了什么
 *
 * 1. [describeLaunchOutcome] —— `LaunchOutcome` → 中文。
 *    游戏库、详情页都要用，**文案必须一致** ——
 *    同一个错误在两个页面说两套话会让用户以为是两个问题。
 *
 * 2. [resolveTreeUri] —— SAF 的 tree URI → 真实目录。
 *    `MyRecordSection` 里「关联本地文件」要用。
 */

/**
 * 把启动结果翻译成给用户看的一句话。
 */
fun describeLaunchOutcome(outcome: EngineDispatcher.LaunchOutcome): String = when (outcome) {
    EngineDispatcher.LaunchOutcome.Started -> "已启动引擎"

    is EngineDispatcher.LaunchOutcome.Unsupported ->
        buildString {
            append("「${outcome.engine.displayName}」引擎暂未接入。")
            append("\n\n应用自带的引擎：")
            append(EngineDispatcher.supportedEngineNames().joinToString(" / "))
            append("，另外电脑（Windows）游戏可以用自带的电脑模式运行。")
            append("\n\n如果这其实是电脑游戏（文件夹里有 .exe），")
            append("可以在游戏库里打开这个游戏的操作菜单，把「运行方式」改成「电脑模式」再试。")
        }

    EngineDispatcher.LaunchOutcome.UnknownEngine ->
        "没认出这个目录是什么引擎。\n\n" +
            "确认你选的是「游戏的根目录」（不是它的上一层，也不是没解压的压缩包）：\n" +
            "• KiriKiri 应该有 .xp3 文件\n" +
            "• ONScripter 应该有 0.txt 或 nscript.dat\n" +
            "• Siglus 应该有 scene.pck\n" +
            "• Artemis 应该有 root.pfs\n" +
            "• 电脑（Windows）游戏应该有 .exe 文件\n\n" +
            "如果目录是对的，可以在游戏库里打开这个游戏的操作菜单，" +
            "把「运行方式」改成「电脑模式」或「安卓引擎」再试。"

    is EngineDispatcher.LaunchOutcome.InvalidPath -> outcome.message

    is EngineDispatcher.LaunchOutcome.MissingRuntime -> if (outcome.packId == EngineDispatcher.PC_PACK_ID) {
        "PC 运行包还没有下载。\n\n" +
            "玩 Windows（PC）游戏需要先下载一次 PC 运行包（约 120 MB），" +
            "下载完成后再点「开始游戏」就能玩，以后不用再下载。\n\n详情：${outcome.detail}"
    } else buildString {
        append("缺少运行时组件「${outcome.packId}」\n\n")
        append("这是随安装包一起提供的引擎运行库，正常情况下会自动解压。\n")
        append("如果反复出现，说明安装包可能损坏 —— 重新安装应用可以修复。\n")
        append("\n详情：${outcome.detail}")
    }

    is EngineDispatcher.LaunchOutcome.Failed -> "启动失败：${outcome.message}"
}

// ============================================================
// SAF 路径解析
// ============================================================

/**
 * 把 SAF 的 tree URI 解析成真实目录。
 *
 * ## 用户报的 bug：「随便选一个目录，报错拿不到这个目录的真实路径」
 *
 * 上一版只处理了 `com.android.externalstorage.documents` 这一个
 * DocumentsProvider，而且 docId 的解析很短视：
 * ```kotlin
 * val docId = path.substringAfterLast("/tree/", "").substringAfterLast("/document/", "")
 * ```
 * 一旦遇到别的 provider（MT 管理器自己就是一个 DocumentsProvider），
 * docId 格式完全不同，直接返回 null。
 *
 * ## 现在的解析策略（五条，依次尝试）
 *
 * ### 1. 标准 externalstorage provider
 * 绝大多数系统的「文件」应用走这条：
 * ```
 * content://com.android.externalstorage.documents/tree/primary%3AGames
 *   → docId = "primary:Games"
 *   → /storage/emulated/0/Games
 *
 * content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AGames
 *   → docId = "1A2B-3C4D:Games"
 *   → /storage/1A2B-3C4D/Games
 * ```
 *
 * ### 2. Downloads provider
 * ```
 * content://com.android.providers.downloads.documents/tree/downloads
 *   → /storage/emulated/0/Download
 * ```
 *
 * ### 3. 任意 provider 的 `_data` 列
 * 部分第三方 provider（含部分 ROM 自带）会在 Cursor 里给出真实路径。
 * 注意要同时查 tree URI 和它对应的 document URI。
 *
 * ### 4. `DocumentsContract` 的 displayName 反查
 * 拿不到 `_data` 时，用 displayName 在各常用根目录下找同名目录。
 * 这是最后的手段 —— 可能找错（同名目录），所以**只在唯一命中时采用**。
 *
 * ### 5. 全部失败 → 返回 null，调用方提示用户换目录
 *
 * ## 为什么不能百分之百成功
 *
 * SAF 的设计意图就是**不让**应用知道真实路径 —— 应用只该用
 * `DocumentFile` 操作文件。真实路径是"走后门"，能不能拿到
 * 完全取决于 provider 的实现。
 *
 * 彻底解决需要做 **SAF 镜像**：把选中目录的文件复制到应用私有目录，
 * 引擎读私有目录。但 galgame 动辄几 GB，复制代价太大，当前不做。
 */
fun resolveTreeUri(context: Context, uri: Uri): File? {
    // ---- 策略 1：标准 externalstorage provider ----
    externalStoragePath(uri)?.let { if (it.isDirectory) return it }

    // ---- 策略 2：Downloads provider ----
    downloadsPath(uri)?.let { if (it.isDirectory) return it }

    // ---- 策略 3：查 _data 列 ----
    dataColumnPath(context, uri)?.let { if (it.isDirectory) return it }

    // ---- 策略 4：用 displayName 在各根目录下找 ----
    displayNamePath(context, uri)?.let { if (it.isDirectory) return it }

    return null
}

/**
 * 策略 1：`com.android.externalstorage.documents`。
 *
 * docId 格式固定为 `<卷标识>:<相对路径>`：
 * - `primary:Games/xxx` → `/storage/emulated/0/Games/xxx`
 * - `1A2B-3C4D:Games`   → `/storage/1A2B-3C4D/Games`（SD 卡）
 */
private fun externalStoragePath(uri: Uri): File? {
    val authority = uri.authority ?: return null
    if (!authority.contains("externalstorage")) return null

    val docId = extractDocId(uri) ?: return null
    val decoded = Uri.decode(docId)
    val colon = decoded.indexOf(':')
    if (colon <= 0) return null

    val volume = decoded.substring(0, colon)
    val relative = decoded.substring(colon + 1).trimStart('/')

    val base = if (volume.equals("primary", ignoreCase = true)) {
        "/storage/emulated/0"
    } else {
        "/storage/$volume"
    }
    return if (relative.isBlank()) File(base) else File(base, relative)
}

/**
 * 策略 2：`com.android.providers.downloads.documents`。
 *
 * 系统的「下载」合集。docId 常是 `downloads` 或 `raw:/storage/...`。
 */
private fun downloadsPath(uri: Uri): File? {
    val authority = uri.authority ?: return null
    if (!authority.contains("downloads")) return null

    val docId = extractDocId(uri) ?: return null
    val decoded = Uri.decode(docId)

    // raw:/storage/emulated/0/Download 这种直接是路径
    if (decoded.startsWith("raw:")) {
        return File(decoded.removePrefix("raw:"))
    }
    // downloads → 公共下载目录
    if (decoded.equals("downloads", ignoreCase = true) || decoded.isBlank()) {
        return File("/storage/emulated/0/Download")
    }
    // 有些实现给的是纯数字 ID，此时只能用 _data 或 displayName
    return null
}

/**
 * 策略 3：读 Cursor 的 `_data` 列。
 *
 * 同时尝试 tree URI 本身和由它派生的 document URI ——
 * 有些 provider 只对其一支持 `_data`。
 */
private fun dataColumnPath(context: Context, uri: Uri): File? {
    val candidates = buildList {
        add(uri)
        // tree URI 派生的 document URI
        runCatching {
            val docId = extractDocId(uri)
            if (!docId.isNullOrBlank()) {
                add(
                    DocumentsContract.buildDocumentUri(
                        uri.authority ?: return@runCatching,
                        docId,
                    )
                )
            }
        }
    }

    for (candidate in candidates) {
        try {
            context.contentResolver.query(
                candidate,
                arrayOf(android.provider.MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                    if (idx >= 0) {
                        val p = cursor.getString(idx)
                        if (!p.isNullOrBlank()) {
                            val f = File(p)
                            if (f.isDirectory) return f
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // 这个候选不行，试下一个
        }
    }
    return null
}

/**
 * 策略 4：用 displayName 在各常用根目录下找同名目录。
 *
 * ## 为什么放在最后
 * 这是**猜**。如果用户有多个同名目录（比如两个 `Games`），
 * 可能选错。所以只在「恰好一个命中」时才采用。
 */
private fun displayNamePath(context: Context, uri: Uri): File? {
    val name = try {
        val docId = extractDocId(uri)
        if (docId != null) {
            DocumentsContract.buildDocumentUri(uri.authority ?: return null, docId).let { docUri ->
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME
                        )
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
            }
        } else {
            null
        }
    } catch (_: Exception) {
        null
    } ?: return null

    if (name.isBlank()) return null

    // 在这些根目录下找同名目录
    val roots = listOf(
        "/storage/emulated/0",
        "/storage/emulated/0/Download",
        "/storage/emulated/0/Documents",
        "/sdcard",
        "/storage",
    )
    // 也扫一遍所有外置卷
    val volumes = runCatching {
        File("/storage").listFiles()
            ?.filter { it.isDirectory && it.name != "emulated" && it.name != "self" }
            ?.map { it.absolutePath }
            ?: emptyList()
    }.getOrDefault(emptyList())

    val candidates = (roots + volumes)
        .map { File(it, name) }
        .filter { it.isDirectory }
        .distinctBy { it.absolutePath }

    // 只接受唯一命中
    return candidates.singleOrNull()
}

/**
 * 从 tree/document URI 里抠出 docId。
 *
 * 三种形态都要处理：
 * ```
 * .../tree/primary%3AGames           → primary:Games
 * .../tree/primary%3AGames/document/primary%3AGames%2Fsub  → primary:Games/sub
 * .../document/primary%3AGames       → primary:Games
 * ```
 */
private fun extractDocId(uri: Uri): String? {
    val path = uri.path ?: return null

    // 优先取 /document/ 之后的（更精确，带完整子路径）
    val fromDocument = path.substringAfterLast("/document/", "")
    if (fromDocument.isNotBlank()) return fromDocument

    // 退回 /tree/ 之后的
    val fromTree = path.substringAfterLast("/tree/", "")
    if (fromTree.isNotBlank()) return fromTree

    return null
}
