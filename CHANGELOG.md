# 更新日志

[下载最新正式版](https://github.com/NZNMC/GalAether/releases/latest) · [全部版本](https://github.com/NZNMC/GalAether/releases)

## [2.0](https://github.com/NZNMC/GalAether/releases/tag/v2.0)

从 1.8.1 或 2.0 Beta 升级，请下载 **GalAether-2.0.apk** 覆盖安装。建议提前备份重要存档。支持 Android 8.0 及以上的 ARM64 设备。

### 打开游戏

- 在游戏库点唱片图标，或在下载页点「ZIP 卡带」。RPG Maker MV/MZ、Tyrano、VN 和 HTML5 可以从兼容的 ZIP 直接读取资源。其他受支持的引擎首次需要展开选中的目录。
- 同一个包里有多款游戏时可单独选择。临时资源补丁与原版各自保存进度，重新选择相同补丁即可继续。
- 游戏医生可以查找多层目录里的 EXE 和 XP3。电脑模式支持手动检测黑屏、重绘画面和试用图形方案。检测到暗场不会自动关掉游戏。

### 游玩与翻译

- 支持的 RPG Maker MV/MZ 游戏可从游戏库尝试读取最近存档。
- 新增免费离线日译中，不需要 API 密钥。翻译默认关闭，进入游戏后点小钟，选择「嵌字翻译 → 免费离线」。保留本机、在线和看图翻译。
- 支持按游戏修订译文和角色名。可选的在线服务需自行配置，可能收费。

### 下载与存档

- 改进资源搜索和分卷识别，下载完成后可自动解压并关联游戏库。运行游戏仍需手动确认。
- 支持为单款游戏开启 WebDAV 存档自动接力。两端都有改动时保留本机进度，并将云端版本存入时光机。

首次升级可能需要重新确认隐私说明。游戏和补丁请使用可信来源。ZIP 卡带需要可随机读取的未加密普通 ZIP，分卷或加密包请先解压。实际兼容性取决于游戏、插件及设备。

[游戏空间与翻译指南](https://github.com/NZNMC/GalAether/blob/v2.0/docs/GAME_SPACE.md) · [反馈问题](https://github.com/NZNMC/GalAether/issues/new/choose)

## [1.8.1](https://github.com/NZNMC/GalAether/releases/tag/v1.8.1)

### 游戏内操作

- 安卓引擎里点右侧小钟，选择「退出游戏」。退出前请先在游戏中存档，收起工具后仍可点小钟重新打开。
- 新增嵌字翻译，适用于 RPG Maker MV/MZ、Tyrano 的标准对白和部分文字选项。支持本机词典、系统日中翻译及自选在线服务。PC 模式和吉里吉里可使用看图翻译。
- 新增游戏空间、存档快照、分支记录、文件检查和存档接力。快照仅备份已识别的存档文件，无法恢复未存档的剧情。

### 启动与更新

- 改进电脑模式启动和 EXE 选择，吉里吉里支持手动指定 XP3。遇到启动问题可到游戏库试用「兼容性助手」。
- 完成引导后，每次启动自动检查新版本。可选「稍后」或「跳过此版本」，确认后才下载。隐私说明已更新，首次打开需要重新确认。
- 调整首页配色和游戏库运行设置，改进资源搜索及下载恢复。

### 使用提示

请下载 **GalAether-1.8.1.apk**，支持 Android 8.0 及以上的 ARM64 设备。从 1.8 升级可直接覆盖安装，建议先另存重要存档。系统翻译取决于设备是否提供模型。在线翻译需自己配置服务，可能收费。游戏兼容性和存档位置因作品而异。

[游戏空间与翻译说明](https://github.com/NZNMC/GalAether/blob/v1.8.1/docs/GAME_SPACE.md) · [Windows 存档接力工具](https://github.com/NZNMC/GalAether/blob/v1.8.1/tools/GalAetherRelay.pyw) · [词典示例](https://github.com/NZNMC/GalAether/blob/v1.8.1/docs/GalAether-嵌字词典示例.json)

## [1.8](https://github.com/NZNMC/GalAether/releases/tag/v1.8)

### 游戏库与游玩

- 新增回坑手账，记录路线、存档编号、上次剧情和下次要做的事。
- 可以为每款游戏指定 Windows 启动程序，支持进入子目录和恢复自动选择。自动选择优先匹配游戏名与配套文件，跳过常见卸载器、工具和引擎宿主。
- 电脑模式右下角新增控制菜单入口，支持手柄阅读操作、切换画面模式和按游戏保存图形设置。
- 调整 VirGL、Gladio 和窗口刷新，修复部分画面没有更新的问题。补充 RealLive 和 Siglus 游戏识别。

### 发现与下载

- 新增安卓游戏和移植资讯入口，优化发售日历、分类浏览、别名检索和资源匹配。
- 后台下载支持断网等待、断点续传和待下载任务恢复。应用更新与 PC 运行包增加加速线路及回退。

### 界面与操作

- 调整首页、发现、游戏库、设置和横屏布局，游戏库默认使用单行列表。
- 普通悬浮底栏和发现页支持按住滑动。优化液态玻璃、主题取色和动画，页面与组件大小支持图形预览。

### 使用提示

PC 游戏的兼容性取决于作品、素材完整性和设备。遇到黑屏请先确认 EXE，再尝试右下角菜单里的图形模式。[查看排查步骤](https://github.com/NZNMC/GalAether/blob/v1.8/docs/GUIDE.md#black-screen)

## 历史版本

- [1.7.7](https://github.com/NZNMC/GalAether/releases/tag/v1.7.7)
- [1.7.5](https://github.com/NZNMC/GalAether/releases/tag/v1.7.5)
- [1.7.4](https://github.com/NZNMC/GalAether/releases/tag/v1.7.4) · 引入 Winlator 和 PC 游戏支持
