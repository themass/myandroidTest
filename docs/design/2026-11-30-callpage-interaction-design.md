# 通话页交互设计稿 —— 「乱糟糟 / toolbar 黑白 / 拖动冲突」三刀裁决

日期：2026-11-30　状态：**设计稿，只设计不改码**；本文件不落任何实现承诺，实现按第 6 节拆分另派。
读者：通话页下一批 worker 的派活 brief 来源。
代码基线：worktree `weifu-refactor` tip `391b8f39`。所有引用行号按此 tip。

用户原话（2026-11-30）：

> 1. 「这个页面还是乱糟糟，还要把所有的弹窗和选择框啥的也设计好」
> 2. 「拖动数字人的时候，toolbar 有时候黑，有时候白，应该是设计的问题」
> 3. 「拖动数字人和对话有时候冲突，这个需要设计一下交互和 ui」

**不动的骨架（用户已认可，本稿不推翻）**：底排四键（静音 / 叫她说话（一键两义）/ 文字 / 挂断，
`CallControlBar`，CompanionCallScreen.kt:2760）与「舞台为主」的 fullBleed 布局
（`voiceStageIsFullBleed`，CompanionCallScreen.kt:327）。

---

## 0. 现状骨架（读代码所得，作为三刀的公共上下文）

主角模式（Live2D/Simple/Duix/Tao 引擎）下通话页是一摞 Box，自下而上（CompanionCallScreen.kt:468 `fullBleed`、:618-691）：

```
CallBackdrop（主题渐变 + 光晕 + 陀螺视差）        :753
 └ Box(windowInsetsPadding)
    ├ VoiceStage: soundField → avatarStage(引擎) → 底部渐变(240+108dp) → 波形 → 字幕   :1390-1500
    ├ HeroSideDrawer（右缘把手+面板）              HeroSideDrawer.kt:112
    ├ CallThemePickerDialog（色环弹窗，从收纳盒开）  :1206
    ├ 顶部 Column：112dp 顶 scrim drawBehind + HeroCallHeader（两张 GlassCard）        :660-679, :944
    └ 底部 Column（无自己的 scrim）：her pill + FX 入口 + CallControlBar              :683-691, :544-604
TextComposerOverlay（整页浮层，自己的遮罩 0xB305070F）                                :721-733, :2979
```

引擎内部再叠一层（DigitalHumanLabHost.kt）：Lottie 特效层（:549-565，**故意不加 pointerInput**）、
CPU 粒子层、lab「特效测试」浮片（:605-617，debug 门内）、「复位」胶囊（:776-790）、
DhDegradeNotice 文字（:804-818）。长按她 → `AvatarActionTray` 全屏薄纱托盘（AvatarActionTray.kt:35-120，
接线在 CompanionRoute.kt:1026-1037）。

手势全部在**唯一判定器** `avatarStageTransform`（AvatarStageTransform.kt:151-293）：
两指=捏合+平移（抬手否决 tap/长按）；单指拖过 slop=放大后平移（VRM 1x 时=轨道旋转）；
安静短按=tap（→ `bridge.onAvatarTouch` 分区互动，`stageTapRegion` AvatarStageTap.kt:14、
生产走 `TouchZoneRouter` TouchReactionModel.kt:107）；安静长按=动作托盘。
决策纯函数钉在 `AvatarStageGesturesTest`（feature-companion/src/test/java/com/openapi/ks/myapp/dh/AvatarStageGesturesTest.kt:20）。

---

## 1. 症状一：「拖动数字人时 toolbar 有时黑有时白」

### 1.1 现象与根因（已定案，此处只做设计表述）

顶栏与底排的浮片底是 **12% 透明白** `CallColors.Glass = 0x1FFFFFFF`（CompanionCallScreen.kt:227、:259），
描边 20% 白 `GlassBorder = 0x33FFFFFF`（:262）。fullBleed 下这些片直接压在 Live2D 形象画上：

- 人物深色区（深蓝帽子/外套）经过片底 → 片整体发黑；
- 白色卫衣/帽子经过 → 片被提亮到近乎看不见（白上叠白）；
- 拖动/捏合形象时画面在片底下**移动**，同一个控件的底色跟着画面连续变化——这就是用户看到的
  「有时黑有时白」。不是渲染 bug，是**半透明白色玻璃在无固定背景的画面上必然随底层漂移**的设计缺陷。

现有代码里其实已有两种解法并存：稿 03 的两张顶栏卡用 **86% 实底深夜蓝** `GlassCard = 0xDB0C1120`
（:265，用在 :972、:1024；来源=OpenDesign 03 稿 `oklch(15% .025 244 / .86)`），而**其余浮片仍停在
Glass 12%**：her 版本 pill（:563）、非 hero 顶栏的「声音」pill（:874）与「已静音」pill（:916）、
样式菜单钮（:1102）、断线横幅（:2729）、底排四键的圆底（:2856-2858）、发送钮（:3059）。
另外 DigitalHumanLabHost 自己的一层用第三种白：复位胶囊/「特效测试」片用
`Color.White.copy(alpha = 0.18f)`（DigitalHumanLabHost.kt:617、:786）——18% 与 12% 已经不是同一枚片。
顶栏有 112dp 顶 scrim（:666-674），但**底排没有任何自己的 scrim**（:683-691），底排可读性目前全靠
VoiceStage 内部那条 240+108dp 底部渐变（:1469-1479）和片自身——这正是拖动时底排先失守的原因。

### 1.2 对比度方案选项对比

| 方案 | 做法 | 优点 | 缺点 |
|---|---|---|---|
| **A. 每区固定 scrim / 顶部渐变压暗** | 形象画之上、浮片之下，常驻固定遮罩：顶部 112dp 渐变（已有，:666）+ 底部扩一条覆盖「控制条+字幕+波形」的对称渐变；片保持半透明 | 已有实现基础；舞台氛围保留；零每帧成本 | 遮罩压不住**屏幕中段**（人物胸口、帽子正是经过顶栏下缘与 FX 入口的区域）；形象整体变灰一档；片本身依然会随底层轻微变色，只是「变化被压小」而不是消失 |
| **B. 实底不透明片（统一 Chip 令牌）** | 所有浮片换一枚**近实底深色卡**：`Chip = 0xF2101731`（即 AvatarActionTray 卡片底 AvatarActionTray.kt:118 与调色弹窗底 `Color(0xF2101731)` CompanionCallScreen.kt:1222 已在用的那枚色值，alpha 0xF2≈95%）+ 1px `GlassBorder` 描边；文字色不变。片底不随画面变，对比度成为**可静态验证的常量** | 一处改对所有片；拖动/换装/换主题下读数恒定；与稿 03 已有的 GlassCard 语言同源，只是收严 alpha；无需任何运行时采样 | 形象被片遮住的部分是实底而不是玻璃——但对 30-56dp 的小片，视觉上损失远小于收益（顶栏两张 86% 卡已经证明这条路成立） |
| **C. 自适应取样** | 对片底矩形采样画面亮度，动态选深/浅片 | 理论最优 | Live2D/GL 画面（TextureView/GLSurfaceView）**采样不到内容**——AndroidView 里的渲染不在 Compose 图层里；退一步只采样得到 CallBackdrop 渐变，等于白做。运行时决策不可 TDD、不可静态验收，且正是「同一个控件底色跟着画面走」的另一半病根。风格集成文档也钉了反方向纪律（禁舞台内模糊，2026-11-29-effects-style-integration.md §5.2「GL 合成黑屏教训」） |

### 1.3 裁决

**选 B（实底 Chip 片）作为所有浮片的统一底，A 的两条固定渐变作为字幕/波形/底排区的第二层保险；明确否决 C。**

理由：① 病根是「片底 = f(画面)」，只有 B 把 f 变成常量，验收才写得出来（见 1.5）；
② B 与既有设计语言同源——稿 03 GlassCard 与 tray/dialog 已在 `0xF2101731` 一族，属于收严而非换皮，
符合 2026-11-29-effects-style-integration.md §5「重塑的是令牌化与一致性，不是换皮」；
③ C 在我们的渲染栈上物理不可达（采样不到引擎画面），不是被性能否决而是被可行性否决。

**令牌（设计定义，实现时落 `CallColors`/`ColorTokens` 单一事实源，禁再出现裸 `0x1FFFFFFF`/`White.copy(0.18)`）：**

| 令牌 | 值 | 用途 |
|---|---|---|
| `Surface.Chip` | `0xF2101731`（95% 近实底） | 一切小浮片：pill、控件圆底、菜单钮、复位胶囊、FX 入口、断线横幅、工具盒把手/面板 |
| `Surface.ChipBorder` | `0x33FFFFFF` 1px | 片的描边（把片从任何底色「托」出来，沿用现值） |
| `Surface.ChipOn` | `0x2E8B7CF6` + accent 描边 | 点亮态（状态芯片/选中行），沿用现 ChipOn（:268） |
| `Surface.Scrim.top` | 现 CaptionScrim→透明渐变，高 `HERO_TOP_SCRIM_DP=112`（:333） | 顶栏区第二层保险（已有） |
| `Surface.Scrim.bottom` | `HERO_CONTROL_BAR_DP+240` 内，透明→CaptionScrim→CaptionScrim（已有 :1471-1477），**再补底排独占的 108dp 实一档（0x99000000 常量）** | 波形/字幕/底排区第二层保险 |

**统一到所有浮片的清单（现在是什么 → 改成 Chip）：**

| 浮片 | 现底（path:line） | 裁决 |
|---|---|---|
| header 左卡（名字+计时） | GlassCard `0xDB0C1120`（CompanionCallScreen.kt:972） | 换 `Surface.Chip`（只收严 alpha，形态不变） |
| header 右卡（状态芯片 idle/listening/thinking） | GlassCard（:1024） | 同上；点亮芯片用 ChipOn |
| 声音 pill / 已静音 pill（非 hero 顶栏） | **Glass**（:874、:916） | 换 Chip |
| her 版本 pill（底排左） | **Glass**（:563） | 换 Chip |
| FX 面板入口（底排右） | GlassCard（:577） | 换 Chip |
| 样式菜单钮（三点） | **Glass**（:1102） | 入口钮换 Chip（该菜单本体按 §3.2 收编，钮随收纳盒） |
| 底排四键圆底（静音/叫她说话/文字） | **Glass**（:2856-2858） | 换 Chip；挂断保持实色红渐变（:2940-2945），它本来就不是玻璃 |
| 复位胶囊 | White 0.18（DigitalHumanLabHost.kt:786） | 换 Chip |
| 「特效测试」lab 片族 | White 0.18/0.07/0.32/0.42（DigitalHumanLabHost.kt:617、660-745） | debug 层同样换 Chip（禁用态差异用描边+文字 alpha 表达，不再用底 alpha 表达） |
| 工具盒把手/面板 | `0x990B1122` / `0xCC0B1122`（HeroSideDrawer.kt:177-178） | 把手升 alpha 到 Chip（把手最常压在人物手臂上，是黑白漂移的另一个现场） |
| 断线横幅 | Glass（:2729） | 换 Chip |

### 1.4 关键状态

- **静止/默认**：Chip 片 + 顶/底 scrim，人物完整度不变（片面积合计 <6% 屏）。
- **拖动/捏合进行中**：片**不许**有任何跟随、透明度变化或高亮——只有片底下的画面在动。这是「控件是控件、舞台是舞台」的底线。
- **主题切换（含自定义色相、OLED 纯黑）**：Chip 是不透明底，与 CallTheme 完全解耦，切任何主题片上文字对比度不变——这是 B 方案顺带买到的性质。
- **reduced-motion / 动画缩放=0**：Chip 是静态属性，无降级问题（对齐全局 reduced-motion 纪律）。

### 1.5 验收点

1. **静态对比度**：文字 `TextPrimary #F3F5FF`（:250）在 `0xF2101731` 上、`TextSecondary #A3ADCB`（:253）在同底上，均 ≥4.5:1（可写成纯函数/JVM 测试钉死，同 CompanionCallStageLayoutTest 的纪律）。
2. **不变量测试（本刀的正题）**：把「片底颜色」从画面解耦——对每张浮片，构造 Live2D 帧 A（深色前景）与帧 B（白色卫衣）两张真机截图同位置取样，片底色差 ΔE ≤ 阈值（建议 ≤3）。取证口径沿用 /tmp/verify-20261130/111-bar-new-build.png 的截图法，新增「拖动中途」连拍帧。
3. grep 闸：`CallColors.Glass` 与 `Color.White.copy(alpha =` 在通话页浮片处不再出现（仅允许留给波形/光晕等真正的半透明绘图）。
4. 真机回归：白卫衣模型（ATRI/林澈）+ 深色帽子模型各拖动一轮，顶栏/底排/复位胶囊全程无「变白消失 / 变黑」现象（对照 111-bar-new-build.png 现状）。

---

## 2. 症状二：「拖动数字人和对话冲突」

### 2.1 症状拆解

冲突实际是三个叠在同一块屏幕上的问题：

1. **触点归属含糊**：舞台 pan/pinch 的 pointerInput（`avatarStageTransform`，挂在引擎视口 Modifier 链上，DigitalHumanLabHost.kt:430/445/491）、「点她互动」（tap→TouchZoneRouter/AvatarStageTap）、字幕文字浮层（CaptionStack，CompanionCallScreen.kt:1486，**当前无 pointerInput，是纯被动层**）三层叠在人物身上。手势仲裁本身在 2026-11-23 已经收口成唯一判定器（AvatarStageTransform.kt:121-149 的注释就是那次的战果），**但「哪些屏幕区域属于舞台」从未被定义过**——判定器挂在引擎视口上，等于「除顶栏/底排外全是舞台」，字幕带、波形带也是舞台。
2. **字幕跟着画面打架**：字幕浮在形象身上（CharacterHero 模式，:1486-1496），坐在一条 240+108dp 的底部渐变上；拖动人物时人物从字幕底下滑动，字幕文字本身不动但**可读性随人物明暗滑动**（症状与 §1 同根但表现不同：这里是正文级文字，比 pill 更受害）；同时字幕区里的纵向滑动（用户翻历史，CaptionStack 的 LazyColumn 滚动 :1800-1846）和舞台拖拽发生在视觉同一区域，用户分不清「这根手指是在翻字幕还是在拖她」。
3. **拖动与打字互斥没有明说**：TextComposerOverlay 打开时是整页遮罩（:3004-3009，点空白关闭），遮罩吃掉了页面点击，但**没吃舞台的捏合**——舞台 pointerInput 在遮罩之下、遮罩只 `detectTapGestures`；两指在键盘开着时仍能捏动人物，视觉上「人在键盘后面缩放」。

### 2.2 裁决一：触点分区 —— 「三条水平带 + 唯一判定器」原则不变，把带画出来

**不改手势仲裁代码结构**（唯一判定器是既有正确决策），只定义**每根手指落在哪条带、这条带上允许什么**：

```
┌─────────────────────────────────────┐
│ 带 1 信息带（顶栏，含系统栏+112dp）      │  触点：header 卡、菜单钮 —— 卡片自己的 clickable
│   人物经过带 1：不响应任何拖拽            │  舞台手势：不接收（今天引擎视口 fillMaxSize，
├─────────────────────────────────────┤   带 1 实际压在视口上——裁决：带 1/带 3 内落指不进入判定器）
│ 带 2 舞台带（中部）                      │
│   两指：捏合缩放（1..4x）                │
│   单指·未放大：点她 = 分区互动（tap）      │
│   单指·已放大：拖 = pan（clamp 到画内）    │
│   安静长按：动作托盘                      │
├─────────────────────────────────────┤
│ 带 3 阅读带（字幕+波形，底排之上）        │  单指纵滑 = 翻字幕（LazyColumn 优先）
│   底排四键自成一档（现有 clickable 区）    │  单指横滑/两指 = 不接管（透传舞台）
└─────────────────────────────────────┘
```

规则（全部可实现为判定器外的纯函数，沿用 `stageTapDecision` 风格，AvatarStageTransform.kt:65-76）：

- **R1 落带即定身份**：手指 `down` 落在带 3 → 这笔是「阅读」：纵向分量优先给字幕列表，
  永不触发 pan/tap（她不会被「翻字幕」误触）；落在带 2 → 维持现有唯一判定器语义一字不改；
  落在带 1 → 只有卡片自身控件响应，舞台不接收（防止把 header 卡当成「人物的一部分」拖走）。
- **R2 带 3 只读纵滑，横滑透传**：字幕带高度有界（现 `heightIn(max=150)` + `padding(bottom=218)`，:1494-1496），
  其中横滑/捏合仍归舞台——用户「按住人物胸口往两边抹」是缩放意图不是翻页意图。
- **R3 带界就是命中界，不是绘制界**：视觉上一张卡可以压进带 2（比如顶 scrim 延伸），
  触点分区按矩形判定，禁止「看起来在带外、touch 在带内」的错位（现 HeroSideDrawer 把手贴右缘
  跨三条带，裁决：把手及其面板自成一档「工具列」，其矩形内全部 clickable，舞台不接收）。

### 2.3 裁决二：字幕在拖动中的让位规则 —— 「固定带 + 拖动压暗 + 停手恢复」

1. **字幕钉死在阅读带内，位置永远不动**（已经是屏幕坐标，保持；禁止未来把字幕 `graphicsLayer` 挂到 stage——「拖她时字幕跟着晃」这条投诉就此封死）。
2. **stage 变换进行中（scale/offset 任一在动）→ 字幕带进入「让位态」**：
   - 文字不位移、不改内容（位移=晃，改内容=丢信息，都不做）；
   - 带底阅读衬底从当前状态**加深一档**（带内加 60% 黑衬底，动画 240ms——与 caption 淡入 260ms（`CAPTION_FADE_MS` :345）同步）；
   - 最新一句以外的旧句 alpha 再乘 0.6（现有 0.82/0.68 梯度 :1852-1856 基础上整体退让），最新句保持全亮。
3. **停手（stage 快照连续 ~160ms 无变化）→ 恢复常态**。让位态不改变 followTail/滚动状态——用户停在历史哪句就还在哪句。
4. **波形在拖动中同样让位**：波形条 alpha 0.78（:1448）再乘 0.5——「一屏只保留一组运动元素」是本页既有纪律（CompanionCallScreen 文档注释），拖动中唯一的运动元素应该是**人**。
5. 带内衬底加深与 §1 的 Chip 是同一族语言：**对比度靠常驻衬底保证，不靠采样、不靠动态调色**。

### 2.4 裁决三：拖动与打字互斥 —— 「键盘升起 = 舞台手势冻结」

- `composerOpen == true`（CompanionCallScreen.kt:458）期间，舞台判定器整体 **冻结**
  （`avatarStageTransform(state, enabled = …)` 语义，实现时加一个 enabled 入参即可，不改仲裁内部）：
  捏合/pan/tap/长按全部不响应。键盘+缩放的画面同时动必然读不过来。
- 冻结是**非破坏**的：stage 的 scale/offset 保持原值，关闭浮层后继续。复位胶囊在冻结期照常可点（它是控件不是手势）。
- 互斥是双向的：composer 打开时点她不再触发互动（现遮罩已挡住 tap，但靠 z 序碰巧挡住——写明为规则）。
- 「文字」键激活态已有高亮（`composerOpen` 传入 CallControlBar :2778），冻结不需要额外解释文案；但挂断键在 composer 内仍要可达
  ——现遮罩盖住底排，挂断只能「点空白关浮层再挂」。**裁决：composer 卡片右上角加一个明确的「关闭」X**，
  比「猜点空白」少一次学习（现依赖 :3002 的「点空白关闭」隐式契约）。

### 2.5 验收点

1. **分区纯函数可 TDD**：`bandOf(y)`（三条带 + 工具列）与「composer 开启则手势冻结」判定
   写成纯函数，进 AvatarStageGesturesTest 同目录新测试类；带界断言用 dp 常量（复用 `HERO_TOP_SCRIM_DP` /
   `HERO_CONTROL_BAR_DP`，:330/:333），不新增魔法数。
2. **翻字幕不误触她**：真机在字幕带内做 8 次纵滑，`DhStage` 日志（AvatarStageTransform.kt:24 STAGE_LOG_TAG）
   零 tap、零 pan；舞台 scale/offset 不变。
3. **拖动让位可见性**：拖动连拍帧里字幕带对比度 ≥ 静止态同值（同 §1.5-2 的取样法），旧句退让、最新句全亮。
4. **打字期冻结**：composer 打开时两指捏合，日志 `DhStage` 无 gesture 行、画面不变；关闭 composer 后捏合恢复。
5. 「换形象」进行中（`swapping`，DigitalHumanLabHost.kt:795-803）同样冻结舞台手势——换形象瞬间误触会把人晃没。

---

## 3. 症状三：「弹窗和选择框没设计好」—— 弹窗统一语言

### 3.1 现状盘点：六个弹出物、三套皮肤

| 弹出物 | 形态 | 现皮 | 问题 |
|---|---|---|---|
| `FxPanelSheet`（FxPanelSheet.kt:64） | ModalBottomSheet | Material 浅色主题 sheet + 内部自绘行 | 通话页唯一用 MaterialTheme 的浮层，与深色玻璃语言脱节；行密度、原因展示是全页最好的一份（见 3.4），**语言反而最不像家人** |
| `WaveStyleMenu`（CompanionCallScreen.kt:1083） | M3 `DropdownMenu`（:1111） | Material 浅色下拉，六段混排（形象/试听/底部波形/粒子/实验室/中央特效） | 浅底 popup 压在深色页上像系统弹窗；「形象」引擎切换塞在下拉里，和收纳盒的「换形象」行并存重复；段无滚动脉，条目长了截尾 |
| `CallThemePickerDialog`（:1206） | 自绘 Dialog（底 `0xF2101731` :1222） | 自家 Card 皮 | 皮其实是对的（就是 §1 的 Chip 族），但遮罩/圆角/按钮排布与 tray、sheet 各写一份 |
| `AvatarActionTray`（AvatarActionTray.kt:35，长按触发） | 全屏薄纱（`0x66000000` :117）+ 底部 Card | 自家 Card 皮 | 「长按她」是隐藏入口，托盘出现没有来源指示；内容与收纳盒的换装/换形象重复一份（接线注释 CompanionRoute.kt:948「托盘仅保留聊天类动作」，但组件签名还留 wardrobe 参数 :40-44） |
| `HeroSideDrawer`（HeroSideDrawer.kt:112） | 右缘把手+横向展开面板 | 第三族色值（`0x990B1122`/`0xCC0B1122` :177-178） | 固定 248dp（:176）行多了裁切；行禁用态只有文字变灰、无统一原因槽 |
| `HerDetailSheet`（HerDetailSheet.kt:45，「她长什么样」第二层） | ModalBottomSheet | Material 浅色 | 与 FxPanelSheet 同类不同皮；「使用这个形象」禁用原因走 `herSelectability`，展示口径与 FX 行不一致 |
| `TextComposerOverlay`（:2979） | 自绘整页浮层（遮罩 `0xB305070F` :3007） | 自家 | 唯一有「遮罩+底部升起」正确体验的一个，可作为基线 |

（「形象/声音选择」「试听行」不是独立弹窗：它们散在 WaveStyleMenu 的「形象/调试·本地试听」段
（:1113-1131）与收纳盒行（HeroSideDrawer.kt:70-91）里——正是「各弹各的」的形态。）

### 3.2 裁决：两型一档，禁第四型；下拉菜单在通话页退场

- **型 A · 底部抽屉（sheet）**：「浏览/选择」类全部收进来——FX 面板、换形象、波形样式、背景调色。
  统一规格：M3 `ModalBottomSheet`（保留其系统级 scrim 与下滑关闭手势），内容皮换深色 Chip 族
  （标题 `titleMedium` + 分段 `labelMedium`，即 FxPanelSheet 已有的 `SectionTitle` :264-271 结构，
  它升级为全页模板）；`heightIn(max = 屏高−40%)` 内 `verticalScroll`（FxPanelSheet :115-119 已是这个形状，抄它）。
  入口在通话页一律是底排/收纳盒里的 Chip 片钮，**弹出方向全部向上**。
- **型 B · 上下文卡（tray）**：「对当前对象做一下」类——长按她的动作托盘。保持全屏薄纱 + 底部 Card，
  但 Card 皮、行规格、禁用态与型 A 完全同构（它们已经是同一族色，只差对齐）。
- **一档 · 工具盒（HeroSideDrawer）**：不是弹窗，是常驻把手+面板；只放**低频但常用**的开关行。
  它的样式/引擎内容从 WaveStyleMenu 收编过来后，它就是通话页唯一的「设置类」入口。
- **禁第四型**：通话页不再新增 `Dialog`/`DropdownMenu`。WaveStyleMenu 的处置：三点钮并入工具盒把手区，
  波形样式四选项+粒子成为收纳盒两段；「形象」引擎切换行合并进「换形象」一条（收纳盒现 SWITCH_MODEL 行
  :70-75 已是正确落点）；「调试·试听」两行保持只进 debug（`previewAvailable` :88-91）；
  「实验室·人脸贴纸」进工具盒末段并沿用现生产口径（FX 面板一键开相机已在生产，CompanionRoute.kt:1094-1101）。
  CallThemePickerDialog 降级为型 A sheet 里的一段（色环+预设排+完成/取消），不再是独立 Dialog。

### 3.3 进入/退出动效（全部落 MotionSpec 令牌，风格集成文档 §5.3 已钉）

| 物 | 进入 | 退出 | reduced-motion |
|---|---|---|---|
| 型 A sheet | M3 默认（spring 上浮 + scrim 淡入） | 下滑 + 淡出 | 系统动画缩放=0 时直开直关（M3 自带） |
| 型 B tray | 卡 translateY +16dp→0，220ms `ease (.16,1,.3,1)`；scrim 淡入同长 | 180ms 反向 | 无位移，仅淡入淡出 |
| 工具盒 | 现 expandHorizontally+fadeIn 220/180ms（HeroSideDrawer.kt:137-141）保持 | 同左 | 直接显隐 |
| composer | 现 fadeIn 160 / fadeOut 120（CompanionCallScreen.kt:721-726）保持 | 同左 | 直接显隐 |

**同一时刻只允许一个型 A/B 在场**（现状态各自为政：composerOpen:458 / drawerOpen:460 / themePickerOpen:463 /
fxPanelOpen(CompanionRoute.kt:1065) / actionTrayOpen(CompanionRoute.kt:564)）。裁决：规则不是代码互斥表而是**入口纪律**——
打开任一型 A/B 时，其余型 A/B 若在场先关；工具盒把手常驻，但「盒展开」不算型 A/B、可共存
（打开 tray 时盒保持）。挂断永远最先可达，任何弹层不遮挂断（tray 卡片已 `padding(bottom=132)` 让开底排，
AvatarActionTray.kt:62 ——这个让位量升级为所有型 B 的统一常量）。

### 3.4 禁用态 = 「不隐藏、显示原因」的推广（FxStickerPanelTest 钉的纪律）

`FxStickerPanelTest`（feature-companion/src/test/java/com/openapi/feature/companion/fx/FxStickerPanelTest.kt:20）
钉死的三条，全部推广为通话页所有选择面的通则：

1. **四态齐**：加载 > 失败 > 空 > 列表——空态不隐藏整节（「看不见这一节存在」是历史投诉的一半，测试注释原文）。
   落点：FX sheet 已是模板（:139-177）；换形象行组（`Live2dModelChoice`）、引擎列表照搬同一行组，
   「本机只有一个形象」时显示 `modelSwitchHint`（现 HeroSideDrawer :70-75 已这样做，保持并推广）。
2. **认不出的列出来但 enabled=false 带原因**（崩溃闸语义，测试 :56-76）：所有行 `enabled=false` 必须带
   `unavailableReason` 或等价槽（`Live2dWardrobeRow.disabledReason`、`DrawerRow.enabled` HeroSideDrawer.kt:44-52、
   `AvatarAction.disabledReason` AvatarActionTray.kt:101 都已有），原因文案走 string 资源（`fxReasonText` 模式 :299-307）。
3. **能一键补救的不只置灰**：相机没开给「开启人脸相机」按钮（FxPanelSheet :185-197）；
   这条写成通则——禁用行旁边若存在**端上可自助**的补救动作，必须给按钮而不是只写原因。

### 3.5 选项密度与滚动

- 行最小高 44dp、标签 13-15sp（现 FX 行 :220-259 与收纳盒行 13sp 已在此带内），段标题 `labelMedium`。
- 单选行=「✓ + 标签」，开关行=真 `Switch`（氛围特效「再点会停」的既有裁决，FxPanelSheet 注释 :128-131 保持）。
- 滚动策略：sheet 内一节一节纵向滚（单一滚动容器，禁嵌套滚动）；工具盒把手常驻、面板
  `heightIn(max)` 改为「屏高−40%」（替换固定 248dp，HeroSideDrawer.kt:176），行数增长不裁切；
  调试面板（lab）同样规则（DigitalHumanLabHost.kt:624 现 460dp 同理收口）。
- 危险项（挂断语义）不进任何 sheet：保持底排唯一红色出口（HangUpButton 注释 :2907-2920）。

### 3.6 验收点

1. 通话页弹出物计数从 6+ 收敛为 **型 A ×3（FX/样式/背景，其中样式与背景可同 sheet 分段）+ 型 B ×1（tray）+ 一档（工具盒）**；grep 通话页路径内 `DropdownMenu`、新增 `Dialog` 为零。
2. 每个选择面的「空/失败/加载/列表」四态有 Robolectric 或纯函数测试钉住（照 FxStickerPanelTest 样式）；
   每条 `enabled=false` 行必有非空原因（可写成对行数据类的断言）。
3. 弹出/关闭真机录屏对 MotionSpec 表（§3.3），动画缩放=0 复跑一遍仍可读。
4. 换形象入口在 UI 上只剩一处（工具盒 SWITCH_MODEL）；tray 不再出现换装/换形象行（组件签名里的
   wardrobe 参数随之删）。

---

## 4. 「乱糟糟」总体层级：常驻 / 收纳 / 浮层

不动骨架（底排四键、舞台主体、两张 header 卡），只重排**其余东西的层级**：

### 4.1 常驻（永远在场，全部 Chip 皮）

- 两张 header 卡（名字+计时 / 状态芯片）+ 顶 scrim —— 现状保持。
- 底排四键 + her 版本 pill + FX 入口 —— 现状保持（用户认可的骨架）。
- 字幕带（阅读带）+ 波形 + 底部渐变 —— 现状保持，加 §2.3 让位态。
- 工具盒**把手**（右缘一枚 Chip）—— 从「‹/›」裸文字（HeroSideDrawer.kt:135）升级为 Chip 片。
- 复位胶囊（仅 `isZoomed` 时出现，DigitalHumanLabHost.kt:777）—— 条件常驻，语义正确（它是缩放的「undo」），换 Chip 皮。

### 4.2 收纳进工具盒（低频常用、非弹窗，一条一动作）

按「关于她 / 关于画面 / 关于调试」三段：

```
关于她     换形象 · <model> →（含「只推了这一个形象」提示态）
           换装 · <轴>=<值>（Live2D 时）
           声音 · <label>（只读行，接口未开的禁用态+原因）
关于画面   字幕 · 开/关
           波形样式（原 WaveStyleMenu 两段收编为两条入口行，点开=型 A sheet 分段）
           背景 · <主题名/自定义 N°>（点开=型 A sheet 分段，原 Dialog 降级）
关于调试   试听 用户/AI（仅 debug 门）
           人脸贴纸小窗（生产口径保持，CompanionRoute 现逻辑）
```

收纳盒规则：一行一个动作、行尾显示当前值（现 `heroDrawerRows` 已是这个语义，HeroSideDrawer.kt:60-108 是纯函数）；
段间用 `MenuSectionLabel` 同款分隔（CompanionCallScreen.kt:1359）。

### 4.3 浮层（有打开/关闭态，全部走 §3 的类型规格）

- 型 A：FX 面板 / 样式+背景 sheet（可合一张，分段）/（未来若有）贴纸选择独立层。
- 型 B：长按动作托盘（内容瘦身为**聊天类动作专属**；换装/换形象移出——理由：它们与
  工具盒重复，且「长按她」的发现成本应该只用来解锁「对她说话」这一件事）。
- 整页浮层：composer（唯一）。
- **一屏最多一个型 A/B；composer 与型 A/B 不同时**。

### 4.4 lab/debug 层（不在生产层级里）

DigitalHumanLabHost 的「特效测试」浮片族（:605-760）保留 lab 门内原功能，仅换 Chip 皮与原因展示；
它的存在不改变生产页的层级结论（`DhLabGate` 生产关）。

### 4.5 层级裁决背后的取舍

「乱」的来源不是元素多，而是**同一功能出现在两个地方、同一控件有两种皮、弹出物无方向语言**：
换形象三处（三点下拉「形象」段 / 收纳盒 SWITCH_MODEL / tray 换形象行）、白玻璃三种 alpha（12%/18%底+20%描边）、
弹出方向五样（下拉向下、sheet 向上、Dialog 居中、tray 底部升起、工具盒向左）。
本稿把「找东西」收敛成三条肌肉记忆：**顶部读她 → 底部做动作 → 右缘调画面**；弹窗只有向上（A）和从她身上长出（B）两种。

---

## 5. 与既有裁决的关系（不冲突声明）

- 稿 03（OpenDesign「通话页按稿重做」，见 docs/design/2026-11-29-effects-style-integration.md 开头与其 §5）
  的两卡 header、状态芯片组、FX 正式入口不挂 DhLabGate——本稿原样保留，只统一皮。
- 2026-11-29-effects-style-integration.md §5：MotionSpec 单一事实源、深度三层制（L0 舞台/L1 玻璃浮层/L2 描边）、
  reduced-motion 覆盖一切——本稿 §1 的 Chip 即 L1 的收严实例，§3.3 动效表全部引用 MotionSpec 令牌。
- 唯一判定器（AvatarStageTransform）与其两指优先、抬手仲裁语义：**不改结构**，只在外围加带界与冻结开关
  （2026-11-23「捏合必死」战果不可回退）。
- 「一屏只保留一组运动元素」纪律：§2.3 的拖动让位就是这条纪律在舞台变换场景的延伸。
- her 包/payload 契约（stickers/touch_zones/rights）与本稿无交集，触点分区不预设新区域语义。

## 6. 落地拆分建议（另派 worker 时用，本稿不实现）

1. **P0 Chip 令牌 + 换皮**（§1）：CallColors 增令牌、浮片换底、grep 闸+对比度纯函数测试。可与 2 并行。
2. **P0 触点带 + 冻结**（§2.2/2.4）：`bandOf`/冻结判定纯函数 + 判定器加参；AvatarStageGesturesTest 扩例。
3. **P1 字幕让位态**（§2.3）：stage 快照流驱动衬底动画；Robolectric 断衬底 alpha 态。
4. **P1 弹窗收编**（§3.2-3.5）：WaveStyleMenu→工具盒、theme Dialog→sheet 段、tray 瘦身、把手升 Chip。
   此项与 1 有交集（都碰 CallColors/CompanionCallScreen），排在 1 之后。
