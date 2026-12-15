# GalAether 的许可构成

## 结论先行

**GalAether 整个项目（包括 `app/` 原创代码）统一以 GPL-2.0 授权和分发。**

- 根目录 `LICENSE` 与 `LICENSE-GPL-2.0` 均为 GPL-2.0 全文（内容完全相同）。
- 项目早期 `app/` 曾使用 MIT 许可，自 1.7.4 起已由作者统一改为 GPL-2.0，MIT 原文仅作为历史记录保留在本文末尾。

---

## 为什么

| 组件 | 许可 |
|---|---|
| GalAether 自身代码（`app/`、`archive7z/` 等本项目原创模块） | **GPL-2.0**（早期为 MIT，已统一） |
| Tyranor-Next 引擎（`engine/`） | **GPL-2.0** |
| Winlator PC 兼容层（`winlator/`） | **GPL-2.0**（上游为 LGPL-2.1，依其第 3 条改按 GPL-2.0 授权；模块内第三方代码保留各自许可） |

GalAether 自身代码与 Tyranor-Next 引擎被编译进**同一个 APK**、运行在**同一个进程组**里，通过直接函数调用交互（不是通过进程边界或网络协议）。这在法律上构成 GPL 意义上的「组合作品」（combined work）。Winlator 同样编译进 APK；它的上游许可 LGPL-2.1 第 3 条允许改按 GPL-2.0 授权，本项目已这样做（见下文「Winlator PC 兼容层」一节）。

GPL-2.0 第 2b 条要求：分发基于 GPL 程序的作品时，整个作品必须按 GPL 授权。为了避免「两套许可并存」带来的歧义，作者决定把本项目原创代码也统一为 GPL-2.0。

```
MIT 代码 → 放进 GPL 项目   ✅ 允许（MIT 兼容 GPL）
GPL 代码 → 放进 MIT 项目   ❌ 不允许（GPL 的传染性）
```

---

## 文件对应

| 文件 | 内容 |
|---|---|
| `LICENSE` | GPL-2.0 全文 —— 覆盖整个项目 |
| `LICENSE-GPL-2.0` | GPL-2.0 全文（与 `LICENSE` 相同，保留旧文件名以兼容已有引用） |
| `engine/LICENSE` | 上游 Tyranor-Next 仓库根目录 `LICENSE` 原文（GPL-2.0，与上面两份逐字节相同） |

三份文件的 SHA-256 均为 `A00CEE1A368AC1E3EC40439BE4ADC4DEB66295D2622D8582EF9E6399574C25D3`。

---

## 上游来源

- 仓库：https://github.com/SIRENA-Core/Tyranor-Next
- 移植时的版本：`beta-1.75`（tag）
- 移植范围：整个 `engine/` 模块（123 个 Kotlin + 376 个 Java + 22 个 C++ + 29 个 .so）
- 上游许可：GPL-2.0（见 `engine/LICENSE`）

### 对上游的修改

移植过程中对 `engine/` 做了这些改动（第 1–4 条在 `engine/build.gradle` 有注释）：

1. `compileSdk 36` → `37`（对齐本项目的 app 模块，避免 AAR metadata 冲突）
2. 删除了挂在 `preBuild` 上的 `verifyGraphicsResources` 依赖
   - 上游用它做防篡改：对 `patches/*.json` 声明的每个文件算 SHA-256
   - 对下游开发者是纯阻碍（改一个字节就构建失败）
3. 删除了挂在 `check` 上的 3 个 Node.js harness 依赖
   - 测的是上游自己的 Web 兼容层（RPG Maker MV/MZ 的 JS 桥）
   - 与本项目的用法无关
4. 删除了 `engine/src/main/jniLibs/arm64-v8a/libandroidx.graphics.path.so`
   - 与 `androidx.graphics:graphics-path:1.1.0` 自带的同名库冲突
   - 内容相同，保留 AAR 里那份即可
5. 新增 `engine/LICENSE`
   - 内容为上游仓库根目录 `LICENSE`（tag `beta-1.75`）原文，未做任何修改
   - 上游的 `engine/` 子目录本身没有许可文件，补上是为了让模块单独拿出去时也带着许可

**没有修改任何引擎逻辑代码。** 所有 `.kt` / `.java` / `.cpp` 都是上游原样。

## Winlator PC 兼容层（`winlator/`）

从 1.7.4 起，本项目内置 Winlator，用来运行 Windows（PC）游戏。

- 上游仓库：https://github.com/brunodev85/winlator-app
- 移植时的提交：`ecd5ab2980de79eb955621cef26a3b4672013875`
- 上游许可：**LGPL-2.1**。本项目依 LGPL-2.1 第 3 条，把本副本改按 **GPL-2.0** 授权（对本副本不可撤回），与项目其余部分许可统一。模块内带有独立许可的第三方代码与预编译库仍保留各自许可（见 `THIRD_PARTY_LICENSES.md` 2.9 节）。
- 本项目对上游的全部修改逐条列在 `winlator/WINLATOR_CHANGES.md`。
- Winlator 运行在独立的 `:winlator` 进程里。

### APK 里有什么、单独下载的是什么

- **APK 内**：`winlator/` 模块的 Java 代码、资源（res）、由 C/C++ 源码（cpp）编译出的原生库，以及上游自带的预编译原生库（jniLibs）。
- **不在 APK 内**：Winlator 的运行资源（上游放在 `assets/` 里，包括 rootfs 等）。这部分作为「PC 运行包」，在用户第一次玩 PC 游戏时从本项目 GitHub 预发布版 `pc-runtime-1` 单独下载（60 个文件，共 120,698,592 字节），下载后逐个校验 SHA-256。
- 运行包内原本写死的路径 `/data/data/com.winlator/files/rootfs` 被替换为等长的 `/data/data/com.galstruo.app/files/rt`，安装时再创建符号链接 `rt -> rootfs`，让替换后的路径指向同一目录。除此之外运行包内容未做修改。

### 许可义务

Winlator 本身已按 GPL-2.0 授权，适用 GPL-2.0 的源码提供义务：本项目全部源码（包括 `winlator/` 及其修改）公开。模块内仍为 LGPL 的第三方库（如 GLib、PulseAudio、FluidSynth）要求用户能够修改库并重新链接；任何人都可以自行修改并重新构建整个 APK，因此同样满足。

---

## app 层新增的代码（GalAether 原创，GPL-2.0）

为了把引擎接进来，在本项目里新写了这些文件：

| 文件 | 作用 |
|---|---|
| `app/.../engine/EngineLauncherLite.kt` | 逐引擎的 Intent 组装（从上游 `EngineLauncher.buildIntent` 提取，去掉了 Room/DataStore 依赖） |
| `app/.../engine/EngineDispatcher.kt` | 扫描结果 → 启动的分发层（含 PC 游戏经 Winlator 启动的路径：检查运行包 → 准备容器 → 启动） |
| `app/.../engine/GameScanner.kt` | 引擎识别（精简版，覆盖 12 个主流引擎） |
| `app/.../engine/EngineType.kt` | 引擎枚举（从上游 app 层复制） |
| `app/.../engine/plugin/EnginePluginBootstrap.kt` | nativeplugins 首次安装（从上游 app 层移植） |
| `app/.../data/network/PcRuntimePack.kt` | PC 运行包的下载、SHA-256 校验与就绪标记 |
| `app/.../data/network/PcPackService.kt` | PC 运行包下载的前台服务（通知栏显示进度与结果） |
| `app/.../ui/components/PcPackUi.kt` | PC 运行包下载对话框与设置页「PC 运行包」入口 |

---

## 用户需要知道的三件事

1. **可以自由使用、修改、再分发** —— GPL-2.0 授予这些权利
2. **再分发时必须提供源码** —— 包括你对本项目的修改
3. **不能闭源分发** —— 这是 GPL 与 MIT 最大的区别

个人自用（自己编译自己装）不受任何限制 —— GPL 的源码义务只在**分发**时触发。

---

## 历史记录：早期的 MIT 许可

1.7.4 之前，根目录 `LICENSE` 是下面这份 MIT 原文，名义上只覆盖 `app/` 原创代码。
自 1.7.4 起作者已将其替换为 GPL-2.0，此处仅存档，**不再作为本项目任何部分的现行许可**。
已经按 MIT 拿到旧版本代码的人，对那份旧代码享有的权利不受影响。

```
MIT License

Copyright (c) 2026 NZNMC

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
