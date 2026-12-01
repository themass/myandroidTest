# 效果技术 × 产品结合报告（2026-11-30）

调研收敛文档。前一份（`2026-11-29-effects-style-integration.md`，下称「调研文」）负责「能不能拿、许可能不能过」；
本报告只回答**「放进产品的哪个面、走哪条渲染层、按什么顺序、怎么验收」**。不改任何 UI 代码——排期文档。

基线：`weifu-refactor` tip `c36d5ab3`（含 `e26ec3a0` OpenDesign 03 通话页生产化）。
文中每条「现状」都给文件路径；每条「判定」标 P0/P1/P2/不做；每条「未证」明写 BLOCKED，不猜。

## 0. 一页结论

1. **FX 词表是唯一入口，加特效是 5 触点配方，成本恒定**——`assets/fx/README.md` 已写明配方，
   `e26ec3a0` 把第 4 步从 `StageFxOptions.labels` 改成 string 资源（`values/`+`values-zh/`，
   `FxLabelResourcesTest` 钉一致性）。24 条资产全部 `tools/gen_lottie_fx.py` 自制，**零第三方素材面**。
   本报告新增的 5 条候选全部走同一配方——**不需要任何新渲染代码就能上词表**。
2. **纠正一个预设**：「5 条新特效大概率 6a CPU 粒子通道才能收口」不成立。现有生成器已经产出
   snow/rain/fireflies/coins 这类粒子风格 Lottie，樱花/红包雨/音符/蝴蝶 = 现成生成器的变体，
   星空 = 渐变+粒子也在 Lottie 规格内。**6a 粒子通道不是这 5 条的前置，是后续「重氛围/大点数」
   场景的性能升级道**（§4 W3 才排它）。
3. **单槽循环的硬约束会咬「夜景套装」**：`LottieFxLayer` 叠帽约束=「循环 1 条 + 一次性 1 条」
   （`fxLoopAssetId` 单槽，面板与画面同一份状态）。星空银河与萤火虫**不能同时开**。
   建议把萤火烤进 `fx_starry_sky` 资产内（首尾同态循环），而不是等渲染层扩槽。
4. **触发词冲突要先审计再报名**——`gestureAliases` 纪律：两个特效抢一个词会被 `FxWordTableTest` 钉红，
   但那是事后红。本报告 §3 已对 5 条新候选做完预审计（`stars`/`flowers`/`coin` 等已被占用）。
5. AGSL 线（6b）维持 **BLOCKED**：验收机 ADY-AL00=API31，Lab 三条新特效正向渲染从未真机验过
   （fxlab README 白纸黑字）。W4 是条件周，拿不到 33+ 设备就不排产出不报 PASS。

## 1. 接点盘点（全部是仓库事实，排期只在这些接点上动）

| 接点 | 现状（位置） | 对本报告的约束 |
|---|---|---|
| **cue 管线** | `cmp.cue → PresentationCue → AvatarJson → AvatarEventMapper → AvatarCommand.Gesture → uiState.gesture/gestureSeq → StageEffectMapper`；特效层只订阅这条 StateFlow 镜像，**无第二总线**（`StageEffect.kt`/`StageEffectMapper.kt` 顶部注释） | 新特效=新资产+新词，**不动管线**；cue 驱动=她的行为，面板只是替服务端发主词 |
| **词表** | `FxAssets` 24 条（13 事件响应 / 11 氛围）；主词=资产 id 去 `fx_` 前缀；别名只收同义说法（`gestureAliases`） | 新词必须过冲突审计；面板列白名单全量（加一行就进面板） |
| **循环槽** | `LottieFxLayer(loopAssetId=…)`：氛围单槽循环垫底 + 一次性 1 条画其上；槽在 `CompanionRoute.fxLoopAssetId`；停止=清槽不发 gesture（`FxPanelActions` 注释） | 氛围类全屏常驻最多 1 条；「套装」必须烤进单资产 |
| **降级** | `FxRenderPolicy`：reducedMotion→氛围 SKIP/事件静态帧；particles 关→氛围 SKIP；放大态→锚点类 SKIP | 每条新特效只需**选类别**，降级自动继承，测试钉死 |
| **锚点** | `Anchor{HEAD,BODY,HAND,FULL}`，HEAD=`Norm(0.5,0.28)`；`FxAnchorKind` 封闭二选一，**今天 24 条全是 SCREEN**，MESH 无一条在用 | 「停肩/贴脸」类特效 v1 仍是视口固定点，不跟随部件——文案不许承诺跟随 |
| **面板** | ModalBottomSheet 两节（特效 HER / 贴纸 USER），点击语义全在 `FxPanelActions` 纯决策层；文案走 string 资源 | 新条目自动进面板；置灰四态已有，不需新交互设计 |
| **相机小窗** | 贴纸节数据源=服务端 her 详情 stickers；`CameraFxOverlayPolicy.require(∈StickerAssetIds.ALLOWED)`；镜像 `StickerPanelMirrorTest` | USER 侧只走相机贴纸白名单，**舞台特效词不通用**；相机面本期不加新特效通道 |
| **状态芯片** | `CALL_STATE_CHIPS`=idle/listening/thinking/speaking（`PresentationCue.STATES` 子集，`CallPresentationHeader.kt`） | 芯片微动效是纯 UI 决策，可挂 ui-moments 移植件（§2 表 R 行） |
| **chat 消息面** | `chatkit MessageFooter`：ThumbUp/Down、Copy、Refresh、Volume 芯片 + `Reaction` 模型已存在 | Like Burst/Copy morph 是**芯片的动效升级**，不是新交互；接 feedback 契约（共享笔记 `message-feedback-20261126.md`）前先确认服务端 0003 迁移部署态 |
| **着陆页** | `PersonaGridScreen`/`PersonaLandingContent` 四态 | 进场 stagger 只允许 translation/alpha（低端帧率红线，调研文 §6 P1-C） |
| **性能线** | perf §4b：LIVE2D+特效全进程 CPU **146.1%/150%**；Lottie 连发 ΔPSS −1KB、+5 CPU pts；SIMPLE 档 CPU P95 26ms 无余量 | 任何**新渲染层**（粒子/AGSL）都要独立 p03 窗口取数才许转正；纯 Lottie 词条按「已证廉价」处理 |
| **Lab 区** | fxlab 五引擎全在 `app/src/debug`；AGSL 4 条 API33+ | 转正=从 debug 挪进 `feature-companion/…/fx/`，受 RenderPolicy 管辖 |

## 2. 映射总表（效果/技法 → 产品面 × 渲染层 × 工作量 × 优先级 × 风险 × 许可）

工作量=预计触碰文件面（TDD=纯决策层可 JVM 钉死）。许可列「自制」=进 `gen_lottie_fx.py` 零第三方面。

| # | 效果/技法 | 产品面 | 渲染层 | 优先级 | 工作量 | 风险 | 许可结论 |
|---|---|---|---|---|---|---|---|
| S1 | 樱花飘落 `fx_sakura`（氛围, FULL） | FX 词表+循环槽 | Lottie（生成器变体：snow/rain 通道） | **P0** | 5 触点配方，0 新渲染代码 | 循环槽占用（见 S2） | 自制 |
| S2 | 星空银河 `fx_starry_sky`（氛围, FULL） | FX 词表+循环槽；**萤火烤进同资产** | Lottie（渐变层+粒子层两层） | **P0** | 同上 | 与 fx_fireflies 抢循环槽=产品要裁决的「套装」语义 | 自制 |
| S3 | 红包雨 `fx_red_envelope`（事件响应, FULL） | FX 词表；春节运营位第一发 | Lottie（coins 生成器变体） | **P0** | 同上 | 运营日历依赖服务端 cue 词下发 | 自制 |
| S4 | 音乐音符 `fx_music_notes`（事件响应, HEAD） | FX 词表；「她唱歌」cue 的视觉锚点 | Lottie | **P0** | 同上 | sfx 层不存在（README 对雷声同样声明「不假造音频」）——**视觉先行，音频不承诺** | 自制 |
| S5 | 蝴蝶停肩 `fx_butterfly`（事件响应, HEAD→BODY 之间） | FX 词表；锚点管线压测件 | Lottie | **P0** | 同上 + 决定锚点（`Anchor` 无 SHOULDER，v1 用 HEAD 或 BODY） | SCREEN 锚点不跟随部件（24 条同样诚实说明）；文案禁「停在肩上」类跟随承诺 | 自制 |
| C1 | MotionSpec 令牌层（easing/spring/stagger 单一事实源） | 全局（chat/芯片/进场共用） | 纯数据 | **P0**（W1 内） | 1 新文件+测试 | 无 | ui-moments 令牌表移植：文件头留 MIT 一行 |
| C2 | Like Burst（心+8 火花+计数滚动, ui-moments #26） | chat `MessageFooter` ThumbUp 芯片 | Compose Canvas（火花几何纯函数） | **P0** | chatkit ~40 行 | 先确认服务端 feedback 0003 部署态（共享笔记） | 移植手法，MIT 头 |
| C3 | Copy morph（check dash 揭示, #25） | chat Copy 芯片 | PathMeasure dash 动画 | **P0** | ~30 行 | 无 | 同上 |
| R1 | 状态芯片微动效（idle=Breath Orb #24 / listening=Level Bars / thinking=Tide Ring #39 drawArc / speaking=Line Mask） | 通话页头部右卡（03 已上生产） | Compose Canvas | **P1** | ~60 行，选亮逻辑已是纯函数 | 芯片只有 4 枚，`interrupted` 故意不亮——不加位 | 移植手法，MIT 头 |
| R2 | 字幕 Line Mask Reveal + 流式 shimmer | 通话页字幕叠层 + chat 流式 | Compose clip | **P1** | 2 文件 | 无 | 技法无版权 |
| R3 | 通话计时 odometer / Split-Flap | 通话页头部左卡（03 已上生产） | Compose `graphicsLayer` | **P1** | 复用 R2 组件 | 透视翻牌是真 3D 手法，v1 用平面 odometer 变体 | 参数取自 react-bits 目录=**只取参数不取码**（Commons Clause，调研文 §7.2） |
| L1 | Persona 网格进场 stagger + Scroll-Velocity ticker | 着陆页 | Compose（translation/alpha only） | **P1** | 2 文件 | 低端帧率：禁 blur/scale 大图 | 移植手法（anime stagger 词汇），MIT 头 |
| P1 | CPU 粒子通道 6a（`FxParticleSim` 纯函数转正 + `Canvas.drawPoints`） | 舞台氛围重场景（樱花/萤火试点） | Compose Canvas（API21+） | **P1**（W3） | 新 fx 子包 ~150 行 + 测试 | **新渲染层**：p03 独立窗口取数才许转正；≤512 点起步 | 自研；参数表来自 particles.js/tsParticles（MIT，文件头一行） |
| G1 | AGSL 4 条转正（halo/aurora/rim/ripple, Lab→词表氛围替代） | 舞台氛围（发光/极光带/内缘/涟漪） | AGSL RuntimeShader **API33+** | **P2/BLOCKED** | shader 资产挪 `res/raw` + 词表接入 | 验收机 API31：正向渲染从未验过=BLOCKED，见 §4 W4 | 自写 shader（未取 Book of Shaders/Shadertoy 任何片段） |
| X1 | 液态 metaball 拖尾（Particleify Velvet / Merge Drops） | 舞台发光拖尾 | AGSL 33+ / Path-union <33 | P2 | — | 同 G1 设备门槛 | 只取参数（Particleify 闭源黑盒，调研文 §7.4） |
| X2 | 电弧/Electric（粒子沿线导通） | fx_lightning 升级 | 粒子通道 | P2 | — | 等 P1 稳定 | 只取参数 |
| N1 | WebView/three.js 渲染 | 任何正式面 | — | **不做** | — | 调研文 §9.4：验收机出画只能 toDataURL 帧搬运 + CPU 顶线 | — |
| N2 | Filament/真 3D 舞台 | 未来形象 | — | 不排期 | — | VRMC 扩展 Filament 零支持（检索 total=0），成本>收益 | Apache-2.0（将来再议） |

## 3. 5 条新候选的触发词预审计（先审后报，避免 W1 撞词才红）

已占用的词（`gestureAliases` 现表）：`stars`/`star`→star_eyes，`meteor(s)`→shooting_stars，
`flowers`/`gift_flowers`→give_flowers，`hearts`→heart_rain，`coin`→coins，`spot`→spotlight，
`sun*`→sunlight，`storm/thunder`→thunder（注意 `lightning` 归事件闪电——W4 之前别再收 thunderbolt 类别名）。

| 候选 | 主词 | 别名（只收同义说法） | 冲突结论 |
|---|---|---|---|
| 樱花飘落 | `sakura` | `cherry_blossom`, `cherry_blossoms` | ✅（**不收** `flowers`——已被送花占用） |
| 星空银河 | `starry_sky` | `night_sky`, `galaxy` | ✅（**不收** `stars`/`meteor`——已占用） |
| 红包雨 | `red_envelope` | `hongbao`, `lucky_money` | ✅（与 `coin` 分家：金币=事件雨，红包=春节事件） |
| 音乐音符 | `music_notes` | `notes`, `singing` | ✅（服务端「她唱歌」cue 词需服务端加；面板可先直发主词） |
| 蝴蝶停肩 | `butterfly` | `butterflies` | ✅ |

类别判定：樱花=氛围（particles 关必须停）、星空=氛围、红包雨=**事件响应**（运营触发的一次爆发，
particles 关仍播——与金币雨同类）、音符=事件响应、蝴蝶=事件响应。
循环槽语义：星空与萤火虫互斥（单槽）→ **产品裁决：W1 把萤火并入 fx_starry_sky 资产**，fx_fireflies 保留作独立选项。

## 4. 下 4 周落地序列

通用验收（每周都跑，缺一不可）：
`:feature-companion:testDebugUnitTest` 全绿（`FxWordTableTest` 词表/类别/降级/资产结构、
`FxLabelResourcesTest` 文案资源、`StickerPanelMirrorTest` 镜像）+ `:app:assembleChatDebug` 通过 +
生成脚本自检（≤100KB、无 `tx/tt/img/ddd`、氛围首尾同态）+ **只 build 不装机**（装机=协调会话纪律）。
真机判据走 `scripts/perf/p03_budget.py stage` 独占窗口，对照 perf §4b 基线数字（连发 ΔPSS −1KB、
CPU +5pts、SF fps ≥55）。

### W1 —— 词表扩容，零新渲染代码（S1 S2 + C1）
- 进词表：`fx_sakura`（氛围）、`fx_starry_sky`（氛围，**含萤火层**）；触发词按 §3 表。
- 渲染层：既有 Lottie 循环槽。生成器加两个函数（snow/rain 通道的花瓣/星点变体 + 渐变底层）。
- 并行动工：C1 `MotionSpec.kt`（纯数据+测试）——W2 的前置，不碰任何页面。
- 验收判据：新词全组钉子绿；面板出现两行新氛围且互斥切换正确（`fxActiveAmbienceAfterTap` 已有语义，加参数化用例）；
  p03 窗口：单条氛围循环 ΔCPU ≤ +5pts、SF fps ≥55（对照 4b 基线）；prewarm 时长增长 ≤ 可忽略
  （`LottieFxLayer` 启动全量 prewarm，词条 +2 的 IO 成本要读数不猜）。

### W2 —— 事件类两条 + chat 微交互（S3 S4 + C2 C3）

> **落地记录（2026-11-30，本会话）**：chat 面已落，效果词表两条未动（见下）。
>
> - **C2 反馈持久化真接上了**（走「接真持久化」分支：104 生产 alembic head=0005、`feedback` 列已在）。
>   契约一手核对自 agent-docs main `myproject/companion-agent/server/src/companion/api/http/routers/chat.py`
>   （`put_feedback` L325 + `_message_json` L85-88），不是 2026-11-26 那条口述笔记。要点：body **必带**
>   `feedback` 键（缺键 pydantic 422；`JSONObject.put(k,null)` 会删键，取消必须写显式 NULL）；
>   历史**只在有值时带**这个键（缺键=无反馈，不是坏数据）；404=不可评价（WHERE 带 role/owner/deleted）；
>   **不查回合锁**，所以生成中也能评上一条。钉子：`AgentFeedbackContractTest`。
> - **改前现状**（调查所得，不是假设）：点赞**根本没接这条契约**——写的是本地收藏
>   `FavoriteUtil(CHAT_OK)`，点踩走旧表单 `CHAT_FEEDBACK_URL`，历史 JSON 的 `feedback` 键端上完全不解析
>   （正是当年 `interrupted` 被丢掉那个坑的复发点）。现已切到 PUT，收藏那条退役
>   （遗留 CHAT_OK 行没有任何界面读取：`FavoriteScreen` 的类型映射不认它）。
> - **状态形状**：`likedIds`/`dislikedIds` 两个集合 → 一份「乐观覆盖层」`Map<id, String?>`，
>   渲染只有一条口径（有覆盖层条目用它、否则退回消息行自带的服务端值）。取消要留**值为 null 的墓碑条目**，
>   缺条目=跟随旧行值会把刚取消的赞画回来；写失败撤条目自动落回服务端真相。
>   字面量收在 `Feedback{Like,Dislike,normalize}` 一处，脏值归一 null（协议外取值不画选中态）。
> - **未扩面**（明确不做）：文字评论仍走旧表单——`/v1` 契约只有 `like|dislike`，**没有评论字段**，
>   端侧不臆造；要落 v1 得先扩服务端，属另一条任务线。点踩的「评价」与「评论」现在分两步各自成立。
> - **C1/C3 动效层已落**（chatkit 纯决策层 + 渲染消费）：`MotionSpec` 令牌、`LikeBurst`
>   （8 火星极角 `i/8·2π+0.2`、错开出场同时长、半径归一分数画在芯片内——卡片会裁剪）、
>   `CopyMorph`（对勾按**长度**占比顺序划线→停留→换回，不是按点数对半分）。
>   钉在 `FxMotionTest`，渲染层只乘芯片半边、不在 UI 里算三角函数。系统「移除动画」
>   （`ANIMATOR_DURATION_SCALE==0`，与舞台 `FxRenderPolicy` 同源判据）下两个都不放。
>   注：#26 的「计数滚动」没做——footer 没有计数可滚，那是列表级特性，不硬造。
> - **词表两条已补**（同日第二刀，commit 见下）：`fx_red_envelope`（事件/FULL，coins 下落通道换形：
>   圆角红封 8 点近似 + 封口折线 + 金色封印；触发词 `red_envelope|hongbao,lucky_money`——不蹭
>   `coins` 的打赏语义）与 `fx_music_notes`（事件/HEAD，符头+符干+旗，`music_notes|notes,singing`）。
>   两条都登记为**事件响应**：particles 关仍播、减弱动态降静态帧（`FxWordTableTest` 的降级钉子自动覆盖）。
>   HEAD 锚点所以放大态不播——`FxRenderPolicy` 既有 ZOOMED_ANCHOR 判据，与猫耳/星星眼同类。

- ~~进词表：`fx_red_envelope`（事件/FULL，coins 生成器变体）、`fx_music_notes`（事件/HEAD）。~~ **已落。**
- chat 面：`MessageFooter` ThumbUp→Like Burst（#26：8 火花极坐标 `i/8·2π+0.2` + 计数滚动）、
  Copy→morph（#25 check dashoffset→PathMeasure）。消费 W1 的 MotionSpec 令牌。
- **前置检查**：feedback PUT 契约服务端 0003 迁移部署态（共享笔记 `message-feedback-20261126.md`）——
  未部署则 C2 只落 UI 态+幂等本地态，标注等待，不假接服务端。
- 验收判据：`fxRowAction` REPLAY 用例；Burst 几何/滚动纯函数 TDD（红→绿+变异检查）；
  chatkit 测试全绿；p03 chat 页窗口无帧时回归（对照无特效基线 P95 ≤28ms）。

### W3 —— 粒子通道 6a 转正 + 锚点压测（P1 + S5）
- `FxParticleSim` 纯函数从 debug 挪进 `feature-companion/…/fx/particles/`（词表不动，渲染层新增），
  Compose `Canvas.drawPoints/drawCircle` 出图，≤512 点起步；挂进 `FxRenderPolicy`（particles 关必须全停）。
- 进词表：`fx_butterfly`（事件，锚点选 BODY 并注明 SCREEN 不跟随）。
- **转正判据（不达标就退回 Lab，不硬上）**：p03 独占窗口 LIVE2D 档 + 512 点粒子
  ΔCPU ≤ +8pts、ΔPSS ≤ +10MB、SF fps ≥55；SIMPLE 档另测一组（P95 26ms 无余量是最先破的一档）——
  任一项破线=点数减半复测，仍破=6a 只服务 LIVE2D 档或继续留 Lab。**这条是「转正」二字的全部含义。**
- 降级路径同周实现：`reducedMotion`→静态帧或 SKIP（按类别），低端机点数上限进 `FxRenderPolicy` 新参数。

> **落地记录（2026-11-30，a 段；协调线排期修正：真机取数拆到 b 段）**
>
> - **内核挪进主线**：`FxParticleSim`（+`ParticleKind`/`ParticleFrame`）从 `app/src/debug/fxlab`
>   **移**到 `feature-companion/…/fx/particles/`（不是复制——Lab 现在吃主线这一份：两份 sim =
>   漂移源头，而且 Lab 的读数必须是将来会上线的那份代码的读数）。行为钉子 `FxParticleSimTest`
>   跟着内核搬到主线测试面（9 条：确定性/上限/归一化/停得住 + 蝴蝶群两条）。
> - **渲染层** `ParticleFxLayer`：Compose `Canvas` + `drawCircle`（实心身 + 一圈翅影 = 每点两次，
>   比 `drawPoints` 单点更像虫群；`drawPoints` 在 1.9.5 的 `DrawScope` 上确认可用但视觉不划算）。
>   固定步长 `sim.step(1/60)` + `delay(16)`，`isActive` 退出即清场；锚点盒换算复用 `FxAnchors`
>   （与 LottieFxLayer 同一组基准点，不留第二套事实源）。触发流同一个 gestureSeq，降级同一个
>   `FxRenderPolicy`；**不加 pointerInput、不进 GL**（架构红线由 `FxEngineAgnosticTest` 扫源码钉）。
> - **词表分流**：`Spec.particleChannel` 是唯一分流点——`LottieFxLayer` 跳过通道条目（也不预热
>   不存在的 json），`ParticleFxLayer` 只认通道条目。`fx_butterfly` = 事件/BODY/通道，触发词
>   `butterfly | butterflies`（预审无撞词）。**通道不产 json**：json 校验钉子按通道分支跳过，
>   「通道条目却有 json」被 `StageParticleChannelTest` 钉红（两份事实源是漂移源头）。
> - **降级按通道口径（比 Lottie 事件类严）**：`particles` 关 → 全停（新 `SkipReason.PARTICLE_CHANNEL_DISABLED`，
>   通道本身就是粒子，「事件响应仍播」对它不成立）；`reducedMotion` → 不播（`PARTICLE_CHANNEL_REDUCED_MOTION`，
>   点数图没有可退的静态帧）。放大态照旧 `ZOOMED_ANCHOR`。两个原有全表循环显式分支处理通道条目，
>   不静默跳过——否则「particles 关仍播」会被默默放过。
> - **转正门（协调线的「别在取数前把蝴蝶挂进正式 FX 面板」）**：`StageParticleChannel`
>   （debuggable 默认开 / pref `companion_fx.particle_channel` 显式开，独立 prefs 文件——fx 包不 import
>   `ks.myapp.dh`）。门关 = 舞台不挂粒子层 + `StageFxOptions.options(particleEnabled=false)` 默认过滤通道行；
>   门开 = 两处同时出现（dh-lab「特效测试」面板能点到蝴蝶，走同一条 Gesture 词表）。
>   **摘门 = 取数过线后的一个参数动作**，门本身为「摘掉它」而设计。b 段破线处置照旧：点数减半复测 →
>   仍破则 6a 只服务 LIVE2D 档或继续留 Lab。
> - **文案红线（S5）**：面板写「蝴蝶绕身 / Butterfly swarm」，不写「停在肩上」——SCREEN 锚点不跟随部件，
>   跟随承诺在词表里是撒谎（`anchorKind` 仍是 SCREEN，MESH 未实现）。
> - 低端机点数上限**没做**（报告写的「`FxRenderPolicy` 新参数」）：b 段取数才知道该给哪个档、
>   限到多少点，现在拍数字就是猜。
>
> **b 段取数旋钮（同日补，按协调线「两个规模都进 notes」的补充）**：`FxParticleSim` 加构造参数
> `pointOverride`（0=出厂；>0 取数抬规模，钳到 `MAX_COUNT`），dh-lab 面板加「出厂 / 512」规模臂 +
> 当前读数，写 pref `companion_fx.particle_points`。**两个规模在同一个包里测**——改常量重打包会让
> 差分基线包与实测包不是同一份代码，那组 ΔCPU/ΔPSS 就不成立。出厂代码永远传 0（正式包蝴蝶 64 点、
> 面板没有规模臂）。两条口径保护钉子：同规模两次跑逐帧一致；ambient 抬到 512 后必须**稳定 512 活点**
> （补点若仍按出厂 96 补，「512 的读数」其实只有 96 点在跑——差分会好看但数字是假的）。


> **产品缺陷 D1（真机 2026-11-30，装机走查抓到；已修=方案 a）**
>
> 现象：V2279A 通话页 LIVE2D 档下，蝴蝶粒子群不可见（BodyColor `FFC966` ±12 紧匹配逐像素计数
> 全程平坦 ±35），而同页同触发链的 `fireworks` 可见。**根因**：`DigitalHumanLabHost` 对 LIVE2D
> 无条件 `stage.scale = 1.22f`（默认略放大才看得清唇形，`776de067`）→ `isZoomed = scale > 1.01f`
> 恒真 → `FxRenderPolicy` 的 `ZOOMED_ANCHOR` 把全部非 FULL 锚点特效**静默** SKIP。
> 两条规则同日（11-23）落地、互不测试：`faa2911e` 引入闸，`776de067` 引入默认放大。
>
> **波及面（记入验收账，修完必须「眼见为实」）**：29 条资产里 19 条 FULL、**10 条非 FULL**
> ——`fx_pat_head`(HEAD) `fx_wave`(HAND) `fx_cat_ears` `fx_star_eyes` `fx_blush`(HEAD)
> `fx_bubbles`(BODY) `fx_halo`(BODY) `fx_sparkle`(HAND) `fx_music_notes`(HEAD) `fx_butterfly`(BODY)。
> LIVE2D 默认态下这 10 条一条都不画，含猫耳/星星眼/脸红这类贴脸反馈——**用户现在根本看不到**。
> 附带损失：6a 粒子通道的 b 段 perf 取数三轮全是空转读数（policy SKIP → sim 根本不构造），
> 已作废重跑。SIMPLE 档走 `reset()`=1x，所以这条以前不暴露。
>
> **修法（方案 a：叠加层跟随舞台变换）**：新增纯函数 `FxStageTransform`
> （`screen = C + (p−C)·scale + offsetFraction·viewport`，原点=视口中心，与引擎 View /
> `graphicsLayer` 的默认 pivot 同一个；偏移用视口分数，因为 fx 层按 Dp、宿主按 px，两边不共享单位）。
> 两条渲染层的 `stageZoomed: Boolean` → `stage: FxStageTransform.Snapshot`（默认 `IDENTITY`=不跟随，
> 无舞台的 Lab 对比页不必传）；宿主在外层 Box `onSizeChanged` 量一次视口 px 换算进快照。
> **`ZOOMED_ANCHOR` SKIP 分支退役**（枚举值保留只为旧日志可读，不再有代码返回它，
> 由 `FxRenderPolicyTest.retired_reason_is_never_returned` 扫全表×全降级组合钉住）。
> `FULL` 仍不跟随——全屏氛围是视口构图，放大看人时雨雪该铺满（这条语义没动，有钉子）。
>
> 为什么不选 b/c：b 的阈值是魔法数且 2x 捏合时锚点真会飘；c（取数时先复位 1x）测的是用户不在的
> 状态，判据作废。a 和「特效走叠加层、决策层单一事实源」一致——闸的本意就是防锚点漂移，
> 跟随变换后这层顾虑从根上消掉。
>
> 钉子（TDD 红→绿）：新增 `FxStageTransformTest` 8 条（**1x 与旧口径逐位相同**——不放大时行为
> 不许变 / 1.22 BODY 随人物向外推 / 2x 的 HEAD、HAND 仍落在人物上 / offset 等量平移不改尺寸 /
> FULL 在 1、1.22、4x 下都铺满 / IDENTITY 口径）。三处旧 `ZOOMED_ANCHOR` 钉子**保留但断言反转**
> （语义变更留在测试里，不删），其中全表那条顺带把「10 条」量化成断言 = 走查清单。
> 诊断日志（`7a2daea8`）原样保留，SKIP 仍带 reason 打日志。
>
> **D1 真机复验 + b 段差分（V2279A，包 = `f4e1b23a` 现场 assemble，pid 9154，LIVE2D 通话页，
> 默认 1.22 态全程不碰复位；17:00–17:11 完成运行，取数口径 /proc/stat + gfxinfo + meminfo，
> 30s 窗口；触发 = `am broadcast DEBUG_STAGE_GESTURE butterfly --ei duration_s 30`）**
>
> - 修复生效实锤：新仪器全绿——`trigger → swarm start scale=… → first frame live=N →
>   heartbeat live=N canvas=box=1103x1103px dotR=13px`，64 窗 live=64、512 窗 live=512，
>   无一 `never-drawn`，未出现 SKIP。金色像素（`FFC966` ±12 紧匹配，全帧）idle@1.22=3375 →
>   持群 **43591/44753**（对照修复前平坦 ±35）。
> - **IDLE×3**：205.6 / 209.5 / 194.8 pts（均值 203.3），fps 60.7，jank 0.05%，P95 16ms。
> - **HELD 64（出厂规模）**：206.0 pts，fps 60.7，jank 0.05%，P95 16ms → **ΔCPU ≈ 0，三指标全绿**。
> - **HELD 512（判据门规模）**：227.6 / 218.2 pts（均值 222.9），fps 60.7，jank 3.75%，P95 22ms，
>   PSS 641→586MB → **ΔCPU ≈ +20 pts，超出判据 +8 pts 线**；fps≥55 ✓、jank<5% ✓、PSS ✓。
>   口径注：空闲自身三次散布就有 ±15 pts，+20 落在边缘，不能当稳态结论。
> - **处置**：按既定「破线 → 点数减半复测」——规模臂已加 **256 档**（`c1fda72a`），减半在
>   **同一个包**上点得到；改常量重打包会让基线与实测不是同一份代码，差分当场作废。
>   64 出厂值在噪声内 = 几乎免费，所以「出厂 64 能不能上线」与「512 能不能过门」是两个独立结论。
> - **未完成（不算 PASS）**：SIMPLE 档两规模未跑（手机被用户拿走）；10 条非 FULL 走查确证 2 条
>   （blush 97.6k、star_eyes 70.6k > 噪声地板 60–63k），cat_ears 62.7k≈噪声**未确证**
>   （帽子区被 Lab 浮层挡 + 时序），其余 7 条未跑。走查下一步走正式 FX 面板的常驻开关行。
> - **同包纪律提醒**：上述差分属于 `f4e1b23a`。若为 10 条走查装 `c1fda72a`（只动日志 + 规模臂
>   多一档），**IDLE 基线需在新包重取**，别把两个包的均值相减。
>
> **b 段全套复跑 + 判线（V2279A，包 = `e98dc6ad` 现场 assemble，17:22–17:39 完成运行，
> 口径 /proc/stat + gfxinfo + meminfo；每窗由 `ParticleFxLayer` 心跳 `live=N` 背书「真在画」）**
>
> LIVE2D（默认 1.22，线上代表态）｜IDLE×3 = 138.3 / 136.3 / 130.6（均值 **135.1**，散布 7.7）
>
> | 规模 | CPU pts | ΔCPU vs 均值 | fps | jank | P95 |
> |---|---|---|---|---|---|
> | 64（出厂） | 147.0 | **+11.9** | 59.6 | 0.95% | 18ms |
> | 256 | 157.5 | **+22.4** | 60.2 | 0.80% | 23ms |
> | 512（判据门规模） | 163.0 | **+27.9** | 60.3 | 1.59% | 26ms |
>
> 金色像素 @1.22：idle 3375 → 持群 43591/44753。走查：SIMPLE 档 9/9 条非 FULL Lottie 都打出
> `render anchor=… box=[…]`（日志实锤=层已落位）；LIVE2D `cat_ears render box=[45,30 281x281]dp
> stage=1.22x` ——跟随快照在日志里自证。其余 7 条 LIVE2D 视觉走查被断线遮屏挡住（网络：17:39 起
> `api.sspacee.com` 10s 超时，用户当时在机上配 VPN，疑似被拦）。
>
> SIMPLE（1.0x）｜IDLE×2 = 180.5 / 172.3（均值 176.4，jank 地板 0.05%）
>
> | 规模 | CPU pts | ΔCPU | fps | jank | P95 |
> |---|---|---|---|---|---|
> | 64 | 171.7 | **−4.7（噪声内）** | 68.9 ⚠️ | 0.54% | 25ms |
> | 512 | 197.8 | +21.4 | 60.7 | **72.80% → 判 VOID** | 36ms |
>
> **判线结论（按既定判据：LIVE2D + 512 点，ΔCPU ≤ +8pts、ΔPSS ≤ +10MB、SF fps ≥ 55）**
>
> 1. **512 能力门 = FAIL，且不靠边缘判定**：两轮独立复跑 ΔCPU = **+19.6**（`f4e1b23a` 轮）与
>    **+27.9**（本轮），分别是 +8 线的 2.4× 与 3.5×。fps/jank 都过，CPU 单项破线即不过。
>    「空闲自身散布 ±15」的辩解不成立——破线幅度远大于任何一轮的噪声带。
> 2. **减半复测（256）也已破线**：+22.4 > +8。按既定处置链（破线 → 点数减半复测 → 仍破 → 退 Lab），
>    落点就是 **6a 通道不进正式 FX 面板**，蝴蝶维持 64 点 + 调试门内（现状不变）。
> 3. **64 出厂 ≠「免费」——这是本轮最该纠正的读法**：LIVE2D 下 ΔCPU **+11.9**（对均值 135.1），
>    **大于**该轮 idle 自身散布 7.7，即它是可测量的一次抬升（≈ +9% 场景成本），不是噪声；
>    上一轮同规模测到 +2.7。两轮分别是 +2.7 与 +11.9，符号一致但幅度差 4 倍，均值 +7.3 只是
>    **擦 +8 线**而非远离——不能拿它当「转正安全」的正面证据。SIMPLE 下 Δ ≈ −4.7（真在噪声内）。
>    另：64 窗 jank 0.95%，而本轮**没有同轮 IDLE 的 jank 读数**（0.05% 是上一轮 `f4e1b23a` 的
>    idle 地板）——跨轮比较只能算线索：绝对值远低于 5% 线，但「粒子是否抬 jank」在 LIVE2D 下
>    尚未在同轮内对照过。
> 4. **SIMPLE 64 的 fps 68.9 不能当性能收益**：68.9 > 60 只有两种解释——面板不在 60Hz 档
>    （V2279A 的实际刷新率我没核实，不猜），或 fps 派生口径有问题；两种都不支持引用。
>    且该组 **IDLE 没有同口径 fps 对照**（只给了 jank 地板），所以 SIMPLE 的 fps 单项本轮
>    证据等级降级；CPU 单项不受影响。SIMPLE 512 的 jank 72.80% 同窗断线事故 → **VOID**，
>    必须干净复测才能引用。
> 5. **低端机上限档现在不该设**（报告原先写的「`FxRenderPolicy` 新参数」）：上限档只在出厂规模
>    高于它时才有意义，而出厂就是 64 < 256；且我们没有「降到 256 就达标」的证据（256 反而 +22.4）。
>    等有低端机真机数字再谈档位，现在设等于用猜的数字写策略。
> 6. **仍未评估/未跑（不算 PASS）**：本轮**三档 PSS 全部没取** → ΔPSS ≤ +10MB 判据从未满足过
>    （只有一轮的 641→586MB，而那是下降、更像 GC 噪声，不能当「无泄漏」证据）；SIMPLE×256 从未跑；
>    SIMPLE×512 VOID；LIVE2D 7 条视觉走查未完。
> 7. **场景指纹必须进 perf 口径（方法学收获）**：同一台机、同名义场景，两轮 LIVE2D IDLE 绝对值是
>    **203.3 vs 135.1**（差 ~50%），噪声带也不同（±15 vs ±4）。所以「同包同场景」不够——后续 perf
>    判定必须把 IDLE 绝对水平当场景指纹记录，并要求 IDLE 落在可接受带内才算可比窗口；跨轮的
>    绝对 pts 与 Δ 都不可互引。两轮对同一 512 规模给出 +19.6 / +27.9，说明粒子成本不是简单加性
>    常数（场景越忙，增量占比越小）——这条记为未解问题，不编成因。
>
> **b 段终审判词（收口；料源 = notes `fx-acceptance-result-20261130.md` 末尾两节）**
>
> 判据原文：**LIVE2D + 512 点** → ΔCPU ≤ +8pts、ΔPSS ≤ +10MB、SF fps ≥ 55。
> 处置链：破线 → 点数减半复测 → 仍破 → 退 Lab。
>
> 1. **512 能力门 = FAIL（维持，不重开）**。今天没有新的干净 LIVE2D@512 窗（SIMPLE 那一窗 VOID，
>    见 4），唯一两次干净读数在 `e98dc6ad`（17:22–17:39）：ΔCPU **+27.9** 与 **+19.6** = 判据的
>    2.4× 与 3.5×。`c1fda72a` 之后粒子渲染路径没改判定只加日志，tip 前移不影响这条结论。
>    按处置链，减半档 256 在 LIVE2D 也是 +22.4（17:2x 批）→ **落点 = 通道不进正式 FX 面板**。
> 2. **64 出厂在 LIVE2D 上是「可测成本」，不是免费**：两批独立干净读数 ΔCPU **+11.9**
>    （`e98dc6ad`/17:2x，对应该轮 idle 散布 7.7）与 **+16.3**（`391b8f39`/19:05–19:10）
>    ≈ +8% 场景成本，即那条为 512 写的 +8 预算的 1.5–2×。fps 59.6–60.3 ✓；jank **未升**
>    （19:0x 批 IDLE 6.02% → @64 2.55%）→ LIVE2D 上 64 点没有可测的帧节奏代价。
>    判据本来只给 512 写（口径错配，见 6c），所以 64 的结论是「成本已知、当前可接受」，
>    不是「免费」、也不是「转正安全的正面证据」。
> 3. **驳「IDLE 波动带 ~50% ⇒ +16.3 在带内不破线」**：那条辩护把判据变成不可证伪——带宽若真是 ±97pts，
>    则 +8 这条线永远不可能被破。干净做法是用**同批重复 IDLE 窗**量带宽：19:0x 批只有一个 IDLE 窗，
>    该批没有带宽可谈；17:2x 批 IDLE×3 的带宽是 7.7，+11.9 在它之外。跨批的 178–194 是场景差，
>    不能拿来当同批带宽用（见上一条方法学收获）。
>    同理**不采纳「CPU 随规模近乎平 ⇒ 粒子模拟本身便宜」**：CPU 平是因为跨窗漂移带（178–194）比
>    粒子增量（8–30）还大 —— CPU 在这些窗里没有分辨力，不等于粒子免费。512 的 FAIL 依据是 17:2x
>    那两次干净 LIVE2D@512（+27.9 / +19.6），全天没有第三条干净 LIVE2D@512，故维持原判。
> 4. **「512 把 SIMPLE 帧节奏压死」不入账——那一窗被冷启污染**：force-stop 后重跑，PSS 起点
>    498589KB，而上一窗终点是 598557KB（差 ~100MB = 新进程），窗内 PSS **+65.7MB**（= 冷启/JIT/GC），
>    同一窗 CPU 反而比 IDLE **低 6.1** → 窗内 CPU 与 jank 互相矛盾，99.79% 不能归因给 512 点。
>    **SIMPLE@512 至今没有有效读数。**
> 5. **SIMPLE@256 的 jank 增量是真的（同进程同口径）**：IDLE 66.41%(1224/1843) → @256 92.60%(1702/1838)
>    = **+26pts**，而 CPU 只 +13.6。与 LIVE2D@64「jank 无损」对照 → 粒子的帧节奏代价在 SIMPLE 舞台明显。
>    但 **SIMPLE 空闲 legacy jank 本身 66–73%**（19:33 批 73.10%、21:16 批 66.41%）= 舞台自身既有缺陷，
>    非粒子造成；jank 在这种底色下只能看**同窗内增量**，绝对值无意义。该舞台缺陷已独立立案为
>    **D9（SIMPLE 舞台底色 jank，归通话页线）**，不在 FX 线范围内，我不擅自改（也不许用 FX 线的窗替它作证）。
> 6. **ΔPSS 判据在现有口径下不可测 → 必须重述才成立**：
>    (a) 单窗内 idle 自身 30s PSS 就有 **+43.3MB**（19:05 IDLE 485491→529841KB），拿绝对 PSS 比 ≤10MB
>        等于任何窗都必挂；(b) 可用口径 = **粒子窗的 30s PSS 增长 − 同批同形态 IDLE 窗的增长**。
>        按此算，19:0x 批 = (+51.7) − (+43.3) = **+8.4MB**，落在 10MB 线内——这是全天唯一一次 PSS 项真被
>        满足（64 点、LIVE2D、face cam 关）；(c) 判据重述建议：规模写死为出厂 64（发货规模）而非 512
>        （512 只作能力探测，不再当门），ΔPSS 用 (b) 的增长差，jank 用同窗增量。
> 7. **收口决定（b 段按此关线）**：6a 通道**不进正式 FX 面板**；蝴蝶保持 64 点、仅调试门内——
>    **现状即终态，本轮不动代码**。256/512 都不作发货档；**低端机上限档不设**（无「降到 X 即达标」
>    证据，SIMPLE 上 256 反把 jank 抬 26 点）。b 段状态：**512 门 FAIL 已定**；64 = CPU 可测成本
>    + fps/jank 无损 + PSS **+8.4MB**（须用重述口径才成立）；**不再补跑**，除一种前置：将来若要把
>    蝴蝶放进正式面板，须先按重述口径在 LIVE2D@64 复跑，并先修 **D9**（SIMPLE 舞台底色 jank）。
>    协调线已按本判词改账（notes `fx-acceptance-result-20261130.md`「按终审改账」节 7 条，与判词一致），
>    **b 段 2026-11-30 关线**；D9 由协调线台账独立立案、归通话页线。
> 8. 仪器与坑入册：(a) `heartbeat live=/scale=` 是每窗必查闸门——今天它抓出 live=256 的污染窗，
>    仪器值回票价；(b) `particleScale` 是 `remember(context)`，**挂断重进不重读 pref**（改规模必须
>    force-stop 冷启）——已知缺陷，属 debug 取数面；不在主线改（闸门已在 heartbeat 上，代价只是一窗重跑），
>    记为待办。

### W4 —— 条件周：AGSL 6b（拿得到 API33+ 设备才做）
- **若 33+ 设备到位**：Lab 4 条 shader 资产挪进生产 `res/raw`，作为氛围「发光」替代接词表
  （JVM 口径复用 `AgslAlphaProbe`：真算 alpha 断言四角/边缘=0）；真机正向渲染+摄像头场景合成=验收主体。
- **若设备未到**：本周改收 R2（字幕 Line Mask + shimmer）与 R3（odometer 计时）——两者零设备门槛。
  AGSL 保持 **BLOCKED 记录在案**，不许用 JVM 测试冒充真机 PASS（fxlab README 已定这条口径）。

> **落地记录（2026-11-30，R2/R3 已收；AGSL 仍 BLOCKED——无 33+ 设备）**
>
> - **决策层** `chatkit/…/message/RevealMotion.kt`：`LineReveal`（逐行揭罩分数：ease-out、单调不减、
>   钳位、减弱动态恒 1）、`TextShimmer`（扫光中心位置分数：完整进出所以循环无缝、减弱动态返回 null）、
>   `CallClock`（`digits` 与 `CallHeader` 现有 `formatDuration` **同一口径** `%02d:%02d`、分钟滚过 59
>   不切小时、负值钳零；`columns` 逐列翻牌状态）。
>   数全在纯层，渲染只按数画（与 W1 `MotionSpec` 同纪律）；钉子 `RevealAndOdometerTest` 13 条。
> - **渲染层** `RevealRender.kt`：`RevealCaptionText`（画布 clip，不改布局→不抖位；扫光只在**她还在说这句**
>   时跑——说完了还来回扫等于承诺「还在生成」）、`OdometerClock`（平面翻牌，透视翻牌是真 3D 手法，
>   v1 用平面变体=R3 的诚实标注；数字由调用方给，与通话页「本页不自己计时」分工一致）。
>   一位一列靠 Roboto 数字本身等宽，不引 `FontFeature`、不换 Monospace——换了会和顶栏字体不一致。
> - **没挂进通话页（本刀有意为之）**：挂载点写在各组件 KDoc（`CaptionLine` 换 alpha 动画规格 /
>   `CallHeader` 换 CONNECTED 分支）。协调线马上装 tip 取粒子通道的 ΔCPU、ΔPSS 与 **SF fps**——
>   SF fps 是绝对值判据、SIMPLE 档 P95 26ms 无余量，通话页在取数前多一条每帧动画就会把
>   「6a 破没破线」这个问题问歪。**所以这两项的状态是「组件已备料，挂载待数字回来」，真机观感未验。**
> - 许可照 §7.2：技法参照 react-bits Odometer / ui-moments line-mask，**只取参数类别不取码**
>   （Commons Clause），数值是本地定的并钉在测试里。
> - AGSL 6b 保持 BLOCKED：无 33+ 设备，没有用 JVM 测试冒充真机 PASS。


## 5. 渲染层路线（一句话版）

**W1-W2 全部走既有 Lottie 通道（已证廉价）→ W3 才把 CPU 粒子通道转正（性能升级道，不是新特效的前置）
→ AGSL 在无 33+ 设备前不存在于排期正文。** 叠帽约束（循环 1+一次性 1）意味着词表从 24 涨到 29
**不增加**任何稳态合成成本——成本只在「谁占循环槽」，这是产品语义问题不是渲染问题。

## 6. 许可结论汇总

- 本报告所有词表条目（含 5 条新候选）走 `gen_lottie_fx.py` 自制——**零第三方素材/代码面**，
  与现有 24 条同一结论（`assets/fx/README.md` 许可列逐条已登记）。
- 移植件（C1-C3、R1-R3、L1、P1 参数表）来自 ui-moments/particles.js 系——**全部 MIT**，
  衍生 Kotlin 文件头保留一行版权注释即可（写法见调研文 §7.7）。
- 参数词汇来自 react-bits 目录 = **只取参数不取码**（Commons Clause 禁「ported version」再分发）。
- Book of Shaders / Shadertoy / Particleify / Mobbin 的禁抄条款继续生效（调研文 §7.12-7.14）——
  本报告未从这些来源取任何片段，AGSL 线全部自写。
- 未审即禁的旧规不变：GSAP 不进依赖清单与 brief；WebView 资产（spine-webgl 进 release 一条）
  是**待处置项**（调研文 §9.4），与本报告排期无交集。

## 7. 明确不做 / 阻塞项

| 项 | 状态 | 解锁条件 |
|---|---|---|
| AGSL 转正（G1） | **BLOCKED** | 任意 API33+ 验收设备（协调会话装机口径） |
| 特效音频/sfx 层 | 不在本报告范围 | 产品立项（音符特效只是视觉锚点，不承诺音频） |
| MESH 锚点（跟随部件） | 词表字段已备好，实现未排 | 触摸换源线（`af0e16a1` 契约已并主线）之后 |
| 星空+萤火同开 | 单槽不支持 | 烤资产（W1 建议）或渲染层扩槽（先有真实需求再动 `LottieFxLayer`） |
| 服务端 cue 词下发（红包/唱歌） | 端侧可先行（面板直发） | 服务端在 `ca` 侧加 gesture 词；主词已定（§3 表） |
| WebView 引擎无闸 + spine-webgl 进 release | 待处置（调研文 §9.4/§7.14） | 协调会话派 worker，与特效排期并行不冲突 |

## 附 · 交接

- 素材底座：调研文 §9（three.js 粒子生态 + VRM + 转正清单）；本文只做产品化收敛，未扩调研面。
- worker 可并行的安全面（互不碰文件）：W1 生成器+词表（1 个 worker）、W1 MotionSpec（另 1 个）、
  W2 chatkit（第 3 个）——三个并行安全；W3 粒子通道等 W1 合入后开。
- 本会话未装机、未改任何 UI 代码。
