# GalAether 开源说明

> **文档版本**：v1.2
> **生效日期**：2026-12-05
> **适用应用**：GalAether（包名 `com.galstruo.app`）
> **适用版本**：自 `versionName 1.3.1` / `versionCode 35` 起
> **文档编号**：GAL-LEGAL-05

---

## 一、本项目是 GPL-2.0 开源项目

GalAether 以 **GNU General Public License version 2.0（GPL-2.0）** 分发。

| 项目 | 内容 |
|---|---|
| **项目名** | GalAether |
| **源码地址** | https://github.com/NZNMC/GalAether |
| **当前版本** | `versionName 1.3.1` / `versionCode 35` |
| **整体许可** | **GPL-2.0**（项目根目录 `LICENSE-GPL-2.0`） |
| **`app/` 许可** | GPL-2.0（项目根目录 `LICENSE`，Copyright (c) 2026 NZNMC；早期曾为 MIT，自 1.7.4 起统一为 GPL-2.0） |
| **`engine/` 许可** | GPL-2.0（来自上游 Tyranor-Next） |
| **作者** | NZNMC |
| **联系邮箱** | 3835738392@qq.com |

### 1.1 为什么是 GPL-2.0

**结论：从引入 Tyranor 引擎（`engine/` 模块）那一刻起，整体必须以 GPL-2.0 分发。自 1.7.4 起，本项目原创代码也已由作者统一为 GPL-2.0。**

原因（详见仓库根目录 `NOTICE.md`）：

| 组件 | 原许可 |
|---|---|
| GalAether 自身代码（`app/`） | GPL-2.0（早期为 MIT，自 1.7.4 起统一） |
| Tyranor-Next 引擎（`engine/`） | **GPL-2.0** |

两者被编译进**同一个 APK**、运行在**同一个进程**里，通过直接函数调用交互（不是通过进程边界或网络协议）。这在法律上构成 GPL 意义上的「组合作品」（combined work）。

GPL-2.0 第 2b 条要求：分发基于 GPL 程序的作品时，整个作品必须按 GPL 授权。

```
MIT 代码 → 放进 GPL 项目   ✅ 允许（MIT 兼容 GPL）
GPL 代码 → 放进 MIT 项目   ❌ 不允许（GPL 的传染性）
```

本项目是第二种情况。这不是「小心一点就行」，是许可的硬性条件。

### 1.2 许可文件对应关系

| 文件 | 内容 | 有效性 |
|---|---|---|
| `LICENSE` | GPL-2.0 全文（与 `LICENSE-GPL-2.0` 逐字节相同） | **覆盖整个项目**（早期的 MIT 原文已存档于 `NOTICE.md` 末尾） |
| `LICENSE-GPL-2.0` | GPL-2.0 全文（18,016 字节） | **覆盖整个作品的分发** |
| `engine/LICENSE` | 上游 Tyranor-Next（tag `beta-1.75`）根目录 `LICENSE` 原文 | GPL-2.0，与上面两份逐字节相同 |
| `NOTICE.md` | 许可构成说明与上游来源 | 说明性文档 |

实际分发时**以 GPL-2.0 为准**（更严格的那个约束生效）。

---

## 二、用户的权利

GPL-2.0 授予你以下权利。这些权利**不因你如何使用本应用而丧失**：

### 2.1 获取源码

你有权获得本应用的**完整对应源码（Corresponding Source）**。

| 渠道 | 地址 |
|---|---|
| 本项目源码 | https://github.com/NZNMC/GalAether |
| 上游引擎源码 | https://github.com/SIRENA-Core/Tyranor-Next （tag `beta-1.75`） |
| GPL-2.0 全文 | https://www.gnu.org/licenses/old-licenses/gpl-2.0.html 或 `LICENSE-GPL-2.0` |

源码包含：

- `app/` 下全部 Kotlin / Java 源码、资源文件
- `engine/` 下 123 个 Kotlin + 376 个 Java + 22 个 C++ 源码
- 构建脚本（`build.gradle.kts`、`settings.gradle.kts`、`engine/build.gradle`、`buildSrc/`）
- 原生库的构建脚本（`engine/xsystem4/scripts/build-xsys4.sh`、`engine/xsystem35/scripts/build-xsys35.sh`）
- 引擎的 Rust 源码（`engine/rust/`）

> **注**：GPL-2.0 §3 要求"对应源码"包含生成、安装、运行目标码所需的一切。本项目把原生库的构建脚本一并纳入仓库，正是为满足这一条。

### 2.2 修改

你可以为了任何目的修改本应用，包括：

- 改界面、改功能、去掉你不喜欢的特性
- 修复 bug
- 适配你自己的设备或使用习惯
- 移植到其他平台

**修改无需任何人许可，也无需通知开发者。**

### 2.3 运行

你可以运行本程序用于任何目的。GPL-2.0 对"运行"不施加任何限制——包括在商业环境中运行。

### 2.4 再分发

你可以分发本应用的副本（原版或修改版），但须履行第三节的义务。

### 2.5 个人自用不受任何约束

> **GPL 的源码义务只在「分发」时触发。**
>
> 你自己编译、自己安装、自己玩——不需要向任何人提供任何东西，不需要公开你的修改，不需要附带许可协议。想怎么改就怎么改。

---

## 三、再分发的义务

若你**分发**本应用（提供给他人，包括但不限于：发布 APK、上传到网盘、预装到设备、作为服务提供），你必须：

### 3.1 必须同样以 GPL-2.0 分发

整个作品（包括你的修改）必须以 GPL-2.0 授权。**不能**改成 MIT、Apache、闭源商业许可或其他任何许可。

### 3.2 必须提供完整对应源码

你必须向接收者提供完整源码，或给出获取源码的**书面方式**（例如一个稳定可访问的 URL）。

提供方式可选：

- 随二进制一起分发源码
- 提供书面承诺 + 至少三年内有效可访问的源码下载地址（GPL-2.0 §3b）
- 若你从他人处获得源码，可传递该来源（须符合 §3 的原始要求）

### 3.3 必须保留版权声明与许可声明

- 不得移除任何文件中的版权声明
- 不得移除 `LICENSE-GPL-2.0`
- 不得移除 `NOTICE.md`
- 不得移除第三方组件的许可文件（`engine/src/main/assets/licenses/` 等）

### 3.4 必须标注你的修改

若你修改了代码，须在相关文件中显著标注：改动内容与改动日期（GPL-2.0 §2a 要求）。

本项目的做法可作参考：`engine/build.gradle` 中用注释逐条列出对上游的改动，`NOTICE.md` 中用表格汇总。

### 3.5 不得附加额外限制

你不得在 GPL-2.0 之外对接收者的权利施加额外限制（GPL-2.0 §6）。例如：

- ❌ 不得要求接收者付费才能获取源码
- ❌ 不得限制接收者再分发
- ❌ 不得要求接收者签署 NDA

### 3.6 名称与标识不属于 GPL 授权范围

GPL-2.0 授予的是**代码层面**的权利，**不包括**：

- "GalAether" 名称
- 应用图标
- 作者身份（不得声称你是原作者）

若你分发修改版，请使用**不同的名称与图标**，并明确说明这是基于 GalAether 的修改版，避免他人误认为是官方版本。

### 3.7 义务清单速查

| # | 义务 | 依据 |
|---|---|---|
| 1 | 以 GPL-2.0 分发 | GPL-2.0 §2b |
| 2 | 提供完整源码或书面承诺 | GPL-2.0 §3 |
| 3 | 保留全部版权与许可声明 | GPL-2.0 §1 |
| 4 | 标注修改内容与日期 | GPL-2.0 §2a |
| 5 | 不附加额外限制 | GPL-2.0 §6 |
| 6 | 附上 GPL-2.0 全文 | GPL-2.0 §1 |
| 7 | 不以官方名义发布 | 商标/名称权（非 GPL 条款） |

---

## 四、对上游 Tyranor-Next 的修改清单

依据 `NOTICE.md` 与 `engine/build.gradle` 的注释，移植过程中对上游做了以下改动。

### 4.1 上游来源

| 项目 | 内容 |
|---|---|
| 仓库 | https://github.com/SIRENA-Core/Tyranor-Next |
| 移植版本 | tag `beta-1.75` |
| 移植范围 | 整个 `engine/` 模块 |
| 代码规模 | 123 个 Kotlin + 376 个 Java + 22 个 C++ + 29 个 `.so` |
| 上游许可 | GPL-2.0 |

### 4.2 修改项（共 4 项，全部为构建配置层面）

| # | 改动 | 原因 |
|---|---|---|
| 1 | `compileSdk 36` → `37` | 对齐本项目 app 模块（app 用 37.1），避免 AAR metadata 冲突 |
| 2 | 删除挂在 `preBuild` 上的 `verifyGraphicsResources` 依赖 | 上游用它做防篡改：对 `patches/*.json` 声明的每个文件算 SHA-256 并与清单比对。对下游开发者是纯阻碍（改一个字节就构建失败）。`VerifyGraphicsResources` 类仍留在 `buildSrc` 里，只是不再被依赖 |
| 3 | 删除挂在 `check` 上的 3 个 Node.js harness 依赖（`jsHarness` / `jsSaveIdentityHarness` / `jsMzRuntimeHarness`） | 测的是上游自己的 Web 兼容层（RPG Maker MV/MZ 的 JS 桥），需要本机装 Node 才能跑，与本项目的用法无关。上游支持 `-PskipJsHarness` 跳过，本项目直接不注册 |
| 4 | 删除 `engine/src/main/jniLibs/arm64-v8a/libandroidx.graphics.path.so` | 与 `androidx.graphics:graphics-path:1.1.0` 自带的同名库冲突，内容相同，保留 AAR 里那份即可 |

**没有修改任何引擎逻辑代码。** 所有 `.kt` / `.java` / `.cpp` 都是上游原样。

### 4.3 app 层为接入引擎新写的代码

以下文件是 GalAether 新写的（非上游），但因与 GPL 代码静态链接成同一作品，**同样受 GPL-2.0 约束**：

| 文件 | 作用 | 来源 |
|---|---|---|
| `app/.../engine/EngineLauncherLite.kt` | 逐引擎的 Intent 组装 | 从上游 `EngineLauncher.buildIntent` 提取，去掉 Room/DataStore 依赖 |
| `app/.../engine/EngineDispatcher.kt` | 扫描结果 → 启动的分发层（含 PC 游戏经 Winlator 启动的路径） | 本项目编写 |
| `app/.../engine/GameScanner.kt` | 引擎识别（精简版，覆盖 12 个主流引擎） | 本项目编写 |
| `app/.../engine/EngineType.kt` | 引擎枚举 | 从上游 app 层复制 |
| `app/.../engine/plugin/EnginePluginBootstrap.kt` | nativeplugins 首次安装 | 从上游 app 层移植 |
| `app/.../data/network/PcRuntimePack.kt` | PC 运行包的下载、SHA-256 校验与就绪标记 | 本项目编写 |
| `app/.../data/network/PcPackService.kt` | PC 运行包下载的前台服务（通知栏显示进度与结果） | 本项目编写 |
| `app/.../ui/components/PcPackUi.kt` | PC 运行包下载对话框与设置页「PC 运行包」入口 | 本项目编写 |

### 4.4 支持的游戏引擎

移植后，应用可以启动以下引擎类型的本地游戏：

KiriKiri / ONScripter / Siglus / Artemis / Ethornell / FVP / System35 / System4 / CMVS / RealLive / AVG32 / UK2 / SystemNNN / RPG Maker / Tyrano

（具体识别范围见 `GameScanner.kt` 与 `EngineType.kt`。）

### 4.5 另一个上游：Winlator PC 兼容层（GPL-2.0，上游 LGPL-2.1）

自 1.7.4 起，本项目内置 Winlator，用于运行 Windows（PC）游戏。

| 项目 | 内容 |
|---|---|
| 仓库 | https://github.com/brunodev85/winlator-app |
| 移植提交 | `ecd5ab2980de79eb955621cef26a3b4672013875` |
| 移植范围 | 上游 `app/src/main/` 下的 `java`、`res`、`cpp`、`jniLibs`，放在本项目 `winlator/` 模块 |
| 未移植 | 上游 `assets/`（改为单独下载的「PC 运行包」，见 5.4 节） |
| 上游许可 | LGPL-2.1；本项目依其第 3 条改按 **GPL-2.0** 授权，与项目整体统一 |
| 运行方式 | 独立的 `:winlator` 进程 |

**修改清单**：全部修改逐条记录在 `winlator/WINLATOR_CHANGES.md`（满足 GPL-2.0 第 2a 条「修改须显著标注」）。主要包括：清单文件改为库清单并去掉启动入口、FileProvider 改名以避免与宿主冲突、为适配 NDK r28 补充标准头文件 `#include`、新增本项目的 Gradle 构建脚本。模块内第三方源码、预编译库与 PC 运行包各组件的许可，见 `THIRD_PARTY_LICENSES.md` 2.9 节。

**再分发提示**：如果你再分发包含 `winlator/` 的修改版，除 GPL-2.0 的义务外，还应保留 `winlator/WINLATOR_CHANGES.md` 并在其中追加你自己的修改。

---

## 五、如何自行构建

### 5.1 环境要求

| 项目 | 要求 | 依据 |
|---|---|---|
| **JDK** | **17** | `app/build.gradle.kts`：`sourceCompatibility = VERSION_17`、`jvmTarget = JVM_17` |
| **Gradle** | **9.5.1** | `gradle/wrapper/gradle-wrapper.properties`：`distributionUrl=...gradle-9.5.1-bin.zip` |
| **Android Gradle Plugin** | **9.3.3** | 根 `build.gradle.kts` |
| **Kotlin** | **2.4.21** | 根 `build.gradle.kts` |
| **Android SDK Platform** | **android-37.1**（compileSdk 37 + compileSdkMinor 1） | `app/build.gradle.kts` |
| **Android NDK** | 需要（编译 `engine/` 下的 C++ 与原生库） | `engine/build.gradle`、`engine/*/scripts/` |
| **CMake** | 需要（xsystem4 构建） | `engine/xsystem4/BUILD.md` |
| **网络** | 需要（首次下载依赖） | — |

应用参数：

```
applicationId  = com.galstruo.app
minSdk         = 26   (Android 8.0)
targetSdk      = 34
compileSdk     = 37 (+ minor 1)
versionCode    = 35
versionName    = "1.3.1"
```

### 5.2 构建命令

```bash
# 1. 克隆
git clone https://github.com/NZNMC/GalAether.git
cd GalAether

# 2. 配置 SDK 路径（如果环境变量 ANDROID_HOME 已设置可跳过）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 3. 构建 release APK
./gradlew :app:assembleRelease --console=plain

# 产物：app/build/outputs/apk/release/app-release.apk
```

Windows 下：

```bat
gradlew.bat :app:assembleRelease --console=plain
```

只验证编译（更快）：

```bash
./gradlew :app:compileDebugKotlin --console=plain
```

### 5.3 构建说明

1. **release 包用 debug 签名**。`app/build.gradle.kts` 中 `release { signingConfig = signingConfigs.getByName("debug") }`——个人自用、不上架商店，无需正式签名。你要发布自己的修改版，请换成自己的签名。
2. **R8 裁剪已开启**。`isMinifyEnabled = true` + `isShrinkResources = true`，`proguard-rules.pro` 中有 Gson 反射类的保留规则（裁剪掉会导致 JSON 解析失败）。
3. **首次构建慢**。`engine/` 模块有 191MB 的 `.so` 和大量 C++ 编译；xsystem4 需要 CMake 从源码构建（构建脚本会下载依赖并做 SHA 校验）。
4. **`.so` 不压缩**。`packaging { jniLibs { useLegacyPackaging = false } }`——191MB 原生库以未压缩形式存进 APK 并在安装时直接 mmap，这是能被接受的前提。
5. **`.xz` 不二次压缩**。`androidResources { noCompress += "xz" }`——`assets/*.zip.xz` 已是 LZMA2 压缩，AAPT 再 deflate 只会浪费时间且破坏流式读取。

### 5.4 首次启动会解压运行库

应用首次启动时，在 IO 协程里解压两类资源（`GalAetherApp.onCreate`）：

| 类别 | 内容 | 大小 |
|---|---|---|
| `assets/nativeplugins/*.zip.xz` | artemis (5.4MB)、kirikiroid2 (13.5MB)、ons (1.3MB) | 约 20MB |
| `assets/engine-runtime/*.zip.xz` | siglus (24MB)、krkrsdl3 (28MB)、fvp (41MB)、ethornell (26MB)、ijk、xsystem、cmvs、systemnnn | 约 130MB+ |

这些 `.so` 不在 APK 的 `lib/` 里，而是运行时解压到 `filesDir/` 后按绝对路径 `dlopen`。**没解压 = 引擎启动必失败**（用户看到黑屏或闪退）。

因此首次启动会有一个明显的准备期，之后是幂等的（已安装且版本一致时跳过）。

**PC 运行包（1.7.4 起，按需下载）**：Winlator 的运行资源（rootfs、Box64、DXVK、图形驱动等，上游放在 `assets/` 里）不打进 APK。用户第一次玩 PC 游戏时，应用从本项目 GitHub 预发布版 `pc-runtime-1` 下载这些文件（60 个文件，共 120,698,592 字节，约 115 MB），逐个校验 SHA-256 后写入 `filesDir/winlator_assets/`，全部通过才写入就绪标记 `.pack_ready`。之后第一次启动 PC 游戏时还会安装 rootfs，耗时约 1–3 分钟；以后再玩直接启动。也可以在「设置 → PC 运行包」里手动下载、检查或删除。

### 5.5 已知构建问题

| 问题 | 原因 | 解决 |
|---|---|---|
| `Unresolved reference: tukaani` | `engine` 把 xz 声明为 `implementation`，不传递给 app | `app/build.gradle.kts` 已显式声明 `org.tukaani:xz:1.10`（与 engine 同版本，避免双版本） |
| `ERROR: R8: Missing class org.slf4j.impl.StaticLoggerBinder` | `commons-compress` 用 slf4j 但只声明 api，不绑定实现 | 已引入 `org.slf4j:slf4j-nop:2.0.13` 作为 no-op 实现 |
| `requires ... compile against version 37.1 or later` | Compose BOM 2026.11.01 带的 Compose 1.13.0 要求 compileSdk 37.1 | 已设 `compileSdk = 37` + `compileSdkMinor = 1` |
| `libandroidx.graphics.path.so` 重复 | engine 的 jniLibs 与 `androidx.graphics:graphics-path` AAR 内同名库冲突 | 已从 engine 的 jniLibs 删除 |
| `class file was compiled with a newer version of Kotlin` | `kyant0:backdrop 2.0.1` 要求 Kotlin 2.4.10+ / jetbrains-compose 1.12.0 | 已升级到 Kotlin 2.4.21 |

---

## 六、与其他四份文档的关系

本文件说明**源码层面的权利与义务**。其他四份的分工：

| 文档 | 回答什么问题 |
|---|---|
| `DISCLAIMER.md` | 应用是什么、不保证什么、出问题谁负责 |
| `TERMS.md` | 使用应用时你同意了什么、不能做什么 |
| `PRIVACY.md` | 数据存在哪、发给谁、怎么删 |
| `THIRD_PARTY_LICENSES.md` | 每一个第三方组件的准确许可与版权 |
| **`OPEN_SOURCE.md`（本文）** | 源码在哪、你能拿它做什么、再分发要做什么 |

阅读顺序见 `INDEX.md`。

---

## 七、常见问题

**Q：我能把 GalAether 改一改，用我自己的名字发到应用商店吗？**

可以，前提是：以 GPL-2.0 分发、提供完整源码、保留全部版权声明、标注你的修改、换掉名称和图标、不声称是官方版本。注意商店可能有额外要求（GPL 应用在部分商店存在争议），这与 GPL 本身无关。

**Q：我能把它编译一遍，装在自己手机上用吗？**

可以。个人自用不受任何义务约束。不需要公开你的修改，不需要附带许可。

**Q：我能只把 `app/` 部分拿来用，按 MIT 授权吗？**

不能。自 1.7.4 起，`app/` 原创代码已由作者统一为 GPL-2.0，不再单独按 MIT 授权。1.7.4 之前已按 MIT 发布的旧版本代码，按当时的 MIT 条款使用不受影响（MIT 原文存档于 `NOTICE.md` 末尾）。

**Q：我要不要买什么授权？**

不用。GPL-2.0 是免费许可，不收费，不抽成。

**Q：开发者能反悔、改成闭源吗？**

不能单方面收回已发布的 GPL 授权。已按 GPL-2.0 分发的版本，接收者的权利永久有效。开发者可以选择某个未来版本不再发布，但已分发版本的 GPL 义务仍然存在。

**Q：如果开发者停止维护呢？**

你或任何第三方都可以基于现有源码继续开发（fork）。这正是 GPL 的设计目的。且本应用是本地工具，不依赖开发者服务器，即使项目终止，已安装的应用仍可正常使用。

---

## 八、联系与贡献

| 项目 | 内容 |
|---|---|
| 开发者 | NZNMC |
| 邮箱 | 3835738392@qq.com |
| 源码 | https://github.com/NZNMC/GalAether |
| 问题反馈 | https://github.com/NZNMC/GalAether/issues |
| 上游引擎 | https://github.com/SIRENA-Core/Tyranor-Next |

本项目为个人自用项目，不接受商业化合作。代码贡献请遵循 GPL-2.0。

---

## 附录 A：本文档的技术依据

| 陈述 | 依据文件 |
|---|---|
| 整体 GPL-2.0、早期 MIT 的存档 | `NOTICE.md`、`LICENSE`、`LICENSE-GPL-2.0`、`settings.gradle.kts`（`:engine` 模块声明） |
| 上游来源与 tag | `NOTICE.md`（`SIRENA-Core/Tyranor-Next`，`beta-1.75`） |
| 代码规模 123/376/22/29 | `NOTICE.md` |
| 对上游的 4 项修改 | `NOTICE.md`、`engine/build.gradle` 注释 |
| app 层新增的 5 个文件 | `NOTICE.md` |
| 版本号 1.3.1 / versionCode 35 | `app/build.gradle.kts` `defaultConfig` |
| minSdk 26 / targetSdk 34 / compileSdk 37.1 | `app/build.gradle.kts` |
| JDK 17 / Kotlin 2.4.21 / AGP 9.3.3 | `app/build.gradle.kts`、`build.gradle.kts` |
| Gradle 9.5.1 | `gradle/wrapper/gradle-wrapper.properties` |
| 支持 15 类引擎 | `app/.../engine/EngineType.kt`、`GameScanner.kt` |
| 首启解压两类包 | `GalAetherApp.kt`（`RUNTIME_PACKS`、`EnginePluginBootstrap.provisionIfNeeded`） |
| 构建问题与解法 | `app/build.gradle.kts` 注释、`gradle/libs.versions.toml` 注释 |

## 附录 B：与仓库文档不一致之处

本文档在核查过程中发现以下仓库现状与既有文档/代码注释不一致，已按**实际代码**为准撰写。列在此处以供确认：

| # | 不一致项 | 仓库现状 | 既有说法 | 本文档处理 |
|---|---|---|---|---|
| 1 | 版本号 | `app/build.gradle.kts`：`versionName 1.3.1` / `versionCode 35` | `HANDOFF.md` 写 1.0.7 / versionCode 30；`README.md` 未写版本 | 以 `build.gradle.kts` 为准 |
| 2 | Gradle 版本 | wrapper：9.5.1 | `HANDOFF.md` §3 写 8.9，且给出 `/d/gradle/gradle-8.9/bin/gradle.bat` 路径 | 以 wrapper 为准 |
| 3 | compileSdk | 37 (+ minor 1) | `README.md` 写 compileSdk 34 | 以 `build.gradle.kts` 为准 |
| 4 | 整体许可 | GPL-2.0 | `README.md` §许可写 MIT；`ThemeSettingsScreen.kt` 的 `LICENSE_TEXT` 也写 MIT；应用内「开源许可」弹窗仍展示 MIT 文本 | 1.7.4 已统一：`LICENSE` 改为 GPL-2.0 全文，`README.md` 与应用内文本已同步 |
| 5 | `engine/LICENSE` 文件 | 原先不存在，1.7.4 已补 | `NOTICE.md` 文件对应表写「`engine/LICENSE`：上游 Tyranor-Next 的 GPL-2.0 原文（随模块一起保留）」 | 1.7.4 已补上 `engine/LICENSE`（上游 `beta-1.75` 根目录 `LICENSE` 原文），`NOTICE.md` 已同步 |
| 6 | 依赖库许可 | junrar = UnRar License；xz = 0BSD；kyant0 = Apache-2.0 | `build.gradle.kts` 注释写 junrar「纯 Java」（未提许可）；应用内 `LICENSE_TEXT` 列 Coil 为 Apache-2.0（正确），但漏了 junrar/xz/kyant0 | 以 POM 声明为准，详见 `THIRD_PARTY_LICENSES.md` |
| 7 | 应用内法律文本 | `ThemeSettingsScreen.kt` 只有 3 个弹窗（隐私政策 / 开源许可 / 免责声明），内容为旧版简写 | — | 建议替换为本套 5 份文档，见 `INDEX.md` 第四节 |

---

*本文档是 GalAether 法律条款体系的第 5 份，共 5 份。*
