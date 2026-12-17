# GalAether 第三方开源许可

> **文档版本**：v1.3
> **生效日期**：2026-12-05
> **适用应用**：GalAether（包名 `com.galstruo.app`）
> **适用版本**：自 `versionName 1.3.1` / `versionCode 35` 起
> **文档编号**：GAL-LEGAL-04
> **核查基线**：`:app:dependencies --configuration releaseRuntimeClasspath` 完整解析结果，共 **192 个构件**

---

## 零、先读这一段：GPL-2.0 的传染性

> ⚠️ **GalAether 整体以 GPL-2.0 分发，不是 MIT。**
>
> 原因：项目从 `SIRENA-Core/Tyranor-Next`（tag `beta-1.75`）移植了整个 `engine/` 模块，该模块为 **GPL-2.0**。二者被编译进同一个 APK、运行在同一进程，通过直接函数调用交互——在 GPL 意义上构成"组合作品"（combined work）。GPL-2.0 第 2b 条要求：分发基于 GPL 程序的作品时，整个作品必须按 GPL 授权。
>
> **对使用者的实际影响：**
> 1. 你可以自由使用、修改、再分发本应用。
> 2. **再分发时必须提供完整对应源码**（含你的修改）。
> 3. **不能闭源分发。**
>
> 个人自用（自己编译自己装）不受任何源码义务约束——GPL 的义务只在**分发**时触发。
>
> 详见 `OPEN_SOURCE.md` 与仓库根目录 `NOTICE.md`。

### 许可分层一览

| 层级 | 组件 | 许可 | 对整体分发的影响 |
|---|---|---|---|
| **核心引擎层** | Tyranor-Next `engine/` 模块 | **GPL-2.0** | **决定整体许可为 GPL-2.0** |
| 引擎内原生库 | xsystem4 / libsys4 | **GPL-2.0-or-later** | 与上一致 |
| 引擎内原生库 | libsndfile | **LGPL-2.1-or-later** | 静态链接，需提供重链接方式（已提供） |
| 引擎内原生库 | FFmpeg 8.1.3 | **LGPL-2.1-or-later** | 静态链接，需提供源码与重链接方式（已提供） |
| 引擎内原生库 | 各类图像/音频/字体处理库 | MIT / BSD / Apache-2.0 / MPL-2.0 / Unlicense / IPA-Font | 与 GPL-2.0 兼容 |
| PC 兼容层 | Winlator（`winlator/` 模块） | **GPL-2.0**（上游 LGPL-2.1，依其第 3 条转换） | 源码随本项目公开，修改见 `winlator/WINLATOR_CHANGES.md` |
| 应用层 | GalAether 原创代码 `app/` | **GPL-2.0**（早期为 MIT，自 1.7.4 起统一） | — |
| 依赖库 | AndroidX / Compose / OkHttp 等 | Apache-2.0 | 与 GPL-2.0 兼容 |
| 依赖库 | Gson / Coil / SNTP 等 | Apache-2.0 | 兼容 |
| 依赖库 | slf4j | MIT | 兼容 |
| 依赖库 | xz | **0BSD** | 兼容（无任何义务） |
| 依赖库 | junrar | **UnRar License** | 见第 3.4 节的专门说明 |
| 字体 | HarmonyOS Sans | **HarmonyOS Sans Fonts License Agreement** | 见第 5 节的专门说明 |

---

## 一、核心：Tyranor-Next 引擎（GPL-2.0）

### 1.1 基本信息

| 项目 | 内容 |
|---|---|
| **名称** | Tyranor-Next（引擎模块） |
| **上游仓库** | https://github.com/SIRENA-Core/Tyranor-Next |
| **移植版本** | tag `beta-1.75` |
| **移植范围** | 整个 `engine/` 模块（123 个 Kotlin + 376 个 Java + 22 个 C++ + 29 个 `.so`） |
| **许可证** | **GNU General Public License version 2.0（GPL-2.0）** |
| **版权** | Copyright 归上游项目及其贡献者 |
| **本项目中的位置** | `engine/` 目录，通过 `implementation(project(":engine"))` 静态链接进 APK |
| **许可全文** | 项目根目录 `LICENSE-GPL-2.0`（GPL-2.0 全文） |

### 1.2 本项目对上游的修改

**没有修改任何引擎逻辑代码。** 所有 `.kt` / `.java` / `.cpp` 均为上游原样。

改动仅在构建配置层面（`engine/build.gradle` 内有注释说明）：

1. `compileSdk 36` → `37`（对齐 app 模块，避免 AAR metadata 冲突）
2. 删除挂在 `preBuild` 上的 `verifyGraphicsResources` 依赖（上游的防篡改校验，会对 `patches/*.json` 声明的每个文件算 SHA-256；对下游开发者构成阻碍）
3. 删除挂在 `check` 上的 3 个 Node.js harness 依赖（`jsHarness` / `jsSaveIdentityHarness` / `jsMzRuntimeHarness`，测的是上游自己的 RPG Maker MV/MZ Web 兼容层）
4. 删除 `engine/src/main/jniLibs/arm64-v8a/libandroidx.graphics.path.so`（与 `androidx.graphics:graphics-path:1.1.0` 自带的同名库冲突，内容相同）

以上改动符合 GPL-2.0 第 2a 条（修改须显著标注）的要求——改动点均已在 `engine/build.gradle` 中注明。

### 1.3 完整源码获取

| 渠道 | 方式 |
|---|---|
| 本项目源码 | https://github.com/NZNMC/GalAether |
| 上游源码 | https://github.com/SIRENA-Core/Tyranor-Next （tag `beta-1.75`） |
| GPL-2.0 全文 | 项目根目录 `LICENSE-GPL-2.0`；或 https://www.gnu.org/licenses/old-licenses/gpl-2.0.html |

---

## 二、引擎内原生组件

`engine/` 模块内含大量原生库（`.so`）与其配套资源。以下按许可分类，依据是 `engine/src/main/assets/licenses/`、`engine/xsystem4/licenses/`、`engine/xsystem35/licenses/` 下随二进制分发的许可文本，以及 `engine/xsystem4/BUILD.md` §7 的许可表。

### 2.1 GPL-2.0 系列（决定整体许可）

| 组件 | 许可 | 版权 | 说明 |
|---|---|---|---|
| xsystem4 | **GPL-2.0** | 上游 xsystem4 项目贡献者 | AliceSoft System4 引擎实现，构建为 `libxsystem4.so` |
| libsys4 | **GPL-2.0** | 上游 libsys4 项目贡献者 | xsystem4 的核心库 |
| `libsys4-COPYING-GPL-2.0.txt` | GPL-2.0 全文 | — | 随二进制分发 |

来源：`engine/xsystem4/licenses/xsystem4-COPYING-GPL-2.0.txt`、`libsys4-COPYING-GPL-2.0.txt`

### 2.2 LGPL 系列（静态链接，须提供重链接方式）

| 组件 | 许可 | 链接方式 | 说明 |
|---|---|---|---|
| libsndfile | **LGPL-2.1-or-later** | 静态链接进 `libxsystem4.so` | 音频文件读写。来自 xsystem4 分支 `be82f4b…` |
| FFmpeg 8.1.3 | **LGPL-2.1-or-later** | 静态链接进 `libsystemnnn.so` | 视频解码 |
| MT19937 实现（`mt19937int.c`） | **LGPL-2.0-or-later** | 静态链接进 `libsys4` | 伪随机数生成器 |

> **LGPL 合规要点**：LGPL 允许静态链接，但要求提供"用修改后的库版本重新链接应用"的方式。本项目通过以下方式满足：
>
> - FFmpeg：`engine/src/main/assets/licenses/systemnnn/ffmpeg-source.txt` 提供了未修改的源码地址、构建脚本、以及**静态重链接说明**（`https://github.com/PorisRora/SystemNNN-Emberfall/blob/<commit>/platform/android/tyn/README.md`）。
> - libsndfile：`engine/xsystem4/BUILD.md` 与 `engine/xsystem4/scripts/build-xsys4.sh` 提供了完整可复现的构建脚本（源码 + 依赖 + staging + 构建 + 门禁 + 入库）。
> - 整体上，本项目本身以 GPL-2.0 开源，用户完全有能力自行重新编译——这也满足 LGPL 的精神。

FFmpeg 声明原文（`engine/src/main/assets/licenses/systemnnn/ffmpeg-source.txt`）：

```
FFmpeg 8.1.3 (LGPL 2.1 or later) is statically linked into libsystemnnn.so.
Unmodified source: https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/refs/tags/n8.1.3
Build options: platform/android/build_movie_codec.sh (also packaged as ffmpeg-build.sh).
Emberfall native build source: https://github.com/PorisRora/SystemNNN-Emberfall/tree/3e472d79034e7b4c280fbdf54918cd1bfde5d026
libsystemnnn.so: 5848304 bytes, SHA-256 e57fb881e002f8c0b1f5daf1dc63f0f04eaa1ccc2abb9f5995712fe0a6e7c134
Static relinking instructions: https://github.com/PorisRora/SystemNNN-Emberfall/blob/dee50101472c61a5ebe84945e46b229d5de64180/platform/android/tyn/README.md
```

### 2.3 MIT

| 组件 | 许可证 | 版权 | 文件 |
|---|---|---|---|
| Anime4K (GLSL shaders) | **MIT** | Copyright (c) 2019 bloc97 | `assets/anime4k/LICENSE` |
| CAS (Contrast Adaptive Sharpening) | **MIT** | Copyright (c) 2020 Advanced Micro Devices, Inc. | `assets/cas/LICENSE-MIT` |
| CMVS 引擎部分代码 | **MIT** | 见 `assets/cmvs/LICENSE-MIT` | `assets/cmvs/LICENSE-MIT` |
| vnsr（VN Super Resolution） | **MIT** | Copyright (c) 2026 VN-SR contributors | `assets/vnsr/LICENSE-MIT` |
| cglm | **MIT** | Copyright (c) 2015 Recep Aslantas | `xsystem4/licenses/cglm-LICENSE.txt` |
| cJSON | **MIT** | Copyright (c) 2009-2017 Dave Gamble and cJSON contributors | `xsystem4/licenses/cJSON-MIT.txt` |
| kvec | **MIT** | Copyright (c) 2008 Attractive Chaos | `xsystem4/licenses/kvec-MIT.txt` |
| pl_mpeg | **MIT** | Copyright (c) 2019 Dominic Szablewski | `xsystem4/licenses/pl_mpeg-MIT.txt` |
| microui | **MIT** | Copyright (c) 2024 rxi | `xsystem35/licenses/microui.txt` |
| rust_h264（部分） | **MIT** | 见许可文件 | `assets/licenses/ethornell/rust_h264-LICENSE-MIT.txt` |

### 2.4 Apache-2.0

| 组件 | 许可证 | 版权 | 文件 |
|---|---|---|---|
| CMVS 引擎部分代码 | **Apache License 2.0** | 见许可文件 | `assets/cmvs/LICENSE-APACHE` |
| rust_h264（部分） | **Apache License 2.0** | 见许可文件 | `assets/licenses/ethornell/rust_h264-LICENSE-APACHE.txt` |
| rusty_vp9 | **Apache License 2.0** | 见许可文件 | `assets/licenses/ethornell/rusty_vp9-LICENSE.txt` |
| MTLc3m | **Apache License 2.0**（AOSP） | Copyright (c) 2005-2008, The Android Open Source Project | `xsystem35/licenses/MTLc3m.txt` |

### 2.5 BSD 系列

| 组件 | 许可证 | 版权 | 文件 |
|---|---|---|---|
| rusty_av1d | **BSD 2-Clause** | Copyright (c) 2026 rusty-av1-toolkit contributors；Portions Copyright (c) 2017-2023 rav1e contributors | `assets/licenses/ethornell/rusty_av1d-LICENSE.txt` |
| dav1d（rusty_av1d 内嵌部分） | **BSD 2-Clause** | Copyright 2018-2019 VideoLAN and dav1d authors；2023-2024 VideoLAN, dav1d authors, and Internet Security Research Group | `assets/licenses/ethornell/rusty_av1d-COPYING.txt` |
| queue.h（BSD sys/queue.h 派生） | **BSD 3-Clause** | Copyright (c) 1991, 1993 The Regents of the University of California | `xsystem4/licenses/queue-BSD-3-Clause.txt` |
| base64.c | **BSD**（Jouni Malinen 声明） | Copyright (c) 2005-2011, Jouni Malinen | `xsystem4/licenses/base64-BSD.txt` |
| libjpeg-turbo | **BSD-3-Clause + IJG** | Copyright 见许可文件 | `xsystem4/licenses/libjpeg-turbo-LICENSE.md`、`README.ijg` |
| libwebp | **BSD-3-Clause** + 专利授权 | Copyright (c) 2010, Google Inc. | `xsystem4/licenses/libwebp-COPYING.txt`、`libwebp-PATENTS.txt` |
| libpng | **libpng License**（BSD 派生） | 见许可文件 | `xsystem4/licenses/libpng-LICENSE.txt` |
| libogg | **BSD-3-Clause** | Copyright (c) 2002, Xiph.org Foundation | `xsystem4/licenses/libogg-COPYING.txt` |
| libvorbis | **BSD-3-Clause** | Copyright (c) 2002-2020 Xiph.org Foundation | `xsystem4/licenses/libvorbis-COPYING.txt` |
| libffi | **MIT-like**（libffi License） | Copyright (c) 1996-2024 Anthony Green, Red Hat, Inc and others | `xsystem4/licenses/libffi-LICENSE.txt` |
| libdeflate | **MIT** | Copyright 2016 Eric Biggers；2024 Google LLC | `xsystem4/licenses/libdeflate-COPYING.txt` |

### 2.6 其他

| 组件 | 许可证 | 版权 | 文件 |
|---|---|---|---|
| SDL2 / SDL3 | **zlib License** | Copyright (C) 1997-2025 Sam Lantinga | `xsystem4/licenses/SDL2-LICENSE.txt` |
| freetype | **FTL（FreeType Project License）** 或 **GPLv2**（双许可） | 见许可文件 | `xsystem4/licenses/freetype-FTL.txt`、`freetype-GPLv2.txt` |
| siglus-stage-size | **Mozilla Public License 2.0** | 见许可文件 | `assets/siglus-stage-size/LICENSE.MPL-2.0.txt` |
| sts_mixer | **Unlicense（公有领域）** | 见许可文件 | `xsystem4/licenses/sts_mixer-Unlicense.txt` |
| NanoJPEG | **公有领域**（KeyJ，声明为 free software） | Copyright (c) Martin Fiedler | `xsystem35/licenses/nanojpeg.txt` |
| IPA Font（mincho 字体） | **IPA Font License Agreement v1.0** | 独立行政法人情報処理推進機構（IPA） | `xsystem35/licenses/mincho.txt` |
| mt19937int 声明引用 | **LGPL-2.0**（声明引用） | — | `xsystem4/licenses/LGPL-2.0.txt`、`mt19937int-LGPL-notice.txt` |

### 2.7 无许可头、需上游确认的文件

以下文件在 `engine/xsystem4/BUILD.md` §7 中被明确记录为"无许可头、需作者确认"，此处如实转载：

| 文件 | 状态 |
|---|---|
| `libsys4/include/system4/s2utbl.h` | Shift-JIS / CP932 ↔ Unicode 映射表，无许可声明；随 libsys4（GPL-2.0-or-later）分发 |
| `libsys4/src/ini_parser.y` | 无文件头；随 libsys4 分发 |
| `src/debug-ffi.c` | 由 `src/debug-ffi.stub`（GPL-2.0-or-later 文件头）经 chibi-ffi 生成；仅调试器路径引用，不在默认编译列表中 |
| `src/dungeon/mtrand43.c` | 无独立许可头，注释声明派生自 libsys4 `mt19937int.c`（LGPL-2.0-or-later） |

### 2.8 引擎的构建工具链

- 图形着色器描述符经 `GenerateGraphicsFilters` 任务生成 Java 源码（项目自带 `buildSrc`）
- xsystem4 用 CMake + NDK 构建，脚本位于 `engine/xsystem4/scripts/build-xsys4.sh`
- xsystem35 用 `engine/xsystem35/scripts/build-xsys35.sh`，含对 SDL2 JNI 符号前缀的补丁（`patches/0001-sdl2-jni-prefix-app32.patch`、`0002-sdl2-hidpi-jni-prefix-app32.patch`）

### 2.9 Winlator PC 兼容层（`winlator/` 模块，GPL-2.0，上游 LGPL-2.1）

自 1.7.4 起，APK 内置 Winlator，用于运行 Windows（PC）游戏。它不属于 Tyranor-Next 引擎，单独列在这里。

| 项目 | 内容 |
|---|---|
| **名称** | Winlator |
| **上游仓库** | https://github.com/brunodev85/winlator-app |
| **移植提交** | `ecd5ab2980de79eb955621cef26a3b4672013875` |
| **移植范围** | 上游 `app/src/main/` 下的 `java`、`res`、`cpp`、`jniLibs`；**未**复制 `assets`（见下文「PC 运行包」） |
| **许可证** | **GNU General Public License version 2（GPL-2.0）**；上游原为 LGPL-2.1 |
| **与整体许可的关系** | 依 LGPL-2.1 第 3 条改按 GPL-2.0 授权，与本项目整体许可统一；模块内第三方代码保留各自许可（见下表） |
| **本项目中的位置** | `winlator/` 目录，作为 Android 库模块链接进 APK，运行在独立的 `:winlator` 进程 |
| **修改清单** | `winlator/WINLATOR_CHANGES.md`（满足 GPL-2.0 第 2a 条「修改须显著标注」） |

**模块内自带许可的源码（`cpp/`）**，依据各目录的许可文件与文件头：

| 目录 | 许可 | 依据 |
|---|---|---|
| `cpp/libadrenotools/`（含 `lib/linkernsbypass/`） | **BSD-2-Clause**，Copyright (c) 2021 Billy Laws | 目录内 `LICENSE` |
| `cpp/midihandler/fluidsynth/` | **LGPL-2.1** | 目录内 `LICENSE` 与文件头 |
| `cpp/virglrenderer/` | **MIT**（X11 风格） | 文件头 |
| `cpp/vortekrenderer/` | 部分文件 **Apache-2.0**（SPDX 标注），部分 **MIT** | 文件头 |
| `cpp/winlator/`、`cpp/gladiorenderer/` | 随 Winlator 为 **GPL-2.0**（上游 LGPL-2.1；gladiorenderer 中个别 MIT 文件保持 MIT） | 无独立许可文件 |

**模块内预编译原生库（`jniLibs/arm64-v8a/`，24 个 `.so`）**：上游以二进制形式提供，仓库内未附各自许可文件。下表是这些库的上游项目公开声明的许可，**尚待逐一与上游核对**（处理方式同 2.7 节）：

| 库 | 上游项目 | 上游声明的许可 |
|---|---|---|
| libglib / libgio / libgobject / libgmodule / libgthread | GLib | LGPL-2.1-or-later |
| libpulse / libpulseaudio / libpulsecommon / libpulsecore | PulseAudio | LGPL-2.1-or-later |
| libsndfile | libsndfile | LGPL-2.1-or-later |
| libfluidsynth / libfluidsynth-assetloader | FluidSynth | LGPL-2.1-or-later |
| libinstpatch | libInstPatch | LGPL-2.1 |
| libltdl | GNU Libtool | LGPL-2.1-or-later |
| libFLAC / libogg / libvorbis / libvorbisenc / libvorbisfile / libopus | Xiph.Org | BSD-3-Clause |
| libpcre / libpcreposix | PCRE | BSD-3-Clause |
| liboboe | Google Oboe | Apache-2.0 |
| libc++_shared | LLVM libc++（随 NDK） | Apache-2.0 WITH LLVM-exception |

**PC 运行包（不在 APK 内）**：上游 `assets/` 的内容不打进 APK，而是作为「PC 运行包」放在本项目 GitHub 预发布版 `pc-runtime-1`（60 个文件，共 120,698,592 字节），用户第一次玩 PC 游戏时下载，逐个校验 SHA-256。除把写死的路径 `/data/data/com.winlator/files/rootfs` 等长替换为 `/data/data/com.galstruo.app/files/rt` 外，内容与上游一致。包内主要组件及其上游声明的许可（**待核对**）：

| 文件 | 组件 | 上游声明的许可 |
|---|---|---|
| `rootfs.tzst` | Wine 及 Linux 用户态组件 | Wine 为 LGPL-2.1-or-later；其余按各自许可 |
| `box64/` | Box64 | MIT |
| `dxwrapper/dxvk-*`、`d8vk-*`、`d7vk-*` | DXVK 及其分支 | zlib |
| `dxwrapper/vkd3d-*` | vkd3d-proton | LGPL-2.1 |
| `dxwrapper/cnc-ddraw-*` | cnc-ddraw | MIT |
| `graphics_driver/turnip-*`、`zink-*`、`virgl-*` | Mesa | MIT |
| `graphics_driver/gladio-*`、`vortek-*`、`rootfs_patches.tzst` 等 | Winlator 自身 | 上游 LGPL-2.1；本项目分发的副本改按 GPL-2.0 |
| `pulseaudio.tzst` | PulseAudio | LGPL-2.1-or-later |
| `soundfont/SONiVOX-EAS-GM-Wavetable.sf2` | SONiVOX EAS | Apache-2.0 |

**已核实的源码获取地址**：

| 运行包组件 | 对应源码 / 许可证地址 | 核验范围 |
|---|---|---|
| Winlator 移植代码 | https://github.com/brunodev85/winlator-app/tree/ecd5ab2980de79eb955621cef26a3b4672013875 | 与本项目移植基线一致；上游仓库含 LGPL-2.1 `LICENSE` |
| Wine 10.10（Winlator 自定义构建树） | https://github.com/brunodev85/wine-10.10-custom/tree/main | 仓库 README 明确为 Wine LGPL；运行包 `rootfs.tzst` 的 Wine 主版本来自上游 `WineInfo` 的 `10.10`。该仓库当前没有发布版/构建提交清单，因此不能声称已锁定到运行包二进制的精确构建提交 |
| vkd3d-proton 2.14.1 | https://github.com/HansKristian-Work/vkd3d-proton/tree/v2.14.1（提交 `0d66699b1b1e250ef19d793f2649d9288b0808ff`） | 与运行包文件名 `vkd3d-2.14.1.tzst` 对应；上游许可证为 LGPL-2.1 |
| GalAether 的 Winlator 修改 | https://github.com/NZNMC/GalAether/tree/main/winlator 及 `winlator/WINLATOR_CHANGES.md` | 本项目源码与修改记录 |

> ⚠️ **仍待核实**：Wine 10.10 自定义构建树没有公开对应本运行包的精确构建提交；`rootfs.tzst` 还包含多个 Linux 用户态组件，`graphics_driver/*`、`rootfs_patches.tzst` 等预编译文件也需要逐项建立“二进制—版本—源码提交”对应关系。在完成这项核对前，不对这些文件作比当前表格更精确的来源/许可证承诺。

**源码获取**：本项目源码 https://github.com/NZNMC/GalAether （含 `winlator/` 及全部修改）；上游 https://github.com/brunodev85/winlator-app （提交 `ecd5ab2`）。本项目全部源码公开、可自行修改并重新构建整个 APK；模块内独立许可的第三方库仍按其各自许可提供源码与重链接信息。

---

## 三、应用层依赖（Java / Kotlin）

以下清单来自 `:app:dependencies --configuration releaseRuntimeClasspath` 的真实解析结果（192 个构件），并非凭记忆列举。版本号为 Gradle **实际解析后**的版本（可能高于 `build.gradle.kts` 中声明的版本）。

### 3.1 直接声明的主要依赖

| # | 库 | 声明版本 | 解析版本 | 许可证 | 版权 | 项目地址 |
|---|---|---|---|---|---|---|
| 1 | androidx.compose:compose-bom | 2026.11.01 | 2026.11.01 | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/compose |
| 2 | androidx.core:core-ktx | 1.13.1 | **1.19.0** | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/core |
| 3 | androidx.core:core-splashscreen | 1.0.1 | 1.0.1 | **Apache-2.0** ※ | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/core |
| 4 | androidx.activity:activity-compose | 1.9.2 | 1.9.2 | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/activity |
| 5 | androidx.lifecycle:lifecycle-runtime-ktx | 2.8.6 | **2.10.0** | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/lifecycle |
| 6 | androidx.lifecycle:lifecycle-runtime-compose | 2.8.6 | **2.10.0** | **Apache-2.0** | The Android Open Source Project | 同上 |
| 7 | androidx.lifecycle:lifecycle-viewmodel-compose | — | **2.10.0** | **Apache-2.0** | The Android Open Source Project | 同上 |
| 8 | androidx.navigation:navigation-compose | 2.8.1 | 2.8.1 | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/navigation |
| 9 | androidx.datastore:datastore-preferences | 1.1.1 | 1.1.1 | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/datastore |
| 10 | androidx.documentfile:documentfile | 1.0.1 | 1.0.1 | **Apache-2.0** ※ | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/documentfile |
| 11 | androidx.compose.ui:ui | BOM | **1.13.0** | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/compose |
| 12 | androidx.compose.ui:ui-graphics | BOM | **1.13.0** | **Apache-2.0** | The Android Open Source Project | 同上 |
| 13 | androidx.compose.material3:material3 | 1.5.0 | 1.5.0 | **Apache-2.0** | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/compose-material3 |
| 14 | androidx.compose.material:material-icons-extended | BOM | **1.7.8** | **Apache-2.0** ※ | The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/compose-material |
| 15 | com.squareup.okhttp3:okhttp | 4.12.0 | 4.12.0 | **Apache-2.0** | Copyright 2019 Square, Inc. | https://github.com/square/okhttp |
| 16 | com.google.code.gson:gson | 2.11.0 | 2.11.0 | **Apache-2.0** | Copyright Google Inc. | https://github.com/google/gson |
| 17 | io.coil-kt:coil-compose | 2.7.0 | 2.7.0 | **Apache-2.0** | Copyright Coil Contributors | https://github.com/coil-kt/coil |
| 18 | io.github.kyant0:backdrop | 2.0.1 | 2.0.1 | **Apache-2.0**（**注意：不是 MIT**） | Copyright Kyant | https://github.com/Kyant0/AndroidLiquidGlass |
| 19 | io.github.kyant0:shapes | 1.2.1 | 1.2.1 | **Apache-2.0** | Copyright Kyant | https://github.com/Kyant0/AndroidLiquidGlass |
| 20 | org.tukaani:xz | 1.10 | 1.10 | **0BSD**（**注意：不是 Public Domain，也不是 Apache**） | Copyright The XZ for Java authors；Lasse Collin | https://github.com/tukaani-project/xz-java |
| 21 | org.apache.commons:commons-compress | 1.26.2 | 1.26.2 | **Apache-2.0** | Copyright 2002-2024 The Apache Software Foundation | https://commons.apache.org/proper/commons-compress/ |
| 22 | com.github.junrar:junrar | 7.5.5 | 7.5.5 | **UnRar License**（**注意：不是 MIT**） | Copyright 见 LICENSE | https://github.com/junrar/junrar |
| 23 | org.slf4j:slf4j-nop | 2.0.13 | 2.0.13 | **MIT** | Copyright (c) 2004-2022 QOS.ch Sarl (Switzerland) | https://www.slf4j.org/ |
| 24 | junit:junit | 4.13.2 | — | **Eclipse Public License 1.0** | — | 仅 `testImplementation`，**不进入 APK** |

> ※ 标记：该构件的 POM 在本地 Gradle 缓存与远端仓库中均未提供 `<licenses>` 段（AndroidX 部分 AAR 只内嵌 `META-INF/.../LICENSE.txt`，部分连这个都没有）。这些构件全部来自 **AndroidX / AOSP**，AndroidX 全线统一使用 Apache-2.0。凡能从 AAR 内 `META-INF/**/LICENSE.txt` 读到 "Apache License Version 2.0" 的，已核实（如 `androidx.annotation`、`androidx.savedstate`、`androidx.graphics:graphics-path`）。其余按 AndroidX 统一许可归属，若需逐字节确认请查 https://cs.android.com/androidx/platform/frameworks/support 对应 tag 的 `NOTICE` 文件。

### 3.2 传递依赖（同样被链接进 APK）

以下构件由上面的直接依赖引入，**同样存在于 APK 中**，因此同样需要列出。

#### AndroidX 全家桶（全部 **Apache-2.0**，版权 The Android Open Source Project）

| 分组 | 构件与版本 |
|---|---|
| activity | `activity:1.9.2`、`activity-ktx:1.9.2` |
| annotation | `annotation:1.10.0`、`annotation-jvm:1.10.0`、`annotation-experimental:1.4.1` |
| appcompat | `appcompat:1.7.0`、`appcompat-resources:1.7.0` |
| arch.core | `core-common:2.2.0`、`core-runtime:2.2.0` |
| autofill | `autofill:1.0.0` |
| collection | `collection:1.6.0`、`collection-jvm:1.6.0`、`collection-ktx:1.6.0` |
| compose.animation | `animation:1.13.0`、`animation-android:1.13.0`、`animation-core:1.13.0`、`animation-core-android:1.13.0` |
| compose.foundation | `foundation:1.13.0`、`foundation-android:1.13.0`、`foundation-layout:1.13.0`、`foundation-layout-android:1.13.0` |
| compose.material | `material-ripple:1.13.0`、`material-ripple-android:1.13.0`、`material-icons-core:1.7.8`、`material-icons-core-android:1.7.8`、`material-icons-extended:1.7.8`、`material-icons-extended-android:1.7.8` |
| compose.material3 | `material3:1.5.0`、`material3-android:1.5.0`、`material3-ripple:1.5.0`、`material3-ripple-android:1.5.0` |
| compose.runtime | `runtime:1.13.0`、`runtime-android:1.13.0`、`runtime-annotation:1.13.0`、`runtime-annotation-android:1.13.0`、`runtime-retain:1.13.0`、`runtime-retain-android:1.13.0`、`runtime-saveable:1.13.0`、`runtime-saveable-android:1.13.0` |
| compose.ui | `ui:1.13.0`、`ui-android:1.13.0`、`ui-geometry:1.13.0`、`ui-geometry-android:1.13.0`、`ui-graphics:1.13.0`、`ui-graphics-android:1.13.0`、`ui-text:1.13.0`、`ui-text-android:1.13.0`、`ui-unit:1.13.0`、`ui-unit-android:1.13.0`、`ui-util:1.13.0`、`ui-util-android:1.13.0` |
| concurrent | `concurrent-futures:1.1.0` |
| core | `core:1.19.0`、`core-ktx:1.19.0`、`core-viewtree:1.0.0` |
| cursoradapter | `cursoradapter:1.0.0` |
| customview | `customview:1.0.0`、`customview-poolingcontainer:1.0.0` |
| datastore | `datastore:1.1.1`、`datastore-android:1.1.1`、`datastore-core:1.1.1`、`datastore-core-android:1.1.1`、`datastore-core-okio:1.1.1`、`datastore-core-okio-jvm:1.1.1`、`datastore-preferences:1.1.1`、`datastore-preferences-android:1.1.1`、`datastore-preferences-core:1.1.1`、`datastore-preferences-core-jvm:1.1.1` |
| drawerlayout | `drawerlayout:1.0.0` |
| emoji2 | `emoji2:1.7.0`、`emoji2-views-helper:1.7.0` |
| exifinterface | `exifinterface:1.3.7` |
| fragment | `fragment:1.5.4` |
| graphics | `graphics-path:1.1.0`、`graphics-shapes:1.0.1`、`graphics-shapes-android:1.0.1` |
| interpolator | `interpolator:1.0.0` |
| lifecycle | `lifecycle-common:2.10.0`、`lifecycle-common-java8:2.10.0`、`lifecycle-common-jvm:2.10.0`、`lifecycle-livedata:2.10.0`、`lifecycle-livedata-core:2.10.0`、`lifecycle-livedata-core-ktx:2.10.0`、`lifecycle-process:2.10.0`、`lifecycle-runtime:2.10.0`、`lifecycle-runtime-android:2.10.0`、`lifecycle-runtime-compose:2.10.0`、`lifecycle-runtime-compose-android:2.10.0`、`lifecycle-runtime-ktx:2.10.0`、`lifecycle-runtime-ktx-android:2.10.0`、`lifecycle-viewmodel:2.10.0`、`lifecycle-viewmodel-android:2.10.0`、`lifecycle-viewmodel-compose:2.10.0`、`lifecycle-viewmodel-compose-android:2.10.0`、`lifecycle-viewmodel-ktx:2.10.0`、`lifecycle-viewmodel-savedstate:2.10.0`、`lifecycle-viewmodel-savedstate-android:2.10.0` |
| loader | `loader:1.0.0` |
| navigation | `navigation-common:2.8.1`、`navigation-common-ktx:2.8.1`、`navigation-runtime:2.8.1`、`navigation-runtime-ktx:2.8.1` |
| navigationevent | `navigationevent:1.1.0`、`navigationevent-android:1.1.0` |
| profileinstaller | `profileinstaller:1.4.0` |
| resourceinspection | `resourceinspection-annotation:1.0.1` |
| savedstate | `savedstate:1.5.0`、`savedstate-android:1.5.0`、`savedstate-compose:1.5.0`、`savedstate-compose-android:1.5.0`、`savedstate-ktx:1.5.0` |
| startup | `startup-runtime:1.1.1` |
| tracing | `tracing:1.2.0` |
| vectordrawable | `vectordrawable:1.1.0`、`vectordrawable-animated:1.1.0` |
| versionedparcelable | `versionedparcelable:1.1.1` |
| viewpager | `viewpager:1.0.0` |
| window | `window:1.5.0`、`window-core:1.5.0`、`window-core-android:1.5.0` |

#### JetBrains Compose Multiplatform 构件（全部 **Apache-2.0**，版权 JetBrains s.r.o.）

由 `kyant0:backdrop` / `shapes` 引入（它们基于 Compose Multiplatform 构建）：

`org.jetbrains.compose.animation:animation:1.12.0`、`animation-android:1.12.0`、`animation-core:1.12.0`、`animation-core-android:1.12.0`、`org.jetbrains.compose.foundation:foundation:1.12.0`、`foundation-android:1.12.0`、`foundation-layout:1.12.0`、`foundation-layout-android:1.12.0`、`org.jetbrains.compose.runtime:runtime:1.12.0`、`runtime-android:1.12.0`、`runtime-saveable:1.12.0`、`runtime-saveable-android:1.12.0`、`org.jetbrains.compose.ui:ui:1.12.0`、`ui-android:1.12.0`、`ui-geometry:1.12.0`、`ui-geometry-android:1.12.0`、`ui-graphics:1.12.0`、`ui-graphics-android:1.12.0`、`ui-text:1.12.0`、`ui-text-android:1.12.0`、`ui-unit:1.12.0`、`ui-unit-android:1.12.0`、`ui-util:1.12.0`、`ui-util-android:1.12.0`

以及 `org.jetbrains.androidx.lifecycle:lifecycle-common:2.9.6`、`lifecycle-runtime:2.9.6`、`lifecycle-runtime-compose:2.9.6`、`org.jetbrains.androidx.savedstate:savedstate:1.3.6`、`savedstate-compose:1.3.6`（均为 **Apache-2.0**，JetBrains）

#### Kotlin 生态（**Apache-2.0**，版权 JetBrains s.r.o.）

| 构件 | 版本 |
|---|---|
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.21 |
| `org.jetbrains.kotlin:kotlin-stdlib-common` | 2.4.21 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk7` | 1.9.0 |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk8` | 1.9.0 |
| `org.jetbrains.kotlin:kotlin-android-extensions-runtime` | 1.9.22 |
| `org.jetbrains.kotlin:kotlin-parcelize-runtime` | 1.9.22 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | 1.9.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm` | 1.9.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-bom` | 1.9.0 |
| `org.jetbrains.kotlinx:kotlinx-serialization-core` | 1.7.3 |
| `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm` | 1.7.3 |
| `org.jetbrains.kotlinx:kotlinx-serialization-bom` | 1.7.3 |
| `org.jetbrains:annotations` | 26.1.0 |

#### 其他传递依赖

| 构件 | 版本 | 许可证 | 版权 |
|---|---|---|---|
| `com.squareup.okio:okio` | 3.9.0 | **Apache-2.0** | Copyright 2013 Square, Inc. |
| `com.squareup.okio:okio-jvm` | 3.9.0 | **Apache-2.0** | Copyright 2013 Square, Inc. |
| `io.coil-kt:coil` | 2.7.0 | **Apache-2.0** | Copyright Coil Contributors |
| `io.coil-kt:coil-base` | 2.7.0 | **Apache-2.0** | Copyright Coil Contributors |
| `io.coil-kt:coil-compose-base` | 2.7.0 | **Apache-2.0** | Copyright Coil Contributors |
| `io.github.kyant0:backdrop-android` | 2.0.1 | **Apache-2.0** | Copyright Kyant |
| `io.github.kyant0:shapes-android` | 1.2.1 | **Apache-2.0** | Copyright Kyant |
| `com.google.accompanist:accompanist-drawablepainter` | 0.32.0 | **Apache-2.0** | Copyright Google |
| `org.slf4j:slf4j-api` | 2.0.13 | **MIT** | Copyright (c) 2004-2022 QOS.ch Sarl |
| `commons-codec:commons-codec` | 1.17.0 | **Apache-2.0** | Copyright 2002-2024 The Apache Software Foundation |
| `commons-io:commons-io` | 2.16.1 | **Apache-2.0** | Copyright 2002-2024 The Apache Software Foundation |
| `org.apache.commons:commons-lang3` | 3.14.0 | **Apache-2.0** | Copyright 2001-2023 The Apache Software Foundation |
| `com.google.errorprone:error_prone_annotations` | 2.27.0 | **Apache-2.0** | Copyright Google Inc. |
| `com.google.guava:listenablefuture` | 1.0 | **Apache-2.0** | Copyright Google Inc.（许可继承自 `guava-parent:26.0-android`） |
| `org.jspecify:jspecify` | 1.0.0 | **Apache-2.0** | Copyright Kevin Bourrillion 等 |
| `androidx.compose:compose-bom` | 2026.11.01 | **Apache-2.0** | BOM 本身不含代码，仅声明版本 |

### 3.3 okhttp 内嵌的 Public Suffix List（MPL-2.0）

`okhttp-4.12.0.jar` 内含 `okhttp3/internal/publicsuffix/NOTICE`，声明：

> Note that publicsuffixes.gz is compiled from The Public Suffix List: https://publicsuffix.org/list/public_suffix_list.dat
> It is subject to the terms of the Mozilla Public License, v. 2.0

因此 APK 内实际还包含一份 **Mozilla Public License 2.0** 授权的 Public Suffix List 数据。MPL-2.0 与 GPL-2.0 兼容（MPL-2.0 与 GPL-2.0 有明确的兼容条款）。

### 3.4 ⚠️ junrar 的 UnRar License 专门说明

**这是本次核查中最需要注意的一项。**

`com.github.junrar:junrar:7.5.5` 的 POM 声明：

```xml
<licenses>
  <license>
    <name>UnRar License</name>
    <url>https://github.com/junrar/junrar/blob/master/LICENSE</url>
  </license>
</licenses>
```

**不是 MIT**（本项目的 `build.gradle.kts` 注释与常见误传都写 MIT，实际以 POM 与仓库 LICENSE 为准）。

UnRar License 的核心限制（源自 RAR 官方解压库条款）：

1. 该许可**允许**将本软件用于任何目的，包括创建 RAR 压缩包的工具。
2. 但**禁止**使用本源码/代码来**重新实现 RAR 压缩算法**（即不得用来开发 RAR 压缩器，只能用解压）。
3. 要求保留版权声明，不提供担保。

**对本项目的影响**：

- 本项目仅使用 junrar 做 **RAR4 解压**（`ArchiveExtractor` 调用 `Junrar` 解压用户下载的 `.rar` 分裂包）。
- **不使用**其代码实现任何压缩功能。
- 因此符合 UnRar License 的使用条件。

**若未来要支持 RAR5 或改用 sevenzipjbinding**，需重新核查许可——`build.gradle.kts` 中已有说明：sevenzipjbinding 靠 bundled `.so` 提供 RAR5/7z 支持，代价是每个 ABI 一份独立 native 库（约 8MB），当时评估"代价不成比例"而未采用。

> **待确认**：junrar 的 `UnRar License` 与 GPL-2.0 的兼容性。UnRar License 并非 OSI 认可的开源许可，其"禁止用于实现 RAR 压缩"的限制条款是否与 GPL-2.0 第 6 条（禁止附加限制）冲突，需要法务层面确认。**从实践看**：junrar 以 `com.github.junrar` 在 Maven Central 分发，被大量 GPL 项目使用；且本项目的使用方式（只做解压、不做压缩）不触发其限制条款。但如果严格审查，建议在发布说明中标注此项。

### 3.5 xz 的 0BSD 说明

`org.tukaani:xz:1.10` 的 POM 明确声明：

```xml
<!-- SPDX-License-Identifier: 0BSD -->
<!-- SPDX-FileCopyrightText: The XZ for Java authors and contributors -->
<!-- SPDX-FileContributor: Lasse Collin <lasse.collin@tukaani.org> -->
<licenses>
    <license>
        <name>0BSD</name>
        <distribution>repo</distribution>
    </license>
</licenses>
```

**0BSD** 是一种极宽松的许可：允许任意使用、修改、再分发，**不要求保留版权声明**（比 MIT 更宽松）。它与 GPL-2.0 完全兼容。

> **常见误认**：xz 有时被误标为 "Public Domain"（因为其前身 LZMA SDK 是公有领域）。**本版本是 0BSD**，不是 Public Domain，也不是 Apache-2.0。

### 3.6 slf4j 的 MIT 说明

`org.slf4j:slf4j-nop:2.0.13` 与 `slf4j-api:2.0.13` 的 POM **未声明** `<licenses>` 段，但 jar 内 `META-INF/LICENSE.txt` 为：

> Copyright (c) 2004-2022 QOS.ch Sarl (Switzerland)
> All rights reserved.
> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files...

这是标准的 **MIT License** 文本。SLF4J 官方亦声明其为 MIT 许可。

**本项目为何需要 slf4j-nop**：`commons-compress` 使用 slf4j 打日志但只声明 `slf4j-api`（接口），不绑定实现。R8 在 release 构建时会报 `Missing class org.slf4j.impl.StaticLoggerBinder`。`slf4j-nop` 提供一个真实的 no-op 实现（约 4KB），所有日志调用走空实现。

---

## 四、Android 平台与构建工具

| 组件 | 许可 | 说明 |
|---|---|---|
| Android SDK / android.jar | Android SDK License | 平台 API，不随应用分发 |
| AndroidX 库 | Apache-2.0 | 见第 3 节 |
| Android Gradle Plugin (AGP) | Apache-2.0 | 构建工具，不随应用分发 |
| Kotlin Compiler | Apache-2.0 | 构建工具，不随应用分发 |
| Gradle | Apache-2.0 | 构建工具，不随应用分发 |
| R8 / D8 | BSD-3-Clause | 构建工具，不随应用分发 |
| ProGuard | GPL-2.0 | 仅 `proguard-android-optimize.txt` 配置被引用，工具本身不随应用分发 |

`build.gradle.kts` 中的 `testImplementation("junit:junit:4.13.2")` 为 **Eclipse Public License 1.0**，仅用于单元测试，**不进入 release APK**。

`engine/build.gradle` 中的 `testImplementation libs.json`（`org.json:json`）与 `libs.kxml2` 同样仅用于测试，不进入 APK。

---

## 五、⚠️ 字体：HarmonyOS Sans（非标准开源许可）

### 5.1 基本信息

| 项目 | 内容 |
|---|---|
| **字体** | HarmonyOS Sans SC |
| **随包文件** | `app/src/main/res/font/harmonyos_sans_sc_regular.ttf`（8,261,128 字节）<br>`app/src/main/res/font/harmonyos_sans_sc_medium.ttf`（8,227,312 字节） |
| **许可证** | **HarmonyOS Sans Fonts License Agreement** |
| **许可方** | Huawei Device Co., Ltd. |
| **版权** | Copyright 2021 Huawei Device Co., Ltd. |
| **许可全文** | 项目内 `docs/HarmonyOS_Sans_LICENSE.txt` |
| **代码引用** | `app/src/main/java/com/galstruo/app/ui/theme/Type.kt`（第 46 行 `Font(R.font.harmonyos_sans_sc_regular, FontWeight.Normal)`） |

### 5.2 许可条款要点（原文摘录）

许可第 2 条 "GRANT OF LICENSE" 授予：非独占、免版税、全球范围的版权许可，可以使用、复制、合并、嵌入、捆绑、再分发和/或**销售与任何软件一起的未修改的 HarmonyOS Sans 字体副本**，但须满足以下条件：

1. **"YOU shall make a prominent notice in the software to state that HarmonyOS Sans Fonts are used."**
   → **必须在软件内以显著方式声明使用了 HarmonyOS Sans 字体。**
2. **"YOU may not make any modifications to HarmonyOS Sans Fonts or any of their individual components."**
   → 不得修改字体或其任何组成部分。
3. 字体不得以**独立形式**再分发或销售（作为作品一部分使用时不受此限）。
4. **"YOU shall retain the copyright notice and this Agreement in any copies of HarmonyOS Sans Fonts."**
   → 必须保留版权声明与本协议。

### 5.3 本项目的合规动作

| 要求 | 本项目如何满足 |
|---|---|
| 1. 显著声明使用了该字体 | ✅ 应用内「开源许可」文本（`LICENSE_TEXT`「【字体许可】」段）已写明；「法律与许可」页展示的本文档第五节也有说明 |
| 2. 不修改字体 | 两个 `.ttf` 为原始文件，未做任何修改、未做子集化 |
| 3. 不独立分发 | 字体嵌在 APK 内作为界面字体使用，不作为独立字体产品分发 |
| 4. 保留版权声明与协议 | `docs/HarmonyOS_Sans_LICENSE.txt` 已随仓库分发；应在应用内「开源许可」页面可见 |

> ✅ **已处理（1.7.4 核对）**：应用内 `LICENSE_TEXT`（`ThemeSettingsScreen.kt`）已含「【字体许可】」段，写明本应用使用 HarmonyOS Sans SC 字体、依《HarmonyOS Sans Fonts License Agreement》授权使用；本文档第五节也在「法律与许可」页内可见。

---

## 六、明确**不包含**的组件

以下常被误认为在本项目中，实际**不存在**：

| 组件 | 状态 | 核查依据 |
|---|---|---|
| Firebase / Crashlytics | ❌ 不存在 | 依赖树中无 `com.google.firebase:*` |
| Sentry | ❌ 不存在 | 依赖树中无 `io.sentry:*` |
| Bugly / 腾讯分析 | ❌ 不存在 | 依赖树中无 `com.tencent.bugly:*` |
| 友盟 / Umeng | ❌ 不存在 | 依赖树中无 `com.umeng:*` |
| Google Play Services | ❌ 不存在 | 依赖树中无 `com.google.android.gms:*` |
| Google Analytics | ❌ 不存在 | 无 `com.google.android.gms:play-services-analytics` |
| 广告 SDK（AdMob / Pangle / 穿山甲等） | ❌ 不存在 | 依赖树中无对应构件 |
| Room | ❌ 不存在 | 未使用数据库，全部为 JSON 文件 + DataStore |
| Retrofit | ❌ 不存在 | 直接使用 OkHttp |
| Glide / Picasso | ❌ 不存在 | 使用 Coil |
| Dagger / Hilt / Koin | ❌ 不存在 | 手写依赖装配 |
| RxJava | ❌ 不存在 | 使用 Kotlin Coroutines |
| FFmpeg-Kit | ❌ 不存在 | FFmpeg 由引擎自行编译静态链接，不通过 Maven |
| sevenzipjbinding | ❌ 不存在 | 见 3.4 的选型说明 |
| ExoPlayer / Media3 | ❌ 不存在 | 引擎自行处理视频解码 |

核查命令：

```bash
cd /path/to/GalAether
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain \
  | grep -Ei "firebase|crashlytics|sentry|bugly|umeng|analytics|play-services|ads|admob|room|retrofit|glide|picasso|dagger|hilt|koin|rxjava"
# 预期：无输出
```

---

## 七、许可全文的获取路径

| 许可证 | 项目内路径 | 官方地址 |
|---|---|---|
| GPL-2.0 | `LICENSE-GPL-2.0` | https://www.gnu.org/licenses/old-licenses/gpl-2.0.html |
| MIT（本项目早期许可，已停用） | `NOTICE.md` 末尾存档 | https://opensource.org/licenses/MIT |
| Apache-2.0 | —（各 AAR/jar 内 `META-INF/LICENSE`） | https://www.apache.org/licenses/LICENSE-2.0 |
| LGPL-2.1 | `engine/xsystem4/licenses/libsndfile-COPYING-LGPL-2.1.txt` | https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html |
| LGPL-2.0 | `engine/xsystem4/licenses/LGPL-2.0.txt` | https://www.gnu.org/licenses/old-licenses/lgpl-2.0.html |
| MPL-2.0 | `engine/src/main/assets/siglus-stage-size/LICENSE.MPL-2.0.txt` | https://www.mozilla.org/en-US/MPL/2.0/ |
| UnRar License | — | https://github.com/junrar/junrar/blob/master/LICENSE |
| 0BSD | — | https://opensource.org/licenses/0BSD |
| MIT（slf4j） | jar 内 `META-INF/LICENSE.txt` | https://www.slf4j.org/license.html |
| HarmonyOS Sans Fonts License | `docs/HarmonyOS_Sans_LICENSE.txt` | https://developer.harmonyos.com/cn/docs/design/des-resources/general-0000001157315901 |
| BSD-2-Clause | `engine/src/main/assets/licenses/ethornell/rusty_av1d-LICENSE.txt` | https://opensource.org/licenses/BSD-2-Clause |
| BSD-3-Clause | `engine/xsystem4/licenses/queue-BSD-3-Clause.txt` | https://opensource.org/licenses/BSD-3-Clause |
| zlib License | `engine/xsystem4/licenses/SDL2-LICENSE.txt` | https://opensource.org/licenses/Zlib |
| Unlicense | `engine/xsystem4/licenses/sts_mixer-Unlicense.txt` | https://unlicense.org/ |
| IPA Font License 1.0 | `engine/xsystem35/licenses/mincho.txt` | https://ipafont.ipa.go.jp/ |
| FTL（FreeType） | `engine/xsystem4/licenses/freetype-FTL.txt` | https://freetype.org/license.html |
| IJG（libjpeg） | `engine/xsystem4/licenses/README.ijg` | https://www.ijg.org/files/README |

---

## 八、合规义务清单

发布本应用（分发 APK）时，以下义务**必须**履行：

| # | 义务 | 来源许可 | 本项目状态 |
|---|---|---|---|
| 1 | 以 GPL-2.0 分发整个作品 | GPL-2.0 | ✅ `LICENSE-GPL-2.0` 随仓库 |
| 2 | 提供完整对应源码 | GPL-2.0 §3 | ✅ 源码在 GitHub 公开 |
| 3 | 保留所有版权与许可声明 | GPL-2.0 §1 | ✅ 各许可文件随仓库/APK assets |
| 4 | 标注对 GPL 代码的修改 | GPL-2.0 §2a | ✅ `engine/build.gradle` 注释 + `NOTICE.md` |
| 5 | 提供 LGPL 库的重链接方式 | LGPL-2.1 §6 | ✅ `ffmpeg-source.txt` + `BUILD.md` + 完整构建脚本 |
| 6 | 应用内展示开源许可清单 | 各许可的"保留声明"要求 | ✅ 1.7.4 起应用内 `LICENSE_TEXT` 已同步为 GPL-2.0；「法律与许可」页展示本套文档全文 |
| 7 | 应用内显著声明使用了 HarmonyOS Sans | HarmonyOS Sans License §2(1) | ✅ 应用内 `LICENSE_TEXT`「【字体许可】」段已声明（1.7.4 核对） |
| 8 | 不修改 HarmonyOS Sans 字体文件 | HarmonyOS Sans License §2(2) | ✅ 原始文件 |
| 9 | 存档早期 MIT 原文 | MIT | ✅ 存档于 `NOTICE.md` 末尾；`LICENSE` 自 1.7.4 起为 GPL-2.0 全文 |
| 10 | 不使用 junrar 实现 RAR 压缩 | UnRar License | ✅ 只做解压 |

---

## 九、设备上的许可文本位置

如果要在应用内展示完整许可文本，可从以下位置读取（已随 APK 打包）：

| 内容 | APK 内路径 |
|---|---|
| 引擎原生库许可（ethornell/Rust 组件） | `assets/licenses/ethornell/*` |
| SystemNNN / FFmpeg 源码声明 | `assets/licenses/systemnnn/ffmpeg-source.txt` |
| Anime4K | `assets/anime4k/LICENSE` |
| CAS | `assets/cas/LICENSE-MIT` |
| CMVS | `assets/cmvs/LICENSE-APACHE`、`LICENSE-MIT`、`THIRD_PARTY_NOTICES.txt` |
| siglus-stage-size | `assets/siglus-stage-size/LICENSE.MPL-2.0.txt` |
| vnsr | `assets/vnsr/LICENSE-MIT` |

`xsystem4/licenses/` 与 `xsystem35/licenses/` 目录下的文本位于**源码仓库**，不随 APK 打包（它们在构建时被复制为 `assets/licenses/`，但当前 `app` 模块的 `packaging` 配置只保留上述列表）。若需在应用内完整展示全部原生库许可，建议把这两个目录一并复制进 `app/src/main/assets/licenses/`。

> **待确认**：`xsystem4/licenses/` 与 `xsystem35/licenses/` 是否需要在 APK 内可见。当前构建流程中，`engine` 模块的 `src/main/assets/licenses/` 会被合并进 APK，但 `xsystem4/licenses/`（源码树内独立目录）不在此路径下。请 lead 确认这两处的许可文本是否已通过其他方式随二进制分发。

---

## 十、本文档的核查方法（可复现）

```bash
# 1. 获取真实依赖树
cd /path/to/GalAether
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain

# 2. 提取去重后的构件清单（含实际解析版本）
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain \
  | grep -oE '[a-zA-Z0-9_.-]+:[a-zA-Z0-9_.-]+:[0-9][^ ()*]*' | sort -u

# 3. 逐个核对 POM 中的 <licenses> 段
#    本地缓存路径：$GRADLE_USER_HOME/caches/modules-2/files-2.1/<group>/<artifact>/<version>/
#    远端：https://repo1.maven.org/maven2/<group 路径>/<artifact>/<version>/<artifact>-<version>.pom

# 4. 对无 POM 的构件，直接读 jar/aar 内的许可文件
unzip -l <artifact>.jar | grep -iE "LICEN|NOTICE|COPYING"
unzip -p <artifact>.jar META-INF/LICENSE.txt

# 5. 核对原生库许可
ls engine/xsystem4/licenses/ engine/xsystem35/licenses/ engine/src/main/assets/licenses/

# 6. 核对构建时声明的依赖与注释
cat app/build.gradle.kts engine/build.gradle
```

---

## 十一、变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-12-05 | 初版。基于 `releaseRuntimeClasspath` 的 192 个真实构件核查生成 |
| v1.1 | 2026-12-15 | 新增 Winlator PC 兼容层（LGPL-2.1）与 PC 运行包（单独下载、不在 APK 内）的说明 |
| v1.2 | 2026-12-15 | 统一 Winlator 许可表述：上游为 LGPL-2.1，本项目依其第 3 条改按 GPL-2.0 分发；模块内及运行包内第三方组件（Wine、vkd3d-proton、PulseAudio 等）保留各自许可 |
| v1.3 | 2026-12-17 | 补充已核实的 Winlator、Wine 10.10 与 vkd3d-proton 2.14.1 源码地址；明确仍缺 Wine 自定义构建及运行包其他预编译组件的精确对应关系 |

---

*本文档是 GalAether 法律条款体系的第 4 份，共 5 份。*
