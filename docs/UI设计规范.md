# GalAether UI 设计规范 v1（密度优先版）

> 适用：`app/src/main/java/com/galstruo/app/ui/**`
> 前置事实（来自现有代码，不要改动）：
> - 色板 = 用户 HCT 色相（`Theme.kt` / `M3Palettes.kt`），中性角色已被 `iosify()` 换成 iOS 真灰阶。
> - 字体 = HarmonyOS Sans SC，只有 **Regular / Medium** 两档，Bold 声明会回退到 Medium。
> - Shapes = 6 / 10 / 14 / 20 / 26 dp。
> - 顶层 `Scaffold` 已经把 **statusBar inset** 通过 `innerPadding` 补给 `NavHost`，页面内部 y=0 已在状态栏下方。**页面内所有高度数字都不含状态栏。**

---

## 0. 视觉主张

> **GalAether 是一份索引，不是橱窗：所有条目按 68dp 节拍排布，颜色只表达状态，圆角只属于可点物。**

三条推论（违反即偏离）：
1. 垂直方向只有一种节奏 —— 列表行 68dp、网格单元 262dp、区块间距 24dp，永远不出现"随手 16dp"。
2. 颜色不是装饰。除了 `primary / tertiary / error` 三个状态通道，不存在第四个色相。
3. 圆角是**可点击性**的标记，不是风格。容器本身无圆角、无底色、无阴影。

---

## 1. 间距与栅格

### 1.1 阶梯（只允许这些值）

| 值 | 名字 | 用途（唯一） |
|---|---|---|
| 1dp | hairline | 分隔线厚度、堆叠条段间隙 |
| 2dp | 微调 | 徽章内垂直留白、迷你条厚度 |
| 4dp | 粘合 | 图标↔文字、徽章之间、标题↔meta |
| 6dp | 行内 | 徽章水平内边距、硬性元素间隙 |
| 8dp | **基准** | 组件内部留白、相邻列表项、chip 间距、section header↔内容 |
| 12dp | 组件 | 网格列间距、卡片内水平 padding、Row 内左 padding |
| 16dp | **页边** | 屏幕水平 gutter（全局唯一值） |
| 20dp | 次区块 | 横向列表首尾 padding、sheet 内容 padding |
| 24dp | **区块** | section 之间垂直间距（上限） |
| 32dp | 分屏 | 仅统计看板/设置页的大分段 |

**禁止出现**：3 / 5 / 7 / 9 / 11 / 13 / 15 / 18 / 22 / 28 / 36 / 48 作为 `dp` 间距值（`3.dp` 只允许用于图标可视化尺寸微调）。

### 1.2 Gutter 与节奏

- **屏幕水平 gutter = 16dp**，全局唯一。不是 12，不是 20，不按屏幕宽度变化。
- **列表内容不缩进**：行内 padding 在 gutter 之内另外加，滚动条贴在 gutter 边缘之外。
- **垂直节奏（区块之间）**
  - 顶栏 → 第一个内容的间距 = **8dp**（因为顶栏已经用 contentPadding 占位 64dp）。
  - 章节标题 → 其内容 = **8dp**。
  - 章节之间 = **24dp**（不是 16，不是 32）。
  - 页面内容结束 = **24dp** + bottomBar 高度（另加 `navigationBarsPadding`）。
- **行与行之间 = 0dp**（靠 hairline 分隔），这是密度的关键：不要把 4dp/8dp 当行间距。

### 1.3 卡片内 padding（大量场景根本不用卡片）

- **列表行**：不是卡片。`padding(horizontal = 8.dp, vertical = 6.dp)`，底色只在 pressed 时出现（`surfaceContainerHigh` @ 8dp 圆角）。
- **网格海报单元**：图片本身是圆角矩形（14dp），无外框；封面↔文字 = 6dp；文字块高 40dp 固定。
- **详情页 hero 区**：`padding(horizontal = 16.dp, vertical = 12.dp)`。
- **统计看板数字格**：不是卡片。`padding(horizontal = 12.dp, vertical = 10.dp)` + 1dp 竖向 hairline 分隔。
- **真需要卡片时**（仅：筛选 sheet 内分组、设置页分组）：`padding(12.dp)`，圆角 14dp，底色 `surfaceContainerLow`，**无阴影**。

---

## 2. 信息层级

### 2.1 三级层级定则（唯一规则）

> **同屏只允许三级：L1 标题（Medium / 16sp+ / onSurface 100%）、L2 内容（Regular 14sp / onSurface 87%）、L3 元信息（Regular 12sp / onSurfaceVariant）。字号跨度必须 ≥ 2sp；weight 只有 Normal 与 Medium 两档，且 Medium 只给 L1 与数字，Regular 只给 L2/L3，永不反过来。**

- 第 4 级只允许以 **token** 形式存在（徽章 labelSmall 11sp、底部导航 label 11sp），不作为排版层级使用。
- 由于没有 Bold：**颜色与字号承担 90% 的层级信号**，字重只做最后一点点点缀。任何"想靠加粗区分"的地方，改成"降一级颜色"。

### 2.2 具体角色表

| 用途 | M3 role | size / lineHeight | weight | 颜色 | letterSpacing | 备注 |
|---|---|---|---|---|---|---|
| 页面大字标题（滚动内容内） | `headlineSmall` | 24 / 32 | Medium | `onSurface` | 0 | 每页仅 1 个 |
| 顶栏内滚动后标题 | `titleMedium` | 16 / 22 | Medium | `onSurface` | 0 | maxLines 1 |
| 章节标题（Section header） | `titleSmall` | 14 / 20 | Medium | `onSurface` | 0.1sp | 高 20dp |
| 列表行主标题 | `titleSmall` | 14 / 20 | Medium | `onSurface` | 0 | maxLines 1 ellipsis |
| 网格海报标题 | `titleSmall` | 14 / 20 | Medium | `onSurface` | 0 | maxLines 1 |
| 正文 / 简介 | `bodyMedium` | 14 / 22 | Normal | `onSurface` @ 0.87 | 0 | |
| meta 行（会社·年份·时长） | `bodySmall` | 12 / 16 | Normal | `onSurfaceVariant` | 0 | 会社用 `primary` |
| meta 行里的评分数字 | `labelMedium` | 12 / 16 | Medium | `onSurface` | 0 | `tnum` |
| 徽章文字 | `labelSmall` | 11 / 16 | Medium | 见 §5 | 0 | 高 18dp |
| 筛选 chip 文字 | `labelMedium` | 12 / 16 | Medium | 见 §6 | 0 | |
| 统计大数字 | `headlineMedium` | 28 / 32 | Medium | `onSurface` | 0 | `tnum` 必开 |
| 统计小标签 | `labelSmall` | 11 / 16 | Normal | `onSurfaceVariant` | 0 | |
| 按钮文字 | `labelLarge` | 14 / 20 | Medium | — | 0 | |
| 底部导航 label | `labelSmall` | 11 / 16 | Medium | — | 0 | 只有 5 项能用 |

**实现要点**
- 所有数字（评分、时长、统计、计数）必须开等宽数字：`TextStyle(fontFeatureSettings = "tnum")`，否则滚动时数字宽度变化会让整行抖动。
- `lineHeight` 用固定 sp 值，不要用 1.2× 系数 —— 中文行高必须能整除，20/16/22/32 都在 2 的倍数上。
- 禁止出现 `FontWeight.SemiBold` / `Bold` / `ExtraBold`（`grep -r "FontWeight\.\(SemiBold\|Bold\)" ui/` 必须 0 命中）。

---

## 3. 列表密度方案

### 3.1 主方案 A：紧凑行（库页默认，68dp）

```
┌ 16 ─────────────────────────────────────────────── 16 ┐
│ 8 ┌────┐ 12 ┌──────────────────────────┐  8  ┌──┐ 8 │  ← 行高 68dp
│   │ 42 │    │ 标题（14/20 M，1 行）    │     │24│   │
│   │ ×  │    │ 会社 · 2021 · ★8.2 · 12.5h│     │  │   │
│   │ 56 │    └──────────────────────────┘     └──┘   │
│   └────┘   ↑ 4dp 间隙                                  │
└──── 1dp hairline（outlineVariant @ 0.5，左起 58dp）────┘
```

| 元素 | 尺寸 |
|---|---|
| 行高 | **68dp**（6 + 56 + 6） |
| 行内水平 padding | 左 **8**、右 **8**（gutter 16 由 LazyColumn contentPadding 提供） |
| 封面 | **42 × 56 dp**（严格 3:4），圆角 **10dp**，`ContentScale.Crop`，占位底 `surfaceContainerHighest` |
| 封面 ↔ 文字 | **12dp** |
| 文字块 | 占 `weight(1f)`，纵向居中 |
| 主标题 | 14/20 Medium，1 行，ellipsis |
| 标题 ↔ meta | **4dp** |
| meta 行 | 12/16 Normal，1 行，`·` 分隔（分隔符颜色 `outline`，前后各 4dp） |
| 右侧状态位 | **24dp** 图标位，距文字 **8dp**，距右边缘 **8dp** |
| 分隔线 | 1dp，`outlineVariant` @ alpha 0.5，内缩 `start = 8+42+12 = 62dp`（视觉与标题左对齐） |

**meta 行内容顺序（固定）**：`会社 · 年份 · ★评分 · 时长 · 标签[0..2]`
- 会社：`primary`，12/16 Normal；缺失则整段跳过（不留空位）。
- 年份：取 `releaseDate` 前 4 位。
- 评分：`★` 用 10dp 图标 + `labelMedium` Medium + tnum；无评分（`score` 为 "0" 或 null）整段跳过。
- 时长：`12.5h`，只有 `localPlaytime > 0` 才显示。
- 标签：最多 2 个，纯文本（`onSurfaceVariant`），**不在行内渲染徽章**（徽章属于详情页）；超出不显示 "+N"，因为 meta 行的作用是可扫读，不是完整。

**右侧状态位（`statusAffordance`）**
- 只有"非默认状态"才画图标，默认（未开始）留空 —— 空是最强的安静。
- 图标 24dp，tint 按状态通道：
  - 在玩 → `play_circle` / `primary`
  - 已通关 → `check_circle` / `tertiary`
  - 搁置 → `pause_circle` / `onSurfaceVariant`
  - 弃坑 → `block` / `outline`
- 若该条目正在下载：用 **24dp 环形进度**（Canvas，`strokeWidth = 2dp`，底 `outlineVariant`，进度 `primary`，从 -90° 起）替换状态图标。
- 交互：整行可点（进详情）；**状态图标不是独立点击目标**（24dp 太小）。长按整行 → 弹出状态切换（`DropdownMenu`，5 项，行高 44dp）。

**行变体：两行标题（76dp）**
仅当用户开启"显示日文原名"且日文名长于 12 字时启用：
| 元素 | 尺寸 |
|---|---|
| 行高 | **76dp**（8 + 60 + 8） |
| 封面 | 仍 42×56，垂直居中 |
| 标题 | 14/20 × **2 行** = 40dp |
| 标题↔meta | 4dp |
| meta | 16dp |
| 文字块 | 60dp |

> 默认不开两行。行高可预算比"放得下长名字"重要；长名字交给 meta 行的会社位之后 + 详情页。

### 3.2 备选方案 B：2 列海报网格（收藏页 / 画廊页，**不用于库页**）

| 元素 | 尺寸 |
|---|---|
| 列数 | **固定 2**（`GridCells.Fixed(2)`）。≥600dp 宽（折叠展开/平板）改 **3**。不做 Adaptive。 |
| 列间距 | **12dp** |
| 行间距 | **12dp** |
| 单元宽 | `(W - 32 - 12) / 2`；360dp 屏 → **158dp** |
| 封面 | 宽 = 单元宽，`aspectRatio(3f / 4f)` → 360dp 屏高 **210.7dp** |
| 封面圆角 | **14dp** |
| 封面↔文字 | **6dp** |
| 文字块高 | **40dp 固定**（title 20 + 2 + meta 16，下留 2） |
| 标题 | 14/20 Medium，**1 行**，ellipsis |
| meta 行 | 11/16 Normal，`onSurfaceVariant`，内容只有 `年份 · ★8.2`，1 行 |
| 单元总高 | 210.7 + 6 + 40 = **256.7dp**（360dp 屏） |

**文字处理铁律**：**文字绝不压在封面上。** 不做底部渐变 + 白字覆盖（现有 `CoverCard` 的做法在 158dp 宽下不可扫读，且需要逐图计算对比度）。封面是封面，文字是文字。
**不在网格单元里放标签徽章、会社、时长。** 网格只回答"这是哪个游戏、哪年、几分"。
**右侧状态位**：网格不画进度图标；用左上角 6dp 圆点（`tertiary` = 已通关，`primary` = 在玩，7dp 直径，距封面边 8dp）替代，因为 2 列网格里图标会挤掉标题空间。

**密度对比（360×800dp，内容区 676dp，扣顶栏 64 → 612dp 可用）**
- 方案 A：612 / 68 ≈ **9 行**（首屏 ≥ 8 条完整）。
- 方案 B：612 / 256.7 ≈ **2.38 行** → 4 个完整 + 半个。
- 结论：库页必须默认 A。B 只服务"想看封面"的场景（收藏）。

---

## 4. 顶部栏与滚动

### 4.1 契约（先定死，避免双重 inset）

- `statusBarInset` 只在**顶层 Scaffold** 消费一次（现有 `GalStoreApp` 已如此）。
- 页面内顶栏高度**不含**状态栏：`BarContentHeight = 56.dp`（不是 `TopAppBarDefaults.TopAppBarExpandedHeight` 的 64）。
- 滚动内容 `contentPadding.top = 56 + 8 = 64.dp`。
- 若把顶栏做成真·覆盖状态栏（蓝色 status bar 图标压在半透明面上），则 `BarBandHeight = statusBarInset + 56`，`contentPadding.top = statusBarInset + 64`，并且**页面内必须自己 `windowInsetsPadding(WindowInsets.statusBars)` 补一次**，同时确保顶层不再补。二选一，全 App 统一。

### 4.2 结构

```
Box(fillMaxSize)
├─ LazyColumn / LazyVerticalGrid
│    contentPadding = PaddingValues(top = 64.dp, bottom = bottomInset, start/end = 0)
│    （gutter 16 由每个 item 内部 padding 提供，不用 contentPadding 提供水平值）
└─ TopBarLayer            Modifier.fillMaxWidth().height(56.dp).align(TopCenter)
     ├─ BackgroundLayer    fillMaxSize().background(surface.copy(alpha = scrimAlpha))
     │                     + 1dp 底边 outlineVariant.copy(alpha = 0.5f * scrimAlpha)
     ├─ TitleText          titleMedium 16/22 Medium, alpha = titleAlpha, maxLines 1, ellipsis
     │                     padding(start = 16, end = 8)
     └─ ActionsRow         align(CenterEnd)，每个 IconButton 视觉 40dp / 触摸 48dp，icon 20dp
```

**为什么 56 而不是 64**：64dp 是带副标题的 M3 大顶栏高度；本 App 顶栏只有一行标题 + 2–3 个图标，56dp 省 8dp，同时让"标题 16sp + 上下 18dp 呼吸"更平衡。

### 4.3 折叠 / 缩放行为（两条曲线，都用滚动位移直驱，不加独立动画）

设 `o = firstVisibleItemScrollOffset / density`（dp，向上为正向增长）
- **标题淡入**：`titleAlpha = (o / 24f).coerceIn(0f, 1f)`
  - 即：大字标题（滚动内容内的 `headlineSmall` 24/32）滚出 24dp 后，顶栏小标题完全出现。两段标题不同时全亮 —— 消掉"双层标题打架"。
- **背景加浓**：`scrimAlpha = 0.92f * (o / 56f).coerceIn(0f, 1f)`
  - 顶部时完全透明（内容裸奔），滚动到 56dp 时达 0.92。0.92 而不是 1.0：留一点层次感，同时 0.92 已足够保证穿过它的文字不可读。
- **不加 blur**：`Modifier.blur` 需要 API 31，minSdk 26 上静默无效 → 会出现"两台机器两种观感"。**统一用 scrim，永不 blur。**
- **不加 elevation/阴影**：顶栏边界靠那根 1dp hairline，不靠阴影。阴影会和悬浮胶囊底栏叠成双层浮起，正是要消除的"松散感"。
- 顶栏用的不是 `TopAppBar` 组件，而是一个 56dp 的 `Box`（现 `OverlayTopBar` 可以删掉 `TopAppBar` 依赖）。

### 4.4 不遮挡的判定

- 静止（o=0）：第一个 item 的顶部 y = 64dp，顶栏底边 y = 56dp → 有 **8dp 净空**。
- 滚动中：item 从顶栏下面穿过，被 0.92 scrim 遮蔽，但**不会**停在被切断的位置——因为顶栏是 `Box` 叠加层，不参与布局测量。
- 判定命令：任意滚动位置截图，第一个可见文字的**字框顶边**不得高于顶栏底边。

---

## 5. 标签 / 徽章系统

### 5.1 几何

| 项 | 值 |
|---|---|
| 高 | **18dp** |
| 圆角 | **6dp**（= `shapes.extraSmall`）。**不用 pill** —— 全 App 唯一允许 pill 的是底部胶囊导航。 |
| 水平 padding | **6dp** |
| 文字 | `labelSmall` 11/16 Medium |
| 徽章间距 | **4dp**（横向） |
| 单枚最大宽 | **72dp**（≈6 汉字），超出 ellipsis |
| 单行最多 | **3 枚** |
| 溢出 | 第 4 枚起折叠为 `+N`（N = 剩余数量），样式同但**描边式**（透明底 + 1dp `outlineVariant`） |

### 5.2 颜色派生规则（不硬编码任何色，任意用户色相都得成立）

只有 **4 个 tone 通道**，全部从 `MaterialTheme.colorScheme` 派生：

| tone | 用于 | 底色 | 文字色 |
|---|---|---|---|
| `Neutral` | 题材类：纯爱 / 百合 / 猎奇 / 悬疑 / 日常 | `surfaceContainerHighest` | `onSurfaceVariant` |
| `Primary` | 肯定类：汉化 / 官中 / 全年龄 / 已通关 / 在玩 | `primary.copy(alpha = α)` | `primary` |
| `Tertiary` | 进度类：已通关 / 100% | `tertiary.copy(alpha = α)` | `tertiary` |
| `Error` | 告警类：**仅** NTR / 猎奇 分级类 | `error.copy(alpha = α)` | `error` |

`α = 0.12f`（浅色）/ `0.16f`（深色）—— 深色下低 alpha 几乎不可见，必须抬高。

**为什么用 `role.copy(alpha)` 而不是 `primaryContainer`**：`primaryContainer` 是 HCT tonal 容器，在用户选高饱和色相（黄/青/洋红）时会是整块色斑，密集列表里一排徽章会像霓虹；alpha 叠加恒等于 `lerp(surface, primary, α)`，永远是低饱和淡色块，浅深两套都成立。

**浅色相兜底（必须实现）**：若 `primary.luminance() > 0.65f`（黄色系/亮绿系在浅色模式下），徽章文字改用 `onSurfaceVariant`、底色降到 `α = 0.10f`、并加 `1dp primary.copy(alpha = 0.5f)` 描边。否则会出现浅字压浅底（对比 < 3:1）。

**实现注意**：用 `Modifier.clip(shape).background(color)`，**不要**用 `Surface(color = ...)` —— `Surface` 会按 elevation 对半透明色再叠一层 tint，导致最终颜色与公式不符。

### 5.3 状态 → tone 映射表（写死，不按标签名猜色）

| 状态 | tone | 显示 |
|---|---|---|
| 未开始 | 不显示 | — |
| 在玩 | Primary | `在玩` |
| 已通关 | Tertiary | `已通关` |
| 搁置 | Neutral | `搁置` |
| 弃坑 | Neutral | `弃坑` |
| 汉化 | Primary | `汉化` |
| 全年龄 | Neutral | `全年龄` |
| 限制级 | Error | `18+`（全屏最多 1 枚，且必须在标签行首位） |

**禁止**：给每个标签名配一个色相（"纯爱=粉、NTR=红、汉化=绿"）；彩虹标签在任意用户色相下必然撞色。

---

## 6. 筛选与排序

### 6.1 单行吸顶条（48dp）

```
┌ 16 ─────────────────────────────────────────────── 16 ┐
│ [全部][在玩][已通关][搁置][弃坑]  │ [评分↓]   ⟳  ( 3 )│  48dp
└────────── 横向可滚（weight 1f）──┘ ↑1dp竖线  ↑40dp 按钮┘
```

| 项 | 值 |
|---|---|
| 条高 | **48dp** |
| 吸顶 | 作为 `stickyHeader`，滚动时贴在顶栏下方（y = 56dp）；吸顶后背景 `surface`，底部 1dp hairline |
| 左区 | `LazyRow(Modifier.weight(1f))`，chip 间距 **8dp** |
| 分组分隔 | 1dp × 16dp 竖线，`outlineVariant`，左右各 8dp |
| 右区 | 固定 40dp 宽（触摸 48dp），`filter_list` 20dp 图标 |
| 激活计数 | 图标右上角 14dp 圆点 + 11/16 `labelSmall` 数字，`primary` 底 `onPrimary` 字；计数 0 时不显示 |
| chip 高 | **30dp** |
| chip 圆角 | **8dp** |
| chip 内 padding | 水平 **10dp**，垂直 0（靠固定高居中） |
| chip 未选 | 透明底 + 1dp `outlineVariant` + `onSurfaceVariant` 文字 |
| chip 选 | `primary.copy(alpha = 0.14f)` 底 + `primary` 文字 + 1dp `primary.copy(alpha = 0.35f)` 描边 |
| 排序 chip | 显示**当前值**（`评分 ↓` / `发行日期 ↓` / `时长 ↓` / `名称 A→Z`），不显示"排序"字样 |

**垂直空间账**：一行 48dp 做完状态 + 排序；标签走抽屉。总占用 48dp，等于一个"标题 + 副标题 + 间距"的常规 M3 筛选区的一半。

### 6.2 底部抽屉（标签 + 完整排序）

`ModalBottomSheet`，`sheetState = partiallyExpanded`:

| 段 | 内容 | 高 |
|---|---|---|
| 拖拽条 | 32×4dp，`outlineVariant`，圆角 2dp，上下 8dp | 20dp |
| 排序 | 2 列 × 2 行的 `RadioButton` 组（不用 chip，单选语义要明确） | 2×44 = 88dp |
| 状态 | 5 枚 30dp chip，可多选，间距 8dp，一行放完 | 30dp |
| 标签 | `LazyVerticalGrid(4 列)`，chip 同规格，最多 4 行可见后内部滚动 | ≤ 4×30 + 3×8 = 144dp |
| 底部 | 左 `清除全部`（`TextButton`），无"应用"按钮（即时生效） | 48dp |

- sheet 顶部圆角 **20dp**（= `shapes.large`），底色 `surfaceContainerLow`，等高线 1dp `outlineVariant`。
- **不做"应用"按钮**：所有筛选即时生效，状态立刻反映在列表上。多一个按钮 = 多一次犹豫。
- 筛选状态必须持久化（`rememberSaveable` + 存储），返回/进程重建后保留。

---

## 7. 统计看板

**结构铁律**：全部用 `surface` + hairline + 纯排版，**零卡片、零圆角容器、零阴影**。区块之间 24dp。

目标总高 ≈ **600dp**（一屏读完，不滚动）。

### 7.1 四宫格数字（高 56dp）

```
 128        37         412h       8.2
 总条目     已通关     总时长     平均评分
```
| 项 | 值 |
|---|---|
| 布局 | `Row`，4 个 `Box(weight(1f))`，高 **56dp**，`padding(horizontal = 12, vertical = 10)` |
| 分隔 | 1dp × 28dp 竖 hairline，`outlineVariant`，垂直居中（在第 1/2/3 个间隔处） |
| 数字 | `headlineMedium` 28/32 Medium，**tnum 必开**，浅色下 `primary`？—— 不，**统一 `onSurface`**（4 个数字全上色 = 无重点） |
| 标签 | `labelSmall` 11/16 Normal，`onSurfaceVariant`，距数字 **2dp** |

### 7.2 状态分布（横向堆叠条，高 56dp 总块）

- **不用 donut。** 环图在 8dp 尺度上比例读不出来，且需要用 `drawArc` 拼 4 个 sweep，边缘抗锯齿会糊。
- 用 **`Row` 堆叠条**（纯 Box，不用 Canvas，天然可动画可点击）：
  ```
  Row(height = 8.dp, Modifier.clip(RoundedCornerShape(4.dp))) {
      statuses.forEach { Box(Modifier.weight(it.count.toFloat()).fillMaxHeight()
                               .background(toneColor(it.status))) }
  }
  ```
  - 段间 **1dp** 间隙：`Arrangement.spacedBy(1.dp)` + 外容器 clip 4dp（不要给每段单独圆角）。
  - 状态→色：在玩 `primary`、已通关 `tertiary`、搁置 `primary@0.45`、弃坑 `outline@0.35`、未开始 `outlineVariant`。
- 图例：条下 **8dp**，`FlowRow` 2 列 × 2 行，每项 = 8dp 圆点 + 4dp + `11/16` 文字（`onSurfaceVariant`）+ 4dp + 计数（`labelMedium` Medium，tnum）。每行 18dp，行间 4dp。

### 7.3 评分分布（Canvas 柱状，高 72dp）

| 项 | 值 |
|---|---|
| 柱数 | **10**（1–10 分） |
| 绘图区 | 高 **48dp**，宽 = 可用宽（W - 32） |
| 柱宽 | `barW = (W - 9 * 3dp) / 10`（gap 固定 3dp） |
| 柱高 | `h * (count / maxCount)`，最大 48dp；count=0 画 1dp 底座 |
| 柱色 | `primary`；当前筛选分段的最高柱用 `primary` 100%，其余 `primary.copy(alpha = 0.55f)`（不换色相做强调） |
| 圆角 | 柱顶 2dp（`drawRoundRect`，`cornerRadius = 2dp` 只传 top？Canvas 无 top-only 圆角 → 用 `Path` + `addRoundRect(RoundRect(rect, topLeft=2, topRight=2))`） |
| 基线 | 1dp `outlineVariant`，`drawLine` |
| 数值标签 | **只标最高柱**（`count` 数字，11/16，`onSurfaceVariant`，柱顶上方 4dp）。10 个数字会变成噪声。 |
| 轴标签 | Canvas 下方 8dp，`Row` of `Text("1".."10")`，每格宽 = `barW + 3dp`，`textAlign = Center`，11/14 `onSurfaceVariant` |

> Canvas 里 `drawText` 需要 `drawIntoCanvas` + `nativeCanvas`，跨版本行为不稳 → **文字一律用 Compose `Text` 叠在 Canvas 外面**，Canvas 只画几何。

### 7.4 Top 标签（高 124dp）

不是云图、不是横向 chip 流。用**两列计数表**：

| 项 | 值 |
|---|---|
| 行高 | **24dp**（文字 12/16 + 上下 4） |
| 行数 | **4 行**（8 个标签） |
| 列 | 2 列，列间距 16dp |
| 单元 | `Row`: 标签文字（`bodySmall` 12/16 Normal, `onSurface`) + `Spacer(weight 1f)` + 计数（`labelMedium` 12/16 Medium, `onSurfaceVariant`, tnum） |
| 底部 mini bar | 每格底部 **2dp** 高、宽 = `count / maxCount * cellWidth`、`primary.copy(alpha = 0.30f)`、圆角 1dp。用 2dp 条代替进度条轨道，避免"填充式进度条"的仪表盘味。 |

### 7.5 月度完成（Canvas 柱状，高 54dp）

| 项 | 值 |
|---|---|
| 柱数 | 12（1–12 月） |
| 绘图区高 | **32dp** |
| 柱宽 | `(W - 11 * 4dp) / 12`，gap 4dp |
| 柱色 | 有数据 `tertiary`，空月 1dp `outlineVariant` 底座 |
| 当前月 | 柱顶 2dp 宽、4dp 高的 `onSurface` 刻度线标出（不换色） |
| 月份标签 | 下方 8dp，只在 1/4/7/10 月画 `Text`（全标 12 个会挤死），11/14 `onSurfaceVariant` |

### 7.6 单项占比的 donut（唯一允许处：详情页"我的记录"）

Canvas，`drawArc(useCenter = false, style = Stroke(width = 10.dp.toPx()))`，`sweepAngle = ratio * 360f`，起始 `-90f`，底色 `outlineVariant@0.4`，前景 `primary`；中心放 `percentage` 数字（`titleLarge` 22/28 Medium，tnum）+ 下方 `labelSmall` 单位。直径 **88dp**。
**看板里出现 donut 视为违规**（多个环并排 = 无法比较）。

---

## 8. 空状态 / 加载态

### 8.1 加载 = 骨架屏，不用 spinner

| 项 | 值 |
|---|---|
| 数量 | **6 行**（不是铺满整屏，铺满会让"加载中"看起来像"卡住"） |
| 行结构 | 与真实行**完全同构**：68dp 高、42×56 封面块、12dp 间隙 |
| 骨架块 | 封面 `RoundedCornerShape(10.dp)` + `surfaceContainerHighest`；标题条 **60% 宽 × 12dp 高**，圆角 4dp；meta 条 **40% 宽 × 10dp 高**，圆角 4dp，距标题 6dp |
| 微光 | 1200ms 无限循环，在 `surfaceContainer` ↔ `surfaceContainerHighest` 之间做颜色插值（`animateColor`，`LinearEasing`）。**不做位移 shimmer**（每帧重绘渐变 = 掉帧） |
| 首屏 | 骨架屏 |
| 分页 / 下拉刷新 | 底部 **32dp** 行内 `CircularProgressIndicator(strokeWidth = 2.dp)`，不进骨架 |
| 抽屉/详情切换 | 也走骨架，不用居中 spinner |

**禁止**：`Box(fillMaxSize, Center) { CircularProgressIndicator() }`（现 `LoadingState` 的写法）。

### 8.2 空状态 = 缩小，不占满

| 项 | 值 |
|---|---|
| 垂直位置 | 内容区顶起 **30%** 处开始（不是垂直居中） |
| 图标 | **32dp**，`outline` @ alpha 0.5 |
| 图标 → 标题 | 12dp |
| 标题 | `bodyMedium` 14/22 **Medium**，`onSurface` |
| 标题 → 说明 | 4dp |
| 说明 | `bodySmall` 12/16 Normal，`onSurfaceVariant`，`maxWidth = 240dp`，居中，最多 2 行 |
| 说明 → 操作 | 12dp |
| 操作 | `TextButton`，高 40dp，文字 `labelLarge` 14 |

**为什么缩小**：56dp 图标 + 32dp padding + 满屏空白是最典型的"AI 生成 Material"痕迹 —— 它把"没有内容"当成"一个页面"来设计。

### 8.3 错误态

与空状态同构，只把图标换成 `error_outline`（`error` @ 0.7），操作换成 `重试`。错误原文降级为 `labelSmall` 11/16 `onSurfaceVariant`，一行 ellipsis（技术信息不该占正文位置）。

---

## 9. 动效

只保留 **4 个**，其余全删。

| # | 动效 | 参数 | 为什么留 |
|---|---|---|---|
| 1 | **行按压** | `scale 0.98f`；按下 `tween(90)`，抬起 `spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)` | 唯一的触觉反馈。0.98 而不是 0.96 —— 高密度列表里 4% 收缩已经足够可感，6% 会让整行像果冻。 |
| 2 | **顶栏 scrim + 标题淡入** | 由滚动位移**直驱**（`lerp`，无独立 `animate*AsState`） | 层级切换必须跟手，任何 spring 都会产生"慢半拍"的拖影。 |
| 3 | **筛选 chip 选中** | `animateColorAsState(tween(100))`，只作用于底色与文字色 | 首屏最常点的东西，100ms 给人"已响应"的确定感，且不打断连续点击。 |
| 4 | **收藏星标** | 180ms 颜色 crossfade + `scale 1.0 → 1.12 → 1.0`（单程 `spring(MediumBouncy)`） | 全 App 唯一允许的"性格"动作。仅收藏，其他状态切换不做。 |

**删除清单（明确要求实现者删掉）**
- `staggeredIn`（`index % 12 * 28ms` 交错入场）：每次重新筛选都会重放，列表滚到底部时连续触发重组 —— 既慢又抖。
- 页面切换的 `fadeIn + slideInVertically(it/12) + scaleIn(0.95f)` 三合一：改 `fadeIn(tween(150))` / `fadeOut(tween(100))`，其余归零。三合一在 300ms 里同时改位置、缩放、透明度 = 廉价 PPT 转场。
- 底部导航 `0.7 → 1.18 → 1.0` 三段弹跳：改单段 `1.0 → 1.08` `spring(MediumBouncy)`。
- 任何 `slideInHorizontally` 页面横移、任何 `AnimatedVisibility` 包裹列表项。

**总开关**：现有 `LocalMotionEnabled` 保留，关闭时以上 4 项全部退化到静止终态（不是"变快"，是"不播"）。

---

## 10. 反模式清单（10 条，命中即返工）

1. **卡片套卡片**：列表行用卡片，外层"最近游玩"区块再用卡片包裹 → 一屏里出现两层圆角矩形。规则：**列表项与 section 容器最多一层有底/有圆角**。
2. **圆角泛滥**：给每个元素套 24–28dp（包括把 `shapes.extraLarge = 26dp` 当默认）。规则：**只有底部胶囊导航和 sheet 顶角能超过 20dp**；列表行 10dp、缩略图 10dp、海报 14dp、徽章 6dp、chip 8dp。
3. **拿字重当层级**：写 `FontWeight.SemiBold` / `Bold` / `ExtraBold`。HarmonyOS 只有 Regular/Medium 两档 → 声明全部塌成 Medium，整屏层级消失。规则：`grep -r "FontWeight\.\(SemiBold\|Bold\)" ui/` **必须 0 命中**。
4. **彩虹标签**：每个 tag 一个色相（纯爱=粉、NTR=红、汉化=绿），或硬编码 `Color(0xFF...)`。规则：`ui/screens` 与 `ui/components` 里 `Color(0x` **必须 0 命中**（`ui/theme` 除外）。
5. **渐变滥用**：渐变文字、渐变按钮、mesh 渐变背景、彩虹描边。本 App 只需要**一个**渐变：无（连封面遮罩也不要，因为文字不压图）。
6. **emoji 当图标**：用 `★ ✓ ♥ 🔞 ⏱` 代替 Material Symbols；或 Material Icons 与手绘 SVG 混用。规则：全 App 只用一套 `Icons.Rounded.*`（现有 `DownloadIcon`/`HistoryIcon` 这类自绘必须改成同风格 24dp 线性图标，`strokeWidth` 统一 2dp）。
7. **满屏居中空状态**：56dp 图标 + 32dp padding + 一整屏空白。规则：图标 32dp，从内容区顶起 30% 处开始。
8. **一卡一项的全宽卡片列表**：175dp 高封面 + 全宽 + 28dp 圆角，一屏只看 3 个（现 `GameCard` 的形态）。规则：库页默认 68dp 行。
9. **双层悬浮**：顶栏和胶囊底栏各自 `shadowElevation > 4dp`，叠出"浮起来两片"。规则：**顶栏无阴影**（用 1dp hairline），底栏 `shadowElevation = 6dp`；全 App 阴影只此一处。
10. **不可预算的行高**：列表行内用 `FlowRow` 让标签换行，或用 2 行标题 + 变量 padding，导致行高在 68/76/88 之间随机跳。规则：**行高只有 68 与 76 两档**；`FlowRow` 只允许出现在详情页与统计看板，绝不进列表。

---

## 11. Pre-flight Checklist（实现完逐条打勾）

1. **密度测量**：360×800dp 设备、库页、方案 A，**首屏完整可见 ≥ 8 行**；切方案 B **≥ 2 列 × 2 行**。截图量一遍，不是估算。
2. **间距审计**：`grep -rno "[0-9]\+\.dp" app/src/main/java/com/galstruo/app/ui/` 的数字集合必须 ⊆ `{1,2,4,6,8,10,12,14,16,20,24,32}`（14/10/6 只作圆角，20 也作 sheet 圆角）。出现 5/7/9/11/13/15/18/22/28/36 → 返工。
3. **字重审计**：`FontWeight` 只出现 `Normal` / `Medium`；`grep -r "FontWeight\.\(SemiBold\|Bold\|ExtraBold\|Black\)" ui/` 为 0。
4. **顶栏遮挡测试**：任意滚动位置暂停截图，第一个可见文字的**字框顶边** y ≥ 顶栏底边 y（56dp）；`contentPadding.top == 64.dp`（且**不含**状态栏，因为顶层 Scaffold 已补）。
5. **颜色来源审计**：所有徽章/chip/统计色都是 `MaterialTheme.colorScheme.<role>.copy(alpha = …)`；`ui/screens` 与 `ui/components` 里 `Color(0x` 为 0 命中；任意色相（尤其 60° / 90° / 150° 这三个浅亮色相）下，徽章文字对比度 ≥ 4.5:1（浅色相走 §5.2 兜底规则）。
6. **数字稳定性**：所有评分/时长/计数/统计大数字都带 `fontFeatureSettings = "tnum"`；筛切换数值时行不左右抖。
7. **动效审计**：全 App 只有 §9 的 4 个动效在跑；`LocalMotionEnabled = false` 时画面所有元素直接处于终态（不是加速播放）。
