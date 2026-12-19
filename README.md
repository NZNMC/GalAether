<p align="center">
  <img src="docs/images/galaether.svg" alt="GalAether · Android 视觉小说游戏库" width="100%">
</p>

<h1 align="center">GalAether</h1>
<p align="center"><strong>在 Android 上找游戏、整理收藏，接着上次的故事玩。</strong></p>
<p align="center">
  <a href="https://github.com/NZNMC/GalAether/releases/latest"><img alt="最新正式版本" src="https://img.shields.io/github/v/release/NZNMC/GalAether?label=Release&amp;color=6554C0&amp;style=flat-square"></a>
  <a href="https://github.com/NZNMC/GalAether/releases"><img alt="GitHub Releases 累计下载量" src="https://img.shields.io/github/downloads/NZNMC/GalAether/total?label=Downloads&amp;color=286C73&amp;style=flat-square"></a>
  <img alt="Android 8.0 及以上" src="https://img.shields.io/badge/Android-8.0%2B-26825C?style=flat-square">
  <img alt="arm64-v8a" src="https://img.shields.io/badge/ABI-arm64--v8a-4858A4?style=flat-square">
  <a href="LICENSE-GPL-2.0"><img alt="GPL 2.0" src="https://img.shields.io/badge/License-GPL--2.0-80558C?style=flat-square"></a>
</p>
<p align="center">
  <a href="https://github.com/NZNMC/GalAether/releases/latest"><strong>下载最新版</strong></a>　·　
  <a href="docs/GUIDE.md">使用指南</a>　·　
  <a href="CHANGELOG.md">更新日志</a>　·　
  <a href="https://github.com/NZNMC/GalAether/issues/new/choose">反馈问题</a>　·　
  <a href="CONTRIBUTING.md">参与开发</a>
</p>

## 第一次使用

1. 在 [最新版本](https://github.com/NZNMC/GalAether/releases/latest) 的 **Assets** 里下载以 `.apk` 结尾的文件。需要 Android 8.0 或更高版本和 64 位 ARM 设备。
2. 打开「游戏库」，点文件夹图标，选择已解压的本地游戏目录。
3. 点击播放。应用优先识别支持的安卓引擎，首次使用电脑模式会提示下载额外的运行包。

> GalAether 是免费的非商业项目。应用不附带游戏，请使用自己有权使用的文件。游戏资料来自[月幕 Galgame](https://www.ymgal.games/)等第三方来源。[查看免责声明](docs/legal/DISCLAIMER.md)

## 界面预览

<table>
  <tr>
    <td width="25%"><img src="docs/images/library.png" alt="深色游戏库和单行游戏列表" width="100%"></td>
    <td width="25%"><img src="docs/images/journal.png" alt="回坑手账中的存档、剧情和分支记录" width="100%"></td>
    <td width="25%"><img src="docs/images/pc-launcher.png" alt="从子文件夹选择游戏启动程序" width="100%"></td>
    <td width="25%"><img src="docs/images/appearance.png" alt="按页面调整组件大小" width="100%"></td>
  </tr>
  <tr>
    <td align="center">游戏库</td><td align="center">回坑手账</td><td align="center">选择启动程序</td><td align="center">大小预览</td>
  </tr>
</table>

截图使用模拟器和示例数据。手账记录剧情和存档编号，实际存档仍在游戏里完成。

## 可以做什么

| 想做的事 | 从这里开始 |
| --- | --- |
| 看最近移植到安卓的作品 | 「发现」里的安卓游戏和移植资讯，也能浏览发售日历和会社 |
| 只记得游戏的别名 | 点「发现」右上角的搜索图标，尝试简称、原名或会社名 |
| 继续上次的路线 | 在「游戏库」打开回坑手账，记下存档编号、分支和下次行动 |
| 运行本地游戏 | 支持多种原生引擎。电脑模式集成 Winlator，可指定启动程序、选择图形模式和使用手柄 |
| 管理下载 | 查看进度、暂停、重试和归档。来源支持续传且链接有效时可以接着下载 |
| 调整阅读体验 | 选择主题色、深浅模式、普通或液态玻璃底栏，分别调整页面和组件大小 |
| 换手机 | 导出和导入 JSON 备份，或自行配置 GitHub 私有 Gist、WebDAV 同步 |

**常见问题**　[选错 EXE](docs/GUIDE.md#exe) · [电脑模式黑屏](docs/GUIDE.md#black-screen) · [下载中断](docs/GUIDE.md#downloads) · [更新与备份](docs/GUIDE.md#backup)

<details>
<summary><strong>功能边界和账号说明</strong></summary>

应用不托管游戏文件。资源链接来自第三方公开页面，客户端在用户设备上发起查询和下载。需要登录的服务由用户使用自己的账号登录，应用不代充，也不绕过验证码、会员限制或技术保护措施。第三方服务的可用性、访问条件和内容由相应服务方决定。

</details>

## 数据来源与致谢

本应用站在下面这些第三方服务的肩上。**所有元数据与链接的著作权/权利归各来源方
与原始权利人所有**，本应用仅做展示与跳转。

| 数据 | 来源 | 方式 |
|---|---|---|
| 游戏信息(名称/封面/简介/标签) | [月幕 Galgame](https://www.ymgal.games/)（`ymgal.games`） | 官方开放 API（OAuth2 Client Credentials，使用官方**公开**凭据） |
| 补充元数据(标签/分级/会社) | [NextMoe](https://nextmoe.dev/)（`api.nextmoe.dev`） | 官方开放 API v2 |
| 直链资源**链接** | [真红小站](https://www.shinnku.com/)（`shinnku.com`） | 解析公开搜索页 |
| 网盘资源**链接** | [鲲galgame](https://www.kungal.com/)（`kungal.com`） | 解析公开页面 |
| 多站资源**链接** | SearchGal 聚合接口 | 公开接口 |
| 安卓版发行记录 | [VNDB](https://vndb.org/) | 公开发行数据与作品链接 |

### 关于月幕 Galgame

**游戏元数据由「月幕 Galgame」（https://www.ymgal.games/）提供。**

本应用使用其开放 API 的公共凭据（`client_id: ymgal`），严格遵循
[开发者文档](https://www.ymgal.games/developer) 的以下要求：

1. **仅用于非商业用途** —— 本应用无任何变现，这是硬约束（见下方「不变现承诺」）。
2. **避免并发/循环调用** —— 元数据请求经统一节流并做本地缓存。
3. **在项目说明区域声明来源** —— 即本小节。

月幕与本应用**不存在合作关系**，也未对本应用作出任何认可或背书。

### 关于其他来源

真红小站、鲲galgame、SearchGal 与本应用亦无隶属、合作或授权关系。
下载由用户发起，文件保存在用户设备上。项目不提供游戏文件镜像。

## 不变现承诺

为了让上面的"非商业用途"成为可核查的事实而不是一句话，本项目承诺：

- 不加入广告 SDK（含激励视频、开屏、Banner）
- 不加入内购、订阅、打赏、赞助入口
- 不接受与资源分发相关的商业赞助
- 不设置任何收款渠道（含收款码、赞赏链接、捐赠按钮）

**如果将来出现任何形式的变现，必须先停止使用月幕公共凭据**，
改为申请专属凭据并重新评估全部法律风险。

## 本地构建

使用 JDK 17、Android SDK 37.1、NDK 28.0.13004108 和 CMake 3.22.1。在项目根目录运行以下命令，Windows 下将 `./gradlew` 换成 `.\gradlew.bat`。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :winlator:testDebugUnitTest
```

调试包在 `app/build/outputs/apk/debug/app-debug.apk`。自行构建的安装包签名可能与 Releases 不同，安装前请备份数据。

| 目录 | 内容 |
| --- | --- |
| [app](app/) | Kotlin、Jetpack Compose、Material 3、游戏库和下载 |
| [engine](engine/) | 安卓游戏引擎与运行时 |
| [winlator](winlator/) | PC 运行环境及[本项目的修改记录](winlator/WINLATOR_CHANGES.md) |
| [archive7z](archive7z/) | 本地压缩包处理 |

## 参与项目

欢迎提交可复现的问题、界面建议和代码改进。请先看[贡献指南](CONTRIBUTING.md)和[社区约定](CODE_OF_CONDUCT.md)。涉及账号、隐私或安全的问题请按[安全报告说明](SECURITY.md)私下联系。

## 许可

**GNU General Public License v2.0** · Copyright (c) 2026 NZNMC

本应用整体采用 [GPL-2.0](LICENSE-GPL-2.0) 开源。

### 为什么是 GPL-2.0

本应用移植了 [Tyranor-Next](https://github.com/SIRENA-Core/Tyranor-Next)（tag `beta-1.75`）的引擎模块，
该模块是 GPL-2.0。GPL 的传染性要求：凡是把 GPL 代码编译进同一程序的，
整个程序都必须以 GPL 发布。
项目早期 `app/` 原创代码曾使用 MIT，自 1.7.4 起作者已将其统一为 GPL-2.0（MIT 原文仅存档于 [NOTICE.md](NOTICE.md)）。

### 你可以做什么

- 自由使用、学习、修改、再分发
- 再分发时必须：同样采用 GPL-2.0、提供完整源码、保留版权声明

### 第三方组件

完整清单（192 个依赖构件 + 原生库 + 字体，逐个核对许可类型）见
[docs/legal/THIRD_PARTY_LICENSES.md](docs/legal/THIRD_PARTY_LICENSES.md)。

其中需要特别注意的：

| 组件 | 许可 |
|---|---|
| Tyranor-Next（引擎模块） | **GPL-2.0**（传染性） |
| xsystem4 / libsys4 | **GPL-2.0** |
| libsndfile / FFmpeg | LGPL-2.1-or-later |
| junrar | UnRar License（非 OSI，仅用于 RAR4 解压） |
| HarmonyOS Sans SC 字体 | HarmonyOS Sans Fonts License |

## 法律文档

| 文档 | 内容 |
|---|---|
| [免责声明](docs/legal/DISCLAIMER.md) | 应用性质、数据来源、用户责任 |
| [用户协议](docs/legal/TERMS.md) | 服务范围、禁止行为、知识产权 |
| [隐私政策](docs/legal/PRIVACY.md) | 本地数据 / 外部请求 / 权限清单 |
| [权利人投诉指引](docs/legal/DMCA.md) | 投诉渠道、所需材料、处理时限、反通知 |
| [第三方开源许可](docs/legal/THIRD_PARTY_LICENSES.md) | 全部依赖与原生库 |
| [开源说明](docs/legal/OPEN_SOURCE.md) | GPL-2.0 权利与义务 |

这些文档同时打包进 APK（`assets/legal/`），可在应用内
**设置 → 法律与许可** 阅读。首次启动时会展示其中四份并
**要求滑到末尾后确认同意**，同意记录（时间戳 + 版本号）只存本机，
不随备份或云同步迁移。

## 如果你是权利人

**投诉邮箱：3835738392@qq.com**（标题请以 `【侵权投诉】` 开头）

本应用不存储、不分发任何游戏文件。如果你认为应用内的某项展示
（元数据字段、封面图、或某条第三方链接的展示）侵犯了你的权益：

1. 请按 [权利人投诉指引](docs/legal/DMCA.md) 第二节准备材料；
2. 发送到上面的邮箱；
3. 承诺 **7 个工作日内**首次答复。

涉及单条第三方链接的投诉，应用侧的可行处理方式是**通过发布新版本移除该条展示**
（该链接在应用内不再可见、不可解析）。本应用是纯客户端工具，资源链接由客户端
实时查询第三方站点，**不存在一个可以即时下架的服务端开关** —— 处理随版本发布生效。
网盘上的文件本身开发者无权删除，需由网盘服务商处理。

## 声明

本项目为个人学习自用，**不用于任何商业目的，无广告、无内购、无收款渠道**。

**应用本身不存储、不提供、不分发任何游戏文件**，也不含任何游戏本体、
破解补丁或汉化补丁。应用内展示的下载链接均为联网时实时检索自第三方公开站点的结果，
相关资源版权归原作者/原版权方所有。

使用本应用产生的任何后果由使用者自行承担。详见
[免责声明](docs/legal/DISCLAIMER.md) 与 [权利人投诉指引](docs/legal/DMCA.md)。

---

### 关于「24 小时内删除」

上面那句「请在下载后 24 小时内删除」是本领域常见的表述，但**它没有
中国法律上的依据**。私有复制是否构成合理使用，要看《著作权法》
第二十四条列举的具体情形，不存在"24 小时"这一条。

保留这句话的原因是它至少表达了"不应长期持有"的立场，但**不要把它
当成免责依据**。真正降低风险的是上文那些结构性事实：不托管文件、
不变现、不绕过技术措施、有可用的通知—删除机制。
