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
        registerActivityLifecycleCallbacks(com.galstruo.app.engine.PlayTools())

        // 解压的两个通知频道（进度 / 结果）。必须在第一次发通知之前建好，
        // 否则 Android 8+ 上「解压结果」通知会被系统直接丢掉（1.7.2）
        runCatching { com.galstruo.app.data.archive.ExtractManager.createChannels(this) }

        // ============================================================
        // 自定义 Coil ImageLoader —— 修「首页封面图加载太慢」
        // ============================================================
        //
        // ## 用户报的问题
        // > 首页封面图加载太慢了，能不加限速吗
        //
        // ## 根因
        // 之前**没有配置过 ImageLoader**，全用 Coil 默认值：
        // - `respectCacheHeaders` 默认 **true** → 服务器返回的
        //   `Cache-Control: max-age=xxx` 被严格遵守。月幕的封面 CDN
        //   返回的缓存时间很短（甚至 no-cache），于是**每次滚动回来都要重新下载**。
        //   这就是"限速"的真实来源 —— 不是限流，是缓存没生效。
        // - 默认 OkHttp client 的并发是 OkHttp 默认（64），但 Coil 内部
        //   默认 `maxRequestsPerHost = 5`，同一 CDN 域名下 5 个并发对
        //   一屏 20+ 张封面明显不够。
        //
        // ## 怎么改
        // 1. **`respectCacheHeaders(false)`** —— 让 Coil 自己用
        //    `diskCacheControl` 决定，不再被 CDN 的短缓存头打断。
        //    封面图是**内容寻址**的（URL 里带 hash），内容不会变，
        //    忽略服务端缓存头是安全的。
        // 2. **`maxRequestsPerHost` 提到 12** —— 月幕 CDN 是同一个域名
        //    (`cdn.ymgal.games`)，5 个并发排队明显。12 是折中：
        //    足够填满一屏，又不会把 CDN 打得太狠。
        // 3. **磁盘缓存给到 256 MB** —— 封面是 webp，单张约 30~80 KB，
        //    256 MB 能存三四千张，足够覆盖很长一段浏览。
        //    （设置页的"图片缓存"显示的就是这个数字）
        // 4. **`crossfade(false)`** —— 首页大卡片有自己的进入动画，
        //    再叠一层淡入会让"图出来了但还在渐变"的观感更慢。
        //    关掉淡入后图是"直接出现"的，主观上快很多。
        //
        // ## 为什么不换图片加载库
        // Coil 2.7.0 已经是项目依赖，换库要动所有 `AsyncImage` 调用点。
        // 上面的配置项就是 Coil 官方给出的性能调优手段，改配置即可。
        runCatching {
            coil.Coil.setImageLoader(
                coil.ImageLoader.Builder(this)
                    .respectCacheHeaders(false)
                    .crossfade(false)
                    .diskCache {
                        coil.disk.DiskCache.Builder()
                            .directory(cacheDir.resolve("image_cache"))
                            .maxSizeBytes(256L * 1024 * 1024)
                            .build()
                    }
                    .memoryCache {
                        coil.memory.MemoryCache.Builder(this)
                            // 25% 的可用堆。给小了封面来回滚动会重复解码，
                            // 给大了会挤压列表数据。
                            .maxSizePercent(0.25)
                            .build()
                    }
                    .okHttpClient {
                        okhttp3.OkHttpClient.Builder()
                            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                            // 同一 CDN 域名的并发上限。
                            // OkHttp 默认 5（Dispatcher 的 maxRequestsPerHost），
                            // 首页一屏 20+ 张封面会明显排队。
                            .dispatcher(
                                okhttp3.Dispatcher().apply {
                                    maxRequests = 32
                                    maxRequestsPerHost = 12
                                }
                            )
                            .build()
                    }
                    .build(),
            )
            AppLog.d("Coil ImageLoader 已配置（缓存优先 + 并发 12）")
        }.onFailure { AppLog.w("配置 Coil ImageLoader 失败", it) }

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

            // ============================================================
            // 引擎原生插件预装（用户报「引擎跑不起来」的关键一环）
            // ============================================================
            //
            // ## 为什么必须在这里调
            // KRKR / ONS / ARTEMIS 三个引擎的 .so 不在 APK 的 lib/ 里，
            // 而是打成 assets/nativeplugins/<engine>.zip.xz，首次使用时
            // 由 EnginePluginBootstrap 解压到 filesDir/engine_plugins/current/。
            //
            // 引擎启动时按**绝对路径** dlopen 那些 .so。没解压 = 找不到 =
            // 启动即失败（用户看到的是黑屏或直接闪退）。
            //
            // ## 之前的问题
            // EnginePluginBootstrap 这个类被移植过来了，但**从没被调用过**。
            // 这是纯粹的接线遗漏，不是逻辑错误。
            //
            // ## 为什么放在 IO 协程里
            // 解压三个包总共约 20MB（artemis 5.4 + kirikiroid2 13.5 + ons 1.3），
            // 在主线程做会 ANR。这里是 ioScope，不阻塞启动。
            // provisionIfNeeded 内部自己的判断是幂等的 ——
            // 已安装且版本一致时直接跳过，不会每次启动都解压。
            runCatching {
                com.galstruo.app.engine.plugin.EnginePluginBootstrap
                    .provisionIfNeeded(this@GalAetherApp)
                AppLog.d("引擎插件预装完成")
            }

            // 大体积运行库（siglus 24MB / krkrsdl3 28MB / fvp 41MB / ethornell 26MB …）
            // 同样在首启解压，同样不能放在主线程。这里预解压**所有**已随包的 pack：
            // 引擎宿主进程只按绝对路径 dlopen，解压没跑完就点启动等于必然失败。
            runCatching {
                for (pack in RUNTIME_PACKS) {
                    com.core.nativeplugin.NativeRuntimePack.ensure(this@GalAetherApp, pack)
                }
                AppLog.d("引擎运行库预解压完成")
            }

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

        /**
         * 随 `assets/engine-runtime/` 打包、需要首启解压的全部运行库。
         *
         * 与 `EngineDispatcher.preflightRuntimePacks` 的清单保持一致；
         * 这里多列不存在的会静默返回 false，漏列则会让对应引擎首次启动必失败。
         */
        // internal 而非 private：EngineDispatcher.preflightRuntimePacks 也要用。
        // 只留这一份清单，避免两处漂移（之前就写了两遍，见那边的注释）。
        internal val RUNTIME_PACKS = listOf(
            com.core.nativeplugin.NativeRuntimePack.PACK_SIGLUS,
            com.core.nativeplugin.NativeRuntimePack.PACK_FVP,
            com.core.nativeplugin.NativeRuntimePack.PACK_ETHORNELL,
            com.core.nativeplugin.NativeRuntimePack.PACK_KRKRSDL3,
            com.core.nativeplugin.NativeRuntimePack.PACK_IJK,
            com.core.nativeplugin.NativeRuntimePack.PACK_XSYSTEM,
            com.core.nativeplugin.NativeRuntimePack.PACK_CMVS,
            com.core.nativeplugin.NativeRuntimePack.PACK_SYSTEMNNN,
        )

        /** 本地数据加载任务;界面可以在需要时 join 它 */
        lateinit var bootJob: Job
            private set
    }
}
