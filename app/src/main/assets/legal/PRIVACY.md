# GalAether 隐私政策

> **文档版本**：v1.3
> **生效日期**：2026-12-20
> **适用应用**：GalAether（包名 `com.galstruo.app`）
> **适用版本**：自 2.0 测试版起
> **文档编号**：GAL-LEGAL-03

---

## 零、一句话版本

**开发者不收集你的任何数据。** 应用没有服务器、没有账号体系、不埋点、不采集崩溃日志、不含任何分析 SDK。你的游戏库、进度、评分、备注、收藏、浏览历史、设置全部只存在你自己的手机里。唯一的出网行为是：向第三方站点请求公开数据、以及**你自己主动开启**的云同步——而云同步写进的是**你自己的** GitHub Gist 或 WebDAV。

下文是把这句话逐条落实到代码层面的说明。

---

## 一、开发者不收集什么（明确否定）

以下项目**全部不存在**。这不是"我们尽量不收集"，而是代码里根本没有：

| 项目 | 状态 | 依据 |
|---|---|---|
| 用户账号 | ❌ 不存在 | 应用无注册、无登录服务，无自建后端 |
| 设备标识符（IMEI / Android ID / OAID / IDFA） | ❌ 不采集 | 代码中无相关 API 调用 |
| 位置信息 | ❌ 不采集 | 清单中无定位权限，代码中无定位 API |
| 通讯录 / 短信 / 通话记录 | ❌ 不采集 | 无对应权限，无对应 API |
| 相册 / 摄像头 / 麦克风 | ❌ 不采集 | 无对应权限 |
| 埋点与行为分析 | ❌ 不存在 | 依赖树中无任何分析 SDK（见第八节核查方法） |
| 崩溃上报 | ❌ 不存在 | 无 Crashlytics / Sentry / Bugly / ACRA 等 |
| 广告 SDK | ❌ 不存在 | 依赖树中无广告库 |
| 开发者服务器 | ❌ 不存在 | 项目无服务端，无开发者运营的任何接口 |

**核查方法**：在项目根目录执行第八节的命令，可自行验证依赖树与权限清单，结论完全可复现。

---

## 二、只存本地的数据

以下数据写入应用私有目录（`/data/data/com.galstruo.app/`），**不上传，不出设备**。

### 2.1 游戏库与游玩记录

存储文件：`filesDir/library.json`（由 `LibraryStore` 通过 `JsonStore` 原子写入）

每条记录包含：

| 字段 | 内容 | 说明 |
|---|---|---|
| `gid` | 月幕作品编号 | 用于关联元数据 |
| `name` / `coverUrl` / `releaseDate` / `orgName` | 作品名、封面地址、发售日、会社 | 来自第三方公开接口 |
| `status` | 游玩状态（未开始/在玩/搁置/已通关/弃坑） | 0–4 整型 |
| `lastPlayedAt` / `finishedAt` | 最近开始时间 / 首次通关时间 | 毫秒时间戳 |
| `playtimeMinutes` / `timerStartedAt` | 累计游玩分钟数 / 计时器起点 | 本地计时 |
| `rating` | 个人评分 1–10（0 = 未评分） | |
| `note` | 一句话备注（最长 500 字） | **你写的私人内容** |
| `route` | 当前路线（如「Aoi 线」，最长 60 字） | |
| `userTags` / `removedTags` | 你手动加/删的内容标签 | |
| `localPath` / `localEngine` | 本地游戏目录路径与引擎类型 | 见 2.7 |

### 2.2 其他本地记录

| 文件 | 内容 | 代码位置 |
|---|---|---|
| `filesDir/favorites.json` | 收藏夹（gid、作品名、封面、分组、备注） | `FavoriteStore` |
| `filesDir/history.json` | 浏览历史（最近 50 条，gid + 浏览时间） | `HistoryStore` |
| `filesDir/search_history.json` | 搜索关键词历史 | `SearchHistoryStore` |
| `filesDir/download_records.json` | 下载记录（直链、文件名、大小、状态、来源游戏） | `DownloadManager` |
| `filesDir/attachments.json` | 附属资源记录 | `AttachmentStore` |
| `filesDir/series_manual.json` | 手动建立的系列分组 | `SeriesStore` |
| `filesDir/veto.json` | 一票否决标签（你明确不想看到的标签） | `VetoStore` |
| `filesDir/ymgal_cache/` | 月幕元数据缓存（可随时重新拉取） | `YmgalCache` |

### 2.3 设置

存储位置：DataStore `sharedpref/settings.preferences_pb`（由 `SettingsStore` 管理）

包含的项目（全部为应用偏好，与身份无关）：

- 外观：主题模式（跟随系统/浅色/深色）、动态取色开关、自定义主色色相、字体大小、列表形态、动画开关
- 内容：是否显示限制级内容（默认 **关闭**）、剧透闸门等级、内容雷达标签开关、否决标签开关、低健康度隐藏、模拟器提示、是否显示日文原名
- 首页区块开关：今日推荐 / 热门经典 / 猜你喜欢 / 最新发行 / 最近浏览 / 继续游玩
- 布局：平板模式、平板双栏、液态玻璃效果
- 网络：**代理开关与代理地址/端口**（见 2.5）
- 路径：自选下载目录的 SAF URI、新手引导完成标记、已跳过的更新版本号
- 外部服务：自建网盘解析服务地址、NextMoe 应用密钥（`nmk_` 开头，你自己申请的）

### 2.4 鲲galgame 登录信息

存储位置：DataStore `sharedpref/kungal_user.preferences_pb`（由 `KungalUserStore` 管理）

| 字段 | 内容 |
|---|---|
| `uid` | 你的鲲galgame 用户 id |
| `name` | 昵称 |
| `avatar` | 头像地址 |

> **诚实说明**：这三项以**明文**存放在 DataStore 中（DataStore 本身不做加密，仅受 Android 应用沙箱保护）。它不含密码、不含会话令牌——实际的登录会话在 WebView 的 CookieManager 里，由系统管理。

### 2.5 代理配置

若你启用代理，`proxyHost` / `proxyPort` / `proxyEnabled` 存在 DataStore 明文。这是你自己填的服务器地址，不是开发者收集的信息。所有网络客户端（`NetConfig.apply`）在发请求时使用该代理。

### 2.6 云同步凭据

存储位置：DataStore `sharedpref/settings.preferences_pb`

| 字段 | 内容 | 存储方式 |
|---|---|---|
| `github_token` | GitHub OAuth 访问令牌 | **DataStore 明文**（受应用沙箱保护） |
| `github_user` / `github_avatar` / `github_client_id` / `gist_id` | GitHub 用户名、头像地址、OAuth App Client ID、Gist 编号 | DataStore 明文 |
| `webdav_url` / `webdav_user` / `webdav_password` | WebDAV 地址、账号、密码 | **DataStore 明文** |
| `last_sync_at` | 上次同步时间戳 | 数值 |

> **诚实说明**：GitHub 令牌与 WebDAV 密码**没有**做 Keystore 加密，存于 DataStore。它们被以下机制保护：
> 1. Android 应用沙箱（其他应用无法读取 `/data/data/com.galstruo.app/`）
> 2. 系统备份规则明确排除（见第六节），不会随系统云备份离开设备
> 3. 卸载应用即彻底删除
>
> 但**已 root 的设备上，这些值可被读取**。如果你对此有顾虑，请不要使用云同步功能。
>
> 该设计的取舍是：云同步是可选功能，凭据只在开启时才存在；而网盘 Cookie（见 2.8）是高频后台使用，所以那一类做了加密。

### 2.7 本地游戏目录路径

`localPath` 记录你手机上 galgame 的绝对路径（例如 `/storage/emulated/0/Games/xxx`）。这个路径写进 `library.json`，仅用于启动游戏时定位目录。它**不会**上传——除非你开启云同步（见第四节，路径本身不进备份白名单）。

### 2.8 网盘登录凭据（加密存储）

这是本应用唯一做加密存储的凭据类别。代码位置：`NetdiskCookieVault`、`GuangyaTokenVault`。

**加密方案**（对照 `NetdiskCookieVault.kt` 实现）：

| 环节 | 实现 |
|---|---|
| 存储位置 | SharedPreferences `netdisk_cookies`（应用私有） |
| 密钥生成 | Android Keystore 生成 AES-256 密钥，别名 `galstruo_netdisk_cookie_key` |
| 密钥保护 | 密钥本身**永不离开 Keystore**（存放于 TEE / StrongBox，应用自身也读不出原始字节） |
| 加密算法 | `AES/GCM/NoPadding`，128 位认证标签 |
| IV 处理 | 每次加密使用随机 IV；IV 长度写入密文首字节，不依赖 provider 默认值 |
| 密文格式 | `Base64([1字节 IV 长度][IV][密文+认证标签])` |
| 用户认证 | 不要求（`setUserAuthenticationRequired(false)`）——网盘解析是后台行为，要求指纹会导致每次下载都要验证 |

**存的是什么**：

| 网盘 | 存的内容 | 键名 |
|---|---|---|
| 夸克 | 登录 Cookie | `qk` |
| UC | 登录 Cookie | `uc` |
| 百度 | 登录 Cookie | `bd` |
| 天翼 | 登录 Cookie | `p189` |
| 迅雷 | 登录 Cookie | `xl` |
| 光鸭 | access_token（从网页 localStorage 读取） | `gyp_token` |

**关键行为**：

- 解密失败时**保留密文、不删除**。原因：解密失败最常见的原因是 Keystore 暂时不可用（设备首次解锁前、系统升级中），而非密文损坏。此时删除等于让用户重新登录。
- 真正的删除只在你主动「退出登录」时发生。
- 阿里云盘 / 蓝奏云 / 123云盘为**匿名解析**，不需要登录，因此不存任何凭据。

### 2.9 日志

`AppLog` 把警告与错误写入 **Android logcat**（`Log.w` / `Log.e`，TAG = `GalAether`）。debug 级别日志只在 debug 构建输出。

- 日志**只留在本机**，不写入文件、不上传。
- 日志可能包含：文件名、错误消息、gid、网盘标识。**不含** Cookie 值、令牌值、密码（这些在异常消息里不出现）。
- 抓取方式：`adb logcat -s GalAether`（用户自行抓取用于报障）。

---

## 三、会发到第三方的数据

以下是应用唯一的出网行为。**每一次都是你使用某个功能时的直接结果，没有后台静默上报。**

### 3.1 月幕 Galgame 元数据查询

| 项目 | 内容 |
|---|---|
| 目标 | `https://www.ymgal.games` |
| 触发 | 浏览首页、搜索、打开详情页、查询会社作品、随机推荐 |
| 发出内容 | 搜索关键词、作品 gid、日期区间、会社 id；OAuth2 客户端凭据（`client_id` / `client_secret`，公开凭据，非你的个人凭据） |
| 收到内容 | 作品元数据（名称、封面、简介、发售日、会社、评分） |
| 对方可见 | 你的 IP 地址、User-Agent（OkHttp 默认）、请求时间 |

月幕的服务条款与隐私政策由月幕团队制定，请参见 `https://www.ymgal.games/developer`。

### 3.2 NextMoe 元数据查询

| 项目 | 内容 |
|---|---|
| 目标 | `https://api.nextmoe.dev/v2` |
| 触发 | 浏览题材频道、会社墙等依赖 NextMoe 数据的界面 |
| 发出内容 | 目录查询参数；若你填写了 `nmk_` 密钥则附带该密钥 |
| 对方可见 | 你的 IP、User-Agent。匿名额度按 **IP** 限流（30 次/分、1000 次/日） |

### 3.3 鲲galgame 资源与账号

| 项目 | 内容 |
|---|---|
| 目标 | `https://www.kungal.com`、`https://account.nextmoe.com/api/v1`（OAuth）、`https://image.kungal.iloveren.link`（头像/封面 CDN） |
| 触发 | 打开资源区、登录鲲galgame 账号、加载头像 |
| 发出内容 | 资源页请求；登录时走 OAuth 授权流程；登录后你的**会话 Cookie** 随请求发出 |
| 说明 | 登录在你的设备上的 WebView 内完成，账号密码直接提交给鲲galgame，**不经过开发者** |

### 3.4 真红小站资源直链

| 项目 | 内容 |
|---|---|
| 目标 | `https://www.shinnku.com`、`https://zd.shinnku.top` |
| 触发 | 在资源区拨到「真红小站」来源并搜索 |
| 发出内容 | 搜索关键词（URL 编码） |
| 对方可见 | 你的 IP、浏览器风格 User-Agent |

### 3.5 SearchGal 聚合搜索

| 项目 | 内容 |
|---|---|
| 目标 | `https://netlify.api.searchgal.top`、`https://gal.0721ciallo.top`（备用：`vercel.api.searchgal.top`、`cf.api.searchgal.top`） |
| 触发 | 在详情页点「查找资源」 |
| 发出内容 | 游戏名（multipart 表单字段 `game`） |
| 说明 | 这些是**第三方志愿者部署**的公开实例，服务端会把游戏名转发给它聚合的 27+ 个资源站。对方可见你的 IP。 |

### 3.6 网盘解析

| 项目 | 内容 |
|---|---|
| 目标 | 各网盘官方接口（`pan.quark.cn`/`drive-pc.quark.cn`、`drive.uc.cn`/`drive-pc.uc.cn`、`pan.baidu.com`、`cloud.189.cn`、`api-pan.xunlei.com`、`api.aliyundrive.com`、`lanzou*.com`、`123pan.com` 等、`api.guangyapan.com`） |
| 触发 | 你点击某个网盘资源的「下载」 |
| 发出内容 | 分享链接标识、提取码、你的登录 Cookie / access_token（仅该网盘自己的） |
| 说明 | **直连网盘官方接口，不经过开发者的任何服务器，也不经过第三方解析站** |

### 3.7 自建解析服务（可选）

若你在设置里填了 `netdiskHost`（自己搭建的 `netdisk-fast-download` 服务），解析请求会发到**你自己填的地址**。这是你的服务器，开发者不参与。

> 应用**不再内置任何公共解析实例**作默认兜底（原 `lz.qaiu.top` / `189.qaiu.top` 实测均已失效并被移除）。未填自建地址时，不支持的网盘会让界面走手动模式（复制链接/浏览器打开）。

### 3.7a 多别名搜索（1.6.0 起）

**这是本节最需要你知道的一项**，因为它会增加发往第三方的请求次数。

#### 为什么会有多次请求

galgame 的命名在不同语境下完全不同：

| 类型 | 例子 |
|---|---|
| 日文原名 | `君と彼女と彼女の恋。` |
| 简体中文译名 | `你和她和她的恋爱。` |
| 繁体中文译名 | `你和她和她的戀愛。` |
| 英文名 | `YOU and ME and HER: A Love Story` |
| 罗马字 | `Kimi to Kanojo to Kanojo no Koi` |

而资源站的上传者用哪个名字**完全不确定**。旧版本只试「中文名」和「原名」两个，
这是「很多 galgame 搜不到资源」的直接原因。

#### 现在发什么

点「查找资源」时，应用会按优先级依次尝试最多 **6 个**名字（来自月幕的别名表）：

1. 中文名
2. 日文原名
3. 别名表条目（英文名 / 罗马字 / 其他译名）
4. 去掉副标题的主名

**每个名字**会对三个数据源各发一次请求（真红小站 / 鲲galgame / SearchGal）。

#### 最坏情况下的请求数

| 数据源 | 单次搜索请求数 | 备注 |
|---|---|---|
| 真红小站 | ≤ 6 | 命中 20 条即停 |
| 鲲 galgame | ≤ 6 | 命中 20 条即停 |
| SearchGal | ≤ 6 | 每次转发给它聚合的 27+ 个站 |

**SearchGal 是最重的一项**：它的 1 次请求 = 服务端并发查 27+ 个站。
最多 6 轮意味着服务端总共可能承受约 162 次站内查询。

#### 缓解措施（已实现）

- **命中即停**：任一数据源累计到 20 条就不再试后续别名
- **共享别名列表**：三个数据源用同一份候选词，不各自重复生成
- **SearchGal 结果按 URL 去重**，不重复显示
- **不并发**：逐个尝试，避免瞬时压力

#### 你如何减少这个数量

- 如果第一个别名就搜到了足够结果，后续别名不会发出请求
- 你可以只在真正需要时才点「查找资源」——进详情页不会自动触发

### 3.7b 频道页的深度数据加载（1.6.0 起）

频道页（分类浏览）在数据不足时会**主动扩大时间范围**向你展示更多作品。

| 项目 | 内容 |
|---|---|
| 目标 | 月幕 `gamesBetween` 接口（同 3.1） |
| 触发 | 进入某个分类频道，且首页已有数据少于 120 条 |
| 发出内容 | 日期区间（每次 45 天，向前回溯） |
| 请求次数上限 | 约 24 次（回溯上限 1100 天 ÷ 45 天） |
| 间隔 | 每次请求之间 **250 毫秒** |
| 收到内容 | 该时间区间内的作品元数据 |

**为什么会这样设计**：月幕**没有**「按标签分页」的接口，想多拿数据只能扩大时间窗。
这是接口能力决定的，不是设计偏好。

**250 毫秒间隔的意义**：这是**批量**循环（可能十几次请求），与单次用户操作不同，
必须给第三方留余地。这个间隔是刻意保留的，不随「全局限速已关闭」一起移除。

### 3.8 GitHub（云同步，可选）

| 项目 | 内容 |
|---|---|
| 目标 | `https://github.com`（OAuth 设备码）、`https://api.github.com`（Gist API） |
| 触发 | 你在设置里点「登录 GitHub」并开启自动同步 |
| 发出内容 | OAuth 设备码流程（`client_id` + `scope=gist`）；登录后携带 Bearer 令牌访问 `/user`（读取用户名与头像）、`/gists`（创建/更新备份） |
| 创建的资源 | 一个**私有 Gist**（`public: false`），文件名 `GalAether-backup.json`，只有你的 GitHub 账号能看到 |
| 授权范围 | 仅 `gist` 这一个 scope，**不涉及**代码仓库、邮箱、组织等 |
| 对方可见 | 你的 IP、GitHub 账号（这是你自己的账号）、备份内容（存在你自己的 Gist 里） |

### 3.9 WebDAV（云同步，可选）

| 项目 | 内容 |
|---|---|
| 目标 | 你填的 WebDAV 地址（如坚果云 `https://dav.jianguoyun.com/dav/`） |
| 触发 | 你开启 WebDAV 同步 |
| 发出内容 | HTTP Basic 认证（用户名 + 应用密码）、备份 JSON（`PUT`）、读取（`GET`）、连接测试（`PROPFIND`） |
| 说明 | 凭据只发给你指定的那台服务器 |

### 3.10 更新检查

| 项目 | 内容 |
|---|---|
| 目标 | 读取 `https://api.github.com/repos/NZNMC/GalAether/releases/latest`。先通过 `v4.gh-proxy.org` 查询，失败时依次尝试 GitHub 直连、`gh-proxy.com` 和 `ghfast.top`。 |
| 触发 | 同意本政策并完成引导后，每次启动进入主界面时自动检查一次，也可在设置中手动检查。 |
| 发出内容 | 请求公开的发布信息，版本比较在本机完成。请求不附加账号、存档或游戏列表。接收请求的服务可以看到你的 IP 地址。 |
| 说明 | 跳过此版本只关闭该版本的自动提醒。选择下载后才获取安装包，应用内下载也会使用上述镜像。 |

### 3.11 图片加载（Coil）

封面、头像、截图的 URL 来自第三方（`cdn.ymgal.games`、`image.kungal.iloveren.link`）。Coil 加载这些图片时，你的 IP 与 User-Agent 对相应 CDN 可见。

### 3.12 媒体播放（可选，引擎侧）

引擎内置的 FFmpeg（`libsystemnnn.so`）仅用于解码**本地**游戏视频文件，不联网。

### 游戏接力、方案码和预翻译

- 在「游戏空间 → 接力」中为单款游戏开启自动接力后，应用使用你配置的 HTTPS WebDAV 在启动前接收存档、退出后上传有变化的存档。文件包含匹配游戏所需的目录名称、版本标记、存档内容及校验清单。请只使用自己信任的云盘。可以单独关闭每款游戏的自动接力。
- 兼容性方案保存在本机。点复制方案码会把引擎、图形模式和语言复制到剪贴板，不会自动公开游戏名、文件路径或设备信息。
- 扫描离线汉化素材在本地进行。选择「发送并翻译」后会将预览中的游戏文字分批发给你配置的服务，可能包含剧情和角色名。译文存入本机自动译文库。请只处理有权翻译的内容。

### 3.13 AI 翻译和手账回顾（可选）

- 翻译中心保存的服务地址、密钥和模型名由本机 Android Keystore 密钥加密，存放在不参与系统备份的应用目录。可在翻译中心清除配置。已启动的翻译需在游戏内停止。
- 点击「获取模型列表」或「测试连接」会向你填写的 HTTPS 服务发送请求和所填密钥。测试仅发送问候语。提供方能看到 IP 地址和请求内容，可能计费，请选用自己信任的服务。
- 「免费离线」仅使用应用内的词库、规则和本机已有译文，不发送文本，也不会自动使用在线服务。最近 30 条离线嵌字记录只在游戏窗口存活期间保留在内存，手动保存的术语与修订留在本机。
- 本机嵌字使用词典、缓存和系统提供的设备端翻译。确认在线嵌字后，会发送待翻译的对白、选项或角色名，以及本次会话最近最多 4 条在线原文与译文。确认看图翻译后，会发送游戏画面底部 42%，可能包含隐私。切到后台会停止。
- 「前情回顾」默认只在本机展示当前路线的手账。在你点击「发送并总结」后，才会把预览中的记录发送给服务。自动译文按游戏保存在本机，可从游戏词典清除。手动复制词典会写入系统剪贴板。

---

## 四、云同步：传什么、传给谁

云同步是**默认关闭**的可选功能。开启后，备份数据写入：

- GitHub 私有 Gist（你自己账号下），或
- 你自备的 WebDAV 目录

### 4.1 进入备份的数据

`SyncData.build()` 收集：

- 收藏（`favorites`）
- 浏览历史（`history`，最多 50 条）
- 搜索历史（`searchHistory`）
- 下载记录（`downloadRecords`）
- 游戏库（`library`，含进度、评分、备注、时长、本地路径）
- 附属资源（`attachments`）
- 系列分组（`series`）
- 否决标签（`vetoTags`）
- **设置白名单**（21 个字段）：主题、动态取色、色相、字体、列表形态、动画、NSFW 开关、剧透闸门、雷达标签、库元信息、否决开关、低健康度隐藏、模拟器提示、日文原名、6 个首页区块开关、跳过版本号

### 4.2 **不进入备份**的数据（白名单之外的字段）

代码用**白名单**而非黑名单（`UiSettings.forBackup()`），新增字段默认不分享。明确排除：

| 排除项 | 原因 |
|---|---|
| `githubToken` / `githubUser` / `githubAvatar` / `githubClientId` / `gistId` | GitHub 凭据与身份 |
| `webdavUrl` / `webdavUser` / `webdavPassword` | WebDAV 凭据 |
| `proxyEnabled` / `proxyHost` / `proxyPort` | 可能暴露自建代理出口 |
| `downloadUri` | 本机 SAF 目录，可反推文件结构 |
| `netdiskHost` / `nextMoeKey` | 你自建的服务地址与私有密钥 |
| `onboardingDone` / `lastSyncAt` | 本机状态 |
| **网盘 Cookie / access_token** | 存于 Keystore 加密保险库，**完全不参与同步** |
| **鲲galgame 会话** | 存于 WebView CookieManager，不参与同步 |

### 4.3 空数据保护

本地一条记录都没有时，应用**拒绝**向云端推送（避免用空数据覆盖你之前那份完整备份）。见 `SyncManager.pushAll` 的 `localIsEmpty` 判断。

### 4.4 同步触发时机

- 收藏 / 历史 / 库 / 附属资源 / 否决标签发生变化后，**延迟 8 秒**触发一次同步
- 应用启动、本地数据加载完成后对账一次
- 手动点击「立即同步」

### 4.5 你随时可以断开

退出 GitHub 登录会清空令牌与用户信息；关闭 WebDAV 开关会停止使用凭据（凭据本身保留到你手动清空）。要彻底删除云端备份，需你自行到 GitHub Gist 或 WebDAV 目录删除 `GalAether-backup.json`。

---

## 五、权限清单（逐一对照 AndroidManifest.xml）

应用声明了 **7 项**权限。以下逐条说明用途与拒绝后果。

| # | 权限 | 用途 | 拒绝/不授予的后果 |
|---|---|---|---|
| 1 | `android.permission.INTERNET` | 所有网络功能：元数据查询、资源搜索、网盘解析、下载、云同步、更新检查 | 应用基本不可用（只能看本地记录） |
| 2 | `android.permission.FOREGROUND_SERVICE` | 下载时把任务挂到前台服务，避免后台被系统杀死 | 下载在切到后台时可能被中断 |
| 3 | `android.permission.FOREGROUND_SERVICE_DATA_SYNC` | 前台服务的类型声明（Android 14+ 要求显式声明类型） | 前台下载服务无法启动 |
| 4 | `android.permission.POST_NOTIFICATIONS` | 在通知栏显示下载进度（Android 13+ 需运行时授予） | 下载照常进行，但看不到进度通知 |
| 5 | `android.permission.REQUEST_INSTALL_PACKAGES` | 下载 APK（模拟器安装包、应用更新包）后一键唤起系统安装器 | 需你手动到文件管理器里点安装 |
| 6 | `android.permission.MANAGE_EXTERNAL_STORAGE` | 「智能归档」把解压后的游戏放到模拟器可访问的共享目录（Android 11+） | 只能解压到应用私有目录，模拟器可能读不到；应用会降级并提示 |
| 7 | `android.permission.WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`） | Android 9 及以下把文件复制到公共「下载」目录 | 低版本设备上归档到公共目录失败；Android 10+ 不申请此权限 |

### 5.1 应用**没有**申请的权限（明确否定）

以下常见权限**均未声明**，因此不可能被使用：

- `READ_EXTERNAL_STORAGE`（读共享存储靠 `MANAGE_EXTERNAL_STORAGE` 或 SAF）
- `READ_CONTACTS` / `WRITE_CONTACTS`
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` / `ACCESS_BACKGROUND_LOCATION`
- `CAMERA` / `RECORD_AUDIO`
- `READ_SMS` / `RECEIVE_SMS` / `SEND_SMS` / `READ_PHONE_STATE` / `CALL_PHONE`
- `GET_ACCOUNTS` / `USE_CREDENTIALS`
- `QUERY_ALL_PACKAGES`（包可见性由 `<queries>` 精确限定，见 5.2）
- `SYSTEM_ALERT_WINDOW`
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`

### 5.2 包可见性（`<queries>`）

Android 11+ 限制应用枚举已安装的其他应用。本应用精确声明了两个包名，仅用于**检测模拟器是否已安装**（在设置页提示"已安装/未安装"）：

```xml
<queries>
    <package android:name="org.tvp.kirikiri2" />      <!-- KRKR2 模拟器 -->
    <package android:name="com.akira.tyranoemu" />    <!-- Tyrano 模拟器 -->
</queries>
```

**不会**枚举你设备上的其他任何应用。

### 5.3 FileProvider

应用声明了一个 `FileProvider`（authority `${applicationId}.fileprovider`，`exported="false"`），共享路径限定为：

| 路径 | 用途 |
|---|---|
| `external-files-path/downloads/` | 下载目录里的 APK，供系统安装器读取 |
| `cache-path/update/` | 检查更新下载的安装包 |
| `cache-path/emulators/` | 模拟器安装包 |

**不会**共享你的其他文件。所有 URI 授予都是临时的、单次的。

### 5.4 系统备份

`android:allowBackup="true"`，但配置了**纯排除**规则（`backup_rules.xml` 用于 Android 11 及以下，`data_extraction_rules.xml` 用于 Android 12+），明确把凭据类文件排除在系统云备份与换机直传之外：

| 排除的文件 | 原因 |
|---|---|
| `settings.preferences_pb` | 含 GitHub 令牌 / WebDAV 账号密码 / 代理地址 |
| `kungal_user.preferences_pb` | 鲲galgame 会话用户信息 |
| `download_records.json` | 含本地路径与直链 |
| `ymgal_cache/` | 可重新拉取的元数据缓存，不必占你的云盘配额 |

参与系统备份的数据：游戏库、附属资源、系列、收藏、历史、搜索历史、否决标签。这些是纯进度数据，换机时可随系统备份迁移。

---

## 六、数据安全措施

| 措施 | 实现 |
|---|---|
| 应用沙箱 | 所有数据在 `/data/data/com.galstruo.app/`，其他应用无权读取（未 root 时） |
| 网盘凭据加密 | AES-256-GCM，密钥在 Android Keystore（TEE/StrongBox），密钥不可导出 |
| 认证加密 | GCM 模式带认证标签，密文被篡改则解密失败（而非返回错误数据） |
| 原子写盘 | 所有 JSON 存储先写 `.tmp` 再 rename，进程被杀不会留下截断文件 |
| 备份排除 | 系统云备份与换机直传均排除凭据文件 |
| 最小权限 | 仅 7 项权限，无读取通讯录/位置/短信等 |
| 无服务端 | 开发者不运营任何接收你数据的服务器，从架构上无法收集 |
| HTTPS | 所有第三方接口均走 HTTPS（含 OAuth 令牌交换） |

### 6.1 已知的安全边界（诚实说明）

1. **root 设备**：具备 root 权限的程序可读取应用私有目录，包括 DataStore 中明文存放的 GitHub 令牌与 WebDAV 密码（网盘 Cookie 因 Keystore 加密仍受保护，但 root 后可调用该密钥解密）。
2. **WebView Cookie**：网盘与鲲galgame 的登录会话由系统 WebView 的 CookieManager 管理，其安全性取决于系统 WebView 实现。
3. **第三方站点**：你发出的请求对第三方可见（IP、UA、查询内容）。这是使用互联网服务的固有属性。
4. **代理**：若你启用了代理，所有流量经过你的代理服务器，其隐私由该代理的运营方决定。
5. **加速镜像**：更新检查与 APK 下载可能经过 `v4.gh-proxy.org` / `gh-proxy.com` / `ghfast.top`，这些第三方能看到你的 IP。

---

## 七、你的权利：查看、导出、删除

### 7.1 查看

应用内可查看全部数据：游戏库页面、收藏页面、历史页面、下载管理页面、统计数据页面、设置页面。

### 7.2 导出

「我的」→「数据备份」→「导出」生成一份 JSON 备份文件，包含第四节列出的全部数据（不含凭据）。你可将其保存到任意位置。

### 7.3 删除

| 想删除什么 | 怎么做 |
|---|---|
| 单条游戏库记录 | 游戏库 → 长按/进入详情 → 移出库 |
| 单条收藏 / 历史 | 对应页面操作 |
| 搜索历史 | 搜索页面清空 |
| 下载记录 | 下载管理页面删除 |
| 某个网盘的登录 | 设置 → 网盘登录 → 退出登录（删除该网盘的加密凭据） |
| 全部网盘登录 | 设置 → 「退出所有网盘」（清空整个 `netdisk_cookies`） |
| 云同步凭据 | 设置 → 退出 GitHub 登录（清空令牌）；WebDAV 关闭开关后清空字段 |
| **全部本机数据** | 设置页「清空云端与本机」（`SyncManager.clearAll`，清空收藏/历史/搜索历史/下载记录/游戏库/附属资源/系列/否决标签）|
| **彻底清除** | 系统设置 → 应用 → GalAether → 存储 → 清除数据；或直接卸载应用 |
| 云端备份 | 自行到 GitHub Gist 删除该 Gist，或到 WebDAV 目录删除 `GalAether-backup.json` |

> 卸载应用会删除 `/data/data/com.galstruo.app/` 下的全部内容，包括 Keystore 中的加密密钥（密钥随应用卸载而销毁，因此残留密文也无法解密）。

### 7.4 撤回同意

你没有向开发者"授予"任何数据收集的同意——因为不存在收集。要停止一切出网行为，关闭网络或卸载应用即可。

---

## 八、自行核查本文档的方法

本文档的每一项陈述都可用以下命令验证。

### 8.1 核查权限

```bash
# 查看应用实际声明的权限
cat app/src/main/AndroidManifest.xml

# 安装后查看系统记录的权限（需连接设备）
adb shell dumpsys package com.galstruo.app | grep -A 30 "requested permissions"
```

### 8.2 核查依赖树（确认无分析/崩溃/广告 SDK）

```bash
cd /path/to/GalAether
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain

# 搜索是否存在分析/崩溃/广告 SDK
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain \
  | grep -Ei "firebase|crashlytics|sentry|bugly|umeng|analytics|play-services|appcenter|instabug|mixpanel|amplitude"
# 预期：无输出
```

### 8.3 核查源码中的网络目标

```bash
# 列出所有出网域名
grep -rhoE 'https?://[a-zA-Z0-9._-]+' app/src/main/java/ | sort -u
```

### 8.4 核查本地存储位置

```bash
# 查看所有 JsonStore 文件名
grep -rn 'JsonStore<' app/src/main/java/

# 查看 DataStore 名称
grep -rn 'preferencesDataStore(name' app/src/main/java/

# 查看 SharedPreferences 名称
grep -rn 'getSharedPreferences(' app/src/main/java/
```

### 8.5 核查网盘凭据加密

```bash
cat app/src/main/java/com/galstruo/app/data/netdisk/NetdiskCookieVault.kt
```

### 8.6 运行时抓包验证（最直接）

用 mitmproxy / Charles 等工具代理设备流量，操作应用各项功能，观察实际发出的请求。你会看到：月幕、NextMoe、鲲galgame、真红小站、SearchGal、各网盘、GitHub（仅在你登录时）。**不会**看到任何发往开发者服务器的请求。

---

## 九、未成年人隐私

1. 应用不收集任何个人信息，因此不存在"儿童个人信息"的收集问题。
2. 应用默认关闭限制级内容（`showNsfw = false`）。
3. 未满 18 周岁的用户应在监护人指导下使用。监护人可通过「设置」控制限制级内容的显示开关。
4. 若监护人希望彻底移除应用数据，按 7.3 的方式操作即可。

---

## 十、政策更新

1. 开发者保留修改本政策的权利。
2. 修改随应用新版本分发，或在项目主页公布，并更新本文档顶部的版本号与生效日期。
3. **实质性修改**（数据收集范围、第三方接收方、权限变化）会在应用内以显著方式提示。
4. 若未来引入任何形式的数据收集（当前无此计划），会在收集前明确告知并取得同意。

---

## 十一、联系方式

| 项目 | 内容 |
|---|---|
| 开发者 | NZNMC |
| 邮箱 | 3835738392@qq.com |
| 项目主页 | https://github.com/NZNMC/GalAether |
| 隐私相关问题 | https://github.com/NZNMC/GalAether/issues |

---

## 附录：本文档的核查依据

| 陈述 | 依据文件 |
|---|---|
| 本地存储的文件名与字段 | `LibraryStore.kt`、`FavoriteStore.kt`、`HistoryStore.kt`、`SearchHistoryStore.kt`、`AttachmentStore.kt`、`SeriesEngine.kt`、`DownloadManager.kt`、`JsonStore.kt` |
| 设置项清单 | `SettingsStore.kt`（`UiSettings` data class，528 行） |
| 云同步范围与白名单 | `SyncManager.kt`、`SyncData.kt`（`forBackup()` 白名单）、`GitHubSync.kt`、`WebDavSync.kt` |
| 网盘凭据加密实现 | `NetdiskCookieVault.kt`、`GuangyaTokenVault.kt` |
| 鲲galgame 会话存储 | `KungalUserStore.kt`、`KungalAuth.kt` |
| 权限与包可见性 | `app/src/main/AndroidManifest.xml` |
| 备份排除规则 | `app/src/main/res/xml/backup_rules.xml`、`data_extraction_rules.xml` |
| FileProvider 路径 | `app/src/main/res/xml/file_paths.xml` |
| 出网目标清单 | 各 `*Api.kt` / `*Resolver.kt` / `Sync*.kt` / `UpdateChecker.kt` / `FileDownloader.kt` |
| 无分析 SDK | `:app:dependencies --configuration releaseRuntimeClasspath` 完整输出（192 个构件，逐一核查） |

---

*本文档是 GalAether 法律条款体系的第 3 份，共 5 份。*
