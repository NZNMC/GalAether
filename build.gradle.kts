// 项目根构建文件:声明各模块共用的插件版本
//
// ============================================================
// 2026-11 版本升级（为了接入 Liquid Glass + Tyranor Next）
// ============================================================
//
// ## 为什么必须升
//
// ### Liquid Glass（io.github.kyant0:backdrop）
// 它各版本对 Kotlin / Compose 的最低要求：
// ```
// backdrop 1.0.4  → kotlin-stdlib 2.3.0  + androidx-foundation 1.10.0
// backdrop 1.0.6  → kotlin-stdlib 2.3.10 + androidx-foundation 1.10.3
// backdrop 2.0.1  → kotlin-stdlib 2.4.10 + jetbrains-compose 1.12.0
// ```
// 我们原来是 Kotlin 2.0.20 / Compose BOM 2024.09.03 —— 差了两个大版本，
// 任何一版 backdrop 都编不过（Kotlin metadata 版本不兼容会直接报
// "class file was compiled with a newer version of Kotlin"）。
//
// ### Tyranor Next
// 它用 AGP 9.3.3 / Kotlin 2.3.20 / Gradle 9.5.1。要把它的 `:engine`
// 模块搬进来，我们的工具链不能比它旧。
//
// ## 选定版本的理由
// ```
// Kotlin      2.0.20 → 2.4.21   稳定版里最新的（2.5.0 还是 RC）
// AGP         9.1.0  → 9.3.3    和 Tyranor 完全一致的版本
// ComposeBOM  2024.09.03 → 2026.11.01   最新稳定
// Gradle      9.3.1  → 9.5.1    和 Tyranor 一致
// ```
//
// ## 为什么跳过 Kotlin 2.3.x 直接上 2.4.21
// backdrop 1.0.6 要 2.3.10 就够，但 2.0.1（最新，效果最全）要 2.4.10。
// 既然都要改，一次升到 2.4.21 免得下轮再动一次构建链。
// 代价是 AGP/Kotlin 的兼容面更大 —— 所以升完必须跑全量编译 + 115 个测试。
plugins {
    id("com.android.application") version "9.3.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
