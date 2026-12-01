# 通话页真机验收与缺陷台账（2026-12-01）

构建：`56250e2d`（chatDebug，主线 weifu-refactor）
设备：vivo V2279A，serial `10CE7P1G56004B7`，Android（1080×2388 / density 480）
取证：截图 + `uiautomator`/`logcat`（本文所有结论均对应这台机、这个包）

## 一、通过项（截图 /tmp/call3.png 等）

| 项 | 结论 |
|----|------|
| 底部 5 键（静音 / 叫她说话 / 文字 / 相机 / 挂断） | 通过，48dp 目标 |
| 中文单状态 | 通过：正在接通… → 待机 → 已打断（打断时状态可见） |
| 静音 | 通过：键变「取消静音」，身份卡追加「已静音」 |
| 文字输入 | 通过：「悄悄对林澈说一句」+ 输入框 + × 关闭 |
| 本机形象列表 | 通过：ATRI · 当前 / Amadeus / Yuuka（seed Live2D 素材后） |
| 形象热切换 | 通过：ATRI → Amadeus → Yuuka 均出新画面，无黑屏（引擎实例重建路径） |
| FX 面板即时预览 | 通过：面板不收起，舞台立即出效果 |
| 降级提示 | 通过：未 seed 时「该形象在此设备上不可用，已切换为基础形象」，seed 后消失 |

seed 方法：`SERIAL=<serial> scripts/dh-lab/seed-assets.sh live2d`
（模型从 `.superpowers/dh-packs/{ATRI,Amadeus,Yuuka}`，native 从
`live2d-native-arm64-v8a/`）。

## 二、缺陷

### P0：开关相机后 Live2D 舞台永久黑屏（已修，待装机复验）

证据（`56250e2d`，RemoteLog 探针）：
```
CamDebug: onFaceCameraChange request=true
CamDebug: stage group body retry=0 camPip=true
DhEngineWatchdog: 上次进程是被用户/系统主动结束（reason=10），不隔离 LIVE2D
Live2dRuntime: evicted from native scene — pausing own GL thread
CamDebug: LabHost disposed / LabHost composed
```
关相机后再截图（03:12、05:30 两次）舞台仍全黑。

根因：相机小窗的三个随开关变化的参数挂在 `DigitalHumanLabHost` 上
（`faceCameraPipActive` / `faceCameraPipContent` / `onCameraStageGesture`），
开关相机改变引擎宿主子树 → Compose 替换宿主 → 新引擎 claim 进程级 native
场景、逐出旧 GL 线程。

修复：`330c26b1` 小窗改页级浮层（`CompanionCallScreen.faceCameraPip`），
LabHost 不再持有相机参数。

### P1：字幕阅读带顶部硬裁半字

列表到头时第一行被 150dp 容器切掉一半字形。修复：顶部 22dp 渐隐
（同批 `330c26b1`）。

### P1：工具盒面板半透明 / 壳随滚动卷走

面板底与描边写在 `verticalScroll` 之后，属滚动内容；行文字压在人物与字幕上。
修复：壳移到滚动容器外 + 不透明 `0xFF101731`（同批 `330c26b1`）。

### P1：浅色 Material 表面扣在深色通话页

FX 面板、本机形象列表是宿主浅色主题的白底。修复：`CallDarkSurfaceTheme`
（同批 `330c26b1`）。

### P1（已修 5a461b03）：同回合字幕被拆成多行、每行重复「林澈：」

真机取证：一句回复显示为
「林澈：精神不好，那」「林澈：是」「林澈：咋」三行，而聊天页同回合只有一条
完整消息。说明 `lk.transcription` 的多个 segment 各成一条 ASSISTANT 消息
（`CompanionViewModel.appendToStreaming` 只在最后一条 streaming 上追加，
segment 结束后新 segment 另起一条）。需要确认服务端分段口径后再定：
按 segment 结束判「同回合」并在展示层合并，或让服务端一条回复只开一路文本流。

### P2：Amadeus 素材自带原游戏 UI

Amadeus 模型背景图里印着「音乐 互动 关于作者」——上游 ChatWaifu 素材本身，
不是我们画的。若要生产使用，需要换背景图或裁掉背景层。

### P2：引擎列表 debug 文案外露

「Live2D（未下载（无在线包，需 seed live2d））」这类工程话术出现在工具盒
「关于调试」段；debug 包可接受，正式包该段整体隐藏（现由 lab 网关控制，
需在发版前复核）。

## 三、修复后复验（2026-12-01 12:26–13:00，同一台机）

装机包：`330c26b1`（chatDebug，本机现场 assemble）。截图 /tmp/v1–v17。

| 项 | 结果 |
|----|------|
| 相机开 → Live2D 舞台 | 通过：Yuuka 正常渲染，小窗在（右上/可拖），键为「关闭相机」 |
| 相机开→关→开 两轮 | 通过：模型全程不消失；`logcat` 自 12:26 起**没有**新的 `evicted from native scene`（最后一次在 11:34 旧进程） |
| 相机小窗内容 | 通过：真实前摄画面 + 头顶爱心贴纸（/tmp/v5_models.png） |
| 本机形象列表 | 通过：深色对话框，ATRI·当前 / Amadeus / Yuuka |
| FX 面板 | 通过：深色面板、白字、紫色开关选态 |
| 工具盒抽屉 | 通过：不透明深底，行不再压人物/字幕；溢出部分在面板内滚动 |
| 字幕顶部 | 通过：首行渐隐，不再半字硬切 |

### 新发现（未修）：通话建连超时

现象：12:26 起每次 `connect` 都在 20s（`CONNECT_TIMEOUT_MS`）后
`room_connect_timeout`，界面「连接超时，请重试」。与相机开关无关
（相机开/关都复现）；与本次改动无关（传输层未改，失败模式在各构建一致）。

证据（同一次尝试，两端对照）：
- 客户端：`attempt=… room_created 31ms` → `room_connect_begin` →
  `room_connect_timeout`（正好 20.0s）。
- 服务端（104 livekit）：`starting RTC session` → 手机 `participant active`
  （3.6s，ICE 已通）→ 18s 后 `participant closing`（= 客户端超时主动断开）。
- 当天 03:41 之前同一设备有过 9m12s 的正常会话；11:41（USB 掉线/进程被杀）
  之后所有尝试均失败。
- 手机可访问 api.sspacee.com（建房间 31ms）；同一网络下 Mac 访问
  https://livekit.sspacee.com 返回 200。重连 WiFi、切相机、重进通话均无效。

判定（2026-12-01 14:30 结案）：**端侧传输层 bug，已修**（`5b8b09da`），
不是网络/SFU 问题——所以上面「environment/SFU」的初判作废。

根因：`LiveKitCompanionTransport.scope` 是 `val`，`disconnect()` 里
`scope.cancel()` 把它永久取消；传输层实例在 ViewModel 生命周期内复用。
被取消的域上 `scope.launch` 静默空转 → 事件收集协程不启动 →
`RoomEvent.Connected` 收不到 → 等满 20s 报超时。服务端看到 participant active
正是因为房间其实连上了，只是端侧没观察事件。

修复：`scope` 改 `var` + `ensureScopeAlive()`，`connect()` 建连早期重建被取消的域；
`TransportScopeReuseTest` 钉两条不变量。

真机复验（14:23–14:28）：首连 `待机 00:07`（mic/local_pcm/hello 通）→ WiFi
断开 50s → `disconnected` → 恢复 WiFi 点「重新连接」→ 数秒内
`hello_ack sid=… compat=v2`、`media_image_supported=true`、远端音频轨挂上、
远端 PCM 窗口出数。重连通过。

### 字幕合并（已修 5a461b03）

阅读带侧 `mergeAdjacentCaptions()`：相邻同说话人的字幕拼成一行（中文直拼、空白段丢弃、
streaming 跟随最新段），聊天记录不动。真机 14:44 复验：同一段历史显示为一整段，
无重复前缀；`MergeAdjacentCaptionsTest` 5 条全绿。服务端分段口径未改（每段仍是一条
文本流），端侧只做阅读带合并。

### 待查（P2）：开关相机后状态变「已打断」

两次真机（10:59 旧构建、14:48 本批构建）都在点过相机键后不久看到状态
「已打断」，而用户并没有说话。

**2026-12-02 代码层修正：不是服务端 VAD。** 这条打断由**端侧** `BargeInGate` 判定：
自采集 sink 在 `LiveKitCompanionTransport` 里逐帧取原始 RMS，连续越阈（>0.003，
实测底噪 ~10 倍）满 150ms、当前有活跃 speech、且不在 400ms 冷却内，就发
`control.barge_in`（`reason="vad"`，见 `sendBargeIn` 默认参数）。因此服务端
`barge in received` 什么时候看都只是结果，不是触发源。

相机初始化很可能让采集链产生一段 ≥150ms 的瞬态（音频路由/重开录制的电平爬升），
撞上她正在说话，就成了一次「合法」本地打断。

**复现与定性（待设备接上）**：
1. 进通话，等她开始说话；
2. 点相机开 / 关；
3. `adb logcat | grep -E "barge_forensics|speech_silenced|CamDebug"`，看
   `rmsPeak` / `sustainedMs` / `sinceHerAudioMs`。
   - `rmsPeak` 低（刚过 0.003）+ `sustainedMs` 150–300ms + 与相机点击时刻对齐
     ≈ 采集瞬态误触；
   - `rmsPeak` 高、sustained 长 ≈ 真人或环境声，另查。
判据日志在 D6 处置里已埋好（`event=barge_forensics`），不需要再加探针。
