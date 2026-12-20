package com.galstruo.app.engine

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Toast
import kotlinx.coroutines.*
import org.json.JSONArray
import kotlin.coroutines.resume

/** Sessions are scoped to a single local document and explicitly started by the player. */
internal class EmbeddedText(private val activity: Activity, game: String, private val scope: CoroutineScope) {
    private fun notice(text: String) = Toast.makeText(activity,text,Toast.LENGTH_LONG).show()
    private val reader = GameReader(activity,game,scope,::notice)
    private var job: Job? = null
    private var detach: (() -> Unit)? = null
    val active get() = job?.isActive == true

    fun choose() {
        if (active) {
            stop()
            notice("已关闭嵌字，下一句恢复原文")
            return
        }
        AlertDialog.Builder(activity).setTitle("嵌字翻译")
            .setMessage("从下一句开始，直接在游戏里显示中文。优先使用本游戏词典，未收录的对白可交给系统日中翻译或自选在线服务。")
            .setNeutralButton("取消",null)
            .setNegativeButton("在线嵌字") { _,_ -> reader.configure({ start(true) },embedded=true) }
            .setPositiveButton("本机嵌字") { _,_ -> start(false) }.show()
    }

    fun importLines() = reader.importLines()

    fun stop() {
        job?.cancel()
        job = null
        reader.stop()
        runCatching { detach?.invoke() }
        detach = null
    }

    private fun View.browser(): WebView? {
        if (this is WebView) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).browser()?.let { return it }
        return null
    }

    private suspend fun WebView.eval(script: String) = withTimeout(3000) {
        suspendCancellableCoroutine<String> { cont ->
            evaluateJavascript(script) { if (cont.isActive) cont.resume(it ?: "null") }
        }
    }

    fun start(online: Boolean) {
        stop()
        val view = activity.window.decorView.browser()
        val url = view?.url
        if (view == null || url == null || Uri.parse(url).let {
                it.scheme != "http" || it.host !in listOf("localhost","127.0.0.1") || it.port <= 0
            }) {
            notice("请等本地游戏加载完成再开启")
            return
        }
        val origin = Uri.parse(url).authority
        fun sameOrigin() = view.url?.let { Uri.parse(it) }?.let {
            it.scheme == "http" && it.authority == origin
        } == true
        val session = java.util.UUID.randomUUID().toString()
        val guard = "window.__galText && window.__galText.session === '$session' && window.__galText."
        job = scope.launch {
            try {
                val js = withContext(Dispatchers.IO) {
                    activity.assets.open("gal_native_text.js").bufferedReader().use { it.readText() }
                }
                check(view.url == url && view.isAttachedToWindow)
                detach = { if (sameOrigin()) view.evaluateJavascript(guard + "stop()",null) }
                val engine = view.eval("$js('$session')").trim('"')
                if (engine !in listOf("RPG Maker","Tyrano")) {
                    notice("未找到标准对白窗口，请进入游戏后再试。支持 RPG Maker MV/MZ 和 Tyrano")
                    return@launch
                }
                notice("$engine 嵌字已开启，在小钟菜单中选「停止嵌字」可关闭")
                var errors = 0
                while (isActive && view.isAttachedToWindow && view.url == url) {
                    val batch = JSONArray(view.eval(guard + "poll()"))
                    if (batch.length() == 0) { delay(120); continue }
                    val id = batch.getInt(0)
                    val parts = batch.getJSONArray(1)
                    require(parts.length() in 1..40)
                    val source = List(parts.length()) { parts.getString(it) }
                    require(source.sumOf { it.length } <= 3000)
                    val result = try {
                        reader.lines(source,online).also { errors = 0 }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        if (++errors == 1) notice("翻译失败，本句使用原文")
                        reader.knownLines(source)
                    }
                    ensureActive()
                    if (view.url != url) break
                    // JSON array is data only. Never include connection settings in the game.
                    val data = JSONArray(result).toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029")
                    view.eval(guard + "resolve($id,$data)")
                    if (errors >= 3 || (online && reader.requests >= 100)) {
                        notice(if (errors >= 3) "多次翻译失败，已关闭嵌字" else "已达到 100 次请求，在线嵌字已关闭")
                        return@launch
                    }
                }
            } catch (_: Exception) {
                if (isActive) notice("游戏窗口已改变或无响应，已退出嵌字")
            } finally {
                if (isActive) {
                    reader.stop()
                    runCatching { detach?.invoke() }
                    detach = null
                }
            }
        }
    }
}
