plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.galstruo.app"

    // ============================================================
    // compileSdk 37 → 37.1（2026-11 版本升级连带）
    // ============================================================
    //
    // Compose BOM 2026.11.01 带的是 Compose 1.13.0，它的 AAR metadata 要求：
    // ```
    // Dependency 'androidx.compose.foundation:foundation-android:1.13.0'
    // requires libraries and applications that depend on it to compile
    // against version 37.1 or later of the Android APIs.
    // :app is currently compiled against android-37.0.
    // ```
    //
    // AGP 9 起 compileSdk 支持 minor 版本（`release(37) { minorApiLevel = 1 }`
    // 或直接写 `compileSdk = 37` + `compileSdkMinor`）。
    // 这里用最直接的写法：`compileSdkVersion("android-37.1")` 等价的
    // 数值形式 `compileSdk = 37` 加下面的 compileSdkMinor。
    compileSdk = 37
    compileSdkMinor = 1

    // ============================================================
    // NDK 版本（体积优化 B 项：让 AGP 能 strip 掉 .so 的调试符号）
    // ============================================================
    //
    // ## 为什么 app 模块也要声明 ndkVersion
    // `.so` 的 strip 是在 **app 模块** 的 `stripReleaseDebugSymbols`
    // 任务里执行的（native libs 从 :engine 合并过来之后再统一 strip）。
    // 但 strip 工具（`llvm-strip`）是按**执行该任务的模块**的 ndkVersion
    // 去 NDK 目录里解析的。
    //
    // 之前 app 模块没有 ndkVersion，AGP 解析不到工具，于是每个 .so 都走：
    // ```
    // StripDebugSymbolsTask] Unable to strip library '...libONSPatch.so'
    //   due to missing strip tool for ABI 'arm64-v8a'. Packaging it as is.
    // ```
    // 结果：release APK 里的 .so 全都是**带完整调试符号**的原始产物。
    //
    // 实测（llvm-strip --strip-unneeded）：
    //   libONSPatch.so         6,216,064 → 1,311,064   (-78.9%)
    //   libartemis_loader.so   5,316,144 →   548,624   (-89.7%)
    //   12 个自建 bridge/loader 合计省 29.71 MB（未压缩字节）
    //
    // 版本与 :engine 保持一致（28.0.13004108），避免工具链不一致。
    ndkVersion = "28.0.13004108"

    defaultConfig {
        applicationId = "com.galstruo.app"
        minSdk = 26
        targetSdk = 28
        // 1.2.0：接入 Tyranor 引擎（GPL-2.0），可以直接在游戏库里启动本地 galgame
        versionCode = 48
        versionName = "1.7.7"
        // 1.7.3：只打包 arm64-v8a。引擎与 nativeplugins 本身只有 arm64，
        // 去掉 androidx 依赖带进来的 armeabi-v7a / x86 / x86_64 零散 .so（约 41 KB），不影响功能
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // targetSdk 28 是刻意的：PC 游戏（Winlator 方案）要直接运行应用目录里的程序，
    // targetSdk 29 及以上会被系统的 W^X 规则拦掉（Winlator / WinDroid 也都是 28）。
    // ExpiredTargetSdkVersion 只是 Google Play 的上架要求，本应用只在 B 站分发，不走 Play，
    // 所以只关这一条检查，其余 lint 照常生效。
    lint {
        disable += "ExpiredTargetSdkVersion"
    }

    buildTypes {
        release {
            // R8 裁剪:material-icons-extended 有 9000+ 图标,debug 包全量打进 dex(~59MB),
            // 裁剪后只保留用到的几十个,包体积大幅下降
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 个人自用应用,用 debug 签名打 release 包(不上架商店,无需正式签名)
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // AGP 9 移除了 android { kotlinOptions { } } —— Kotlin 配置改到顶层 kotlin 块。
    // 见 https://developer.android.com/build/releases/gradle-plugin （AGP 9 迁移指南）
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // ============================================================
    // Tyranor 引擎接入（GPL-2.0）
    // ============================================================
    //
    // ## 为什么要排除这些 .so
    // :engine 模块把 191MB 的 .so 放在 `src/main/jniLibs/arm64-v8a/`，
    // 默认会被打进 APK 的 `lib/arm64-v8a/`。
    //
    // 但其中 12 个 .so 属于 **runtime pack** —— 它们已经由
    // assets/engine-runtime/*.zip.xz 和 assets/nativeplugins/*.zip.xz
    // 携带，运行时由 NativeRuntimePack 解压到 filesDir 再 dlopen。
    //
    // 如果不 exclude，同一份 .so 会在 APK 里出现两次：
    //   1. lib/arm64-v8a/libsiglus.so         （jniLibs 直出）
    //   2. assets/engine-runtime/siglus.zip.xz（压缩包内）
    // 结果：APK 无谓地大 60MB+，而且两份可能不同步。
    //
    // ## 保留在 lib/ 里的 .so（不能排除）
    // libONSPatch / libSDL2_mixer_xs35 / libSDL3 /
    // libandroidx.graphics.path / libarchive_xp3_core
    // —— 它们不在任何 pack 里，运行时直接从 APK lib 目录加载。
    packaging {
        jniLibs {
            // v1.7.7：改为压缩存放（useLegacyPackaging=true）。
            // 以前不压缩是为了让 191MB 引擎 .so 安装时直接 mmap；
            // 现在这些大 .so 已全部 exclude 或改由 runtime pack 携带，
            // lib/ 里只剩约 22MB，压缩后 APK 约省 13MB。
            // 安装时系统会把 .so 解压到 nativeLibraryDir（真实文件），
            // Winlator 的 NativeLibExtractor 会优先直接使用该目录，
            // PulseAudio 以可执行文件方式启动也因此更稳。
            // System.loadLibrary / System.load(filesDir 下的 pack) 均不受影响。
            useLegacyPackaging = true

            // ---- 排除已由 runtime pack 携带的 12 个 .so ----
            excludes += listOf(
                // engine-runtime 组的 8 个 pack
                "**/libsiglus.so",
                "**/librfvp.so",
                "**/libethornell.so",
                "**/libkrkrsdl3.so",
                "**/libxsystem35.so",
                "**/libxsystem4.so",
                "**/libSDL2x.so",
                "**/libcmvs_android.so",
                "**/libsystemnnn.so",
                // ijk pack（3 件）
                "**/libijkffmpeg.so",
                "**/libijksdl.so",
                "**/libijkplayer.so",
                // nativeplugins 组的 artemis
                "**/libartemis.so",
                "**/libartemis-compatible.so",
                "**/libartemis-v6.so",
                "**/libartemis-clean.so",
                // nativeplugins 组的 ons（8 件，含 SDL2 系列）
                "**/libONS.so",
                "**/libonsyuri.so",
                "**/liblua.so",
                "**/libjpeg.so",
                "**/libbz2.so",
                "**/libSDL2.so",
                "**/libSDL2_image.so",
                "**/libSDL2_mixer.so",
                "**/libSDL2_ttf.so",
                // nativeplugins 组的 kirikiroid2（4 件）
                "**/libgame.so",
                "**/libgame134.so",
                "**/libffmpeg.so",
            )
        }
    }

    // .xz 不能被二次 deflate。
    //
    // assets 里的 *.zip.xz 已经是 LZMA2 压缩过的，AAPT 再 deflate 一遍
    // 只会浪费时间（压不动）并且让首次启动多一次解压。
    // 更重要：不 noCompress 的话 assets 无法被直接按字节读取，
    // NativeRuntimePack 用的正是流式读取。
    androidResources {
        noCompress += "xz"
        // pc_locales.tzst 已是 zstd 压缩，同理不再 deflate。
        noCompress += "tzst"

        // ============================================================
        // 语言资源裁剪（体积优化 C 项）
        // ============================================================
        //
        // ## 现状
        // resources.arsc 里有 85 个 locale 配置，来自 Coil / OkHttp /
        // commons-compress / junrar 等依赖自带的 `values-<lang>/strings.xml`。
        // merged_res 里算下来这些语言资源共 1.02 MB（未压缩），
        // 裁掉非 zh/en 的 103 个目录后 arsc 可少约 0.88 MB。
        //
        // ## 为什么保留 zh + en
        // - zh：应用界面是简体中文，且 zh-rTW / zh-rHK 的繁体回退要在
        // - en：极端情况下的兜底（部分依赖的字符串只有 en 是全的）
        //
        // ## 为什么只裁 arsc、不裁 assets
        // localeFilters 只作用在 **res/values-<lang>** 上，
        // 不碰 assets/locale/（engine 自己的 4 个语言文件，
        // 由引擎按游戏语言自己选，与系统 locale 无关）。
        //
        // ## 风险
        // 极低。本项目 UI 文案全部硬编码在 Kotlin 里（没有 strings.xml
        // 的译文依赖）；系统语言切到 ja/de/fr 时，依赖库的那些
        // 对话框会回退到 en/默认值，功能不受影响。
        localeFilters += listOf("zh", "en")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    // 纯函数单测(离线可用:JUnit 已在本地 gradle 缓存里)
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended")

    // ============================================================
    // Liquid Glass（液态玻璃）
    // ============================================================
    //
    // ## 这两个是什么
    // `Kyant0/AndroidLiquidGlass`（4882 star，Apache-2.0）是 Compose 的
    // 液态玻璃效果库。它的 README 明确写着：
    // > The library does not include any high-level components;
    // > you will need to create your own.
    //
    // 也就是说 **backdrop 只提供底层绘制能力**（模糊 / 折射 / 振动感），
    // 官方示例里的按钮、开关、滑块、胶囊栏都在 `app` 模块里当 demo 放着，
    // 要自己拷。所以项目里 `ui/glass/` 下的组件是基于它自己写的，
    // 不是从这里导入的。
    //
    // ## 版本 2.0.1 的选择理由
    // ```
    // 2.0.1  → kotlin-stdlib 2.4.10 + jetbrains-compose 1.12.0
    // 1.0.6  → kotlin-stdlib 2.3.10 + androidx-foundation 1.10.3
    // ```
    // 我们升到了 Kotlin 2.4.21，所以 2.0.1 可用 —— 它的效果最全
    // （新版加了 `drawPlainBackdrop` 和更完整的 InnerShadow）。
    //
    // ## shapes 是必须的
    // `backdrop` 的 `shape` 参数接受 `com.kyant.shapes` 的类型（如 `Capsule()`），
    // 不是 Compose 自己的 `Shape`。少了这个依赖会编不过。
    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1")

    // ============================================================
    // Tyranor 引擎（GPL-2.0）
    // ============================================================
    //
    // 从 SIRENA-Core/Tyranor-Next 移植的 galgame 引擎层。
    // 支持 KiriKiri / ONS / Artemis / Siglus / Ethornell / FVP /
    // System35 / System4 / CMVS / RealLive / AVG32 / UK2 等 20+ 引擎。
    //
    // ## 许可影响（必须知道）
    // Tyranor-Next 是 GPL-2.0。把它的代码编译进本 APK 之后，
    // 整个应用成为 GPL-2.0 衍生作品，必须以 GPL-2.0 分发。
    // 原 MIT 许可从这一刻起不再适用 —— 详见 LICENSE / NOTICE。
    //
    // ## 为什么必须显式声明 xz（实测踩过）
    // engine 把 xz 声明为 `implementation`，Gradle 语义下**不传递**给 app。
    // 最初这里只写了注释没声明，结果 app 层的 EnginePluginBootstrap
    // 需要 XZInputStream 解压 assets/nativeplugins/*.zip.xz 时直接
    // 报 `Unresolved reference: tukaani` —— 编译期就失败。
    //
    // 所以必须自己声明，版本与 engine 一致（1.10），避免同库双版本。
    implementation("org.tukaani:xz:1.12")

    // ============================================================
    // 多格式解压（用户要求：「加各种后缀的智能解压例如 rar 7z」）
    // ============================================================
    //
    // galgame 资源包的实际后缀远不止 .zip：
    //   .rar / .7z / .tar / .gz / .bz2 / .xz / .lzh / .001 分卷…
    // 之前只认 .zip，其余全部走「复制到下载目录，用户自己解压」，
    // 等于把最麻烦的一步丢回给用户。
    //
    // ## 选型
    // - **commons-compress**：7z / tar / gz / bz2 / xz / lzma 全能，
    //   纯 Java 无 native，Apache-2.0
    // - **junrar**：RAR4 解压（RAR5 不支持，见下方说明），纯 Java
    //
    // 两个库加起来约 1.5MB，相比已集成的引擎 .so（191MB）可忽略。
    //
    // ## 为什么不用 sevenzipjbinding
    // 它靠 bundled .so 提供 RAR5/7z 全支持，但每个 ABI 要单独的
    // native 库（arm64 + armeabi-v7a + x86 + x86_64 各一份，约 8MB），
    // 而且需要确认它的 .so 能与我们引擎的 16 个 .so 和平共处。
    // 代价不成比例 —— 用户遇到的绝大多数是 RAR4 和 7z。
    //
    // ## RAR5 怎么办
    // RAR5 是 RAR 2013 之后的新格式，junrar 不支持。
    // 遇到 RAR5 时 `ArchiveExtractor` 会识别出文件头是 RAR5，
    // 给出明确提示（「这个 RAR 是 5.x 新格式，请用 MT 管理器解压」），
    // 而不是像现在这样给一个看不懂的异常。
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.github.junrar:junrar:7.5.5")

    // ---- slf4j-nop：给 commons-compress 一个空日志实现 ----
    //
    // commons-compress 用 slf4j 打日志，但它只声明 `slf4j-api`
    // （接口），不绑定任何实现。R8 在 release 构建时会因此报：
    // ```
    // ERROR: R8: Missing class org.slf4j.impl.StaticLoggerBinder
    //   (referenced from: void org.slf4j.LoggerFactory.bind())
    // ```
    // 这是 R8 的严格检查 —— 它发现代码里可能调用一个不存在的类。
    //
    // 两种修法：
    // 1. 加 `-dontwarn org.slf4j.impl.StaticLoggerBinder`（治标）
    // 2. 加一个真实的 no-op 实现（治本）
    //
    // 选 2：slf4j-nop 提供完整的 StaticLoggerBinder 实现，
    // 所有日志调用走空实现（不打印，但也不会 NPE）。
    // 代价 4KB，比留一个"万一走到就崩"的隐患好。
    //
    // 为什么不用 slf4j-android：它会把 commons-compress 的日志
    // 全部打到 logcat，解压大包时刷屏，而且对用户毫无价值。
    implementation("org.slf4j:slf4j-nop:2.0.13")

    implementation(project(":engine"))
    // 1.7.2: 7-Zip 26.06 (NDK) for the Extract button: zip/7z/RAR4/RAR5/split/password
    implementation(project(":archive7z"))

    // Winlator（1.7.4）：PC 游戏（Wine + Box64 + X 服务器），上游 LGPL-2.1，本项目依其第 3 条改按 GPL-2.0。
    // 运行在独立 :winlator 进程，大体积运行包首次使用时下载，不进 APK。
    implementation(project(":winlator"))
}

// ============================================================
// 单元测试 JVM 配置
// ============================================================
//
// ## 为什么必须显式配
// 这台机器只有 15.7 GB 物理内存，其中两个 DSH 进程占约 3 GB。
// 默认的测试 JVM 用 G1 + 较大堆，跑 358 个测试时会撞上：
// ```
//   Native memory allocation (malloc) failed to allocate 1048576 bytes
//   mmap failed to map 264241152 bytes. Error detail: G1 virtual space
// ```
// 这不是测试失败，是 JVM 起不来 —— 但 Gradle 报的是
// `:app:testDebugUnitTest FAILED`，很容易被误判成代码有问题。
//
// ## 为什么用 SerialGC
// G1 会预留一大块连续虚拟空间（`G1 virtual space`）作为堆的保留区。
// 内存紧张时那块 264 MB 的映射直接失败。
// SerialGC 不需要预留，堆按需增长，峰值内存低得多 ——
// 对单元测试这种短生命周期、无大堆需求的场景完全够用。
tasks.withType<Test>().configureEach {
    maxHeapSize = "1g"
    jvmArgs(
        "-XX:+UseSerialGC",
        "-XX:MaxMetaspaceSize=384m",
        "-Dfile.encoding=UTF-8",
    )
    // 测试失败时不要把整个堆 dump 出来（那会瞬间再吃 1 GB 磁盘）
    systemProperty("junit.jupiter.execution.timeout.default", "120s")
}