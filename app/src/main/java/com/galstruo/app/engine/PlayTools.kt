package com.galstruo.app.engine

import android.app.Activity
import androidx.compose.ui.graphics.toArgb
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.ThemeMode
import com.galstruo.app.data.UiSettings
import kotlinx.coroutines.flow.first
import android.app.AlertDialog
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import com.core.engine.LaunchContract
import com.galstruo.app.data.library.SaveVault
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/** 仅附着在本应用主动启动的游戏窗口，不申请系统悬浮窗权限。 */
internal class PlayTools : Application.ActivityLifecycleCallbacks {
    private val active = mutableMapOf<Activity, Deck>()
    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        if (activity is com.galstruo.app.MainActivity || activity.isFinishing) return
        val path = activity.intent?.getStringExtra(LaunchContract.PC_FALLBACK_PATH) ?: return
        try {
            val vault = SaveVault.forGame(activity,path)
            val lock = vault.beginPlaying()
            try { active[activity] = Deck(activity,path,vault,lock) }
            catch (e: Exception) { lock.close(); throw e }
        } catch (_: Exception) {
            Toast.makeText(activity,"无法锁定存档，请退出游戏并在游戏空间检查",Toast.LENGTH_LONG).show()
            activity.finish()
        }
    }
    override fun onActivityResumed(activity: Activity) { active[activity]?.resume() }
    override fun onActivityPaused(activity: Activity) { active[activity]?.pause() }
    override fun onActivityDestroyed(activity: Activity) { active.remove(activity)?.destroy() }
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}

private class Deck(val activity: Activity, val path: String, val vault: SaveVault, val playing: RandomAccessFile) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val screen by lazy { activity.window.decorView as FrameLayout }
    var prefs = UiSettings()
    private val keys = activity.getSharedPreferences("space-keys",0)
    init { scope.launch { runCatching { prefs = SettingsStore(activity.applicationContext).uiSettings.first() } } }
    val reader = GameReader(activity,path,scope,::subtitle)
    private val androidGame = activity.javaClass != com.winlator.XServerDisplayActivity::class.java
    private val embedded = if (activity is com.core.rpgmaker.RpgMakerActivity ||
        activity is com.core.tyrano.TyranoActivity || activity is com.tyranor.runtime.systemnnn.PlayerActivity) EmbeddedText(activity,path,scope) else null
    val density = activity.resources.displayMetrics.density
    fun dp(n: Int) = (n * density).roundToInt()
    var running: Job? = null
    var visible = false
    var started = 0L
    private val color = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = dp(20).toFloat()
        setColor(Color.argb(200,25,32,46))
        setStroke(dp(1),Color.argb(62,255,255,255))
    }
    private val caption = TextView(activity).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        gravity = Gravity.CENTER
        maxLines = 5
        setPadding(dp(14),dp(8),dp(14),dp(8))
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.argb(226,16,20,30)) }
        visibility = View.GONE
        setOnClickListener { stop() }
    }
    private val button = ImageButton(activity).apply {
        contentDescription = "游戏空间，拖动可移动"
        setImageResource(android.R.drawable.ic_menu_recent_history)
        setColorFilter(Color.WHITE)
        setPadding(dp(8),dp(8),dp(8),dp(8))
        background = color
        alpha = .84f
        setOnClickListener {
            if (running?.isActive == true) stop() else {
                alpha = .84f
                scaleX = 1f
                scaleY = 1f
                menu()
            }
        }
        var sx = 0f
        var sy = 0f
        var ox = 0f
        var oy = 0f
        var moved = false
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = event.rawX; sy = event.rawY; ox = view.x; oy = view.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - sx
                    val dy = event.rawY - sy
                    if (abs(dx) + abs(dy) > dp(8)) moved = true
                    if (moved) {
                        view.x = (ox + dx).coerceIn(0f,(screen.width - view.width).coerceAtLeast(0).toFloat())
                        view.y = (oy + dy).coerceIn(0f,(screen.height - view.height).coerceAtLeast(0).toFloat())
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    if (event.eventTime - event.downTime >= 500 && running?.isActive != true) {
                        sendKey(keys.getInt(path,KeyEvent.KEYCODE_ENTER))
                    } else view.performClick()
                }
            }
            true
        }
    }

    fun resume() {
        visible = true
        started = android.os.SystemClock.elapsedRealtime()
        if (button.parent == null) {
            screen.addView(caption, FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
                setMargins(dp(48),dp(16),dp(48),0)
            })
            screen.addView(button,FrameLayout.LayoutParams(dp(40),dp(40),Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(12)
            })
        }
    }
    fun pause() {
        visible = false
        embedded?.stop()
        stop()
    }
    fun destroy() {
        pause()
        scope.cancel()
        runCatching { playing.close() }
    }
    private fun stop() {
        running?.cancel()
        running = null
        reader.stop()
        caption.visibility = View.GONE
        button.visibility = View.VISIBLE
        button.setImageResource(android.R.drawable.ic_menu_recent_history)
    }
    private fun subtitle(value: String) {
        if (!visible) return
        caption.text = value
        caption.visibility = View.VISIBLE
    }
    private fun menu() {
        val level = activity.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val battery = level?.takeIf { it in 0..100 }?.let { "  ·  电量 $it%" }.orEmpty()
        val seconds = (android.os.SystemClock.elapsedRealtime()-started)/1000
        val dark = when (prefs.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            else -> activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val palette = if (prefs.dynamicColor && android.os.Build.VERSION.SDK_INT >= 31) {
            if (dark) androidx.compose.material3.dynamicDarkColorScheme(activity)
            else androidx.compose.material3.dynamicLightColorScheme(activity)
        } else null
        fun tone(key: String) = com.galstruo.app.ui.theme.m3RoleColor(
            prefs.seedHue.takeIf { it in 0..359 }?.toFloat() ?: 266f,key,dark)
        val paper = (palette?.surfaceContainer ?: tone("surfaceContainer")).toArgb()
        val ink = (palette?.onSurface ?: tone("onSurface")).toArgb()
        val panel = if (dark) (palette?.surfaceContainerHigh ?: tone("surfaceContainerHigh")).toArgb()
            else (palette?.surface ?: tone("surface")).toArgb()
        val accent = (palette?.primaryContainer ?: tone("primaryContainer")).toArgb()
        fun bg(value: Int, radius: Int) = GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(value)
        }
        val dialog = android.app.Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12),dp(12),dp(12),dp(14))
        }
        val head = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),0,dp(4),dp(8))
        }
        head.addView(TextView(activity).apply {
            text = "游戏空间"
            textSize = 19f
            setTextColor(ink)
        },LinearLayout.LayoutParams(0,-2,1f))
        head.addView(TextView(activity).apply {
            text = "${seconds/60} 分钟$battery"
            textSize = 12f
            setTextColor(ink)
        })
        if (androidGame) {
            head.addView(TextView(activity).apply {
                text = "退出游戏"
                textSize = 14f
                gravity = Gravity.CENTER
                minHeight = dp(44)
                setPadding(dp(12),0,dp(12),0)
                setTextColor(ink)
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x22000000), bg(panel, 20), null)
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    confirmExit()
                }
            },LinearLayout.LayoutParams(-2,-2).apply { marginStart = dp(10) })
        }
        column.addView(head)
        val quick = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        fun control(name: String, maximum: Int, current: Int, change: (Int) -> Unit) {
            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10),dp(7),dp(10),dp(7))
                background = bg(panel,18)
            }
            val label = TextView(activity).apply {
                text = "$name  ${current * 100 / maximum}%"
                setTextColor(ink)
                textSize = 12f
            }
            cell.addView(label)
            cell.addView(SeekBar(activity).apply {
                contentDescription = name
                max = maximum
                progress = current
                thumbTintList = android.content.res.ColorStateList.valueOf(ink)
                progressTintList = android.content.res.ColorStateList.valueOf(ink)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(view: SeekBar) = Unit
                    override fun onStopTrackingTouch(view: SeekBar) = Unit
                    override fun onProgressChanged(view: SeekBar, value: Int, user: Boolean) {
                        if (user) runCatching { change(value) }.onSuccess {
                            label.text = "$name  ${value * 100 / maximum}%"
                        }.onFailure {
                            Toast.makeText(activity,"请使用系统设置调整$name",Toast.LENGTH_SHORT).show()
                        }
                    }
                })
            },LinearLayout.LayoutParams(-1,dp(34)))
            quick.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(4),0,dp(4),dp(4)) })
        }
        val levelNow = activity.window.attributes.screenBrightness.takeIf { it >= 0f }
            ?: (android.provider.Settings.System.getInt(activity.contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS,128)/255f)
        control("游戏亮度",100,(levelNow * 100).roundToInt().coerceIn(5,100)) { value ->
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = value.coerceAtLeast(5) / 100f }
        }
        val audio = activity.getSystemService(android.media.AudioManager::class.java)
        val stream = android.media.AudioManager.STREAM_MUSIC
        if (!audio.isVolumeFixed) {
            val max = audio.getStreamMaxVolume(stream)
            if (max > 0) control("媒体音量",max,audio.getStreamVolume(stream)) { value ->
                audio.setStreamVolume(stream,value,0)
            }
        }
        column.addView(quick)
        fun choose(i: Int) {
            dialog.dismiss()
            stop()
            when (i) {
                0 -> snapshot()
                1 -> reader.textDialog()
                2 -> reader.configure(::translate)
                3 -> advance()
                4 -> keys()
                5 -> if (androidGame) {
                    // 保留可点击的入口，避免引擎吞掉返回键后无法退出。
                    button.alpha = .48f
                    button.scaleX = .72f
                    button.scaleY = .72f
                } else button.visibility = View.GONE
                6 -> embedded?.choose()
                7 -> embedded?.dictionary()
            }
        }
        val labels = mutableListOf("保存此刻","对话翻译","看图翻译","自动推进","发送按键",if (androidGame) "收起工具" else "隐藏工具")
        if (embedded != null) {
            labels.add(if (embedded.active) "停止嵌字" else "嵌字翻译")
            labels.add("游戏词典")
        }
        for (row in 0 until labels.size / 2) {
            val line = LinearLayout(activity)
            repeat(2) { col ->
                val i = row*2+col
                val tile = TextView(activity).apply {
                    text = labels[i]
                    setTextColor(ink)
                    textSize = 15f
                    minHeight = dp(50)
                    gravity = Gravity.CENTER
                    background = android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(0x220080ff),
                        bg(if (i == 0) accent else panel,16),null)
                    isFocusable = true
                    setOnClickListener { choose(i) }
                }
                line.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(4),dp(4),dp(4),dp(4)) })
            }
            column.addView(line)
        }
        column.addView(TextView(activity).apply {
            text = "请先在游戏里存档，快照只备份已有进度"
            val hintView = this
            val performance = scope.launch {
                while (isActive) {
                    val memory = withContext(Dispatchers.IO) { android.os.Debug.getPss() / 1024 }
                    hintView.text = "游戏进程内存 $memory MB · 快照只备份已有存档"
                    delay(3000)
                }
            }
            dialog.setOnDismissListener { performance.cancel() }
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0,dp(10),0,dp(2))
            setTextColor(ink)
        })
        dialog.setContentView(ScrollView(activity).apply { addView(column) })
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setBackgroundDrawable(bg(paper,26))
        dialog.show()
        dialog.window?.setLayout(minOf(dp(410),screen.width - dp(28)),WindowManager.LayoutParams.WRAP_CONTENT)
    }
    private fun confirmExit() {
        AlertDialog.Builder(activity)
            .setTitle("退出游戏？")
            .setMessage("未保存的进度会丢失，请先在游戏里存档。")
            .setNegativeButton("继续游戏", null)
            .setPositiveButton("退出游戏") { _,_ ->
                if (activity.isFinishing || activity.isDestroyed) return@setPositiveButton
                stop()
                embedded?.stop()
                when (activity) {
                    is org.tvp.kirikiri2.KR2Activity -> org.tvp.kirikiri2.KR2Activity.exit()
                    is com.akira.tyranoemu.remote.ArtemisLauncherBaseActivity -> activity.exitFromBack()
                    else -> activity.finish()
                }
            }.show()
    }

    private fun snapshot() {
        val title = EditText(activity).apply { hint = "路线或当前选择（选填）"; setSingleLine() }
        AlertDialog.Builder(activity).setTitle("备份已有存档和画面").setView(FrameLayout(activity).apply { setPadding(dp(18),dp(4),dp(18),dp(4)); addView(title) })
            .setNegativeButton("取消", null).setPositiveButton("保存") { _,_ ->
                val name = title.text.toString().trim().take(60).ifBlank { "游戏中快照" }
                scope.launch {
                    delay(420)
                    if (!visible) return@launch
                    val frame = capture(false)
                    val message = withContext(Dispatchers.IO) {
                        val bytes = frame?.let { bitmap ->
                            try { ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG,82,it) }.toByteArray() }
                            finally { bitmap.recycle() }
                        }
                        runCatching {
                            if (vault.capture(name,image=bytes) != null)
                                if (bytes != null) "快照已保存" else "存档已备份，本次未取得画面"
                            else "没有找到存档，请先在游戏里保存"
                        }.getOrElse { "保存失败，请在游戏空间检查" }
                    }
                    if (visible) Toast.makeText(activity,message,Toast.LENGTH_SHORT).show()
                }
            }.show()
    }
    private fun sendKey(code: Int) {
        if (!visible || !activity.hasWindowFocus()) return
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,code))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,code))
    }
    private fun keys() {
        val codes = intArrayOf(KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_SPACE,KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)
        AlertDialog.Builder(activity).setTitle("发送按键 · 长按时钟重复此键")
            .setItems(arrayOf("确认","空格","Esc","上","下","左","右")) { _,i ->
                keys.edit().putInt(path,codes[i]).apply()
                scope.launch { delay(320); sendKey(codes[i]) }
            }.show()
    }
    private fun advance() {
        AlertDialog.Builder(activity).setTitle("自动发送空格键")
            .setMessage("游戏可能用空格确认选项。请留意剧情分支，点暂停键即可停止。")
            .setPositiveButton("每 4 秒") { _,_ -> startKeys(4000) }
            .setNeutralButton("每 8 秒") { _,_ -> startKeys(8000) }
            .setNegativeButton("取消",null).show()
    }
    private fun startKeys(interval: Long) {
        button.setImageResource(android.R.drawable.ic_media_pause)
        running = scope.launch {
            repeat(150) { delay(interval); if (!activity.hasWindowFocus()) return@repeat; sendKey(KeyEvent.KEYCODE_SPACE) }
            button.setImageResource(android.R.drawable.ic_menu_recent_history)
        }
    }

    private fun translate(continuous: Boolean) {
        button.setImageResource(android.R.drawable.ic_media_pause)
        running = scope.launch {
            delay(500)
            var last = -1L
            var sent = 0
            var checks = 0
            while (visible && sent < 30 && checks++ < 90 && activity.hasWindowFocus()) {
                val image = capture(true)
                if (image == null) { subtitle("当前窗口无法读取画面"); break }
                try {
                    var sample = 0L
                    for (y in 0 until image.height step 8) for (x in 0 until image.width step 8)
                        sample = sample * 31 + image.getPixel(x,y)
                    if (sample != last) {
                        last = sample
                        sent++
                        if (!reader.vision(image)) break
                    }
                } finally { image.recycle() }
                if (!continuous) break
                delay(4000)
            }
            button.setImageResource(android.R.drawable.ic_menu_recent_history)
        }
    }

    private fun surface(view: View): SurfaceView? {
        if (!view.isShown) return null
        if (view is SurfaceView && view.holder.surface.isValid) return view
        if (view !is ViewGroup) return null
        return (0 until view.childCount).mapNotNull { surface(view.getChildAt(it)) }.maxByOrNull { it.width * it.height }
    }
    private suspend fun capture(bottom: Boolean): Bitmap? {
        if (!visible || activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) return null
        val target = surface(screen)
        val width = target?.width ?: screen.width
        val height = target?.height ?: screen.height
        if (width <= 0 || height <= 0) return null
        val rect = android.graphics.Rect(0,if (bottom) (height * .58f).toInt() else 0,width,height)
        val scale = minOf(1f,1280f / maxOf(rect.width(),rect.height()))
        val dest = Bitmap.createBitmap((rect.width()*scale).roundToInt().coerceAtLeast(1),
            (rect.height()*scale).roundToInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        if (target == null) { button.alpha = 0f; caption.alpha = 0f }
        return try {
            if (target == null) delay(65)
            if (!visible || !activity.hasWindowFocus()) return null
            suspendCancellableCoroutine { result ->
                val callback = PixelCopy.OnPixelCopyFinishedListener { status ->
                    if (result.isActive && status == PixelCopy.SUCCESS) result.resume(dest)
                    else { dest.recycle(); if (result.isActive) result.resume(null) }
                }
                if (target != null) PixelCopy.request(target,rect,dest,callback,Handler(Looper.getMainLooper()))
                else PixelCopy.request(activity.window,rect,dest,callback,Handler(Looper.getMainLooper()))
            }
        } catch (_: IllegalArgumentException) { dest.recycle(); null }
        finally { button.alpha = .84f; caption.alpha = 1f }
    }
}
