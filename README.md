# GalAether

安卓 Galgame 资源商店 App(个人自用项目 vibe coding！！！)。

> 新版本通过 [Releases](../../releases) 发布(含 APK),应用内「检查更新」即从此处获取。

## 功能

- 游戏信息浏览:搜索、分类浏览(按发行月份)、首页今日推荐/热门经典/最新发行
- 多版本下载:安卓直装(APK)/ KRKR / ONS / PC,断点续传、前台服务、下载管理(重试/删除)
- 智能归档:APK 一键安装;KRKR/ONS 压缩包自动解压到模拟器目录;其他存到下载目录
- 网盘资源:显示百度网盘/夸克等链接,一键复制或唤起网盘 App
- Galgame 模拟器:设置页在线下载安装 KRKR2、ONS、Tyranor
- 应用内检查更新(GitHub Releases + 国内镜像回退)、首次启动新手引导
- 收藏(分组+备注)、浏览历史、搜索历史(全部本地保存)
- 数据备份:导出/导入 JSON 备份文件
- 云同步(可选):GitHub 设备码登录自动备份到私有 Gist / 自备 WebDAV 网盘,新设备一键恢复
- Material You 风格:动态取色、深色模式、自定义主题色、HarmonyOS Sans 字体;NSFW 内容开关(默认关闭)
- 不注册账号、不收集个人信息、无广告

## 数据来源

| 数据 | 来源 | 方式 |
|---|---|---|
| 游戏信息(名称/封面/简介/标签) | 月幕Galgame | 官方 API(OAuth2 公开凭据) |
| 直链下载 | 真红小站 shinnku.com | 网页解析,免登录 |
| 网盘资源链接 | 鲲galgame kungal.com | 网页解析,链接复制/唤起 |

## 技术栈

- Kotlin + Jetpack Compose + Material 3(minSdk 26,compileSdk 34)
- 网络:OkHttp(下载支持 HTTP Range 断点续传)
- 本地存储:DataStore(设置)+ JSON 文件(下载记录/收藏/历史)
- 图片:Coil

## 构建

```bash
gradlew assembleDebug
```

输出 `app/build/outputs/apk/debug/app-debug.apk`。

## 许可

**GNU General Public License v2.0** · Copyright (c) 2026 NZNMC

本应用整体采用 [GPL-2.0](LICENSE-GPL-2.0) 开源。

### 为什么是 GPL-2.0 而不是 MIT

本应用移植了 [Tyranor-Next](https://github.com/SIRENA-Core/Tyranor-Next)（tag `beta-1.75`）的引擎模块，
该模块是 GPL-2.0。GPL 的传染性要求：凡是把 GPL 代码编译进同一程序的，
整个程序都必须以 GPL 发布。因此本应用**不能**声明为 MIT。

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
| [第三方开源许可](docs/legal/THIRD_PARTY_LICENSES.md) | 全部依赖与原生库 |
| [开源说明](docs/legal/OPEN_SOURCE.md) | GPL-2.0 权利与义务 |

这些文档同时打包进 APK（`assets/legal/`），可在应用内
**设置 → 法律与许可** 阅读。

## 声明

本项目为个人学习自用，不用于任何商业目的。

**应用本身不存储、不提供、不分发任何游戏资源文件**，也不含任何游戏本体、
破解补丁或汉化补丁。应用内展示的下载链接均为联网时实时检索自第三方公开站点的结果，
相关资源版权归原作者/原版权方所有。

请在下载后 24 小时内删除，支持正版，并通过官方渠道购买。
使用本应用产生的任何后果由使用者自行承担。

详见 [免责声明](docs/legal/DISCLAIMER.md) 与 [权利人投诉指引](docs/legal/DMCA.md)。