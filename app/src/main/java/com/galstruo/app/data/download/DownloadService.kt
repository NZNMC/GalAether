package com.galstruo.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.galstruo.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 下载期间的前台通知、唤醒与网络恢复。 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collectJob: Job? = null
    private var foregroundStarted = false
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        private var current: Network? = null
        private var validated = false
        override fun onAvailable(network: Network) {
            current = network
            validated = false
            DownloadManager.networkAvailable()
        }
        override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) {
            if (current != network) return
            val ready = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (ready && !validated) DownloadManager.networkAvailable()
            validated = ready
        }
        override fun onLost(network: Network) {
            if (network != current) return
            current = null
            validated = false
            DownloadManager.networkLost()
        }
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private var heldSince = 0L

    private fun keepAwake(transferring: Boolean) {
        if (!transferring) {
            wakeLock?.let { if (it.isHeld) it.release() }
            return
        }
        val now = SystemClock.elapsedRealtime()
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GalAether:Download")
            .also { it.setReferenceCounted(false); wakeLock = it }
        if (!lock.isHeld || now - heldSince >= 240_000L) {
            lock.acquire(300_000L)
            heldSince = now
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        runCatching { connectivity.registerDefaultNetworkCallback(networkCallback) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // ============================================================
        // 先把前台通知挂上，再开始观察
        // ============================================================
        //
        // ## 为什么必须在这里就 startForeground
        // Android 8+ 规定：`startForegroundService()` 之后，
        // 服务必须在 **5 秒内** 调用 `startForeground()`，否则系统直接
        // 抛 `RemoteServiceException: Context.startForegroundService() did not
        // then call Service.startForeground()` —— 应用崩溃。
        //
        // 旧实现要等到 `tasks` 的**第一次 emit** 才在 `updateNotification()`
        // 里调 `startForeground`。而 `DownloadManager.startDirect()` 的顺序是：
        // ```
        // startForegroundService(...)   ← 5 秒倒计时开始
        // scope.launch { run(id) }      ← 之后才会 set() 触发 emit
        // ```
        // 主线程被占用（大列表渲染、GC）时，这个 emit 可能晚于 5 秒 → 崩溃。
        //
        // 现在入口处立刻挂一个占位通知，把窗口彻底关掉；
        // 后续 emit 会把它替换成带进度的真实通知。
        ensureForeground()

        startObserving()
        return START_STICKY
    }

    /**
     * 立刻进入前台状态（幂等）。
     *
     * 用一个"正在准备"的占位通知 —— 它存在的时间通常只有几十毫秒，
     * 一旦 `tasks` emit 就被 [updateNotification] 覆盖。
     */
    private fun ensureForeground() {
        if (foregroundStarted) return
        val placeholder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("正在准备下载")
            .setContentText("即将开始")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()
        startForeground(ONGOING_ID, placeholder)
        foregroundStarted = true
    }

    private fun startObserving() {
        if (collectJob != null) return
        collectJob = scope.launch {
            DownloadManager.restorePending()
            DownloadManager.tasks.collect { map ->
                val active = map.values.filter {
                    it.archiving || it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING
                }
                keepAwake(active.any { it.state == DownloadState.DOWNLOADING || it.archiving })
                when {
                    active.isNotEmpty() -> {
                        updateNotification(active)
                        kotlinx.coroutines.delay(750)
                    }

                    // ============================================================
                    // 没有活跃任务时**不要立刻 stopSelf**
                    // ============================================================
                    //
                    // ## 旧实现的竞态
                    // 旧代码是 `map.isEmpty() || foregroundStarted -> stopAndShutDown()`。
                    // 但 `DownloadManager` 的顺序是：
                    // ```
                    // startForegroundService(...)   ← 服务起来
                    // scope.launch { run(id) }      ← 任务稍后才进 _tasks
                    // ```
                    // 于是服务可能在"任务还没进 StateFlow"的那一刻先看到空 map，
                    // 直接 stopSelf —— 刚起来的服务被杀，下载通知再也不会更新。
                    //
                    // 加一个短延迟确认：空表之后再等一会儿，仍然没有活跃任务才停。
                    // 期间如果来了新任务，`active.isNotEmpty()` 会重新走上面的分支。
                    map.isEmpty() || foregroundStarted -> {
                        kotlinx.coroutines.delay(STOP_CONFIRM_MS)
                        val stillIdle = DownloadManager.tasks.value.values.none {
                            it.archiving || it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING
                        }
                        if (stillIdle) stopAndShutDown()
                    }

                    else -> stopSelf()  // 只有已结束的任务,等归档通知后自行停止
                }
            }
        }
    }

    private fun updateNotification(active: List<DownloadTask>) {
        val totalDone = active.sumOf { it.downloadedBytes }
        val totalSize = if (active.all { it.totalBytes > 0 }) active.sumOf { it.totalBytes } else 0L
        val speed = active.sumOf { it.bytesPerSecond }
        val status = when {
            active.all { it.archiving } -> "正在保存文件"
            speed > 0 -> android.text.format.Formatter.formatFileSize(this, speed) + "/s"
            active.any { it.retryNumber > 0 } -> "等待网络重连"
            else -> "正在连接"
        }
        val percent = if (totalSize > 0) (totalDone * 100 / totalSize).toInt() else 0
        val title = if (active.size == 1) active.first().fileName else "正在下载 ${active.size} 个文件"

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (totalSize > 0) "$percent% · $status" else status)
            .setProgress(100, percent, totalSize <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        if (foregroundStarted) {
            nm.notify(ONGOING_ID, notification)
        } else {
            startForeground(ONGOING_ID, notification)
            foregroundStarted = true
        }
    }

    private fun stopAndShutDown() {
        if (foregroundStarted) stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        keepAwake(false)
        scope.cancel()
        collectJob = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        private const val ONGOING_ID = 1001

        /**
         * 表空之后等多久再确认停止。
         *
         * 取值考虑：够长以覆盖"`startForegroundService` → `run()` 把任务写进
         * StateFlow"这段间隙（正常是微秒级，主线程繁忙时可能到几十毫秒），
         */
        private const val STOP_CONFIRM_MS = 1500L

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID, "下载",
                NotificationManager.IMPORTANCE_LOW,
            )
            nm.createNotificationChannel(channel)
        }
    }
}
