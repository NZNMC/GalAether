package com.galstruo.app

import android.app.Application
import android.content.Context
import android.net.Uri
import com.galstruo.app.core.AppLog
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.local.SearchHistoryStore
import com.galstruo.app.data.network.NetConfig
import com.galstruo.app.data.series.SeriesStore
import com.galstruo.app.data.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 应用入口:为无界面组件(下载服务等)提供全局 Context。
 *
 * ## 启动性能的关键改动
 * 旧实现把七份 JSON 的 **同步读盘** 全放在 `onCreate` 的主线程上,
 * 库大了之后冷启动白屏几百毫秒。现在全部挪到 [bootJob](IO 线程),
 * [MainActivity] 在数据就绪前显示占位(它本来就有这个分支)。
 *
 * 顺序读而不是并发读:避免同时打开太多文件句柄,而且这些文件都很小。
 */
class GalAetherApp : Application() {

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext

        bootJob = ioScope.launch {
            // 逐个恢复本地数据。任何一个失败都不影响其余(JsonStore 内部已兜住异常)
            runCatching { DownloadManager.loadRecords() }
            runCatching { FavoriteStore.load() }
            runCatching { HistoryStore.load() }
            runCatching { SearchHistoryStore.load() }
            runCatching { LibraryStore.load() }
            runCatching { AttachmentStore.load() }
            runCatching { VetoStore.load() }
            runCatching { SeriesStore.load() }
            AppLog.d("本地数据加载完成")
        }

        // 恢复网络代理与自选下载目录
        ioScope.launch {
            runCatching {
                val s = SettingsStore(this@GalAetherApp).uiSettings.first()
                NetConfig.update(s.proxyEnabled, s.proxyHost, s.proxyPort)
                if (s.downloadUri.isNotBlank()) {
                    DownloadDir.update(Uri.parse(s.downloadUri))
                }
                // 恢复外部服务配置。
                // 这两个是 Volatile 的全局单例字段，必须在任何网络请求之前设好，
                // 否则第一次首页加载会用默认值（公共解析站 + 匿名限流）。
                // Cookie 保险库必须最早初始化 —— 解析时要用它读登录态。
                // 这里在协程作用域里，`this` 是 CoroutineScope，所以要显式给 Context
                com.galstruo.app.data.netdisk.NetdiskCookieVault.init(applicationContext)
                com.galstruo.app.data.netdisk.NetdiskResolver.customHost =
                    s.netdiskHost.trim().ifBlank { null }
                com.galstruo.app.data.nextmoe.NextMoeApi.appKey =
                    s.nextMoeKey.trim().ifBlank { null }
            }.onFailure { AppLog.w("恢复网络/目录配置失败", it) }
        }

        // 云同步:自动监听数据变化上传,启动时与云端对账一次
        SyncManager.init(SettingsStore(this))
        // 鲲galgame 登录状态:恢复上次登录的用户信息(官网接口退役后的兜底)
        KungalAuth.init(this)
    }

    companion object {
        lateinit var appContext: Context
            private set

        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** 本地数据加载任务;界面可以在需要时 join 它 */
        lateinit var bootJob: Job
            private set
    }
}
