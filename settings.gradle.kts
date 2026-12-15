pluginManagement {
    repositories {
        // 国内镜像优先,官方源兜底
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://dl.google.com/dl/android/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://dl.google.com/dl/android/maven2")
        mavenCentral()
    }
}

rootProject.name = "GalAether"
include(":app")

// ============================================================
// Tyranor 引擎模块
// ============================================================
//
// ## 这是什么
// 从 SIRENA-Core/Tyranor-Next 移植过来的 galgame 引擎层，
// 支持 KiriKiri / ONS / Artemis / Siglus / Ethornell / FVP /
// System35 / System4 / CMVS / RealLive / AVG32 / UK2 等 20+ 引擎。
//
// ## 许可（重要）
// Tyranor-Next 是 **GPL-2.0**。把它的代码编译进本 APK 之后，
// 整个应用成为 GPL-2.0 衍生作品，必须以 GPL-2.0 分发。
// 原 MIT 许可从引入 engine 的这一刻起不再适用。
// 详见 LICENSE 与 NOTICE。
//
// ## 为什么是独立模块而不是塞进 app
// 1. engine 有独立的 NDK/CMake 构建（10 个 C++ bridge）
// 2. engine 用 compileSdk 36，app 用 37.1，分开可以各用各的
// 3. engine 的 .so 有 191MB，独立模块便于按需裁剪
// 4. 上游更新时只替换 engine/ 目录，不碰 app 代码
include(":engine")

// ============================================================
// 7-Zip 解压模块（1.7.2）
// ============================================================
// 7-Zip 26.06 源码用 NDK 编译 + JNI 封装，负责「解压」按钮：
// zip / 7z / RAR4 / RAR5 / 分卷 / 带密码压缩包。
// 许可：LGPL-2.1+（Rar* 解码器附 unRAR 限制），与 GPL-2.0 兼容。
// 源码必须随仓库提交（LGPL 源码提供义务）。
include(":archive7z")

// ============================================================
// Winlator PC 游戏模块（1.7.4）
// ============================================================
// brunodev85/winlator-app @ ecd5ab2980de79eb955621cef26a3b4672013875
// Wine + Box64 + X 服务器，让 Windows galgame 在应用内一键启动。
// 大体积运行包（rootfs / box64 / dxvk / zink 等 .tzst）不打进 APK，
// 首次玩 PC 游戏时单独下载。
// 许可：LGPL-2.1，与 GPL-2.0 兼容。源码必须随仓库提交，
// 我们对 Winlator 文件的每一处修改都要写进 NOTICE。
include(":winlator")
