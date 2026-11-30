# persona 与 her：两条线，一条流程

日期：2026-11-28｜状态：架构决定。本文回答「chat 那一套角色管理能否跟 her 分开」，并与 2026-11-27 的四份设计对账：[全球蓝图](2026-11-27-her-global-blueprint.md)、[角色与可替换资源契约](2026-11-27-her-character-wardrobe-contract.md)、[pack/相机/特效](2026-11-27-her-pack-camera-effects.md)、[Hermes 生产工作台设计](../superpowers/specs/2026-11-27-hermes-live2d-production-design.md)。契约文档的 `HerCharacter / HerRelease / HerInstance / HerSession` 是权威命名；本文决定它们在服务端与客户端映射到哪些对象和表，以及 her 实体放在哪里。

服务端事实基于已上线的 `ecbfe48a`（`ca_character_pack` 库优先链 + `/v1/characters` renderer 出参）；Android 事实基于 `weifu-refactor` tip `27f8afc9`。

## 1. 决定：分开，分界点在「呈现实体的所有权」

**分开，而且地基已经打了一半。** 自 2026-11-27 起 `ca_character_pack` 是 persona 封装的权威来源（库优先、文件兜底），renderer 与 pack_asset 已退化为卡内「指针」。剩下的真正问题只有一个：**呈现（her）是角色卡里的一个指针，还是独立实体？**

决定：**独立实体（her 注册表）**。三条理由：

1. **用户自定义 her 必须是独立对象。** 它属于用户而非系统角色，生命周期（生成→审核→发布→撤回）独立于任何 persona。「卡内指针」装不下带所有权的对象。
2. **renderer 中立是法务必需**（§6.4）。用户内容不能走 Live2D，系统角色可以。引擎判别只能长在呈现实体上，不能长在角色身份上——否则换形象必然连带换人格记录。
3. **衣橱、特效、贴纸绑定在模型（her）上，不是 persona。** `wardrobe-spec` 单一事实源要挂在一个具体模型包版本上，her 成为实体它才有挂载点。

同时**流程与逻辑同构**：两条线共享同一条生命周期状态机 `list → download → verify → install → activate → 进房`（§4），共享同一套列表/卡片 UI 组件。persona 的「安装」是部署播种，her 的「安装」是端上装包——状态机是一个实现，store 不同。这正是用户说的「角色分开但是流程和逻辑可以是一样的」的严格化。

## 2. 对象模型（与契约文档对账）

| 契约对象 | 责任 | 服务端落点 | 客户端落点 |
| --- | --- | --- | --- |
| `HerCharacter` | persona 线身份：稳定 ID、姓名、多语言介绍、封面 | `ca_character_pack` 行（已有）+ 文件兜底 + `ca_role_card` 用户覆盖 | `CharacterCatalog`（已有） |
| `HerRelease` | 不可变发布版本：**一组 pin** — personaProfileRef、voiceProfileRef、skillProfileRef、herRef、wardrobeSpecRef | 现阶段 = character pack_version + `ca_character_her` 绑定；pin 语义先行 | 会话请求的 character_id（现状） |
| `HerPack`（本文新增实体） | 呈现实体：renderer、模型包（asset/version/hash）、默认音色、特效/贴纸目录、触摸区、缩略图 | `ca_her_pack`（新，§3） | `AvatarPackStore`（已有校验-安装基础） |
| 绑定 | role ↔ her，默认一对一，可扩展多候选 | `ca_character_her`（新） | — |
| `HerInstance` | 用户×角色：pin 的 release + 衣橱选择 + her 覆盖（用户自定义或换系统 her） | 后一步（`ca_user_her`，P1-01）；先端上本地 | `WardrobeSelection`（契约方向） |
| `HerSession` | 进房时固定实例/release/配置，记录实际使用版本 | 现有会话与 voice entrypoint，逐步收紧 | 会话状态机 |

三个关键决定（正式确认）：

- **renderer 是 `HerPack` 的属性，不是角色的属性。** `/v1/characters` 现在直接吐 renderer 是**过渡出参**（= 解析该角色默认 her 包的 renderer），保留到客户端切到 `/v1/hers` 摘要为止；语义已钉测试，不会漂移。
- **音色优先级：用户 her 覆盖 > her 包默认 > persona 卡内 `voice_ref`。** 由服务端 identity resolution 强制，客户端不猜。卡是种子音色（现状不变），her 包可以覆盖（例如同一人格换 3D 形象换声音）。
- **identity resolution = 一个函数、两个消费者。** HTTP 角色目录与 voice entrypoint 现在各自读角色链，是已知重复缝；两条线定稿后共用同一 resolver，各取一半（persona 半 + her 半）。

## 3. 服务端第一刀（本次实施范围）

只做注册表与接口，**不动任何现有 persona 链**，客户端零改动风险：

1. **`ca_her_pack`**（迁移 0005，沿用 0004 的方言分支：PG JSONB/timestamptz、MySQL MEDIUMTEXT/datetime）：`her_id`（unique）、`renderer`、`pack_version`（内容变更才 +1）、`payload`（`model_ref{asset,version,hash}`、`effects[]`、`stickers[]`、`voice_ref`、`thumbnail`、`touch_zones`、`rights`）、`status`（蓝图包状态机 `draft→…→published→retired/revoked` 的服务端子集）、`source`。

   **payload 字段形状（2026-11-30 定稿，证据见 [waifu 桌宠线深读](../research/2026-11-28-waifu-desktop-pet-deepread.md) §10/§10.3；用户裁决「按建议改」）**

   1a. **`her_id` 是不可解析的不透明串**——命名风格可以继续是 `<renderer>-<asset>`，但**服务端与客户端都不得从中解析 renderer / asset / version**。引擎判别只读 `renderer` 列，版本只读 `pack_version` 列。理由：`feature-companion/src/test/java/com/openapi/ks/myapp/dh/HerEngineChoiceTest.kt:62` 与 `:82` 里 `simple-linche-v1` / `live2d-linche-v1` 是**同一个 linche 换引擎**，一旦有人从 id 解析 renderer，换引擎就必须换 `her_id`，`ca_character_her` 的绑定（§3.2）随之断链；id 里的 `-v2`（`HerListChoiceTest.kt:72`）也与 `pack_version` 重复计数。另一条同向证据：Mocari / Mochi2D / ayagami / live2d-py V3 **消费同一份 `.moc3` 字节**，换 renderer 不换资产（深读 §10.3 纪律 2），所以 id 里的 renderer 只能读作「这个 her 用哪个渲染栈验收过」，**绝不能读作「资产不通用」**；资产身份由 `model_ref{asset,version,hash}` 唯一承载，hash 覆盖的字节集合必须与渲染栈无关，否则 cache/去重会碎。字符集与长度校验借 BongoCat 的可移植规则（1–64 字节、`[A-Za-z0-9._-]`、不得首尾点、拒绝 Windows 保留名，`crates/bongocat-model/src/limits.rs:66-104`）。**现存的一处违反（诚实记账）**：`dh/HerEngineChoice.kt:29` 的 `roleKeyFromHerId()` 从 id 里正则取 role（`(.+)-v\d+`），它自己的注释已声明这是「`ca_character_her` 出 API 之前只按命名约定做可证的解析」，并被 `HerListChoice.kt:48,88` 用作列表过滤。**本裁决不推翻这条过渡实现**（它把 `renderer` 当输入、从不从 id 推导 renderer/version，方向正确），但钉死两件事：**不得再扩展它**（不得用它或它的变体去推 renderer、version、asset），并且**绑定字段在生产可见后就删掉它**，改读显式绑定字段——迁移点见 §3.5。绑定字段**已实现**（服务端 agent-docs `14342912`，已在 origin/main）：`/v1/hers` list 项与 detail 都带 `role`（值取 `ca_character_her`；**未绑定 = 键在、值 null**）。词表闸 `validate_her_id` 挂 upsert 与 bind 两个写入口（BongoCat 规则原样），服务端 src 另有守卫测试扫反解正则即败。**删除条件的精确口径**：端上以 `has("role")` 区分「旧服务端没发这个键」（才允许桥兜底）与「null = 权威未绑定」（绝不兜底）；104 部署前桥保留为仅缺键兜底，部署后即删。**104 已部署（2026-12-01，SHA `0fa20e6c`，体检闸 exit 0 先于重启）——删除条件已成立，端上删桥已排工。****部署前置体检已工具化**（agent-docs `a2d93904`）：`python -m tools.audit_her_ids` 只读扫 `ca_her_pack` + `ca_character_her`，词表判据复用写入口同一个 `validate_her_id`（不写第二套），并查孤儿绑定（绑定行指向查无的包——`role` 字段直接受害，比词表问题优先）；退出码 0/1 可进部署脚本；只点名不改行（her_id 牵端上缓存与对象 key，改名是人工决策）。首次对生产运行归部署会话在 104 上执行。
   1b. **`touch_zones[]` = 语义 id + 到 moc3 `HitArea` 的映射**，**不是多边形几何列表**。每区 `{id, label, priority, rects[]（归一化 [x0,y0,x1,y1]，半开 [min,max)，贴舞台边那侧含端点；一个区可挂多条 rect）, hit_area_ids[]（可选，指向该模型 model3 `FileReferences` 同级 `HitAreas[].Id`，不是 `Name`）, reactions[]}`。三条硬约束：**(i) `id` 稳定、小集合、可枚举**——它同时是防抖与仲裁的 key（`desktop-pet` 把全部 HitAreas 塌成 `head|greet` 两个语义 kind 才做得到 debounce，`viewer.js:73-101`；我们不用正则塌缩，而是声明时就给定词表）；**(ii) 重叠必须有显式优先序**（`priority` 小的赢，同值按声明序），全场每一家都是「未声明的第一个赢」；**(iii) 区域附着在模型上不附着在动作上**。几何只用于命中，语义 id 用于路由与上报 agent。**这三条已在端侧落地**（见 §3.5 迁移点）。
   1c. **`stickers[].anchor` 收成封闭二选一**：`{type:"mesh", art_mesh_id, vertex_ids:[i1,i2,i3], weights:[w1,w2,w3]}` 或 `{type:"screen", x, y}`。`mesh` 型的 `art_mesh_id` **必须在该包的可验证绑定表里**（对齐 wardrobe 契约「换装只能引用该模型已验证的绑定」），否则发布期报错不静默降级。理由：贴到会动的部件上时，画布/视口坐标会随部件运动飘走；VTS 的部件跟随全部走 **ArtMesh + 三角形重心坐标**（`ModelClickedEvent` 的 `vertexID1/2/3` + `vertexWeight1/2/3` 六字段一组，`Track custom point on ArtMesh` / `ItemPinRequest` 复用同一 `hitInfo`；引证出处 = **DenchiSoft/VTubeStudio@edc695a** `Events/README.md:554, :560, :681, :692`——不是 open-llm-vtuber，它只是消费方，全仓无此文档，见自查笔记 §2）。
   **`vertex_ids` 是 2026-12-01 自查后补的（裁决=建议 A，笔记 [mesh 锚点重心坐标自查](../research/2026-11-30-mesh-anchor-barycentric-conventions.md) a34d6d30）**：VTS 从不把 weights 单独用——一个 mesh 有几十上百个三角形，**只给 `weights[3]` 定不了三角形**，按 VTS 语义不可实现；六字段一组走才对齐（去掉文档明示无用的 angle/size）。数值约定已核实（文档明文）：weights 是**无量纲归一化重心权重**，分量 ∈ [0,1]、Σ=1（容差 ±0.01，VTS 订阅校验原文 `Events/README.md:696`；`README.md:2255` 出界报错 1054），插值 `P = Σ wᵢ·Vᵢ`，`Vᵢ` 取渲染层**当帧变形后**顶点——这就是部件跟随的全部机制。**发布期校验三项**（全部从钉死的 moc3 字节读，官方 Core C API 或 Mocari 均可，无闭源依赖）：`art_mesh_id` 在绑定表、`vertex_ids ∈ [0, vertexCount)`、`|Σw−1| ≤ 0.01`。**已关闭的限制**：归一化/无量纲/参照系已钉死；`coordinate_explanation.png` 已读（讲的是 VTS 窗口坐标 ±1 左下原点，与重心无关）。**保留的诚实限制**：「vertexID = 钉死 moc3 顶点表下标」是三条独立行为互证 + 第三方消费侧零换算的文档级推理，未经 VTS 真机对拍——对拍是 M 阶段可选收口项，不阻塞我方按此实现（内部自洽可测）。现有 `fx_pat_head` / `fx_wave` 用的是固定视口坐标（`2026-11-27-her-pack-camera-effects.md:25-26`）→ 归到 `type:"screen"`，不谎称绑定骨骼。
   1d. **`rights` 必填**（对象）：`{license_id, provenance_url, commercial_use: bool, scope_note}`。**`hash` 只证明完整性，不证明有权分发**——深读里两条一手证据：NyaDeskPet 随包虹色Mao `models/live2d/mao_pro_zh/ReadMe.txt:22-24` 明文「中/大规模的企业只能用于非公开的内部试用」（README 却只宣称 MIT）；BongoCat 随包三个预置模型无任何 provenance/license 记录，且它自己声明「不得发布包含 Cubism Core/Framework 的安装包」（`docs/cubism/cubism-sdk-source-and-license.md:81-84`）。**T-10 质量门（Hermes 产线设计）必须校验 `rights`**：缺字段 = 不能 publish；`commercial_use=false` 的包不得进入生产 seed。这条与 §6.4 的 Expandable Application 硬约束是同一件事的两端（引擎许可走法务线，资产许可走 payload）。
   1e. **专有 Cubism Core 不进 pack 载荷**：依赖 Core 的 renderer，其 Core/Framework 版本走**与 pack 分离、SHA-256 钉住**的通道（正例 `desktop-pet src/live2d-host.js:7-8` 哈希钉 + ≤4 MiB；`live2d-py Live2D/.gitignore:3-4` "core is not allowed to be distributed by license"）。同时**不要让 `model_ref.version` 背两层含义**（pack 版本 + runtime 的 Core/Framework 版本）——runtime 版本另立显式字段（可在 `renderer` 侧的引擎注册表里，不进 payload）。

2. **`ca_character_her`**：`role_id ↔ her_id` 绑定 + `is_default`。
3. **`/v1/hers`** list/detail：镜像 characters 路由的鉴权、分页、裁剪风格。**教训固化：`response_model` 必须显式声明每一个要出去的字段**——同一个缺口已发生两次（`voice_ref`、`renderer`），HTTP 层测试钉死，不能只测内部对象。
4. **播种脚本**：幂等规则与 `seed_character_packs.py` 一致（内容没变不写、不顶版本）；现有 linche/sudai 的 model_ref 生成对应 her 包，绑定默认一对一。

### 3.5 payload 定稿后的 mapper 迁移点（给后续 worker，本轮不改代码）

触摸刀 C6 已按**收紧前**的现行契约落在 tip（merge `5ae5f334`，提交 `2b3cad66`：`feature-companion/src/main/java/com/openapi/ks/myapp/dh/{TouchReactionModel,WardrobeTouchReactions,Live2dPackFacts,Live2dTouchReaction}.kt`，测试 `TouchZoneRouterTest` / `TouchReactionDecisionTest` / `WardrobeTouchReactionsTest`）。**语义三条已经对齐 1b**（区自带稳定 id、`priority` 小的赢且同值按声明序、区域附着在模型上、一个区可挂多条 rect）——但字段级映射仍需逐条对齐（下表）：

| 现字段（已在代码/`scripts/dh-lab/live2d-lab-assets/wardrobe-spec.json:80` 起） | 契约字段（§3.1b） | 迁移动作 |
| --- | --- | --- |
| `touchReactions.zones[].id` / `label` / `priority` | 同名 | **不动**。命名继续用 `head/hand/body/foot` 这类小集合语义词。 |
| `touchReactions.zones[].rects: [[x0,y0,x1,y1], …]` | 同名（`rects[]`） | **不动**。半开区间与贴边含端点的判据在 `TouchRect.inAxis`（`TouchReactionModel.kt`），payload 侧要复用同一判据，别在 mapper 里重新定义。 |
| `touchReactions.zones[].reactions[]`（`kind=cycle|variant|motion`、`slot`、`token`、`weight`） | payload `touch_zones[].reactions[]` | **改名 + 换源**：服务端 payload 是权威声明源，wardrobe-spec 的 `touchReactions` 仍是**端侧换装期**的源。两源并存期间必须有单一优先级（建议：payload 有则 payload 赢，spec 只作兜底），否则会重演「两个来源同字段不同值」（NyaDeskPet 的 `DEFAULT_PARAM_DURATION` 0-vs-3000 就是这个下场，`live2d-manager.ts:368` 对 `protocol-adapter:108`）。 |
| （无） | `touch_zones[].hit_area_ids[]` | **新增字段**：把语义 id 关联到该模型 `model3.json` 的 `HitAreas[].Id`。端侧 `Live2dPackFacts` 已在读包事实（声明 + 表情注册表 + 自带动作），从这里取 `Id` 列表做校验即可；**校验规则：声明里出现的 `hit_area_ids` 必须在包内存在，缺失就报错不静默**（对齐 `WardrobeTouchReactions` 的「坏声明报错不静默」纪律）。注意只映射 `Id`，**绝不映射 `Name`**（空名/重名塌表）。 |
| `live2dTapZone`（旧四轴写死判据，`TouchZoneRouterTest` 里当「换刀不换分区手感」对照） | 无 | **保留为回归判据**，直到 payload 声明成为唯一真源再删；删之前先确认 `TouchZoneRouter.builtIn` 兜底分区仍覆盖它。 |
| （无） | `touch_zones[]` 进 `/v1/hers` detail | **已落地（2026-11-30/12-01 收口）**：服务端 agent-docs `24c4efb8`（`HerDetailResponse` 显式声明 `touch_zones`/`rights`，HTTP 测试逐键钉 JSON；`publish_gates` 拒缺 rights / commercial_use=false 进 published）；端侧 `af0e16a1`（`HerSummary`/`HerDetail` 带 `touchZonesJson` 原文，`dh/HerTouchPayload.kt:53` 直接调 `WardrobeTouchReactions.zoneFrom`——没有第二份解析器；`TouchDeclarationSourcePolicy` 钉「payload 有则 payload 赢、坏 payload 报错不静默回退」；`hit_area_ids` 只核验 `HitAreas[].Id`，测试专钉「只有 Name 叫 Head 不算命中」）。 |
| `roleKeyFromHerId()`（`dh/HerEngineChoice.kt:29`，消费方 `HerListChoice.kt:48,88`） | `ca_character_her` 绑定字段（API **已实现**：list+detail 的 `role`，agent-docs `14342912`） | **已触发（104 部署 0fa20e6c，list 8 条 published 全带非空 `role`）**：端上删桥工已排。口径不变：若保留兜底代码路径，只许 `has("role")` 缺键兜底，**null 是权威未绑定、绝不走桥**；`HerEngineChoiceTest` 的「不合约定回 null」护栏随桥一起删，服务端播种的 `_bridged()` 过渡警告同步删——**删除序已定**：端上删桥**合入 weifu-refactor** 后，服务端才把已备好的纯删提交 `d065d8ab`（分支 `claude/bridged-warning-retire`，22 行）快进并 main；在此之前警告留着，防「绑定表有、但现网端上桥过滤看不见这张卡」的窗口盲区。审计 exit 0 已证明存量无需任何数据侧改名——桥的消失纯是两端代码动作。 |

另两处契约改动今天**还没有端侧实现面**，worker 按 M 阶段排：`stickers[].anchor`（1c）的坐标约定**已核实关闭**（自查 a34d6d30），M 阶段三件事：发布期校验器（绑定表 + `vertex_ids` 界内 + `Σw=1±0.01`）、fork 加「按 artMeshId 取当帧顶点」JNI（官方 Core.so 已在仓，`csmGetDrawableVertexPositions` 实测可导）、`FxAnchorKind.MESH` 转实现+部件跟随测试。**端侧词汇表已先行落地**（`23246124`：`fx/PackAnchors.kt` 封闭二选一解析+校验+重心插值，18 条契约测试夹具用 VTS 文档样例原样；纯新增零行为变更，词表 24 条仍全 SCREEN，无渲染路径消费 MESH）；`rights`（1d）纯服务端 + 产线门，Android 侧只需在 `/v1/hers` detail 里透传（**教训：`response_model` 必须显式声明每一个要出去的字段**，同一个缺口已发生两次——`voice_ref`、`renderer`）。

明确不做（各有归属）：`ca_user_her` 与用户 her 生成闭环（P1-01/P2）；客户端「自动选引擎」改读 her 摘要（客户端第二刀）；衣橱服务端同步（契约文档已定为未上线目标）。

## 4. 生命周期同构与 UI（产品灵魂）

| 阶段 | persona 线 | her 线 | 共享实现 |
| --- | --- | --- | --- |
| list | `/v1/characters`（已有） | `/v1/hers`（第一刀） | 卡片组件：缩略图 + 名称 + 状态徽标 + renderer 徽标 |
| download | 随服务端部署 | 包下载（zip/glb，签名 URL） | 下载管理单实现 |
| verify | 播种时结构校验（已有） | hash + 路径 + 大小 + 依赖（`AvatarPackStore` 已有基础） | verify 契约单实现 |
| install | 播种 = 安装 | 暂存区 → 原子激活，保留上一好版本 | 状态机单实现（未装/下载中/校验失败/已装/损坏） |
| activate | 角色切换（会话级） | her 切换（用户级默认 + 会话级覆盖） | 同上 |
| 进房 | resolver persona 半 | resolver her 半 | identity resolution 一处 |

UI 纪律（沿用「不改原 UI」）：选角色页与 her/衣橱页共用列表与卡片组件和同一状态徽标集；特效面板（特效/贴纸 × Her/我，`27f8afc9`）交互不变，只把资源来源从随 app 改为 her 包目录。**「选角色 = 她是谁」「选 her/衣橱 = 她长什么样」是同一个组件的两条数据源**，这就是「紧致」的结构含义。

## 5. model、特效、sticker：效果、性能、扩展（要求 2）

三层彼此独立、各自可换：

1. **模型层（HerPack）**：引擎注册表按 renderer 分发（native Live2D / WebView / VRM / simple 现状）；wardrobe 只能引用该模型已验证的绑定（契约文档约束不变）。
2. **特效层（Her 舞台）**：`cmp.cue → StageEffectMapper →` 独立叠加层（Lottie 基线）。her 包声明特效/贴纸**目录**（id + 资源 hash + 锚点声明）；白名单、频率限制、去重属于策略（§统一命令契约，pack-camera-effects 文档），不属于包。
3. **贴纸层（用户相机）**：相机叠加，独立于 her 包，归用户所有；与 Her 舞台特效分面板已落地。

**性能预算表框架**（结构固定，数值按 P0-03 基线实测填写，不虚构——沿用执行手册第 6 条纪律）：

> P0-03 已跑：`scripts/perf/p03_budget.py`，数据与口径见 [P0-03 实测](../perf/2026-11-28-p0-03-measured.md)。
> **测得的机器是 Kirin 旗舰 / 11 GB RAM / 120 Hz（ADY-AL00），不是中端机**——下面的线是高档基线，中端要再放宽并另找实机验证。
> 舞台场景取数窗口 2026-11-28 01:55:42→02:00:20，构建 versionCode 1001000074（**装机包身份对不上仓库 tip，见实测文档 §0**）。标 `待测` 的行的含义见文档 §6。

| 指标 | 口径 | 上限 |
| --- | --- | --- |
| 形象进程内存增量 | 进场前后 PSS 差，按 renderer 分档（**不是一个数**） | **LIVE2D ≤ 220 MiB / SIMPLE ≤ 120 MiB / 分层立绘 ≤ 100 MiB**（实测 ΔPSS +214.3 / +113.4 / +91.8 MiB，基线无舞台 316 MiB）。注意 LIVE2D 内存最贵但 CPU 最省——三档贵在不同资源上 |
| 冷启动到首帧 | 包已装，冷进程 | **待测**（冷进程多轮 `am start -W`）。热启动样本：HomeActivity TTID 802 ms → 暂拟热 ≤ 1,000 ms。TTID 不含形象加载 |
| 帧时间 P50/P95 | 稳态对话场景 | native GL 档 CPU **P95 ≤ 20 ms** / GPU ≤ 8 ms + SurfaceFlinger **≥ 55 fps**（实测 LIVE2D CPU P95 17 / GPU 7 / 60.2 fps）；Compose 档 CPU **P95 ≤ 28 ms** / GPU ≤ 16 ms（实测 SIMPLE 26/15，**没有余量**）。全进程 CPU ≤ 150%（实测 LIVE2D+特效 146% 已顶线）。形象加载 ATRI 实测 2,655 ms → ≤ 3,000 ms |
| 同屏特效并发 | Lottie 实例数 + 资源回收 | **同时 ≤ 3 实例、全画幅 ≤ 1**（实测连发 4 个单次触发：ΔPSS −1 KB、帧时间不变，只加 RenderThread/GLThread ~5 个百分点；资产全矢量 0 位图，fx_connected 1080×1920/7 层）。**同时叠多个的上限待测** |
| 包体积/下载流量 | 按 renderer 分档 | APK 内形象固定 **≤ 6 MiB**（实测仅示例 Hiyori 6.1 MiB）；引擎首启下载：Live2D 合计 33.1 MB / 单形象 6.6–9.5 MB；Duix 343 MB、Tao 551 MB 是下载档不是常驻。**此行已实测** |

必做优化已有官方依据：Cubism mask-buffer 预渲染（官方明示智能手机上逐 mask 渲染目标切换会变慢）；低档降级路径（静态立绘）。这些数字不是装饰：§7 的 AIRI 反例说明 WebView 栈到不了这个量级。

**扩展三步曲**（不改代码的扩展是默认，改代码的扩展是例外）：

1. 新角色 = persona 包 + her 包（纯数据 + 资产）。
2. 新衣服/特效/贴纸 = wardrobe-spec 或目录项 + 资源 +（特效）白名单与 `cmp.cue` 映射。
3. 新引擎 = 注册表适配器——这是唯一需要写代码的扩展，两条线和 UI 都不动。

## 6. 生产方案（要求 3、5）

### 6.1 内部产线：Hermes 方案 B（已定），本文补输出契约

[生产工作台设计](../superpowers/specs/2026-11-27-hermes-live2d-production-design.md) 已选定自有控制面 + Hermes 受控执行器（方案 B），状态机 `DRAFT…RELEASED`（其 §7）。本文补上它与两条线的接口：**产线的最终产物 = 一个 `HerPack` 版本 + 一个 persona 包版本**。`publish_release` 落地 = 播种 `ca_her_pack`（及 persona 侧 `ca_character_pack`）+ 绑定默认 + CDN 分发。Hermes skills = 工序拆分（brief、分层素材、绑定、特效、质检、打包），tools 契约按其 §9；发布永远 CONFIRM + 非发起人复核。

### 6.2 已验证与可选的执行器

- **psd2live**（GPL-3.0，2026-11 已 1.2k stars）：分层 PSD→可编辑 Cubism 5 工程 + 完整 moc3 运行时族，且自带 MCP 服务——它已经把「coding agent 驱动绑定」这条路铺好了。11-23 已在我方验证端到端（`ParamWear_*` toggle 参数与 wardrobe-spec 槽位模型同构）。GPL 处置：**独立进程经 MCP 调用，不链接不分发其代码**；绑定质量仍需我方 RUNTIME_QA 门。
- **Tripo Auto Rig**：图→VRM-1.0 骨架 GLB（90+ 动画 preset 重映射），全身/舞蹈向 her 的 3D 路线；AIGC 网格重，decimation 是必经工序；商用条款按 provider 合同核。
- **Rive**（MIT）：特效/贴纸叠加层的下一步候选（state machine + data binding 方向与我方 `cmp.cue` 模式同构），不进角色本体。

### 6.3 用户自定义 her

**不做「上传任意模型」**。自由度落在参数化模板槽：用户选模板（预绑定的槽位/贴图），服务端生成填槽内容（avatar-gen MVP 挂载点，animagine-xl 系 OpenRAIL++，已建 fail-closed provider）。产物 = 一个 `ca_user_her` 实例，走与系统 her 完全相同的下载/校验/安装链。**用户线 renderer 限定非 Live2D**（自家分层 2D / Rive / VRM），直到 Expandable Application 书面许可落定。质量、安全、性能全部在模板边界内——这是 OLLMV/AIRI 都没有的产品护城河。

### 6.4 许可硬约束（决定上面两条的边界）

Live2D SDK 的「可扩展应用（Expandable Application）」条款：换装、自定义形象、多角色聚合的服务落入该定义，**小规模豁免明示不适用**，需事前审批 + 特别出版许可协议。「用户自定义 her」正是该定义本身。因此：renderer 中立不是架构洁癖而是法务前提；官方示例模型不可作主形象；发布前取得书面结论（法务跟进项）。AIGC 侧 AnimeGAN 系无干净商用授权（已证），服务端生成走 OpenRAIL 家族。

## 7. 竞争底线（要求 4）

调研文档（四路全部收口入库）：[OSS 对比简报](../research/2026-11-28-oss-companion-landscape.md)、[Open-LLM-VTuber v1.2.1 源码深读](../research/2026-11-28-open-llm-vtuber-deepread.md)（含 file:line 引证）。结论各一句：

- **AIRI**：宽度吓人（Live2D+VRM+skills+memory+语音通话周更，v0.15.x 还落了手机端 Live2D 编辑器），但移动端是 Capacitor WebView——其自家 DevLog 承认 1.7–2.2 GB RSS、低端崩、正在试 Unity 重写。我方 Cubism Native GL + 几十 MB 预算是**一个数量级、且是他们现有栈到不了的类别**。
- **Open-LLM-VTuber**：核心冻结（默认分支 2026-05 最后推送，v2 重写停在 Zulip 规划），许可证将漂移到自定义 OLLV License 1.0，用户流向 Warashi 等 fork（记忆+主动发言——恰是我方路线图）。**值得抄的三件**已在深读文档钉死：(1) 四装饰器流变换管线（token 流→句切分→表情抽取→显示处理→TTS 过滤），任何 yield token 的 agent 白得呈现层；(2) 并行合成、按序交付的 TTS 队列 + `frontend-playback-complete` 回合背压 + 打断时的记忆手术（`[Interrupted by user]`，让 LLM 知道自己被切断）；(3) 表情词表从绑定模型的 manifest 自动注入系统提示词——persona 与呈现的能力同步机制，对应我方 `cmp.cue` 白名单应有的形态。**它的天花板**：agent 只能设表情（`expressions[0]`，motion 只有自动 Talk；点击/触摸从不回传 agent），零测试、零鉴权、单进程共享内存——「紧致」它只做到了一半，另一半（双向互动的呈现契约）是我方的。
- **桌面宠物系**（xiaokeai/AILIS/Warashi）：各持一片（格式广度、agent harness、记忆），都不在我方发布的平台上。
- **没有人**在移动端同时做成：强 agent 工具架构 + 紧致可互动的形象 UI + 非美术可完成的创作管线。这个交集就是产品。

**存在性判据**：若一个周末黑客用 AIRI + OLLV + psd2live 就能凑出我们的体验，我们就输。要守的三件事：中端设备的每帧成本、通话页打断质量、非美术用户分钟级完成的产线——这三件在所有被调研项目里都不存在。

## 8. 未做与开放项

- 服务端第一刀（§3）：本会话实施；`ca_user_her` 与生成闭环归 P1-01/P2。
- 客户端第二刀（引擎自动选择改读 her 摘要、AvatarPackStore 消费 her 包 manifest）：另立任务。
- 性能预算数值：P0-03 基线实测。
- Live2D Expandable Application 书面结论、psd2live 产线化的 EULA 复核：法务项。
- 聊天与陪伴两处 character_id 映射核账：契约文档步骤 1，先行未闭环。
