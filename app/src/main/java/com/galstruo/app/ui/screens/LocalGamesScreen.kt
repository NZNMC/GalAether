package com.galstruo.app.ui.screens

import android.content.Context
import android.net.Uri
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
 * 于是独立页面不需要了 —— 游戏库的每一项直接带「开始」按钮，
 * 详情页的「我的记录」里有关联本地文件的入口。
 * 四处散落一个「本地游戏」独立页面反而让用户多找一次。
 *
 * ## 保留了什么
 *
 * 页面虽然删了，但里面有两块逻辑被别处复用，所以留在本文件：
 *
 * 1. [describeLaunchOutcome] —— 把 `LaunchOutcome` 翻译成中文。
 *    游戏库、详情页都要用，而且**文案必须一致**：
 *    同一个错误在两个页面说两套话会让用户以为是两个问题。
 *
 * 2. [resolveTreeUri] —— SAF 的 tree URI → 真实目录。
 *    `MyRecordSection` 里「关联本地文件」要用。
 *
 * ## 为什么 SAF 解析可能失败
 *
 * `DocumentFile` 拿到的是 `content://` URI，几种形态：
 * - `primary:Games/xxx`  → `/storage/emulated/0/Games/xxx`   ✅
 * - `XXXX-XXXX:Games/xx` → `/storage/XXXX-XXXX/Games/xx`     ✅（SD 卡）
 * - 第三方文件管理器自造的 Uri                              ❌ 拿不到真实路径
 *
 * 引擎是原生代码，只认真实文件路径 —— 第三种情况只能提示用户
 * 换个目录，或者用系统自带的「文件」应用选。
 * （彻底解决需要做 SAF 镜像：把文件复制到私有目录再让引擎读，
 *  但那是几十 GB 的复制，代价太大，当前不做。）
 */

/**
 * 把启动结果翻译成给用户看的一句话。
 *
 * 游戏库和详情页共用 —— 文案一致比措辞好听更重要。
 */
fun describeLaunchOutcome(outcome: EngineDispatcher.LaunchOutcome): String = when (outcome) {
    EngineDispatcher.LaunchOutcome.Started -> "已启动引擎"

    is EngineDispatcher.LaunchOutcome.Unsupported ->
        "「${outcome.engine.displayName}」引擎暂未接入。当前支持 " +
            "KiriKiri / ONScripter / Artemis / Tyrano / Siglus / RealLive / " +
            "AVG32 / UK2 / FVP / Ethornell / System35 / System4 / CMVS"

    EngineDispatcher.LaunchOutcome.UnknownEngine ->
        "没认出这个目录是什么引擎。确认选的是游戏的根目录" +
            "（里面应该有 .xp3 / .nsa / scene.pck 这类文件）"

    is EngineDispatcher.LaunchOutcome.InvalidPath -> outcome.message

    is EngineDispatcher.LaunchOutcome.MissingRuntime ->
        "缺少运行时组件「${outcome.packId}」：${outcome.detail}"

    is EngineDispatcher.LaunchOutcome.Failed -> "启动失败：${outcome.message}"
}

/**
 * 把 SAF 的 tree URI 解析成真实目录。
 *
 * 返回 null 表示拿不到真实路径（见文件头的说明）。
 *
 * @param context 用来查 ContentResolver
 * @param uri `ActivityResultContracts.OpenDocumentTree()` 返回的 URI
 */
fun resolveTreeUri(context: Context, uri: Uri): File? {
    return try {
        // ---- 尝试 1：从 URI 路径里抠 docId ----
        //
        // 形态：content://com.android.externalstorage.documents/tree/primary%3AGames%2Fxxx
        val path = uri.path
        if (path != null) {
            val docId = path.substringAfterLast("/tree/", "")
                .substringAfterLast("/document/", "")
            if (docId.isNotBlank()) {
                val decoded = Uri.decode(docId)

                // 内部存储：primary:Games/xxx
                if (decoded.startsWith("primary:")) {
                    val f = File("/storage/emulated/0", decoded.removePrefix("primary:"))
                    if (f.isDirectory) return f
                }

                // 外置存储/SD 卡：XXXX-XXXX:Games/xxx
                val colon = decoded.indexOf(':')
                if (colon > 0) {
                    val f = File(
                        "/storage/${decoded.substring(0, colon)}",
                        decoded.substring(colon + 1),
                    )
                    if (f.isDirectory) return f
                }
            }
        }

        // ---- 尝试 2：查 _data 列 ----
        //
        // 部分文件管理器（含部分国产 ROM 的）会在 Cursor 里提供真实路径。
        context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex("_data")
                if (idx >= 0) {
                    cursor.getString(idx)?.let {
                        val f = File(it)
                        if (f.isDirectory) return f
                    }
                }
            }
        }

        null
    } catch (_: Exception) {
        null
    }
}
