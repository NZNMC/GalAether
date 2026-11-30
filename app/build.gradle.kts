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
        versionCode = 31
        versionName = "1.1.0"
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
}
