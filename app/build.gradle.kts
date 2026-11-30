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

    defaultConfig {
        applicationId = "com.galstruo.app"
        minSdk = 26
        targetSdk = 34
        // 1.2.0：接入 Tyranor 引擎（GPL-2.0），可以直接在游戏库里启动本地 galgame
        versionCode = 32
        versionName = "1.2.0"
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
            // 引擎的 .so 不能压缩：useLegacyPackaging=false（默认，AGP 8+）
            // 会让它们以未压缩形式存进 APK 并且安装时直接 mmap，
            // 这是 191MB 原生库能被接受的前提。
            //
            // 注意：engine 模块自己写了 useLegacyPackaging true。
            // 两个模块的 packaging 是**各管各的**，最终 APK 合并时
            // 以 app 的配置为准。这里显式写 false = 不压缩。
            useLegacyPackaging = false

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
    implementation("org.tukaani:xz:1.10")
    implementation(project(":engine"))
}
