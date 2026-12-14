package com.galstruo.app.data.archive

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.galstruo.app.MainActivity
import com.galstruo.app.data.download.DownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 解压前台服务（1.7.2）。
 *
 * 只负责一件事：解压期间在通知栏挂一条「正在解压」的进度通知，
 * 让系统知道我们在干活，不要把应用杀掉。真正的解压逻辑全在 [ExtractManager]。
 *
 * ## 和下载服务（DownloadService）一样的两个坑
 * 1. startForegroundService 之后 5 秒内必须 startForeground，否则崩溃 ——
 *    所以 onStartCommand 一进来就先挂一个占位通知。
 * 2. 没有任务时不要立刻停：ExtractManager 是先写 Queued 再启动服务的，
 *    但还是留 1.5 秒确认，防止「刚起来就看到空表被停掉」。
 *
 * ## 刷新频率
 * 解压进度回调很密，每次都 notify 会让通知栏卡顿、甚至被系统限流。
 * 同一个阶段里最多每 500 毫秒刷一次；阶段变了（排队 → 准备 → 解压 → 取消）立刻刷。
 *
 * ## 启动前台失败怎么办
 * Android 12+ 在某些后台场景不允许启动前台服务（会抛异常）。
 * 这时服务自己停掉，解压照样在 ExtractManager 里继续跑，只是少了保活。
 */
class ExtractService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observeJob: Job? = null
    private var foregroundStarted = false
    private var lastStartId = 0
    private var lastPostAt = 0L
    private var lastKey: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ExtractManager.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (!ensureForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // 占位通知挂上后，马上换成当前真实状态（排队中的任务不会再有新进度来触发刷新）
        val now = ExtractManager.states.value
        if (now.isNotEmpty()) post(describe(now))
        startObserving()
        return START_NOT_STICKY
    }

    /** 进入前台状态（幂等）。失败返回 false */
    private fun ensureForeground(): Boolean {
        if (foregroundStarted) return true
        val placeholder = baseBuilder()
            .setContentTitle("正在准备解压")
            .setContentText("马上开始")
            .setProgress(0, 0, true)
            .build()
        return try {
            ServiceCompat.startForeground(this, ONGOING_ID, placeholder, foregroundType())
            foregroundStarted = true
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground failed", t)
            false
        }
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

    private fun startObserving() {
        if (observeJob != null) return
        observeJob = scope.launch {
            // collectLatest：新状态来了就丢掉还在等待的旧刷新，天然起到节流作用
            ExtractManager.states.collectLatest { map ->
                if (map.isEmpty()) {
                    delay(STOP_CONFIRM_MS)
                    if (ExtractManager.states.value.isEmpty()) shutDown()
                    return@collectLatest
                }
                val view = describe(map)
                val wait = MIN_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastPostAt)
                if (view.key == lastKey && wait > 0) delay(wait)
                post(view)
            }
        }
    }

    /** 通知栏上要显示的内容。key 相同 = 同一个任务的同一个阶段，只是进度变了 */
    private data class View(
        val key: String,
        val title: String,
        val text: String,
        val percent: Int,
        val indeterminate: Boolean,
    )

    private fun describe(map: Map<String, ExtractState>): View {
        val all = map.values
        // 一次只解一个：优先显示正在解 / 正在取消的，其次正在准备的，最后才是排队的
        val current = all.firstOrNull { it is ExtractState.Running || it is ExtractState.Cancelling }
            ?: all.firstOrNull { it is ExtractState.Preparing }
            ?: all.first()
        val waiting = all.count { it !== current && it is ExtractState.Queued }
        val name = titleOf(current.recordId)
        val tail = if (waiting > 0) "（另有 " + waiting + " 个在排队）" else ""
        return when (current) {
            is ExtractState.Running -> View(
                key = "run:" + current.recordId + ":" + waiting,
                title = "正在解压：" + name,
                text = "已完成 " + current.percent + "%" + sizePart(current) + tail,
                percent = current.percent,
                indeterminate = current.totalBytes <= 0,
            )
            is ExtractState.Preparing -> View(
                key = "prep:" + current.recordId + ":" + current.note + ":" + waiting,
                title = "准备解压：" + name,
                text = current.note.ifBlank { "正在检查压缩包" } + tail,
                percent = 0,
                indeterminate = true,
            )
            is ExtractState.Cancelling -> View(
                key = "cancel:" + current.recordId + ":" + waiting,
                title = "正在取消解压：" + name,
                text = "马上停下" + tail,
                percent = 0,
                indeterminate = true,
            )
            is ExtractState.Queued -> View(
                key = "queue:" + current.recordId + ":" + waiting,
                title = "等待解压：" + name,
                text = "马上开始" + tail,
                percent = 0,
                indeterminate = true,
            )
        }
    }

    private fun sizePart(s: ExtractState.Running): String =
        if (s.totalBytes > 0) "（" + formatSize(s.doneBytes) + " / " + formatSize(s.totalBytes) + "）" else ""

    private fun post(v: View) {
        // 不在前台（刚 shutDown 又来了新任务）时不发：等 onStartCommand 重新挂前台
        if (!foregroundStarted) return
        val n = baseBuilder()
            .setContentTitle(v.title)
            .setContentText(v.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(v.text))
            .setProgress(100, v.percent, v.indeterminate)
            .build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(ONGOING_ID, n) }
            .onFailure { Log.w(TAG, "notify failed", it) }
        lastPostAt = SystemClock.elapsedRealtime()
        lastKey = v.key
    }

    private fun baseBuilder(): NotificationCompat.Builder =
        NotificationCompat.Builder(this, ExtractManager.PROGRESS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            ONGOING_ID,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun titleOf(recordId: String): String {
        val r = DownloadManager.records.value.find { it.id == recordId } ?: return "游戏"
        return r.gameName?.takeIf { it.isNotBlank() } ?: r.fileName
    }

    private fun shutDown() {
        if (foregroundStarted) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        lastKey = null
        // 只停这一次启动：如果期间又有新的解压请求进来，系统不会把服务停掉
        stopSelf(lastStartId)
    }

    // ============================================================
    // 系统给前台服务的时间用完了（Android 14+ 的 dataSync 时长限制）
    // ============================================================
    // 必须在几秒内停掉服务，否则系统会让应用崩溃。
    // 解压本身不在这里，停服务不会中断解压，只是之后少了保活。
    @Deprecated("Android 15 起由两参数版本代替，这里两个都接住")
    override fun onTimeout(startId: Int) {
        handleTimeout()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleTimeout()
    }

    private fun handleTimeout() {
        Log.w(TAG, "foreground service time limit reached, stopping")
        if (foregroundStarted) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    override fun onDestroy() {
        observeJob = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ExtractService"
        private const val ONGOING_ID = 1702
        /** 同一阶段内两次刷新通知的最短间隔 */
        private const val MIN_INTERVAL_MS = 500L
        /** 表空之后等多久再确认停止（和下载服务一致） */
        private const val STOP_CONFIRM_MS = 1500L

        private fun formatSize(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024) String.format(Locale.US, "%.2f GB", mb / 1024)
            else String.format(Locale.US, "%.1f MB", mb)
        }
    }
}
