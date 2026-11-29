# Effects Lab（特效引擎对比，仅 debug）

同一套 cue/锚点/触发路径下，五种渲染引擎在四种场景里的并排对比。全部代码、资产、依赖都在
`app/src/debug` 与 `debugImplementation` 里：release 构建里物理上不存在这些页面与资产。

## 怎么打开

抽屉（左上角）→「实验室」分组 →「特效引擎对比」。入口只在 `CameraFxLabGate.isEnabled(context)`
且应用 debuggable 时出现；页面 Activity 只注册在 debug manifest。

## 四个场景 × 五个引擎

场景：数字人互动 / 数字人教学（内置分层立绘 + 触发按钮）；摄像头全屏 / 摄像头小窗
（真实相机权限 + 隐私确认文案，措辞与生产一致）。

| 引擎 | 应该看到什么 | 已知边界 |
|---|---|---|
| Lottie（基线） | 生产同款贴纸/爱心弧 | 就是现状，作对照 |
| Rive | 官方样例 `loopy`/`circle_move` 循环播放 | 样例是 211/269 字节的线性时间轴（无状态机）；**素材授权未确认**，见 `app/src/debug/raw-notes/README-fxlab-rive.md`；换素材 = 自己从 Rive 编辑器导出 `.riv` 覆盖 `app/src/debug/res/raw/fxlab_*.riv` |
| GLES3 粒子 | 摸头=头顶爆发、挥手=弧带、待机=漂浮点 | 透明 TextureView + EGL，纯自研小渲染器，count ≤ 512 |
| AGSL | 四条程序化叠加：光环（青色呼吸环）/ 极光（冷↔暖流动色带）/ 描边（画布内缘呼吸描边、中心留空）/ 涟漪（cue 触发后从锚点扩散的双环） | 需要 API 33+；低版本显示原因不显示画面。选到 AGSL 引擎后多出第二排「AGSL 特效」chip（testTag `fx_agsl_effect_*`），默认仍是光环 |
| Three.js | 透明 WebView 里的发光圆环 + 光扫 | 本机预览叠加，**不合成进相机输出/LiveKit**；WebView 只放行 `three.html`/`three.bundle.js`，其余请求一律阻断 |

触发只有一条路径：页面按钮（或教学「下一步」）写同一个 cue 槽位；「停」会让下一次
同一 cue 也从零重播（replayTick）。渲染层不接收手势（无 `pointerInput`），不采样相机像素、
不落盘、不上传任何帧。

## 重建 Three.js bundle

```bash
cd scripts/fx-lab/three-scene && npm install --no-audit --no-fund && node build.mjs
```

产物 `app/src/debug/assets/fx-lab/three.bundle.js` 随仓库提交（与 dh-lab/vrm-scene 同一约定）。

## 实测 APK 体积（本分支）

- debug：`app-chat-debug.apk` = 351,288,741 B（≈335 MB）
- release：签名 keystore（`/Users/liguoqing/soft/myapp/key`）在本开发机不存在，
  `:app:assembleChatRelease` 在 `validateSigningChatRelease` 失败，未能产出签名 release APK；
  未签名 release 包审计见下节。debug 装机/真机验收不需要 keystore（debug 签名自动）。

## release 隔离证据（命令，不是口头）

- `rg 'rive' :app chatReleaseRuntimeClasspath`（Gradle 依赖树）→ 无 Rive：`debugImplementation` 生效。
- `rg -l 'fxlab' feature-companion/src/main feature-camera-fx/src/main` → 无命中（main 源集只有
  `EffectsLabLaunch` 的 2 个常量 + 被 debuggable 闸住的抽屉项）。
- 签名 release APK 内容 grep：**未完成**——keystore 不在本机（`validateSigningChatRelease`：
  `Keystore file '/Users/liguoqing/soft/myapp/key' not found for signing config 'config'`）。
  曾尝试 `-x validateSigningChatRelease -x signChatRelease` 的未签名打包做替代审计，
  跑了 25 分钟后 BUILD FAILED（未产出 APK），不再重试、不记部分结果。最小后续条件：在有
  `/Users/liguoqing/soft/myapp/key` 的机器上跑 `./gradlew :app:assembleChatRelease` 后
  `unzip -l app/build/outputs/apk/chat/release/*.apk | rg -i 'rive|fxlab|three|agsl'`，预期无命中。

## 真机验收状态

2026-11-24 在华为 ADY_AL00（SDK 31，arm64-v8a，WebView 内核 hwschromium）完成一轮
（用户当面授权本设备直接装机，属装机单写者纪律的一次性豁免）。build 来自本分支 tip 现场 assemble。

| 引擎 | 结果 |
|---|---|
| Lottie | 通过（基线贴纸/爱心弧正常） |
| Rive | 首验失败后修复通过：app 里 Rive 的 androidx.startup 自动初始化被 `tools:node="remove"` 摘掉，JNI 报 `No implementation found for FileAssetLoader.constructor()`；`RiveRuntimeGate.ensure` 手动一次性 `Rive.init(context)` 后 loopy 正常渲染，「停」清除画面 |
| GLES3 粒子 | 通过（互动/教学场景漂浮点与爆发正常） |
| AGSL | 按设计诚实不可用：状态行显示「需要 API 33+，本机 API 31」，不出画面（互动+摄像头两场景都确认；正向光环需 API 33+ 设备） |
| Three.js | 首验失败后修复通过，两处：① bundle 必须在 `<body>` 内加载（否则 `document.body` 为 null，页内脚本崩）；② hwschromium 里整层 canvas/普通流全尺寸 img 不参与合成——合成路径改为 WebGL 离屏 → 2D canvas `drawImage` → `toDataURL` → `position:fixed` 的 `<img>`，圆环+光扫正常上屏 |

未验的一格：摄像头场景的贴纸落脸（设备镜头前无人，`脸 0`，贴纸按设计需脸>0；adb 无法摆出真人脸，
需人工正对镜头复验）。其余四场景 × 五引擎的停/复播、教学翻页、PIP 布局均通过。

## AGSL 子特效（光环 / 极光 / 描边 / 涟漪）

2026-11-29 扩展：AGSL 后端从一条光环扩到四条程序化特效，选哪一条由页面第二排 chip 决定
（`fx_agsl_effect_HALO|AURORA|INNER_RIM|RIPPLE`，只在选中 AGSL 引擎时出现）。四条共用同一套
uniform：`t` / `intensity` / `centerX` / `centerY`，外加 `widthPx` / `heightPx`——后两个不是装饰：
AGSL 的 `main(float2 coord)` 收到的是**像素坐标**，锚点必须先乘宽高再和 coord 相减。

| 特效 | 视觉意图 | shader |
|---|---|---|
| 光环（基线） | 锚点外一圈青色呼吸环，中心留空 | `fxlab_agsl.agsl` |
| 极光 | 斜向流动的冷↔暖色带，只在锚点附近显影 | `fxlab_agsl_aurora.agsl` |
| 描边 | 画布内缘的呼吸描边 + 中心完全留空的暗角 | `fxlab_agsl_inner_rim.agsl` |
| 涟漪 | cue 触发后从锚点向外扩的双环，波前出画即淡出 | `fxlab_agsl_ripple.agsl` |

四条都必须是**透明叠加**：四角与四条边的 alpha 恒为 0（最外 16px 内严格归零，避免和系统栏/圆角
硬切），不能糊住相机画面。锚点由 `agslAnchor()` 给（0.5, 0.45），不再是画面左上角。

### 验收口径怎么证的（JVM，不是真机）

`app/src/testDebug/.../AgslAlphaProbe.kt` 是个只在测试里存在的小求值器：把 shader `main()` 里
那条标量 `float alpha = …;` 在指定像素坐标上**真的算出来**，用来断言「四角/边缘 = 0、该出画的地方
> 0」。探针自己也有测试（`AgslAlphaProbeTest`，6 例），认不出的语法一律抛错而不是返回 0——猜 0
会让「边缘为 0」假绿，比红更糟。这条口径替代了原先只看 `src.contains("0.0")` 的弱断言。

覆盖（`:app:testChatDebugUnitTest --tests 'com.openapi.app.fxlab.*'` → 68 例全绿）：

- `AgslEffectsTest`（10 例）：目录=光环+3 条新特效、每条一份独立 `.agsl` 资产、每条 shader 声明
  Kotlin 侧设的全部 uniform、`t`/`intensity`/宽高传 NaN·负值·1e30 时全部钳成有限值（intensity 落
  0..1、t ≥ 0、宽高 ≥ 1）、四条各自的四角与四边 alpha 恒 0 且指定探针点出画、涟漪随 cue 时间变化。
- `AgslEffectSelectionTest`（4 例）：默认仍是光环；chip 切换只改 `agslEffect`，不动 scene/engine；
  chip 只在选到 AGSL 时存在；「停」把 `stopSeq` +1 并清 cue，再点同一 cue → `replayTick` 变大 →
  渲染层换 key → 从零重播。
- 低于 API 33 时 `agslEffectGate()` 对四条全部返回不可用且理由含「API 33」，33 起可用。

### 仍未在真机验证（不要当成已过）

本机没有 API 33+ 设备，**新增三条特效的正向画面从未渲染过**：极光/描边/涟漪的观感、AGSL 解析是否在
真 GPU 驱动上通过、四条在摄像头场景的合成表现，都需要 API 33+ 真机复验（按装机纪律由协调会话装
`weifu-refactor` 最新 tip 的现场构建，本会话只 build，未 `adb install`、未动 versionCode）。
低版本侧的「诚实不可用」路径沿用 2026-11-24 已验的行为，未重新装机。

Robolectric 下踩到的一个坑记在这里免得重复：AGSL 层是 16ms 一次的持续动画，Compose **永远不会 idle**，
`performClick`/`waitForIdle` 会 `AppNotIdleException`；既有测试用 `waitUntil` 绕开，但「停」那一次
状态发布要等下一次输入事件，所以 `stopThenRetriggerRestartsAgslTimeline` 在「停」之后再点一次特效
chip 把状态逼出来（顺带验证 cue 进行中芯片仍可点）。

