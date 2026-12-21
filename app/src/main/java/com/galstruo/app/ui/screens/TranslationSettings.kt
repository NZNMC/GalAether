package com.galstruo.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.galstruo.app.engine.OfflineJapanese
import com.galstruo.app.engine.TranslationProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.galstruo.app.engine.TranslationService
import com.galstruo.app.ui.components.PreferenceCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TranslationSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var vision by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    var selectVision by remember { mutableStateOf<Boolean?>(null) }
    fun profile() = TranslationProfile(address.trim(),key.trim(),text.trim(),vision.trim())
    fun runTask(task: suspend () -> String) {
        if (busy) return
        busy = true
        status = ""
        scope.launch {
            try { status = task() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                status = if (e is java.io.IOException && e.message?.startsWith("/") != true)
                    e.message ?: "检查网络后重试" else "请检查 HTTPS 接口地址和模型名称"
            } finally { busy = false }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val saved = TranslationService.load(context)
            address = saved.address
            key = saved.key
            text = saved.text
            vision = saved.vision
        } catch (_: Exception) { status = "未能读取本机配置，请重新填写" }
        finally { busy = false }
    }
    val colors = MaterialTheme.colorScheme
    PreferenceCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("免费离线翻译", style = MaterialTheme.typography.titleMedium)
            Text("日文 → 简体中文 · 无需账号或网络。游戏内点「嵌字翻译 → 免费离线」，未识别的句子保留原文。", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            var source by remember { mutableStateOf("") }
            var result by remember { mutableStateOf("") }
            var running by remember { mutableStateOf(false) }
            var credits by remember { mutableStateOf(false) }
            val sample = "明日、一緒に学校に行こう！"
            OutlinedTextField(source, { if (it.length <= 1000) { source = it; result = "" } },
                Modifier.fillMaxWidth(), enabled = !running, maxLines = 4,
                label = { Text("输入日文试译") }, placeholder = { Text(sample) })
            if (result.isNotEmpty()) SelectionContainer {
                Text(result, style = MaterialTheme.typography.bodyLarge, color = colors.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(enabled = !running, onClick = {
                    if (source.isBlank()) source = sample
                    val input = source
                    running = true
                    scope.launch {
                        try {
                            val output = withContext(Dispatchers.IO) {
                                OfflineJapanese.get(context.assets).translate(input)
                            }
                            result = if (output == input) "暂未识别，试试更短的日文句子" else output
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { result = "离线词库加载失败" }
                        finally { running = false }
                    }
                }) { Text(if (running) "翻译中…" else if (source.isBlank()) "试译例句" else "离线翻译") }
                TextButton(onClick = { credits = true }) { Text("词库说明") }
            }
            if (credits) AlertDialog(onDismissRequest = { credits = false },
                title = { Text("离线词库") },
                text = { SelectionContainer {
                    Text(remember { context.assets.open("ja/NOTICE.txt").bufferedReader().use { it.readText() } },
                        Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
                } },
                confirmButton = { TextButton(onClick = { credits = false }) { Text("知道了") } })
        }
    }
    PreferenceCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("在线翻译服务", style = MaterialTheme.typography.titleMedium)
            Text("支持兼容 Chat Completions 的服务。修改地址会清空输入框中的密钥。", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            OutlinedTextField(address, { value ->
                if (value != address) { key = ""; models = emptyList(); address = value; status = "" }
            }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text("API 地址") }, placeholder = { Text("https://example.com/v1") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(key, { key = it; models = emptyList(); status = "" },
                Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("API Key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            FilledTonalButton(onClick = {
                runTask {
                    val p = profile()
                    p.endpoint()
                    models = TranslationService.models(p)
                    "已获取 ${models.size} 个模型，请按用途选择"
                }
            }, enabled = !busy && address.isNotBlank()) { Text("获取模型列表") }
        }
    }
    PreferenceCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("模型选择", style = MaterialTheme.typography.titleMedium)
            Text("可直接填写模型 ID。看图翻译需要支持图片输入的模型。", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            for (image in listOf(false,true)) {
                OutlinedTextField(if (image) vision else text, {
                    if (image) vision = it else text = it
                    status = ""
                }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                    label = { Text(if (image) "看图翻译" else "嵌字与回顾") },
                    trailingIcon = {
                        if (models.isNotEmpty()) TextButton(onClick = { selectVision = image }, enabled = !busy) { Text("选择") }
                    })
            }
            Text("测试仅发送一句问候，可能计费。图片识别请在游戏里试用。",style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { runTask {
                    val p = profile()
                    val model = p.text.ifBlank { p.vision }
                    TranslationService.answer(p,model,"请简短回应。","你好",64)
                    "连接成功 · $model"
                } }, enabled = !busy && address.isNotBlank() && (text.isNotBlank() || vision.isNotBlank())) { Text("测试连接") }
                Button(onClick = { runTask {
                    TranslationService.save(context,profile())
                    "已加密保存，下次打开游戏翻译时使用"
                } }, enabled = !busy && address.isNotBlank() && (text.isNotBlank() || vision.isNotBlank())) { Text("保存") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotBlank()) Text(status, color = colors.primary)
        }
    }
    Column {
        Text("配置仅保存在这台设备上。游戏内仍会询问是否发送文字或画面。", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { clear = true },enabled = !busy) { Text("清除本机配置", color = colors.error) }
    }

    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清除翻译配置？") },
        text = { Text("保留游戏词典和译文。已开始的翻译请在游戏中停止。") },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = {
            clear = false
            runTask {
                TranslationService.save(context,null)
                address = ""; key = ""; text = ""; vision = ""; models = emptyList()
                "已清除"
            }
        }) { Text("清除") } })
    selectVision?.let { image ->
        var filter by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { selectVision = null },
            title = { Text(if (image) "选择视觉模型" else "选择文本模型") },
            text = {
                Column {
                    OutlinedTextField(filter,{filter = it},singleLine = true, label = { Text("搜索模型") })
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(models.filter { it.contains(filter,true) }, key = { it }) { id ->
                            TextButton(onClick = {
                                if (image) vision = id else text = id
                                status = ""; selectVision = null
                            }, modifier = Modifier.fillMaxWidth()) { Text(id,modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = {selectVision = null}) { Text("关闭") } })
    }
}
