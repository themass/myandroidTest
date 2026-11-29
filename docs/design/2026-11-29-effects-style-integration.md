# GitHub 热门效果/前端样式 × 我们 App：逐条分析、集成判定与重塑方案（2026-11-29）

状态：调研+设计文档，未实现任何 UI。基线：`origin/weifu-refactor` tip `acdfb036`。
读者：下一批特效/样式 worker 的派活 brief 来源；OpenDesign 03（通话页按稿重做）的样式决策输入。
前置阅读：
- [`2026-11-23-换装抽象与特效层设计.md`](2026-11-23-换装抽象与特效层设计.md)（FX 层架构红线）
- [`2026-11-28-open-source-fx-pipeline-design.md`](2026-11-28-open-source-fx-pipeline-design.md)（开源特效四段管线定位）
- [`../perf/2026-11-28-p0-03-measured.md`](../perf/2026-11-28-p0-03-measured.md)（性能预算实测）
- 共享笔记 `gh-trends-native-rendering-20261123.md` / `gh-trends-web-rendering-20261123.md`（上一轮 GitHub 趋势调研）

## 0. 一句话结论

**清单 28 项里没有一项需要「把库打进 APK」。** 判定分布：12 项手法移植（原生 Canvas/AGSL/Compose spec 重实现）、6 项制作侧工具（不进设备）、5 项只借鉴视觉、5 项不采纳或来源无法核实。最高价值的不是任何单个特效，而是 ui-moments 那套**跨 54 个组件自洽的动效令牌**（spring/press/reduced-motion 纪律）——它直接补上我们目前缺失的 MotionSpec 层，且全部 MIT、可核、时序参数已给定。

**许可硬闸警告（与抓取模型未审计同类）**：React Bits 是 MIT+Commons Clause（禁止组件本体的再分发/移植版售卖）；Mobbin 截图专有、仅订阅内查看，**不得入库、不得再发布、不得用于训练**；Particleify 引擎闭源黑盒，导出物是嵌了许可引擎的 HTML bundle，永不进 APK；「Limns」在 GitHub 与公开网络**检索不到可核实来源**——只允许概念借鉴，不允许任何资产搬运。逐条见 §7。

**2026-11-30 追加（用户点名「three.js 和 GitHub 上很多炫酷粒子和 3D 效果我都没见到」）**：补 §9 = three.js 粒子生态 11 项 + 3D/VRM 侧 7 项，逐条一手许可 + 原生等价物写法与 API 下限。两条新硬闸：**The Book of Shaders 是「All rights reserved」私有约（连 display/share 都禁），不是 CC**；**Shadertoy 未标注的 shader 默认 CC BY-NC-SA 3.0（terms 快照 2019/2023 措辞一致）——NC+SA 与闭源 APK 直接冲突**。一条现状雷：spine-webgl 专有运行时与 36MB TalkingHead 资产已在 main assets 里进 release（§7.14）。判定写死：**正式舞台禁止 WebView 渲染特效/形象**——依据是验收机上 WebView 出画只能走 `toDataURL` 帧搬运（实测）+ 通话页 CPU 已 146.1%/150% 顶线；且这条纪律**目前在代码里没有闸**（§9.4 给出注册链证据）。AGSL 粒子转正按用户要求排 P0，拆成 a/b 两半：Canvas 粒子现在可收口，AGSL 四条正向验收在无 API 33+ 设备前是 **BLOCKED 不是 PASS**。

## 1. 我们的渲染栈基线（判定坐标系，均为仓库已核实事实）

| 层 | 现状 | 位置 |
|---|---|---|
| 舞台特效 | Lottie 白名单叠加层：`FxAssets`(16 条词表) + `LottieFxLayer`(预缓存/去重/锚点) + `FxRenderPolicy`(reducedMotion/particles 降级) | `feature-companion/…/fx/` |
| 触发 | 唯一路径 cmp.cue → gesture/gestureSeq → `StageEffectMapper`；无第二总线 | 同上 |
| 程序化渲染 | GLES3 粒子（≤512 点）、AGSL `RuntimeShader` 光环、Three.js(WebView) —— 全部只在 **debug Lab**，release 物理不存在 | `app/src/debug/…/fxlab/` |
| 相机贴纸 | MediaPipe 关键点 + 自研锚点纯函数 + Lottie 贴纸 | `feature-camera-fx/` |
| 角色 | Live2D(主线) / Compose 分层立绘(Simple) / Duix / Tao | `feature-companion/…/avatar/` |
| 设备现实 | 验收机 ADY-AL00 = **API 31**。AGSL=API33 门槛；任何新效果必须带 <33 降级路径 | perf 笔记 §0 |
| 帧预算 | LIVE2D 全进程 CPU 146%/150% 已顶线；SIMPLE(Compose) 档 CPU P95 26ms 无余量；同时特效 ≤3 实例、全画幅 ≤1 | perf 文档 §5 |

**判定口径三选一**：直接移植库（Web 库一律排除，判定只可能发生在 Kotlin 库上）/ 移植手法用原生实现 / 只借鉴视觉。另加一类「制作侧（不进设备）」：只在电脑上当产线工具。

## 2. A 组 · 动效/渲染引擎与库（13 个仓库，逐条）

License 核实方式统一为：GitHub REST `GET /repos/<r>/license`（取 SPDX+路径）**加** `raw.githubusercontent.com/<r>/<branch>/<path>` 抓全文逐字确认（2026-11-29 当日，15 仓库全部拿到全文；两轮独立审计交叉复核结论一致，抓取件存 `/tmp/licaudit/` 供复核）；活跃度=同 API 的 `archived/pushed_at`——**15 仓库全部 archived:false**，停滞风险只有 Proton（2026-03 起沉寂，且其 MIT 版权方是匿名的 "Proton authors"）与 motion-canvas（2026-07）。two.js 默认分支是 `dev`，钉版本时 raw URL 别写 main。

| 项目 (★/最近push) | 它是什么·核心手法 | License（一手核实） | 判定 | 理由与去向 |
|---|---|---|---|---|
| **Remotion** (76.5k/11-28) | React 里用代码确定性渲染 MP4：interpolate/useCurrentFrame 时间线 | **非标准双层商业许可（非 OSI 开源）**（LICENSE.md+官方 FAQ 全文）：免费档=个人/**≤3 人**企业/非营利；**划线按人头聚合**（集团、外包、客户拥有项目时并入客户人数），**豁免只看人头不看用途**——≤3 人时内部/自动化渲染明确免费（FAQ：any number of renders），≥4 人连内部使用都要买；≥4 人须 Company License（Automators 档 $0.01/render、$100/月最低、5.0 起强制遥测）；禁止把其代码改售后再授权、禁止替用户渲染其上传的 Remotion 工程；compositor 内嵌 **GPLv2+ FFmpeg 二进制**；**license 不授予编解码器专利**；**npm 包许可分裂**（核心包 SEE LICENSE IN LICENSE.md，`@remotion/studio`/`paths`/`shapes` 等纯 MIT——将来 SBOM 会两种都有）；LICENSE.md 自述 5.0 条款将变 | **制作侧候补**（不进设备） | 数字人宣传片/口播包装的产线候选之一；是否够免费档**必须法务按我们实体人数+聚合口径判定**——不够就买或直接用 hyperframes（Apache-2.0，见 web 侧调研 20261123）。运行时零关系 |
| **Shifty** (1.7k/11-14) | JS tween 引擎：tween/timeline/stepper、插值函数表 | MIT（LICENSE-MIT 原文） | **只借鉴（API 形状）** | Compose `Animatable`/`AnimationSpec`/`spring` 已覆盖其全部能力面；其 timeline/stagger 的 API 组织方式在写 MotionSpec 时可参照。不移植 |
| **Manim 社区版** (43.1k/11-29) | Python 数学动画引擎（3Blue1Brown 血统），Scene/mobject/缓动 | MIT（LICENSE 原文） | **制作侧，暂不采纳** | 教学/讲解视频产线候补；当前教学场景在退场线，无需求不储备成本。不进设备 |
| **Motion Canvas** (20.6k/07-02) | TS 场景化动画视频框架（声明式 scene+slide，编程讲解向） | MIT（LICENSE 原文） | **制作侧，暂不采纳** | 同上；节奏已放缓（4 个月没 push），储备优先级低于 hyperframes。不进设备 |
| **Anime.js** (75.3k/11-02) | JS 动画库 v4：timeline、stagger（含 grid stagger）、interpolate/spring | MIT（LICENSE.md 原文） | **移植手法（stagger 参数形式）** | `stagger(index, {grid, from:'center'})` 的写法直接映射成我们 KeyframesSpec 的 `delayMillis` 生成函数——放进 MotionSpec（§6）。库本身不移植 |
| **TweenJS/tween.js** (10.2k/11-27) | 经典 JS tween：Easing 方程集 + update 循环 | **MIT**（GitHub SPDX 报 NOASSERTION 是误报；原文两个版权方：Tween.js authors + **easing 方程 © Robert Penner**） | **不采纳** | Penner 缓动就是 Compose `FastOutSlowIn` 的同族祖先，零增量。留档 |
| **Lume** (1.6k/09-08) | 用 HTML 自定义标签搭 WebGL/Three 3D 场景 | MIT（LICENSE 原文） | **不采纳** | 我们 3D 路线已拍板 Filament（fx-pipeline 设计 §6）；Lume 只在浏览器活。留档 |
| **Two.js** (8.8k/11-25) | 统一 2D 绘图 API（SVG/Canvas/WebGL 三后端）、路径布尔、场景图 | MIT（LICENSE 原文） | **只借鉴** | Compose `Path`/`DrawScope` 已是同级抽象；其路径变换思路在画 Bloom 花瓣/卵石 blob 时参考。不移植 |
| **Konva** (15.1k/11-25) | Canvas 场景图+事件层（layer/node/hit region/z-order） | **MIT**（GitHub NOASSERTION 误报；原文 Eric Rowell/KineticJS + Anton Lavrenov 两段版权） | **只借鉴（分层范式）** | Compose 的层合成模型天然就是它说的东西；`LottieFxLayer` 已经是「特效层是 Box 兄弟」的同款设计。不移植 |
| **Godot Engine** (121k/11-26) | 完整开源游戏引擎（场景树/粒子/GPU shader/编辑器） | **引擎代码 MIT**（LICENSE.txt 全文确认，22 行无尾段）；但**非 MIT 台账不在 LICENSE.txt 而在 `COPYRIGHT.txt`**（109 个 Files: 段：BSD-3/Apache/Zlib/**OFL 字体**/MPL/BSL/Unicode/FTL/IJG…；glslang 条目内引「GPL3+bison 例外」但**无一个文件段是 GPL**；`misc/logo/*`=**CC-BY-4.0**——Godot logo 不能无署名当我们图标）；不存在 `EXCEPTIONS.md`（两轮全树检索证实从未存在） | **不采纳（引擎思想都不值）** | 「用引擎思想」的对应物（场景树/粒子）我们已有且更贴 Compose；把 Godot runtime 塞进现有 App = +40 MB APK + 双窗口输入仲裁冲突，与「特效叠加层不碰 GL」架构红线直接冲突。真 3D 走已拍板的 Filament。产物侧：Godot MIT 无 copyleft，将来若做游戏化子产品它是最干净的（届时扫 COPYRIGHT.txt+thirdparty/README.md 而非只看 LICENSE.txt） |
| **Babylon.js** (26.5k/11-27) | WebGPU/WebGL 3D 引擎（节点材质/PBR/粒子） | Apache-2.0（license.md 全文；注意 §4 NOTICE 保留义务——根+每包都有 NOTICE.md，引入需进三方清单；§6 商标不授权） | **不采纳** | WebView 已拍板不做生产渲染后端；原型工具链 Three.js 一份就够，不建第二条。留档 |
| **Proton** (2.6k/03-06) | 2D/3D 粒子引擎：Emitter rate/life/span + 物理行为(重力/涡旋/惯性) + 数组形状发射 | MIT（LICENSE 原文）；已 8 个月没 push，**半停滞** | **移植手法（emitter 参数模型）** | 我们的 `FxParticleSim`（debug Lab 已有）缺的正是「Emitter/Behaviour 参数表」这套词汇——把它抄成参数 schema（不抄代码），做生产粒子时用。库本身半停滞，不引 |
| **Blender** (22.8k/11-29) | 3D DCC：建模/几何节点/**Lottie 导出插件**/视频序列 | **GPL**；表面「版本矛盾」官方口径已统一：**源码默认 GPL-2.0-or-later，分发二进制按 GPL-3.0-or-later**（blender.org 原文对自动化 403，经 Wayback 2026-11-18 快照核实；`COPYING` 只是 302B 指针→`doc/license/GPL-license.txt`=GPLv2 文本，README 与 `release/license/license.md`=GPL-3.0-or-later——gate 读后两者+逐文件 SPDX，别只读 COPYING）。**Cycles 渲染引擎=Apache-2.0**。**无 Blender 自著的 GPL 例外**（`doc/license/BL-license.txt` 是 2005 已取消的旧双许可声明，不授予任何东西；LLVM exception 只属捆绑依赖）。**Cycles 渲染引擎=Apache-2.0**（Blender 官方原话）。**自带 `assets/`=CC0 1.0**；官方原文：用 Blender 做的作品（含 .blend）归你，不受 GPL。**插件陷阱**：Blender 的 Python API 被视为软件一部分——**自写 bpy 插件一旦发布必须 GPL 兼容**（可卖，但买家拿到的仍是 GPL）；我们 fx 流水线的几何节点/脚本只在内部用则不受影响，若将来开源脚本按 GPL 走 | **制作侧，零运行时耦合** | copyleft 只在「把 Blender 代码链接/嵌入分发、或发布 bpy 脚本」时生效——用它产特效素材帧/几何**不触发**；其 CC0 捆绑资产可放心用。价值点：几何节点批量生成 Lottie 兼容序列（fx 资产产能）。与 Manim 同类定位 |

**Godot MIT / Blender GPL 对我们的意义（清单点名要求）**：两者都**不是**「用了就要开源我们的 App」。Godot=MIT：整体嵌入合法但工程上不划算（见上）；Blender=GPL：**代码** copyleft，但它是工具，产物不受 GPL——和 Live2D「Expandable Application 条款」那种资产许可风险是两个维度，别混。风险只发生在「把 GPL 代码/资源搬进仓库」这一步，我们的纪律（只抄手法不抄代码）已经是天然防线。

## 3. B 组 · 效果站/组件合集（3 项）

### 3.1 Particleify（particleify.talizen.com）——WebGL/Three.js 粒子生成器

一手抓取 2026-11-29/30（站点 200；`/engines /pricing /generator /scenes` 全读；**`/terms /license /faq /about` 全部 404——该站没有任何公开条款页**）。GitHub `search?q=particleify` **零仓库**，引擎闭源。

- **它是什么**：图片/SVG/GLB/28 内置 3D 形状 → 交互粒子场景。五引擎家族按站点原文：
  | 引擎 | 档位 | 站点原文描述 |
  |---|---|---|
  | Classic | 免费 | 图像/SVG/GLB 形状化成的发光点云（吸引/排斥物理，`friction 0.45–0.98`） |
  | Nocturne | Pro | 「月夜绽放：带 **fresnel 边缘光** 的粒子 + 水波涟漪 + bloom」——参数即 `UnrealBloomPass(strength/radius/threshold)` |
  | Velvet | Pro | 「薄发光 **壳体 + 银色 rim** + 深空 **尘埃** + **液态光标拖尾**」——`trail 0–2` 滑杆；**不是 metaball** |
  | Electric | 免费 | 「**方形霓虹像素** 场 + 径向渐变背景 + 光标散开」（`density/drift/flicker/repelForce`） |
  | Lucent | Pro | 「光学标本：**pixel-sort 条纹** + HUD 框 + 放大镜透镜」（`lens`/`glitch`/`streaks`） |
  效果预设真实词表：`Default, Pulse, Ripple, Surface Flow, Scan, Dissolve, Wave, Twist, Scatter, Scatter×Wave, Vortex, Explode`；指针响应 `Off/Light Brush/Repel/Attract/Ripple`（默认 Radius 22%、Strength 65%、Return 350ms、Count 90K）。
- **导出机制（关键）**：导出的 standalone HTML（Pro 买断 $9.9，原价 $19.9）= **把它的场景引擎源码以文本内联 + three.js（含 UnrealBloomPass）拼进单文件**，参数烘进 `CONFIG` 字面量。免费档只有 1080p MP4。商用许可只在 FAQ 一句话级（「Pro includes commercial usage for videos, HTML and code you export」），**措辞全部面向 websites，没有任何 Android/APK 语言——买 Pro 也不清楚覆盖把导出物嵌进原生 APK**。
- **License 判定：红灯（导出物/引擎永不进 APK）**；清单里的效果全部教科书算法，**站点 bundle 里的参数名与范围本身就是我们的规格表**（读公开 bundle 取参数合法，搬它的 GLSL/JS 不合法）。原生等价物：
  - Repel/Attract（Classic）= 每帧力场 `F=k·d̂/(d²+ε)` + friction 阻尼 → 进 `FxParticleSim` 参数词汇（与 Proton Emitter/Behaviour 同构）；
  - 涟漪/漩涡/爆炸/扫光 = FxAssets 已有 Lottie 版；程序化版走 AGSL（lab `fxlab_agsl.agsl` 同源扩展）；
  - Velvet「液态拖尾」= 拖尾粒子缓冲 + 弹簧跟随（不需要 metaball；真要融合辉光再加 alpha 阈值——见 ui-moments #9 的最小参考）；
  - Lucent 的 **pixel-sort**（沿方向排序采样画条纹）+ 透镜（径向采样偏移）= AGSL 单 pass 可做，且很贴我们深色舞台美学；
  - Nocturne 的 fresnel+bloom：fresnel 是 `pow(1-dot(N,V),k)` 解析项，bloom 要 blur pass（单 pass 近似=加性衰减精灵），低端机慎用。
- **落点**：通话页舞台氛围层（Aurora/Dither 类 AGSL 背景见 §4.1 React Bits 目录）、触摸 repel 粒子反馈（P1-A）、pixel-sort 条纹做「扫光」类特效（P2）。**性能红线**：全部只在 GLES/AGSL 层，不进 recomposition；同时实例 ≤3（perf §5）。
- **参数速查**（公开 bundle 里的默认值/滑杆范围——读参数合法，搬它的 GLSL/JS 不合法；直接当 P1-A 规格表）：Velvet `{particleCount 4000, dustCount 10000, glow 1.45, halo .78, twinkle 38%×3.2, repelRadius 78px, repelStrength 34, trail 0–2, morph 1.55s, 底色 #0d0718→#3f2476, 粒子 #58467b}`；Electric `{density 7, drift 12, flicker 1, repelRadius 150px, repelForce 180, 5 色霓虹, 点击散开}`；Classic `friction 0.45–0.98`；Nocturne ≈ `UnrealBloomPass(strength 0–2.5, radius 0–1, threshold 0–1)` over lit sprites（原生用加性衰减精灵近似，真 blur pass 慎上低端机）；Lucent `{glitch 1, streaks 1, hud, lens 1.15× loupe 拖条纹}`——pixel-sort+径向采样偏移都是 AGSL 单 pass 活。全局默认：pointer Radius 22%/Strength 65%/Return 350ms/Count 90K（原生按机型砍到 ≤512 起）。

### 3.2 ui-moments（guanmo-ai/ui-moments，261★，MIT）——逐组件审计

已按任务要求实际打开仓库审计（来源记录=上游 https://github.com/guanmo-ai/ui-moments HEAD@2026-11-29；只读 `--depth 1` 克隆 `/tmp/ui-moments-audit` 为临时取证副本，不长期存在；浓缩交接在共享笔记 `effects-style-survey-ui-moments-20261129.md`）。**先纠偏**：它不是「36 组 SVG 资产库」——仓库零个组件资产文件（无 .svg/.json/.gif 动效资产；33 个内联 `<path d>` 是唯一可搬几何，「拿资产」=从 demo HTML 里摘 path，不存在 assets 目录）；真实内容是 **54 个原创微交互组件（36 控件 `gallery/works.js`+5 demo 页 + 18 loader `gallery/loaders/{originals,motifs}.mjs`）**，全部 vanilla 无依赖 HTML/CSS/JS（「One HTML file, no dependencies」），可搬的只有 **path 几何、关键帧时序、缓动令牌** 三类。清单说的 **lock/scan 不存在**；「scan wave」≈`scrub-wave`；「bottom sheet」= vendored Meta Astryx React showcase `bottom-sheet-switcher`（跳过）；「theme toggle」=站点 masthead 换 token 无 morph。148 跟踪文件里真正承载 54 组件的只有 16 个文件（~6,800 行）；其余是 vendored gallery（astryx 70 文件、fluent-ui 16 文件，均 SKIP：React/TSX+设计系统 CSS，Material 3 已有等价物）。

- **License**：MIT © 2026 guanmo-ai（LICENSE 原文已核）；`CREDITS.md` 按作品类别归账（原创集=同一作者 MIT；vendored Fluent UI=Microsoft MIT、Astryx=Meta MIT、Geist 字体=OFL 1.1）。无逐组件额外署名义务；**义务=衍生文件保留 MIT 版权头**。
- **最高价值：全套动效令牌**（跨 54 组件自洽，转 Compose 见 §6）：spring `cubic-bezier(.3,1.45,.5,1)` → `spring(dampingRatio≈0.32, stiffness≈380)`；expo-out `(.16,1,.3,1)`；press 45ms；每个组件都有 reduced-motion 下仍可读的状态。
- **逐组件「拿/不拿」全表（54 行）**：见附录 A。拿的大头：Tide Progress(#6 水波物理 k=46/c=10.5)、Download Ring(#28 drawArc sweep 化)、Broken Ring(#52 `PathEffect.dashPathEffect` 1:1)、Signal Return(#38 `PathMeasure.getPosTan`)、Like Burst(#26 点赞+火花，接 chat feedback 契约)、Copy Button(#25)、Swipe to Confirm(#15 sqrt 阻力+甩速提交判定)、Breath Orb(#24 相位偏移技巧)、Domino Row(#18 stagger)、Tide Ring(#39 转场 loader)、Paper Plane Send(#27)、Snap Grid(#21)、Chip Input(#35 `animateEnterExit` 直配)。图标几何可逐字搬进 `ImageVector`（check 三条、heart、bell+clapper+slash、paper plane、clipboard、eye）。
- **不拿**：Merge Drops 的 SVG goo filter 本体（原生要 AGSL，见 3.1）；vendored Astryx/Fluent UI 两个 gallery（Material 3 已有等价物）；3D 件（Leaf Tabs/Flip Coin 等）不列入本批（graphicsLayer 能做但收益一般）。

### 3.3 Limns——深色拟态 Dashboard 小组件卡片

- **核实结果：检索不到可核实来源。** GitHub 全库检索（`limns`、`limns+dashboard`、`neumorphic+widgets`）与 web 检索只命中无关项（limns-admin.vercel.app 是一个 SaaS 账单 dashboard demo，与「音频播放器/电池/通话小组件」描述不符；GitHub `limns` 用户名下只有一个空仓库）。
- **判定：来源未证实 → 只允许概念借鉴，任何「资产/组件搬运」禁止**。深色拟态（neumorphism）概念本身无许可问题（风格不受版权保护），但**我们建议不采纳其视觉语言**：软阴影拟态在深底上对比度天然吃亏（WCAG 风险），与我们 OLED 主题方向冲突；它的「卡片小组件」信息架构（播放器/通话/计时卡）作为**布局参考**吸收进重塑方向（§5）即可。
- **worker 纪律**：派活 brief 里不许出现「照 Limns 做」字样——来源不明即无法审计，重演抓取模型事故同类。

## 4. C 组 · 参考站与文字动效

### 4.1 参考站（6 个）：能合法拿什么

| 站 | 它是什么（一手核实） | 法律边界（一手核实） | 我们怎么用 |
|---|---|---|---|
| Design Bookmark (designbookmark.com) | **不是暗黑灵感图库**——是付费排位的设计**工具目录**（2,894 工具/59 类）。新 `/motion` 区放动画 UI 组件+「可贴进 Claude/Codex 的 prompt」 | 站方 Terms 不授予任何内容许可；描述文案与自家截图归它。但**它挂的组件代码上游是 MIT**（Kokonut UI 上游 MIT、SmoothUI 上游 MIT「no premium tiers」） | 绕过聚合层直接取上游 MIT 组件；DB 的 prompt 文案与截图不动 |
| Scrolltide (scrolltide.co，**不是 .com**) | 付费「滚动叙事」模板库：166 模板/172 shader，交付物=整站重建 prompt+全源码（14–81 KB/条） | **skill 层是 MIT**（house-style/patterns/checks/scrollshot.mjs/INDEX.md——本轮唯一「白送的设计工艺」）；九条 `library/*.md` 重建 prompt **保留所有权利，且禁止再分发「修改或未修改」**——把 Scrolltide 构建洗进我们特效包这条路被措辞明确堵死 | 读它的 MIT skill 层提炼我们的 motion 词汇与 QA 思路（留版权头）；prompt 原文不进仓库 |
| **React Bits** (DavidHDev, 52.9k★) | reactbits.dev：**217 个免费组件**（Backgrounds 64 / Components 48 / Animations 38 / Micro 34 / Text 33），每个四变体（JS/TS × CSS/Tailwind）；依赖 GSAP+Motion+three/ogl；另有独立许可的 Pro 库（1,008 资产） | **MIT + Commons Clause v1.0**（原文已核）：产品内自由商用 ✅；**组件本体「含移植版(ported version)」禁止售卖/再分发——逐文件翻成 Compose 再开源正是它禁的形态**；工具与声音库同禁；导出产物不得作为素材包卖。Shape Magic/Texture Lab 的 shader 改编自 **Paper Shaders(Apache-2.0)/Shaders.com(MIT)**（两份 THIRD_PARTY_NOTICES 逐文件清单）。命名纠偏：**「Shockwave」「ScrambleDecoded」不存在**——正名是 `DecryptedText`/`ScrambledText`/`RippleGrid` | **只借鉴视觉+参数，从零写**：Backgrounds 类几乎全是单 pass 片段着色器→AGSL 一一映射（Aurora=FBM 噪声+cos 调色、Dither=Bayer 量化、Silk=层叠正弦+高光跟随）；DotGrid/Particles=Compose Canvas。绝不 vendor 其 .tsx/.css |
| affectUI (affectui.com；清单写的 affect-ui.dev **DNS 不存在**) | 「AI 产品的 Agent-ready React UI」268 项，单 .tsx 内嵌样式；motion 只有 8 项（Blur Crossfade/Number Ticker/Shimmer Loader/Text Reveal/Tilt Card…） | **268 项里只有 75 项免费 MIT**（repo `flohoeller/affectui`）；其余 Pro（$249 起），每个 Pro 文件带「Don't copy it out of this project」。**GitHub 上有整包 Pro 泄露 dump（compiled JSX）——碰=连带侵权** | 取 75 项 MIT 的组件结构思路+token 命名（`--ui-at-pop` 这类组件级 motion 令牌喂 MotionSpec）；泄露仓库一律不搜不采 |
| Motion Prompt | **定位失败：无此产品。** motionprompt.com/.com 域名在售（parked）、.dev 是「Launching March 2026」waitlist 骨架、.io 是阿语骨架——无许可文本可读 | 未审计且疑似清单坏数据 | 不动；需要时向用户要正确名称 |
| **Mobbin** (mobbin.com) | 真实上线 App 的截图/录像库（订阅 Pro $10/mo 单人；有 MCP/API+AI Credits） | **ToS 已一手核（2026-05-16 生效）§3**：禁止 mirror/缓存/再托管任何内容、禁止自动化抓取；**AI/ML 条款：禁止用 AI「训练、测试、索引、基准、改进」任何模型或「对平台内容创作衍生作品」**——「index」一词基本覆盖把截图进向量库/RAG/设计文档图片库；**§10.1 用平台产物做出的衍生作品归 Mobbin 所有**；下载限「个人、非商业、暂时性」；引用只许「有限程度+署名权利人」；§12 要求我们对第三方 IP 持有人连带赔偿 | **与「抓取模型许可未审计」完全同类且更狠**：任何 Mobbin 截图/转述资产不进仓库、不进喂给 AI 的 brief、不进 prompt 上下文。流程对标=订阅会话内看+自己话记结构；实现全部原生从零做 |

### 4.2 六种文字动效：手法 → Compose 原生等价物（全部判定=移植手法）

| 技法 | Web 实现 | Compose 原生等价物（可行性） | 关键参数（公开通行） | 落点 | 成本 |
|---|---|---|---|---|---|
| **Text Scramble** 乱码解码 | 每字符随机替换→按序 settle，queue 驱动 | 纯函数 `scramble(target, progress, seed): String` 逐帧喂 `Text`——**决策层 100% JVM TDD** | 节拍（一手核实的参数表）：`DecryptedText`=speed 50ms/tick(clamp≥16)+maxIterations 10+revealDirection start/end/center/random+hot-ramp(`random()<hot*2` 再随机)；npm `text-scramble`(MIT)=换符 40ms / settle 800ms / 逐字 offset 80ms；GSAP ScrambleText=speed 1 / revealDelay 0 / ease none；字符集任选（默认 `ABC…abc!@#$%^&*()_+`） | 通话页「接通中…」状态字；登录品牌字；FX 面板标题 | 低（~80 行+测试） |
| **Split-Flap** 翻牌字 | 每字符一列字母滚过+clip 窗口；或双半牌 rotateX | 简化版：每字符 `clipToBounds` 窗口 + 索引滚过（同 odometer，ui-moments #4 已给整套时序：420ms `(.25,1.35,.45,1)`、11 格循环条）；双半牌版 `graphicsLayer{rotationX}` 上下两片 | reactbits `SplitFlapText`：flipDuration 0.12s/步（下限 40ms）、stagger 0.06s、flipsPerChar 8（**随机字符再落定，不走字符环**）、cycleDelay 2400ms、charset alpha/alphanumeric/numeric；真·Solari 走环模型（tick 60ms、跳 4 格/次）只在 **GPL-3.0 `masteryder/splitflap`（概念 only 不许抄）**；MIT 干净参考=`denizeffects/splitflap`（有序 charSet 环、odometer 直通、几何全 em） | 通话时长计时器（取代纯数字刷新，「机场大屏」质感）；persona 名卡 | 中（复用 odometer 组件则低） |
| **Text on a Path** | SVG `<textPath>` | **Compose 原生已有**：`DrawScope.drawText(text, path=…)`（带 angle/bottomStyle）——零移植成本，纯 API 使用 | 原生直译 `CircularText` 法（不碰 SVG）：逐字角=`(advance+letterSpacing·fontSize)·180/(π·(size/2−fontSize·0.6))`；`CurvedLoop` 参数：speed 2、curveAmount 400、ring 半径=`(repeats·spacing)/2π`（恰好闭合）+wrapOffset 无限循环 | 光环特效（fx_halo）上的名字环、徽章装饰、启动页环形 tagline | 极低 |
| **Image-Filled Text** | `background-clip:text` | `drawText` + image/gradient `Brush` 直接做 color；或 `drawWithContent` + `BlendMode.DstIn` 文字 mask | `MaskedHeading` 口径：fillScale 1.25（媒体过缩放进气口）、parallax 26、drift 18、reveal=rise|scale|blur|wipe|fade、duration 1.1s、stagger 0.09s（词 power4.out/字 expo.out）；tint=`BlendMode.Color`+`Saturation`（**Compose 1:1 有**）；关键是 clip 动而媒体不动——`clipPath(glyphPaths)` 逐字 translate，glyph path 要缓存 | 登录/启动 wordmark「her」；persona 着陆 H1 | 低 |
| **Scroll-Velocity Marquee** | 无缝 marquee 速度被滚动速度调制 | `LazyColumn`/`ScrollableRow` 的 `onScroll` 取 velocity → `Animatable` 驱动 marquee offset（速度衰减自然衔接，不跳位） | 基础速度 100px/s；耦合映射 web 通行 **0–1000px/s → 0–5×**；平滑 τ=110ms（skew/scale）、速度 τ=150ms、fling 衰减 τ=420ms；饱和 `tanh(|v|/1600)` | persona 着陆网格的 tagline ticker；特效面板分类标签带 | 低 |
| **Line Mask Reveal** | overflow:hidden + 逐行 translateY 进场 | `Modifier.clipToBounds()` + 逐行 `translationY` + `delayMillis` stagger——和 ui-moments 时序令牌完全同构 | 行步距；stagger 两档：GSAP 样板 **50ms/行**（y=1em rise、~1s、`autoAlpha`）或 ui-moments 28ms 快版；expo-out `(.16,1,.3,1)`；行边界 `TextLayout.getLineBounds()` 免费拿，按 `textStyle+width+fontsLoaded` 快照重算（对应它的 autoSplit） | **聊天流式输出段落进场**（替代整段闪现）；persona 卡片标题；FX sheet 行 | 极低（P0） |

**原生可行性总结（六技法 + 背景类里只有三件事超出普通 Canvas/Compose，派活时按这三件单独排风险）**：
① **bloom**（Nocturne 式辉光）——要真 blur pass 或 AGSL 里用加性衰减精灵近似，低端机慎用；
② **反馈型漩涡**（LiquidEther 式 advection）——真效果需要 ping-pong 缓冲存历史，纯函数近似会丢旋涡拖尾；
③ **Split-Flap**——要真透视（`graphicsLayer.rotationX + cameraDistance`），不是 shader。
其余全部（aurora/silk/threads/plasma/dither/lens/pixel-sort、粒子排斥物理、星座连线、路径文字、图文遮罩文字、速度耦合 marquee、line-mask、scramble）**直接映射 AGSL `RuntimeShader` 或 Compose Canvas**——`drawText`/`clipRect`/spring 物理就够。

## 5. 重塑方向（用户欢迎重塑：给一个统一样式语言）

**结论：保留 OpenDesign her-persona 稿的 oklch 深底青绿体系，不转向深色拟态（Limns）**，理由：03 稿已在按此执行（切换成本）、青绿 accent 在 OLED 纯黑上对比度达标（拟态软阴影做不到）、Limns 来源不可核实。要重塑的是**令牌化与一致性**，不是换皮：

1. **颜色令牌单一事实源**：03 稿现值 `--bg oklch(17% .018 244) / --accent oklch(78% .105 183)`（青绿）与通话页 `CallTheme.Default` 深海紫 accent `0xFF8B7CF6` **并存且不一致**。建议：app 级 `ColorTokens`（Compose `Color.oklch()` API 31+ 直接可用）以 03 稿青绿为 brand accent；通话页 CallTheme 保持用户可选主题（深海紫/暖夜/OLED/自定义色相是既有产品能力，不动），但**非通话页**（persona 网格/聊天/sheet）一律走 ColorTokens。两套不再互相抄 hex。
2. **深度语言三层制**（对齐 03 稿已有做法）：L0 渐变舞台（现有 CallTheme 三段渐变）→ L1 玻璃浮层（03 稿 `oklch(15% .025 244 / .86)` scrim，Compose 用 `Modifier.background(Color(...).copy(alpha))` + 1px border；真背景模糊只在 API31+ 的 `RenderEffect` 可用处且仅 sheet 一层，禁舞台内模糊——GL 合成黑屏教训）→ L2 强调描边（accent 1px inset，03 稿 `.card.sel` 同款）。**不用投影堆叠**。
3. **微交互统一语言 = MotionSpec（本批最大交付）**：ui-moments 的令牌集直接采纳——`spring=(.3,1.45,.5,1)↔spring(0.32,380)`、`ease=(.16,1,.3,1)`、`press=45ms+ (.2,.8,.2,1)`、`return=(.2,.9,.34,1.16)`；stagger 基元（anime.js grid-stagger 思路）；**reduced-motion 覆盖一切**（现有 `reducedMotion` 开关从 fx 层扩到全局 gate，对齐 `AnimatorDurationScale`）。所有新组件必须同时给出 motion-off 状态仍可读。
4. **状态芯片动效语义**（03 稿四态 idle/listening/thinking/speaking）：idle=Breath Orb 呼吸（#24，与 TTS 电平挂钩的现有呼吸环同源）；listening=波形条电平（Level Bars 相位偏移技巧）；thinking=Tide Ring 缺环 loader（#39，`drawArc` sweep）；speaking=光标+字幕 Line Mask。一屏只保留一组运动元素（CompanionCallScreen 既有纪律）。
5. **卡片小组件布局**参考 Limns 的「信息密度分区」概念（左状态右数值），落进 her 列表卡与 FX 面板行——仅概念，无资产。

## 6. 优先级、工作量与可立即开的 worker

「TDD」=纯决策层可 JVM 单测钉死（本仓纪律：先红后绿+变异检查）。文件面=预计触碰的主要路径。

### P0（立即可开 worker，无新依赖、不碰 GL）

| # | 事项 | 落点 | 文件面 | TDD | 依赖 |
|---|---|---|---|---|---|
| P0-1 | **MotionSpec 令牌层**：easing/spring/stagger/duration 单一事实源 + 全局 reduced-motion gate（含 `ColorTokens` oklch 化） | 新 `feature-companion/…/motion/MotionSpec.kt`（或 common 层） | 1 新文件+测试 | ✅ 纯数据 | 无；后续所有动效 worker 的前置 |
| P0-2 | **聊天反馈微交互**：Like Burst(#26 心+8 火花+计数滚动) + Copy morph(#25 check dash 揭示)，接既有 feedback PUT 契约（共享笔记 `message-feedback-20261126.md`：`ca_chat_message.feedback` + 幂等语义，端上 `FeedbackActions` 现在只有内存态） | chatkit `ChatMessageItem` 插槽 + companion 接线 | chatkit ~40 行、companion ~60 行 | ✅ 状态机+火花几何纯函数 | P0-1；服务端 0003 迁移部署状态需先确认 |
| P0-3 | **字幕 Line Mask Reveal + 流式 skeleton shimmer**（#45 思路：渐变扫动占位） | `CompanionCallScreen` 字幕叠层；chat 流式输出 | 2 文件 | 半（reveal 时序纯函数可测） | P0-1 |
| P0-4 | **统一 loader**：Tide Ring(#39)/Broken Ring(#52) 替换通话接通 spinner 与聊天冷启动占位 | 通话页接通态、chat 首屏 | 2-3 文件 | ✅ sweep 计算 | P0-1 |
| P0-5 | **Line Mask/odometer 文字进场**用于 persona 网格标题 + FX sheet 行 | HerListScreen、FX sheet | 2 文件 | 半 | P0-1 |

### P1（下一批，P0 合入后）

| # | 事项 | 判定来源 | 落点 | TDD | 依赖/风险 |
|---|---|---|---|---|---|
| P1-A | **粒子引擎 v2**：FxParticleSim 参数表（Proton emitter/behaviour 词汇 + Particleify 排斥物理 `F=k·d̂/(d²+ε)`）；触摸涟漪 charge(#10)；Swipe-to-Confirm 甩速判定(#15) 用于 FX 面板「危险操作」 | §3.1/§2 | `app/src/debug/…/fxlab/FxParticleSim.kt` 孵化 → 生产化进 fx 包 | ✅ 全部物理是纯函数 | 性能：GLES 层做，禁进 recomposition；并发 ≤3；装机取数另排 |
| P1-B | **Scramble 状态字 + Image-Filled wordmark** | §4.2 | 通话接通状态、登录页 | ✅ scramble 纯函数 | 登录页是老 UI——改前先产品确认「重塑范围」覆盖登录 |
| P1-C | persona 网格进场 stagger + 按压磁吸反馈（Magnet Grid 触控版）+ Scroll-Velocity ticker | §3.2/§4.2 | persona 着陆网格 | 半 | 低端帧率：进场动画只 translation/alpha（无 blur/scale 大图） |
| P1-D | Split-Flap 计时器（odometer 变体） | §4.2 | 通话页时长 | ✅ 滚动索引纯函数 | P0-5 的 odometer 组件复用 |

### P2（观察/受设备门槛）

| # | 事项 | 依赖 |
|---|---|---|
| P2-A | **AGSL 液态拖尾/metaball**（Velvet/Merge Drops）：`RuntimeShader` alpha 阈值合并 + API<33 Path-union 降级 | **API 33 门槛**：验收机 API31 → 装机验证 BLOCKED 直到有 33+ 设备；lab 的 AGSL 线（agsl-2-3-lab-api-33 会话）先行；正向渲染验收本来就是待办 |
| P2-B | Text-on-Path 名字环（fx_halo 装饰） | 原生 API 已有，纯排期 |
| P2-C | Electric 电弧（粒子沿线路导通） | 先等 P1-A 稳定 |

**可立刻开的 worker（互不碰文件）**：P0-1（motion 新文件）、P0-2（chatkit）、P0-3（CompanionCallScreen）、P0-4（接通态）、P1-A 的纯函数部分（fxlab/FxParticleSim）——五个并行安全。03 稿重做线（design-3-tasks 会话）与 P0-3/P0-5 有交集：MotionSpec 先落，03 页直接消费，别各写各的 easing。

## 7. 许可陷阱汇总（上架硬闸清单）

1. **Remotion**：商业双层许可（非 OSI 开源——官方 FAQ 原话「source-available, not open source」），**豁免只看人头不看用途**：≤3 人时内部/自动化渲染明确免费（FAQ：「any number of renders locally or in the cloud」）；但按**人头聚合**划线（集团、外包、客户拥有/操作项目时并入客户人数——**只交付成片、客户不碰工程则不计客户人数**），≥4 人连内部使用都要买 Company License（Automators 档 $0.01/render、$100/月最低、5.0 起强制遥测）。两条对所有人生效的硬禁：不得改售/再授权其代码衍生；不得提供「用户上传自己的 Remotion 工程让我们渲染」的服务。另：compositor 内嵌 **GPLv2+ FFmpeg 二进制**，**license 不授予编解码器专利**，且 **npm 包许可分裂**（核心包 `SEE LICENSE IN LICENSE.md`，`@remotion/studio`/`paths`/`shapes` 等纯 MIT——SBOM 会两种都有）。产物免费≠可再分发其代码。
2. **React Bits（MIT + Commons Clause v1.0）**：**不是 MIT**——GitHub NOASSERTION 正确。授权句里 **sublicense 被刻意删掉**；嵌入产品自由商用 ✅；**把组件/工具/声音库本身（含移植版）售卖、再分发或做成托管服务 ❌——「ported version」字面点名了「逐个翻成 Compose 再开源」这条路**；工具导出产物可用但**不得作为素材包单独卖**（sound/texture/background/template pack）。纠偏：清单传闻的 **Tailwind Components / Creative Timbs 署名条款不存在**（LICENSE.md+README grep 零命中）——真实署名义务来自 **Shape Magic/Texture Lab 的 shader 改编自 Paper Shaders（Apache-2.0）与 Shaders.com（MIT）**，两份 THIRD_PARTY_NOTICES 逐文件清单在仓库里。package.json 无 license 字段（扫描器会瞎）；LICENSE.md 2025 至今改写多次（旧版含「No Competing Products」条款，2025-07-04「simplify」），gate 判断钉 commit sha。
3. **Mobbin**（ToS 已一手核，2026-05-16 版）：比「抓取模型许可未审计」同类雷区更狠——AI/ML 条款明文禁止用 AI「**train, test, index, benchmark, or improve**」任何模型或对平台内容「create derivative works」；禁止 mirror/cache/re-host/抓取；**§10.1 用平台服务产出的衍生作品归 Mobbin 所有**；下载仅限「personal, non-commercial, transitory」；§12 要求我们对第三方 IP 持有人连带赔偿。执行规则：任何 Mobbin 截图/转述资产**不进仓库、不进喂给 AI 的 brief、不进 prompt 上下文**（「index」一词覆盖向量库/RAG）。
4. **Particleify**：闭源商业站且**整站没有条款页**（/terms /license /faq /about 全 404）；导出 HTML=内嵌其许可引擎源码 + three.js 的黑盒 bundle，商用授权只有 FAQ 一句话且措辞全部面向 websites——**买 Pro 也不覆盖嵌进 APK**。免费档「预览全部引擎」意味着 Pro 引擎着色器已被下到浏览器——逆向它违反的是你从没读过的协议。手法与参数自研合法（见 §3.1）。
5. **Limns**：**来源无法核实**（本轮检索无果）。概念可借鉴、资产搬运禁止、brief 措辞不得暗示存在可用仓库。
6. **Scrolltide / affectUI / Motion Prompt**：Scrolltide 真站在 **scrolltide.co**（.com 是 parked）——付费重建 prompt（`library/*.md`）保留所有权利且禁再分发「**修改或未修改**」，把它的构建洗进我们特效包被措辞明确堵死；但 **skill 层（house-style/patterns/checks/scrollshot.mjs/INDEX.md）是 MIT**——整组调研里最干净的白送工艺，读它提炼我们自己的 motion 词汇（留版权头）。affectUI=affectui.com（清单里 affect-ui.dev DNS 不存在）：268 项里**只有 75 项 MIT**（repo `flohoeller/affectui`），其余 Pro $249 起、每个 Pro 文件写着 "Don't copy it out of this project"。Motion Prompt **定位失败**（.com 域名在售、.dev 是 waitlist 骨架）——疑似清单坏数据，需要用户给正确名称。**共通纪律：GitHub 上围绕这三家的「inspired/replica/prompt dump」仓库一律不搜不采**——它们本身就是再分发，Unlicense/MIT 标签治不了_extraction_。
7. **ui-moments**：根 LICENSE=MIT——凡移植时序/几何的文件头保留一行版权注释（`// derived from UI Moments (guanmo-ai/ui-moments) © 2026 guanmo-ai, MIT`）。**根 MIT 之下另有分开许可**：vendored Fluent UI(Microsoft MIT)、Meta Astryx 0.7.17+canary(MIT)、stylex(MIT)、**Geist/Geist Mono 字体=SIL OFL 1.1**（单独售卖字体禁止、再分发须带 OFL 声明）、CoC=CC BY 4.0。且 CREDITS.md 承诺的 `dist/THIRD_PARTY_LICENSES.*` 是构建产物、**git 树里根本不存在**——将来若 vendoring 需自己重生成。我们的口径=只搬 54 原创件的时序/几何，不搬 vendored 内容。
8. **GitHub API 误报纠偏**（教训入档）：tween.js、Konva 被 GitHub SPDX 检测标 NOASSERTION——**一手原文都是 MIT**。判定必须抓 raw LICENSE，不能只看 API 标签。
9. Godot/Blender：见 §2 表尾——MIT/GPL 对「思想与产物」都不构成障碍；障碍只在「把代码搬进仓库」。Blender 补一条：**自写 bpy 插件一旦发布必须 GPL 兼容**（官方原文，可卖但买家拿到的仍是 GPL）——fx 流水线脚本只在内部用则无碍。
10. **GSAP 不是开源**：npm `gsap@3.15.1` license=「Standard "no charge" license」——**只要终端用户不为产品付费就免费；若收费（含订阅/IAP 需法务判定）要买 Business Club**。我们纯原生 Compose 移植只需要它的参数词汇，**但派活 brief 与依赖清单里不许出现 GSAP**。（顺带纠偏：SplitText/ScrambleText 自 3.13 起已进免费主包，「paywalled」旧说法作废。）
11. **Split-Flap 实现参考的许可分层**：真实「走字轮环+跳格」模型只在 `masteryder/splitflap`（**GPL-3.0，只许看概念不许抄**）；`phillipnelson/split-flap-display`、`hafezfhmi/textboard`、`tranlap2412/text-flipping-board`=**无 LICENSE=默认版权，完全不碰**。干净可参考：`denizeffects/splitflap`（MIT，charSet 有序环+odometer 模式，几何全 em）、npm `text-scramble`（MIT，给出 scramble 节拍数）。
12. **The Book of Shaders 不是 CC**（2026-11-30 补，一手 LICENSE 全文）：**私有「All rights reserved」**——sole copyright owner、禁止 host/display/distribute/share、**禁止用于任何商业或非商业产品**、禁止铸 NFT，只允许「链接+署名+未修改截图」作教育材料。仓内 155 个 `.frag` 无子目录 LICENSE，同一 strict 条款覆盖代码。**逐字 GLSL 进 spec note 即违约**；要引用得邮件获许可。这是本清单唯一「禁抄片段」级来源（很多人误以为它是 CC BY-NC）。
13. **Shadertoy：默认 CC BY-NC-SA，不是「随便抄」**：terms 快照（Wayback 2019-03 与 2023-04 措辞一致——**live 站对 curl/WebFetch 一律 Cloudflare 403，2026 现况无法直读**）写明未标注的 shader 默认 **CC Attribution-NonCommercial-SA 3.0**，作者保留其余权利；API 页原文「download shaders to use them on your own software (**check licenses**)…developers must respect the specific licenses of each shader」，且仅 `public+api` 可见、用 API 的产品须注明 Shadertoy。**NonCommercial 与闭源商用 APK 直接冲突；SA 的 share-alike 同样不可接受**。单支例外只能从该 shader 自己的源码头部注释自证。**不把它当参数来源。**
14. **spine-webgl 专有运行时已随 main assets 进 release**（2026-11-30 查出，未修）：`feature-companion/src/main/assets/dh-spine/spine.bundle.js` = Spine Runtimes License（专有；产品用户需各自持 Spine Editor 许可），其 `index.html` 自己写着「此处仅作内部评估」。同目录 `dh-talkinghead` 36MB 资产也无 packaging 排除。**这是「许可未审计就上架」的现行实例，不是假设**——处置见 §9.4。
15. **godot-vrm（V-Sekai）样例模型另有许可**：license API 报 NOASSERTION，原文是 **MIT 但 5 条版权行**（V-Sekai/VRM Consortium/MToon 作者/Godot 作者×2），且首行明示「**.vrm 样例模型另见 `vrm_samples/LICENSE_SAMPLES.txt`」——借它的 VRMC 映射表可以，拿它的样例模型不行。
16. ** troskan / SpeakHisName / Julianshipp-particles = 坏数据或无一手来源**：`Julianshipp/particles.js` 404 不存在；GitHub user `troskan` 名下 30 个仓库全扫无粒子教程（教程在博客，Medium 对自动化 403）；`SpeakHisName` GitHub 检索零结果。三者一律「概念可谈、不引用为可用仓库、不抄语句」，同 Limns/Motion Prompt 处置。

## 8. 对照总表（项目 | 手法 | License | 判定 | 落点 | 优先级）

| 项目 | 手法 | License（核实） | 判定 | 落点 | 优先级 |
|---|---|---|---|---|---|
| Remotion | 代码→确定性视频渲染 | 商业双层（原文核） | 制作侧候补 | 宣传片产线（法务定人数） | — |
| Shifty | tween/timeline API | MIT | 只借鉴 | MotionSpec API 形状 | P0-1 素材 |
| Manim | 数学动画引擎 | MIT | 制作侧暂不采纳 | 讲解视频 | — |
| Motion Canvas | 场景化动画视频 | MIT | 制作侧暂不采纳 | 同上 | — |
| Anime.js | timeline+grid stagger | MIT | 移植手法 | MotionSpec stagger 基元 | P0-1 |
| Tween.js | Penner 缓动 | MIT（双版权） | 不采纳 | — | — |
| Lume | HTML 标签搭 3D | MIT | 不采纳 | — | — |
| Two.js | 2D 场景图/路径 | MIT | 只借鉴 | 花瓣/blob 参考 | P1 |
| Konva | Canvas 场景分层 | MIT（原文纠偏） | 只借鉴 | 已同构于 LottieFxLayer | — |
| Godot | 游戏引擎全栈 | MIT(含三方清单) | 不采纳 | 真 3D 走 Filament | — |
| Babylon.js | WebGPU 3D | Apache-2.0 | 不采纳 | 原型已有 Three.js | — |
| Proton | 粒子 Emitter/Behaviour | MIT(半停滞) | 移植手法 | FxParticleSim 参数表 | P1-A |
| Blender | 几何节点/Lottie 导出 | GPL(产物非 GPL) | 制作侧 | fx 资产产能 | P2 |
| Particleify | 粒子物理/液态拖尾/涟漪 | 闭源未审计 | 移植手法 | 舞台液态光轨、粒子物理 | P1-A/P2-A |
| ui-moments | 54 微交互时序+几何 | MIT(原文核) | 移植手法(主力) | 全页微交互+MotionSpec | P0 |
| Limns | 深色拟态卡片 | **来源未证实** | 只借鉴概念 | 卡片信息分区 | 不排期 |
| Design Bookmark | 暗黑灵感库 | n/a | 只借鉴视觉 | 风格参考 | — |
| Scrolltide | 滚动叙事 prompt | 文本版权 | 只借鉴概念 | 着陆叙事结构 | P2 |
| React Bits | 组件目录(背景/文字) | MIT+Commons Clause | 只借鉴视觉 | AGSL 背景目录 | P2 |
| affectUI | 情绪化 motion 预设 | 未审计 | 只借鉴思路 | 状态=情绪框架 | — |
| Motion Prompt | 微交互 prompt | 未审计 | 只借鉴思路 | — | — |
| Mobbin | 真实 App 截图流程库 | 专有(订阅) | **禁搬运** | 流程对标(仅订阅内看) | — |
| Text Scramble | 乱码解码 | 技法无版权 | 移植手法 | 接通状态字/登录 | P1-B |
| Split-Flap | 翻牌/odometer | 同上 | 移植手法 | 通话计时器 | P1-D |
| Text on a Path | textPath | Compose 原生已有 | 移植手法(零成本) | halo 名字环 | P2-B |
| Image-Filled Text | clip:text+DstIn | 同上 | 移植手法 | wordmark | P1-B |
| Scroll-Velocity Marquee | 速度耦合滚动 | 同上 | 移植手法 | 着陆 ticker | P1-C |
| Line Mask Reveal | clip+逐行进场 | 同上 | 移植手法 | 字幕/卡片/sheet | **P0-3/5** |
| three.js (mrdoob) | 场景图/GPGPU 粒子 examples | MIT(`LICENSE` 全大写，原文核) | 移植手法(禁库) | 手法→CPU 模拟+Canvas 出图；examples/models 资产禁搬 | §9.1 |
| particles.js / tsParticles | 密度·排斥·连线阈值 | MIT(原文核；tsParticles 500 份 LICENSE 抽验一致) | **移植手法(参数表)** | FxParticleSim 参数 + drawPoints/drawCircle(API21+) | **P0-6a** |
| vanta.js (tengbao) | 三种 WebGL 背景场 | MIT(原文核) | 移植手法 | 复用 aurora AGSL 范式(三层正弦+锚点衰减) | P0-6b/P1 |
| glfx.js | 单 pass 图像滤镜 | MIT(无标题行变体排版) | 移植手法 | AGSL 单 pass 算法；bloom 类需离屏 | P1 |
| postprocessing (pmndrs) | 合成链 pass 顺序 | **Zlib(非 MIT)** | 只借鉴 | bloom/DOF pass 顺序参考，spec note 留出处 | — |
| three-gpu-pathtracer | GPU 光追 | MIT | 不采纳 | 端上无离线渲染位 | — |
| Book of Shaders | shader 教学文本+155 .frag | **「All rights reserved」私有约** | **禁抄片段** | 概念可读，GLSL 逐字引用须邮件获许可 | 陷阱§7.12 |
| Shadertoy | shader 分享站 | **未标注默认 CC BY-NC-SA**(terms 快照) | 默认禁抄(NC+SA) | 不作参数来源 | 陷阱§7.13 |
| VRM 标准 + three-vrm | VRM=glTF+VRMC 扩展 | 规格无 SPDX；three-vrm MIT © pixiv | 资产留用，渲染降级 | A 禁 / B=Filament(未来) / C=Godot 拒 | §9.3 |
| Filament | 原生 PBR + glTF | Apache-2.0 | 未来真 3D 唯一路径 | gltfio 读几何；VRMC 扩展零支持要自写 | 不排期 |
| TalkingHead / pixi-live2d-display | Web 形象运行时 | MIT(Cubism Core 专有另计) | Lab 保留 | 36MB 资产进 release 待处置 | 陷阱§7.14 |

## 9. 追加范围 · three.js 粒子生态与 3D/VRM 侧（2026-11-30 补，用户点名「炫酷粒子和 3D 效果没见到」）

补审口径与前文一致：**一手 License 原文核实 + 判定 + 原生等价物**。three.js 系全部是 Web 库，
按 §1 口径一律不可能进 APK，所以每条必须给出 AGSL / Compose Canvas / Lottie / Filament 的具体落地写法。

### 9.1 three.js 本体与粒子生态（逐条）

核实方式统一：GitHub license API + `raw.githubusercontent` 读 LICENSE 全文；取证日期 2026-11-30。
**先纠清单里的三个错误仓库名**：three.js 在 **mrdoob**/three.js（`mrdox` 404）、vanta 真仓是
**tengbao**/vanta（`vanta/vanta` 不存在）、particles.js 的「Julianshipp fork」**根本不存在**（404）。

| 项目 | 一手 License（文件名+版权行） | ★ / 最后活动 | 判定 | 原生等价物（写法 + API 下限） |
|---|---|---|---|---|
| **three.js**（mrdoob/three.js） | `LICENSE` 全大写，MIT「© 2010-2026 three.js authors」 | 119,746★ / 2026-11-29（极活跃） | 手法移植；库不进 APK | 不需要「等价引擎」：我们已有 Lottie 层 + AGSL + GLES3 Lab 三件套，够用 |
| 官方 examples `webgl_gpgpu_birds` / `GPUComputationRenderer` | examples 目录**无独立 LICENSE、无文件级头注释** → 受仓级 MIT 覆盖（`package.json` `files` 含 `examples/jsm`，无独立 examples 仓库）；**真第三方义务来自旁挂文件**：`examples/jsm/misc/SculptGL.LICENSE.txt`、`examples/jsm/libs/potpack.module.js`、`examples/fonts/MPLUSRounded1c/OFL.txt`、`examples/fonts/droid/NOTICE`、模型目录 `*_License.txt` | 同上 | 读码学手法✓ / **贴图·字体·模型禁搬**（shader 与参数干净，资产不干净） | AGSL **没有 compute**（RuntimeShader 只出像素，不能回写状态）。boids/GPGPU 的正确等价=**CPU 定步长模拟 + GPU 只画**：现成 `FxParticleSim`（纯 JVM、固定 dt、seed 可复现）扩 emitter/behaviour，出图走 `Canvas.drawPoints`/`drawCircle`（API21+）或一次 `ShaderBrush` |
| three.js `Points` + `ShaderMaterial` 粒子渲染 | 同上（MIT 覆盖） | 同上 | 手法移植 | Compose `drawPoints(Point, strokeWidth, brush)` / 批量 `drawCircle`，加性混合用 `BlendMode.Plus`；≤512 点在 SIMPLE 档要实测（SIMPLE CPU P95 已 26ms 无余量） |
| **three-gpu-pathtracer**（**gkjohnson**/three-gpu-pathtracer） | `LICENSE` MIT「© 2021 Garrett Johnson」 | 2,082★ / 2026-11-29 | **不采纳**（离线光追） | 通话页无离线渲染位；若要「烘焙光效贴图」走 Blender（§7.9）制作侧产线，不在端上 |
| **particles.js**（VincentGarreau/particles.js） | `LICENSE.md`（**带 .md 后缀**）MIT「© 2015 Vincent Garreau」 | 30,174★ / 2024-03 停更 | 移植手法（**参数表价值最高**） | 直接补进 `FxParticleSim`：`number.value` + `density_factor`/`density_area_division`（密度=面积/因子，和我们按短边归一化的做法同构）、`interactivity.mouse` 的 **atan2 方向 + distance 阈值 + 直线退让**（比 Particleify 的 `F=k·d̂/(d²+ε)` 更省）、`line_linked.distance` 连线阈值（Canvas 两段线即可，别上 mesh） |
| **tsParticles**（真仓 **tsparticles/tsparticles**） | monorepo **500 份 LICENSE**，抽 root/engine/bundles/full 全 MIT「© 2020 Matteo Bruni」，仅 `wrappers/ember/LICENSE.md` 是匿名 MIT——一致性已核，无 per-package 陷阱 | 9,138★ / 2026-11-29（活跃） | 移植手法 | `move.parallax`、`absorbers`（吸收半径+销毁率）、`repulsers`（含 `line_linked` 联动）三个 behaviour 的参数形状；实现仍是同一个 CPU 定步长模拟 |
| **vanta.js**（真仓 **tengbao/vanta**，官网 vantajs.com） | `LICENSE.md` MIT「© 2020 Teng Bao」；底层 three.js 亦 MIT | 7,454★ / 2024-03 停更 | 移植手法（三种背景动画=AGSL 单 pass 可复刻） | halo/网格式那类：AGSL 里 `sin` 叠加 + 锚点近邻衰减，我们 **`fxlab_agsl_aurora.agsl` 已是这个范式**（三层正弦叠不规则流动 + `anchorProx` 收敛 + `borderMask` 边缘归零）；网格/连线类走 Canvas 直线。**API 33 门槛 → <33 必须带 Canvas 降级** |
| **glfx.js**（evanw/glfx.js） | `LICENSE`：MIT 正文但**无「MIT License」标题行**，首行「Copyright (C) 2011 by Evan Wallace」——扫描器易误判 | 3,462★ / 2023-10 停更 | 移植手法 | 卷积/bulge/curves 滤镜是**可直接翻 AGSL 的单 pass 算法**；但注意 AGSL `RuntimeShader` **不能采样外部纹理做卷积核多次取样**（无 ping-pong），所以 bloom/blur 类需要 `RenderEffect`（API31+，Compose 侧 `Modifier.blur`）或离屏 bitmap，成本另算 |
| **postprocessing**（pmndrs/postprocessing） | `LICENSE.md` = **Zlib 不是 MIT**「© 2015 Raoul van Rüschen」（pmndrs 生态其他仓多为 MIT，别外推） | 3,009★ / 2026-11-22 | 只借鉴合成链 | 它的 bloom/DOF **pass 顺序与强度衰减曲线**是好的合成参考；Zlib 三条要求：可商用改作，但**改作必须标注非原版、不得移除声明** → 任何 spec note 引用它都要留出处 |
| **troskan 粒子教程系列** | **无一手代码仓库可核**：GitHub user `troskan` 存在但 30 个仓库全扫无粒子教程、gists=0、`troskan.github.io` 树里无 particle 文件；教程正文在博客（Medium 对自动化 403 取证失败） | — | **只读思想，禁抄语句**（无许可=默认版权全保留） | 同类出处的 WebGL 粒子长文同样无明示许可，同口径 |
| **The Book of Shaders** | `LICENSE` = **私有「All rights reserved」**：sole copyright owner、不得 host/display/distribute/share、不得用于任何商业或非商业产品、不得铸 NFT；仅允许「链接 + 署名 + 未修改截图」作教育材料。仓内 155 个 `.frag` **无子目录 LICENSE**，同一 strict 条款覆盖代码 | 7,088★ / 2026-02-28 | **禁抄片段**（含它的 `.frag` 示例）；概念可读 | 「shadertoy 移植做法」这条路线里**最容易被误当 CC 的一项**。要用其手法就得我们自己的 GLSL/AGSL 从零写（fresnel、noise 这类通用手法本身不受版权保护，受保护的是它的表达） |
| **Shadertoy** | terms 快照（2019-03 与 2023-04 措辞一致；live 站 Cloudflare 对自动化一律 403，2026 现况无法直读）：**未标注的 shader 默认 CC BY-NC-SA 3.0**，作者保留其余权利；API 页原文「download shaders…(**check licenses**)」、仅 `public+api` 可见、用 API 的产品须提及 Shadertoy | — | **默认 NC+SA=闭源 APK 不可复制**；例外只从该 shader 源码头注释自证 | 「Shadertoy 随便抄」是常见误解。**不把它当参数来源** |

**结论**：three.js 生态里值得拿的**不是渲染架构，是参数表和交互词汇**——particles.js/tsParticles 的
密度·排斥·连线阈值，vanta 的场流动范式（我们的 aurora 已经在做），glfx 的单 pass 滤镜算法。
真 3D/光追一律不进通话页。

### 9.2 3D / 虚拟形象侧（逐条）

| 项目 | 一手 License（核实） | ★ / 活动 | 判定 |
|---|---|---|---|
| **VRM 标准** | 规格在 **vrm-c/vrm-specification**（GitHub license API 返回**无 SPDX / 无 LICENSE 文件**）——规格文档≠代码许可，按「规范可实现、文本不得整篇再分发」处理 | 349★ / 2026-10 | 可实现（我们已装 10MB VRM 资产就是它的产物） |
| **pixiv/three-vrm** | `LICENSE` **MIT © pixiv Inc.**；我们 shipped 的 `scene.bundle.js` 末尾 esbuild legal-comments 已完整带上各子包（three-vrm-springbone / node-constraint / materials-v0compat / hdr-emissive-multiplier）版权行——这条**已经合规** | 2,316★ / 2026-11-24 | Web 运行时；只在 Lab，见 §9.4 |
| **google/model-viewer** | Apache-2.0 | 8,366★ / 2026-11-18 | **Path-A 附属**（web component）；不解决原生问题 |
| **SpeakHisName / VRM 系** | **GitHub 检索零结果**（`search/repositories?q=SpeakHisName` 空）——疑似清单坏数据，处理方式同 Limns/Motion Prompt：概念可谈，不引用为「有仓库」 | — | 来源未证实 |
| **pixi-live2d-display**（guansss） | `LICENSE` MIT © guansss；**但它依赖的 Live2D Cubism Core 是专有「Redistributable Code」**（我们 shipped 的 avatar-lab THIRD_PARTY.txt 已如此记载） | 1,520★ / 2024-08 | 只借鉴显示层手法；我们原生 Live2D 线已跑通且更好（§4b 实测 60.2fps） |
| **TalkingHead**（met4citizen） | MIT © Mika Suominen；我们 `assets/dh-talkinghead/TALKINGHEAD-LICENSE` 已带全文 | 1,723★ / 2026-11-04 | Lab 件；但 **36MB 资产进 main assets** 是包体积问题（见 §9.4-C） |
| **Filament**（google/filament） | Apache-2.0（含 NOTICE 义务） | 20,815★ / 2026-11-25 | **唯一可信的原生 3D 路径**，但现阶段不做，见 §9.3 |
| **godot-vrm**（V-Sekai） | license API=NOASSERTION → 读原文：**MIT，但版权行 5 条**（V-Sekai/VRM Consortium/MToon 作者/Godot 作者×2），且开头明示「**.vrm 样例模型另有许可**，见 `vrm_samples/LICENSE_SAMPLES.txt`」 | 489★ / 2026-07 | 只借鉴其 VRMC 扩展映射表；引擎不进我们 App（§9.3） |

### 9.3 VRM 在 Android 的三条路（判定写死）

| 路径 | 接入成本 | 与现有栈的冲突 | 10MB VRM 复用 | 许可 | 判定 |
|---|---|---|---|---|---|
| **A. three-vrm via WebView** | 已存在（Lab 里跑通） | **致命**：见 §9.4 —— 通话页已有一条 Live2D `SurfaceView`+`GLThread`(32% CPU)，WebView 再加一条 in-process renderer | 直接 load（现状） | MIT，干净 | **正式舞台禁止**；Lab 保留 |
| **B. Filament 原生** | 高：`gltfio-android` 能读 glTF，但 **Filament 对 VRMC 扩展支持为零**（`repo:google/filament VRMC` 代码检索 total=0）→ expression/look-at/first-person/spring-bone 全要自己映射；官方要求 **OpenGL ES 3.0+**，Maven 依赖 1.81.0 | 中等：要自己管 SurfaceView，与 Live2D 层互斥（一次只能一个舞台） | **需转换**：VRM=glTF 2.0 + `VRMC_*` 扩展，几何/贴图可直读，扩展语义端上重写 | Apache-2.0，干净（留意 NOTICE） | **未来做真 3D 才走这条**；不是现在（工程量>特效收益） |
| **C. Godot Android（AAR 嵌入）** | 中高：官方支持把引擎以 AAR 嵌进现有 App（`tutorials/platform/android/android_library.rst` 明确「can be used to embed the Godot Engine within Android applications」），但要接 GameFragment 生命周期 | **高**：整块引擎视图叠在通话页上，与 LiveKit/Live2D 抢合成与内存；Godot runtime 是常驻开销 | 需经 godot-vrm 转换 | 引擎 MIT（`COPYRIGHT.txt` 109 段台账，见 §2/§7.9） | **不采纳**：为「一个舞台特效」背整个引擎 |

**一句话**：VRM 资产留着（CC0 角色、已核 provenance），但**端上不为了 3D 换渲染栈**。
需要 3D 感的观感时，用 §9.1 的 AGSL/Canvas 手法做「假 3D 光效」，比真 3D 便宜一个数量级。

### 9.4 硬判定：正式舞台是否允许 WebView 渲染特效

**判定：不允许。协调会话的判断我独立核实成立，而且依据比它给的更强。**

协调会话给的是「内存/合成风险」——那是量级推断。真正的一手依据有两条实测：

1. **合成路径在验收机上已经不成立**（`app/src/debug/…/fxlab/README.md` 2026-11-24 真机验收 +
   `scripts/fx-lab/three-scene/src/*.js` 注释）：华为 hwschromium WebView 里**整层 canvas 不参与合成**——
   `getImageData` 有内容但屏幕不可见。唯一出画路径是
   WebGL 离屏 → 2D canvas `drawImage` → **`toDataURL` → `position:fixed` 的 `<img>`**。
   屏幕 1256×2760，一帧 RGBA≈13.9MB、base64 后≈18.5MB；60fps 就是每秒 GB 级分配+GC，
   还要在 Live2D `GLThread` 和 LiveKit 音频线程之外再挂一条 renderer。**Lab 里「通过」是因为它画的是
   静止页上的一个小圆环，不是真通话。**
2. **预算已无余量**（perf §4b 实测）：LIVE2D+特效全进程 CPU **146.1%** / 线 **150%**；
   同文档 §3 记录我们**自己进程里**的广告 WebView 让 **Code 段 40MB→139MB**（`Chrome_InProcess`）。
   外部一手对照：AIRI 的 WebView 形象栈 RSS **1.7–2.2 GB**（perf §5 已引，并明写「WebView 档不能套这条线」）。
   对照原生叠加层的实测成本：Lottie 特效连发 **ΔPSS −1KB、帧时间不变**，只 +5 CPU 百分点。

这与既有红线一致：`docs/design/2026-11-28-open-source-fx-pipeline-design.md`
「不把 WebView(Three.js) 作为生产渲染后端」。所有 three.js 候选一律降级为
**手法 → AGSL/Compose Canvas 原生等价物 + 素材复用**。

**但必须同时记下：这条纪律目前只是口头，代码里没有闸。**（本轮读注册链查出，未改代码）

- `feature-companion/src/main/…/dh/SimpleDigitalHumanEngine.kt:58-60`：`DhLabBootstrap.ensureDefaults()`
  在 **main 源集**（不是 debug）注册 `VRM` / `SPINE` / `TALKING_HEAD` 三个 WebView 引擎。
- `CompanionRoute.kt:462`：生产通话路由**无条件**调 `ensureDefaults()`。
- `DhLabGate.isEnabled()` 只门控**下拉菜单**；`resolveCallStage()`（`HerEngineChoice.kt:48`）第 3 分支里
  **服务端** her 的 `renderer="vrm"|"spine"` 会直接产出引擎 id，`CompanionRoute.kt:842`
  `avatarStage = when(callStage)` 非 null 就挂 `DigitalHumanLabHost`——**这条路径不读 DhLabGate**。
  线上发一个 `renderer=vrm` 的 her，release 包真通话页就会用 WebView 渲染形象。
- 资产也进 release：`feature-companion/src/main/assets/` 下 `dh-vrm` 760K、`dh-spine` 692K、
  **`dh-talkinghead` 36MB**（含 mpfb.glb），无任何 gradle packaging 排除。
  其中 `dh-spine/spine.bundle.js` = **spine-webgl 专有运行时**（其 index.html 自述
  「Spine Runtime 为专有许可（Spine Runtimes License），此处仅作内部评估」）。
  **这正是用户警告的「许可未审计就上架」同类雷**，级别见 §7.13。

修法（不在本分析范围，列 P0 前置）：把三个 WebView 引擎的注册挪进 debug 源集（像 Rive 那样按类名反射找），
**并**在 `resolveCallStage` 对 WebView 档加同一道 gate——两道都要，只挪注册挡不住服务端 renderer 字段。

### 9.5 摘掉 Lab 门的最小转正清单

「转正」=从 `app/src/debug/…/fxlab/` 挪进 `feature-companion/…/fx/` 生产路径，
受 `FxRenderPolicy`（reducedMotion / particles / 放大态降级）与既有 ≤3 实例、全画幅 ≤1 约束。

| # | 转正项 | 现在在哪 | 转正要补什么 | API 现实 |
|---|---|---|---|---|
| 1 | AGSL **光环** | `fxlab_agsl.agsl` | 接 `cmp.cue` 触发（现成 mapper）+ 进 `FxAssets` 词表一行 | **需 33+**；<33 走 Lottie 同形态回退 |
| 2 | AGSL **极光** | `fxlab_agsl_aurora.agsl` | 同上 | 同上 |
| 3 | AGSL **描边** | `fxlab_agsl_inner_rim.agsl` | 同上 | 同上 |
| 4 | AGSL **涟漪** | `fxlab_agsl_ripple.agsl` | 同上（cue→t 已有 replayTick 语义） | 同上 |
| 5 | **粒子爆发/环境漂浮**（particles.js/tsParticles 参数版） | `FxParticleSim.kt`（纯 JVM 已可测） | 出图从 Lab 的 GLES3 `TextureView` 换成 **`Canvas.drawPoints`/`drawCircle`**，别再引一条 EGL | API 21+，无门槛 |
| 6 | **排斥/连线交互场**（mouse repulse + line_linked 阈值） | 新纯函数（§9.1 particles.js 行） | 只加纯函数+单测，触摸源接既有 gesture 通道 | API 21+ |
| 7 | **极光式流动背景**（vanta 参数版，persona 网格/登录） | 复用 #2 的 shader 换 uniform | 全屏类走 `FxCategory.AMBIENCE`，受 particles 开关 | 需 33+；<33 用静态渐变 |

**P0 排序按用户要求（AGSL 粒子转正进正式舞台）——但有一条必须写死的前提**：验收机 ADY-AL00 = **API 31**，
AGSL 正向渲染至今**从未在任何真机上验过**（fxlab README：「新增三条特效的正向画面从未渲染过」）。
所以 P0 拆成两半，别把「转正」当成一次能收口的事：

- **P0-6a（现在就能收口）**：#5 #6 —— 纯 Compose Canvas 粒子，无 API 门槛，纯决策层可 JVM TDD，
  装机即可取数验证帧/内存。这才是「不等素材批次」能立刻上的那部分。
- **P0-6b（正向验收 BLOCKED）**：#1–#4 #7 —— 代码与降级路径可以先写并测（Lab 的
  `AgslAlphaProbe` 口径已现成：真的把 shader `main()` 里的 alpha 在 JVM 上算出来断言四角/边缘为 0），
  但**真机验收必须等 API 33+ 设备**。没有 33+ 机器之前，这条只能报 BLOCKED，不能报 PASS。

## 附录 A · ui-moments 逐组件判定表（54 项）

数据源：上游 https://github.com/guanmo-ai/ui-moments HEAD@2026-11-29（`--depth 1` 只读取证副本 `/tmp/ui-moments-audit` 不长期存在，引用以上游 URL+LICENSE 为准）。`在仓库` 列：**D**=内联在 `gallery/originals/<页>.html`（无资产文件，「拿资产」=从 demo HTML 摘 `<path d>`，全仓库仅 33 条内联 path）；**D+**=另有 `build-standalone.mjs` 单文件导出（仅 3 个）；**L**=`gallery/loaders/{originals,motifs}.mjs` 里的 CSS keyframes 字符串（可导 HTML/JSX）。全部 MIT，衍生文件保留版权头即可。

**共享物理（`interaction.mjs`/`interaction.css`，P0-1 MotionSpec 直接实现）**：
- `springValue()` 闭式阻尼弹簧：`e^(−15t)·(d·cos13t + (v+15d)/13·sin13t)`，clamp 0.48s、速度 clamp ±1100 → Compose `spring(stiffness=169f, dampingRatio≈0.577f)`（ω=13, ζ=15/(2·13)）。
- `rubberBand(v,min,max,limit) = edge + excess·0.35/(1+|excess|/limit)` —— 全站 overscroll 阻尼，`pointerInput` 内自写（Compose 无现成等价）。
- 触感：仅触摸设备 `vibrate(10)` → `performHapticFeedback(CLICK)` 按 pointerType 门控。
- loader 全部有 `--period` 参数化（0.2–5s）+ reduced-motion 暂停——映射 KeyframesSpec 1:1。
- 负 animation-delay（CSS 专有）在 Compose 的统一映射：共享 progress 上算 `phase = (p − offset + 1) % 1`（#24/#42/#48/#51 都靠它）。

### A1 · 36 控件

| # | 组件 | 核心手法 | 在仓库 | 判定 → Compose 等价 |
|---|---|---|---|---|
| 1 | Ink Switch 墨开关 | 圆形 clip 墨染铺满轨道+旋钮 spring+压扁 keyframes | D+ | 拿手法：`clipPath` Animatable 半径+squash KeyframesSpec |
| 2 | Detent Dial 档位盘 | atan2 旋转+阻尼 spring 吸附+rubberBand | D+ | 拿手法：pointerInput+`rotate`+SpringSimulation |
| 3 | Hold to Confirm 长按确认 | 线性填充+抖动+完成 check dash(24→0) | D | 拿手法+资产(check path)：`PathMeasure.getSegment`；状态机整套可搬 |
| 4 | Odometer Stepper 里程滚数 | 数字条 translateY+11 格循环+gradient mask 淡出 | D | 拿手法：clipToBounds+translationY+DstIn 渐变——Split-Flap 的地基 |
| 5 | Leaf Tabs 翻页页签 | rotateY 180° 带 translateZ 中帧+条形高度 stagger | D | 不采纳本批（graphicsLayer 可做，收益一般） |
| 6 | Tide Progress 潮汐进度 | canvas 物理 `a=46(target−x)−10.5v`+双频波面+水位文字反色 | D | **重点拿**：`spring(≈46f,stiff)`+`drawPath` 正弦波面，~60 行 |
| 7 | Magnet Grid 磁吸点阵 | 每点 `pull=max(0,1−d/80)` 位移+spring 回位 | D | 拿手法：单 Canvas+pointerInput；触控版进 P1-C |
| 8 | Jelly Cube 果冻块 | 沿运动方向 `rotate·scale(1+s,1−.6s)·rotate(−θ)`+甩速交接 | D+ | 拿手法：graphicsLayer+Animatable seed velocity（速度交接写法照抄） |
| 9 | Merge Drops 液滴合并 | SVG goo(feGaussianBlur7+alpha 22α−9 阈值) | D | 不拿 SVG 本体→AGSL metaball（P2-A） |
| 10 | Ripple Pad 涟漪垫 | 3 环 stagger140ms+按压时长蓄力 | D | 拿手法：drawCircle×3+蓄力时长——P1-A 触摸涟漪 |
| 11 | Bloom Toggle 绽放开关 | 6 花瓣 rotate60° 排布+延迟 35ms 开合 | D | 拿手法+花瓣 Path 几何 |
| 12 | Hue Orbit 色相环 | oklch(.72 .15 h) 12 色环+atan2 吸附 30° | D | 拿配色参数：Compose `Color.oklch()` 直用；对照 CallTheme 色环升级参考 |
| 13 | Pull Cord Lamp 拉绳灯 | rubberBand 拖拽+三子句释放判定+径向光锥 | D | 拿手法（释放判定最有价值） |
| 14 | Flip Coin 抛硬币 | rotateY 多圈+影子 scale/opacity 联动 | D | 不采纳本批 |
| 15 | Swipe to Confirm 滑动确认 | **sqrt 末端阻力+甩速提交 `x>32%&&v>450`** | D | **拿判定谓词**（比 Material swipeable 强）：P1-A |
| 16 | Pull to Refresh 下拉刷新 | dashoffset 环+阈值两子句+新行进场 | D | 拿手法：`drawArc(sweep=p·270)` 化简；阈值判定搬 |
| 17 | Elastic String 弹性绳 | 单 Q 贝塞尔控制点振动衰减 | D | 拿手法+路径模板：`quadraticBezierTo` 逐帧 |
| 18 | Domino Row 多米诺 | 68° fall+方向感知 stagger(70/55ms) | D | 拿手法：KeyframesSpec delayMillis——stagger 样板 |
| 19 | Rocker Switch 船型开关 | rotateY±13°+两半渐变翻面 | D | 不采纳本批 |
| 20 | Scrub Wave 波形擦洗 | 30 条高度表+播放头推进+甩动惯性 | D | 拿手法+高度表资产：音频可视化落点（聊天页） |
| 21 | Snap Grid 网格吸附 | 速度偏置最近格+spring+snap 触感 | D | 拿手法：Animatable<Offset>+haptic |
| 22 | Radial Menu 放射菜单 | 极角 200°+i·46.7° 出位+开合反序 stagger+「+」旋转 45° 成「×」 | D | 拿手法：FX 面板快捷入口直接用；+→× 只需 rotate(45f) |
| 23 | Step Track 步骤轨 | 轨宽 fraction+节点弹跳 1→1.35→1 | D | 拿手法：教学/引导步骤直接用 |
| 24 | Breath Orb 呼吸球 | 8s alternate 缩放+外环**相位偏移**(−0.25/−0.5s) | D | **拿手法**：listening 态呼吸=相位偏移映射（§5.4） |
| 25 | Copy Button 复制morph | 图标 scale+fade 互换+check dash16+label 竖向滚 | D | **拿**：P0-2 复制反馈 |
| 26 | Like Burst 点赞爆开 | 心 5 段压弹+环扩散+8 火花极坐标+计数滚动 | D | **拿**：P0-2 接 feedback PUT 契约 |
| 27 | Paper Plane Send 纸飞机发送 | 出(加速 ease-in)归(回弹)不对称缓动对+plane path | D | 拿手法+path 资产：发送按钮动效 |
| 28 | Download Ring 下载环 | dasharray=周长 81.7 进度+按钮宽度塌缩+check | D | **拿**：`drawArc(sweep)` 直译；语音下载/上传进度 |
| 29 | Code Shake 验证码抖 | 衰减振幅 shake+成功逐格点亮 | D | 拿手法：KeyframesSpec shake——登录/绑定错误反馈 |
| 30 | Bell Toggle 铃铛 | 多 key 摆锤(反相 −1.4×)+slash dash+badge pop | D | 拿手法+path 资产：消息通知开关 |
| 31 | Stroke Checklist 笔画勾选 | check dash18+删除线 scaleX+框 pop | D | 拿手法：清单/多选 |
| 32 | Pebble Rating 卵石评分 | 4 值 border-radius blob+RTL 悬停+弹跳 stagger | D | 不采纳（无评分场景）；blob 几何留参考 |
| 33 | Notch Slider 档位滑杆 | 拖拽中拇指变宽 34→44 抓握affordance | D | 拿手法：音量/亮度滑杆 touch affordance |
| 34 | Strength Meter 强度计 | 4 段延迟 50ms+眨眼 scaleY+slash | D | 拿手法+eye path：密码/权限开关 |
| 35 | Chip Input 标签输入 | chip scale 进出场+重复 shake | D | 拿手法：`animateEnterExit` 直接对配 |
| 36 | Plan Picker 套餐选择 | 指示框滑动+到位压扁 1.08/.94+先 snapTo 再动画 | D | **拿**：模式选择器样板（snapTo 防首帧滑过是 Compose 老坑） |

### A2 · 18 loader（全部 L；`--period` 参数化+reduced-motion 暂停，映射 KeyframesSpec 1:1）

| # | loader | 核心手法 | 判定 → Compose 等价 |
|---|---|---|---|
| 37 | Paper Fold 纸张折叠 | 3 叶 rotateZ−38°+rotateY 折返+相位 delay | 拿：graphicsLayer×3 KeyframesSpec |
| 38 | Signal Return 信号回转 | offset-path 多边形行程+终点 ping | **拿**：`PathMeasure.getPosTan`——Compose 比 CSS 更简单 |
| 39 | Tide Ring 潮环 | conic mask sweep 8%↔72%+独立自转 | **拿**：`drawArc(sweep)` 化简 mask——P0-4 主 loader |
| 40 | Stack Blocks 叠块 | 落块 impact squash(1.08,.86)+同向滑出 | 拿：KeyframesSpec 三拍 |
| 41 | Beat Bounce 节拍点 | 两端 squash(.78,1.16)+origin left | 拿：通话状态 thinking 小件 |
| 42 | Floating Text 浮字 | 逐字母 −22%/+4% 波浪 delay i·0.07 | 拿：共享相位技巧(同 #24) |
| 43 | Dot Field 点阵波 | 3×3 对角 scale 波 | 拿：单 Canvas 9 圆 |
| 44 | Sand Turn 沙漏 | 双梯形 clip+沙三角 scaleY+整翻 180° | 不采纳本批 |
| 45 | Article Skeleton 骨架微光 | 300% 宽渐变 background-position 扫+行 delay | **拿**：流式等待占位（P0-3 shimmer） |
| 46 | Clock Hands 时钟 | linear 长针+**steps(4) 离散短针** | 拿手法：KeyframesSpec 分段=steps 等价 |
| 47 | Orbit Pair 双星 | 父子反向旋转+scale=1−.45sin²(θ/2) | 解析式漂亮，拿：接通态双点 loader |
| 48 | Level Bars 电平 | 5 条 scaleY+**负分数 delay** 去同步 | **拿**：聊天页音频可视化（与现波形层对照） |
| 49 | Square Track 绕方 | 四角 hold 窗口(重复 offset 写法) | 拿手法：KeyframesSpec 原生支持重复 offset |
| 50 | Pendulum 单摆 | 38° alternate origin 顶点 | 拿手法：infiniteTransition Reverse |
| 51 | Nested Squares 回字 | 3 框 scale+rotate 相位扩散 | 拿手法：单 Canvas |
| 52 | Broken Ring 缺环 | dashed border+旋转+缩放双动画 | **拿**：`PathEffect.dashPathEffect` 1:1——P0-4 |
| 53 | Pixel Snake 方阵蛇 | 16 格 i/16−1 delay+蛇形索引重排 | 拿手法：蛇形 index 重排是全部思想 |
| 54 | Flip Tile 翻块 | rotateX 后 rotateY 序列两轴翻 | 不采纳本批 |

## 附 · 交接与引用

- ui-moments 浓缩交接：共享笔记 `effects-style-survey-ui-moments-20261129.md`；只读克隆 `/tmp/ui-moments-audit`。
- 上一轮 GitHub 趋势调研（AGSL 范式、rive-android 重写、psd2live 工具线）：共享笔记 `gh-trends-*-20261123.md`——本文与其结论全部兼容，无改判。
- 本文不改任何产品代码；实施从 §6 P0-1 起按 worker 分发。
