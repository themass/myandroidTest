# mesh 锚点重心坐标约定自查（§3.1c 的 M 前置项）

日期：2026-12-01（取证始于 2026-11-30）｜状态：**核实**——VTS 的重心坐标数值约定有官方文档级结论，不是核不实；但核对同时暴露契约现形的一个真缺口：`weights[3]` 单独存在**定不了三角形**，需要补 `vertex_ids`（待裁决）。本文只做调研，不改产品代码、不改契约。

被自查的条款：`docs/design/2026-11-28-persona-her-split-architecture.md:46`（§3.1c，定稿提交 `c244db34`）——`stickers[].anchor = {type:"mesh", art_mesh_id, weights:[w1,w2,w3]}`，诚实限制原文：「只验证了字段名与语义，没有验证数值约定（单位、原点、是否归一化），参考图 `Images/coordinate_explanation.png` 未读」。

## 1. 引证基线

| 来源 | SHA | 日期 | 用途 |
|---|---|---|---|
| `DenchiSoft/VTubeStudio`（VTS 官方 API/插件文档，MIT） | `edc695a39ebc99b740c5898b519bb529a7cff6eb` | 2026-11-09 | 重心坐标约定的权威文本（下文 Events/README.md、README.md 行号均指此 SHA；新克隆 `/tmp/vts-anchor-check-20261130/vts`） |
| `Open-LLM-VTuber/Open-LLM-VTuber` | `992309c0aa19845960228f880013d4685fde93b5` | 2026-05-15 | 归因核验（新克隆 `/tmp/vts-anchor-check-20261130/ollmv-main`） |
| `kondaoshuto/coovts` | `ff413f493b33b6c71482d4a6d455ccef6e9ec6ae` | 2026-09-20 | 第三方字段类型交叉验证（读 `/tmp/waifu-research2/coovts`，只读） |
| `Mocari` | `29a4792f93b7075049cee080ba11a3c834efd01c` | 2026-11-13 | moc3 公开重实现，发布期校验可行性（读 `/tmp/waifu-research2/Mocari`，只读；深读见 `2026-11-28-waifu-desktop-pet-deepread.md:487`） |

## 2. 归因更正（先记账）

旧笔记 `docs/research/2026-11-28-waifu-desktop-pet-deepread.md:461, :560` 引 `Events/README.md:554, :560, :681, :692`——**这四个行号全部落在 DenchiSoft/VTubeStudio 的 Events/README.md（SHA 见上）**，逐行复核吻合（:554=`clickedArtMeshCount` 段、:560=重心坐标段、:681/:692=`Track custom point on ArtMesh` 的 `artMeshCoords` 复用 `hitInfo`）。**open-llm-vtuber 主仓没有 Events/README.md，全仓 grep `vertexWeight|vertexID` 零命中**（`ollmv-main@992309c0` 实测）——它是 VTS API 的**消费方**，不是这段文档的出处。本任务 brief 里「open-llm-vtuber 的 Events/README.md」是误归因；引证本身成立，出处是 VTS 官方文档仓。

## 3. 数值约定：逐条钉死

### 3.1 weights = 归一化重心权重（文档原文，可直接引用）

- `Events/README.md:560`（ModelClickedEvent）：「as barycentric coordinates … VTS checks **which specific triangle was clicked** in the ArtMesh and returns **the three vertex IDs that make up this triangle**, including **the weights that if multiplied with the vertex positions will result in the exact click position within the triangle**」——参照系就是这个三角形的三个顶点位置。
- `Events/README.md:696`（ArtMeshTrackingEvent 订阅校验）：「`vertexWeight1..3`: Barycentric weights for each vertex. **Must sum to `1.0`（容差 0.01）**」。
- `README.md:2255`（ItemPinRequest）：「Those fields will be **multiplied with the vertex positions** to define a position in the triangle. Keep in mind that **the weights must add up to exactly 1**, otherwise the resulting position would be outside of the triangle (and an error will be returned)」；错误码 `ItemPinRequestPinPositionInvalid = 1054`（`Files/ErrorID.cs:149`）。
- 文档样例算术自证（三组浮点和）：`Events/README.md:594-596` → 0.99999999；`:610-612` → 1.00000001；`README.md:2280-2282` → 1.00000000（float32 舍入内）。

**结论：归一化是文档明文，不是猜测。** 「单位/原点」这个问题本身问偏了——重心权重是**无量纲**的：它不挂在任何外部坐标系上，原点/单位由三个顶点自己的位置（渲染器当前的 drawable 顶点，Cubism 绘制空间）携带。§3.1c 担心的「按猜测实现会飘」，风险不在 weights 的数值约定，在下面 3.3 的 triangle 定位。

### 3.2 VTS 窗口坐标系（与 weights 无关，但把「参考图未读」这条关掉）

- `Events/README.md:774` 用**文字**给出完整约定：tracked point 的 `position` 用 VTS 坐标系，「range is `-1` to `1` on both axes, where `(-1,-1)` is the **bottom-left** and `(1,1)` is the **top-right** of the VTube Studio window」；出界=出屏。
- `README.md:530`：`positionX/Y` 范围 ±1000，`[0/0]`=窗口中心；像素换算用 `windowSize`（`Events/README.md:552`）。
- **图已读**（本轮，`Images/coordinate_explanation.png`，1700×1000）：四角标注 `-1/1、1/1、-1/-1、1/-1`，中心 `0/0`，外加一圈旋转角标（+90 顺时针）——内容与 :774/:530 的文字完全一致。**§3.1c「图未读」这条限制到此关闭**；这张图说的是 VTS 窗口坐标（模型摆放/事件输出），**不**描述重心坐标。我方 `type:"screen"` 的视口归一化坐标（0..1，左上原点，见 `dh/AvatarStageTap.kt:14, :31`）若哪天要和 VTS 语义对拍，换算式 `u=(x+1)/2, v=(1−y)/2`。

### 3.3 vertexID 的参照系：VTS 唯一没逐字写明的一环（证据链推理，置信高）

VTS 闭源，文档没有一句「vertexID 是 drawable 顶点数组下标」。但三条已核实行为一致指向它：

1. `Events/README.md:695`：vertexID「Must be non-negative」；`:765`：「**vertex IDs out of bounds**」的点被**按 ArtMesh 静默剔除**——存在**每个 mesh 各自的上界**，能给出 per-mesh 上界的只有该 mesh 自己的顶点表。
2. `README.md:2242`：`vertexPinType: Center` =「the triangle **in the middle of the triangle list** of the mesh」——mesh 存在一个三角形列表，顶点按表寻址。
3. 重心坐标的数学定义（文档两处直接链到维基）要求三个 ID 指向**该 mesh 顶点集内的三个点**，没有别的可索引对象。

我方栈里同一个对象是现成的：Cubism 的 `csmGetDrawableVertexPositions` / `csmGetDrawableIndices`（见 §5），顶点序就是 moc3 position list 的序。**her 包钉死 `model_ref{asset,version,hash}`，所以「对钉死的 moc3 字节，顶点数组下标是确定的、发布期可复验的」**——这是「推理但可工程化核验」，不是玄学。要在 VTS 侧一锤定音（真机对拍）仍是 M 阶段唯一收口手段，但即使不拍，我方按「下标进钉死 moc3 的顶点表」实现是内部自洽且可测的。

第三方消费侧无一例外把 vertexID 当纯整数透传（`coovts/coovts/types/api/art_mesh.py:81-83`、`item.py:33-35`；`VTubeStudioJS/src/endpoints.ts:212-217`），没有谁做过单位/原点换算；`vts-pro`（waifu-research2，只读）在 `server/tracking/vtsItems.ts:803-804` **独立实现了同一校验规则**：`|Σw − 1| > 0.01` 即拒——第三方读法与官方文本一致。

## 4. weights[3] 的最终解释 + 契约缺口

**解释（采纳）**：`weights = (w1,w2,w3)` 是**有界归一化重心坐标**：各分量 ∈ [0,1]，Σ=1（容差 0.01，照抄 VTS 订阅校验），插值 `P = w1·V1 + w2·V2 + w3·V3`，其中 `Vi` 取渲染层**当帧变形后**的该 art mesh 顶点位置——这就是「贴纸随部件运动」的全部机制，VTS 的 ItemPin/Track 就是这么做到部件跟随的（`README.md:2257`：pin 位置就来自 ModelClickedEvent 的 hitInfo，原样复用）。

**缺口（本次自查最重要的发现）**：VTS 从来**不把 weights 单独用**——hitInfo 永远带 `(vertexID1,vertexID2,vertexID3) + (vertexWeight1,2,3)` 六个字段一组走（`Events/README.md:588-596`、`:692`）。只给 `art_mesh_id + weights[3]`，**三角形本身没有身份**：一个 mesh 有几十上百个三角形，三角化顺序是导出细节、不是稳定标识，「哪个三角形」无从谈起。**现形的 `weights:[w1,w2,w3]` 按 VTS 语义不可实现**（不是数值约定问题，是缺三角形 ID）。

### 建议 A（推荐，需裁决——契约字段扩展）

`mesh` 型锚点补上三个下标：

```json
{ "type": "mesh", "art_mesh_id": "hair_front",
  "vertex_ids": [80, 76, 75],
  "weights": [0.4726, 0.0751, 0.4524] }
```

- 语义逐字对齐 VTS hitInfo（去掉 angle/size——文档 :556 明确「now have no purpose」）；Hermes 工作台将来若在 VTS 里点选取点，hitInfo 六字段 1:1 映射进我方包，对拍通道天然成立。
- 发布期校验完全可做：`vertex_ids ∈ [0, vertexCount(art_mesh_id))` 从钉死的 moc3 字节直接读（官方 Core C API，或公开重实现 Mocari：`src/moc3/header.rs:5` magic、`src/moc3/counts.rs:25, :78` position_indices 计数、`src/moc3/art_meshes.rs:337-342` per-mesh 下标表、`src/moc3/drawable.rs:210-253` 顶点+索引建 mesh）——不依赖任何闭源代码。
- 代价：payload 多 3 个 int；契约 §3.1c 的「封闭二选一」形状不变，只是 mesh 变体加字段。

### 建议 B（裁决不加字段时的替代锚点——不引入第三种 anchor 类型）

不加 vertex_ids 就没有「mesh 上确定点」这回事，只剩两条诚实路：

1. **全部退 `type:"screen"`**（现实现全部如此，`fx/StageEffect.kt:47-50, :55`：词表里今天没有任何一条 MESH，`fx_pat_head`/`fx_wave` 登记为 screen 是诚实记账）——部件一动特效就飘，维持已知限制；
2. 自定「标准三角形」规则（如恒取该 mesh 顶点表前三个下标 0,1,2）——等价于把 vertex 下标定成创作时标识符，但**没把它写进包**，模型重导出即悄悄错位，比建议 A 严格更差，不建议。

不需要也不应该发明「归一化中心点+偏移」这类第三种形式：它既不对齐 VTS（对拍通道断），又把无量纲重心问题重新变成有单位/原点问题（正是当初要避开的）。

## 5. 我方两套渲染栈：顶点数据可得性

### 5.1 native LIVE2D 引擎（feature-companion dh/ + dh-engines）

- **今天的桥拿不到顶点**：JNI 面只有 20 个导出（`dh-engines/src/main/java/com/chatwaifu/live2d/JniBridgeJava.java:36-79`，fork 补丁加的 `nativeSetBackgroundColor` 是第 20 个，见 `:76` 注释与 `scripts/dh-lab/build-live2d-native.sh:8, :13`——fork 基线 `14092ac`），全生命周期/触控(归一化)/换模/表情/参数，**没有任何 drawable/顶点读取方法**；触摸进桥前已是舞台视口 0..1（`dh/AvatarStageTap.kt:14, :31`），与 mesh 无关。
- **官方 Core 的 C API 已经在仓里躺着**：`dh-engines/src/main/jniLibs/arm64-v8a/libLive2DCubismCore.so`（git 跟踪；存在性有测试 `dh-engines/src/test/java/com/openapi/ks/dh/Live2dRuntimeAvailabilityTest.kt:47-50`）。实测 `nm -D` 导出 40 个 `T csm*`，含 `csmGetDrawableIds` / `csmGetDrawableVertexPositions` / `csmGetDrawableVertexCounts` / `csmGetDrawableIndexCounts` / `csmGetDrawableIndices` / `csmReadCanvasInfo`；`Java_*` 计数为 0（纯 C，运行时无加载点——运行时用的是 fork 包装 `libchatwaifu-live2d.so`，Core 静态链入，见 `dh/Live2dNativeLoader.kt:10, :21`）。
- **含义**：MESH 锚点要落到端上，数据路径是现成的——给 fork 加一个「按 artMeshId 取当帧顶点数组」的 JNI 导出（或把 jniLibs 里这份 Core 直接接给新桥），顶点即 (id → 数组下标) 可寻址，`P=Σw·V` 就地插值。**不是可行性问题，是排期问题**。moc3 版本闸已抬到 r6（`dh/Live2dModelGate.kt:27`），发布校验读字节无障碍。

### 5.2 WebView 栈

- **生产 WebView 引擎今天不渲染 Live2D**：`WebViewSceneEngine` 的子类只有 TalkingHead（`dh/TalkingHeadDigitalHumanEngine.kt:16`，assets `dh-talkinghead/`：mpfb.glb/talkinghead.bundle.js）与 Spine（`dh/SpineDigitalHumanEngine.kt:14`）——`art_mesh_id` 语义在它们身上**不适用**，mesh 锚点只作用于 LIVE2D renderer。
- **lab Web 栈有完整顶点访问**：`scripts/dh-lab/avatar-comparison/`（pixi-live2d-display/cubism4 0.4.0 + `live2dcubismcore.min.js`）：min.js 里 `getDrawableVertexPositions / getDrawableIndices / getDrawableIds / getDrawableCount` 都在（grep 实测），runner 已拿得到 `model.internalModel.coreModel`（`live2d.js:56`）。若 her 以后上 Web 渲染器，同一套「顶点数组+下标+重心插值」在 JS 侧同样可解析。

## 6. 收口清单（给裁决与 M 阶段）

1. **裁决项**：§3.1c 的 mesh 变体是否补 `vertex_ids:[i1,i2,i3]`（建议 A）。不补，MESH 就没有可实现语义，只能全 screen。
2. 裁决后 M 阶段动作：发布期校验器（art_mesh_id 绑定表 + `vertex_ids` 界内 + `Σw=1±0.01`，全部从钉死 moc3 字节读）；端侧 fork 加顶点访问 JNI；`fx/StageEffect.kt:55` 的 `FxAnchorKind.MESH` 从「声明未实现」转实现 + 部件跟随测试。
3. （可选收口）真机 VTS 对拍：同一模型同一点击的 hitInfo 与我方独立算的顶点插值对比——把 §3.3 的推理升级成实测。
4. 旧引证不改（行号成立），但后续文档提到这段引证时**出处写 DenchiSoft/VTubeStudio@edc695a**，不写 open-llm-vtuber。

诚实限制（保留）：VTS 本体仍闭源，§3.3 的「vertexID=钉死 moc3 顶点表下标」是文档级证据链推理（三条独立行为互证 + 第三方消费侧零换算），未经 VTS 真机对拍；除此之外，归一化（Σ=1±0.01）、无量纲、参照三角形三点、窗口坐标 ±1 左下原点，全部是官方文档原文。
