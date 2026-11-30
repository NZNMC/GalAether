# GalAether 的许可构成

## 结论先行

**本项目从引入 Tyranor 引擎（`:engine` 模块）那一刻起，整体必须以 GPL-2.0 分发。**

原来的 MIT 许可不再覆盖本项目。

---

## 为什么

| 组件 | 原许可 |
|---|---|
| GalAether 自身代码（`app/`） | MIT |
| Tyranor-Next 引擎（`engine/`） | **GPL-2.0** |

两者被编译进**同一个 APK**、运行在**同一个进程组**里，通过直接函数调用交互（不是通过进程边界或网络协议）。这在法律上构成 GPL 意义上的「组合作品」（combined work）。

GPL-2.0 第 2b 条要求：分发基于 GPL 程序的作品时，整个作品必须按 GPL 授权。

```
MIT 代码 → 放进 GPL 项目   ✅ 允许（MIT 兼容 GPL）
GPL 代码 → 放进 MIT 项目   ❌ 不允许（GPL 的传染性）
```

我们是第二种情况。这不是「小心一点就行」，是许可的硬性条件。

---

## 文件对应

| 文件 | 内容 |
|---|---|
| `LICENSE` | MIT 原文 —— **只对 `app/` 目录下的 GalAether 原创代码有效** |
| `LICENSE-GPL-2.0` | GPL-2.0 全文 —— 覆盖整个作品的分发 |
| `engine/LICENSE` | 上游 Tyranor-Next 的 GPL-2.0 原文（随模块一起保留） |

实际分发时**以 GPL-2.0 为准**（更严格的那个约束生效）。
保留 MIT 原文的作用是：如果将来移除 `engine/`，`app/` 部分可以回到 MIT。

---

## 上游来源

- 仓库：https://github.com/SIRENA-Core/Tyranor-Next
- 移植时的版本：`beta-1.75`（tag）
- 移植范围：整个 `engine/` 模块（123 个 Kotlin + 376 个 Java + 22 个 C++ + 29 个 .so）
- 上游许可：GPL-2.0（见 `engine/LICENSE`）

### 对上游的修改

移植过程中对 `engine/` 做了这些改动（全部在 `engine/build.gradle` 有注释）：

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

**没有修改任何引擎逻辑代码。** 所有 `.kt` / `.java` / `.cpp` 都是上游原样。

---

## app 层新增的代码（GalAether 原创，但受 GPL-2.0 约束）

为了把引擎接进来，在本项目里新写了这些文件：

| 文件 | 作用 |
|---|---|
| `app/.../engine/EngineLauncherLite.kt` | 逐引擎的 Intent 组装（从上游 `EngineLauncher.buildIntent` 提取，去掉了 Room/DataStore 依赖） |
| `app/.../engine/EngineDispatcher.kt` | 扫描结果 → 启动的分发层 |
| `app/.../engine/GameScanner.kt` | 引擎识别（精简版，覆盖 12 个主流引擎） |
| `app/.../engine/EngineType.kt` | 引擎枚举（从上游 app 层复制） |
| `app/.../engine/plugin/EnginePluginBootstrap.kt` | nativeplugins 首次安装（从上游 app 层移植） |

这些代码虽然是新写的，但因为与 GPL 代码静态链接成同一作品，**同样受 GPL-2.0 约束**。

---

## 用户需要知道的三件事

1. **可以自由使用、修改、再分发** —— GPL-2.0 授予这些权利
2. **再分发时必须提供源码** —— 包括你对本项目的修改
3. **不能闭源分发** —— 这是 GPL 与 MIT 最大的区别

个人自用（自己编译自己装）不受任何限制 —— GPL 的源码义务只在**分发**时触发。

---

## 如果你需要保持 MIT

唯一合法的路径是**不把 GPL 代码编进同一个 APK**：

- **跳板方案**：GalAether 发一个 Intent 给独立安装的 Tyranor APK。
  两个 APK、两个进程、两个独立作品，GPL 不跨界。
  代价：只能玩已经导入 Tyranor 库的游戏，体验割裂。

没有第三条路。GPL 的传染性在「静态链接 + 同进程」下是确定的。
