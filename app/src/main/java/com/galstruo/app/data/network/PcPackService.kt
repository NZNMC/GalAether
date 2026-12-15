package com.galstruo.app.data.network

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.galstruo.app.MainActivity
import com.galstruo.app.data.download.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PC 运行包后台下载服务（1.7.4）。
 *
 * 运行包约 120 MB、60 个文件，要下好几分钟；放进前台服务，
 * 用户切走或锁屏时系统也不会杀掉下载。下载、续传、校验都在
 * [PcRuntimePack.ensure] 里，这里只负责挂进度通知和结果通知。
 */
class PcPackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null
    private var watch: Job? = null
    private var foregroundStarted = false
    private var lastKey = ""
    private var lastAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DownloadService.createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService 之后 5 秒内必须 startForeground，先挂占位通知
        ensureForeground()
        if (intent?.action == ACTION_CANCEL) {
            val running = work
            if (running == null || !running.isActive) stopAndShutDown() else running.cancel()
            return START_NOT_STICKY
        }
        startWork()
        return START_NOT_STICKY
    }

    private fun ensureForeground() {
        if (foregroundStarted) return
        startForeground(ONGOING_ID, build("正在准备下载 PC 运行包", "即将开始", 0, true))
        foregroundStarted = true
    }

    private fun startWork() {
        if (work?.isActive == true) return
        if (watch == null) watch = scope.launch {
            PcRuntimePack.progress.collect { onProgress(it) }
        }
        work = scope.launch {
            var ok = false
            var cancelled = false
            var error: String? = null
            try {
                ok = withContext(Dispatchers.IO) { PcRuntimePack.ensure(applicationContext) }
            } catch (e: CancellationException) {
                cancelled = true
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            finish(ok, cancelled, error)
        }
    }

    private fun onProgress(p: PcPackProgress) {
        if (!foregroundStarted) return
        if (p.phase != PcPackPhase.CHECKING && p.phase != PcPackPhase.DOWNLOADING) return
        val key = "${p.phase}/${p.fileNo}/${p.percent}"
        val now = SystemClock.elapsedRealtime()
        // 系统对频繁刷新通知有限流，这里最多 0.7 秒刷一次
        if (key == lastKey || now - lastAt < MIN_UPDATE_MS) return
        lastKey = key
        lastAt = now
        val n = if (p.phase == PcPackPhase.CHECKING) {
            build("正在检查 PC 运行包", "请稍候", 0, true)
        } else {
            build("正在下载 PC 运行包", "${p.fileNo}/${p.fileCount} · ${p.percent}%", p.percent, false)
        }
        nm().notify(ONGOING_ID, n)
    }

    private fun finish(ok: Boolean, cancelled: Boolean, error: String?) {
        watch?.cancel()
        watch = null
        stopAndShutDown()
        if (cancelled) return
        val title = if (ok) "PC 运行包下载完成" else "PC 运行包下载失败"
        val text = if (ok) {
            "已就绪，可以开始玩 PC 游戏了"
        } else {
            val why = error ?: PcRuntimePack.progress.value.error ?: "未知原因"
            "$why。再点一次会接着上次的进度下载"
        }
        val n = NotificationCompat.Builder(this, DownloadService.CHANNEL_ID)
            .setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        nm().notify(RESULT_ID, n)
    }

    private fun build(title: String, text: String, percent: Int, indeterminate: Boolean) =
        NotificationCompat.Builder(this, DownloadService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(
                0, "取消",
                PendingIntent.getService(
                    this, 1, Intent(this, PcPackService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun nm() = getSystemService(NotificationManager::class.java)

    private fun stopAndShutDown() {
        if (foregroundStarted) stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ONGOING_ID = 1201
        private const val RESULT_ID = 1202
        private const val MIN_UPDATE_MS = 700L
        private const val ACTION_CANCEL = "com.galstruo.app.action.PC_PACK_CANCEL"

        /** 开始（或继续）下载运行包；已在下载时重复调用无副作用 */
        fun start(context: Context) {
            val app = context.applicationContext
            ContextCompat.startForegroundService(app, Intent(app, PcPackService::class.java))
        }

        /** 取消下载；已下完的文件保留，下次接着下 */
        fun cancel(context: Context) {
            val app = context.applicationContext
            ContextCompat.startForegroundService(app, Intent(app, PcPackService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
