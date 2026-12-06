# 频道（放映场）14 项缺陷与升级设计

日期：2026-12-06
状态：设计定稿；第一期（缺陷）实现中。
范围：首页「频道」标签下的全部原生页（频道列表 / 图集 / 文字馆 / 声音馆 / 播放）。

## 0. 结论先行

14 项里没有一条是「服务端没数据」：

- 图集图片的**数据与源站地址都是好的**（绝对 https 地址，`i1–i3.xiaoyakankan.com` 等）；
  在本机网络下取不到是图片站按 SNI 掐 TLS（`openssl s_client` 带 SNI 被 RST，不带 SNI 返回
  Cloudflare alert 40），属于网络/源站侧，代码侧要做的是**把失败说清楚、把 Referer 带对、
  把 URL 亮给用户**，而不是继续静默吞掉。
- 声音馆曲目**有 30 行真数据**，`file` 是 `https://mmssxs1.com/短篇有声小说/…/娘子之情.mp3`
  这种**原始中文路径**——直接 `Uri.parse` 交给 ExoPlayer 属于非法 URL；同时端上在控制器
  还没连上时点行是**静默 no-op**。两条叠在一起就是「音乐列表不播放」。

## 1. 逐项根因与修法

### 1) 文字详情页 title 重合 — UI 缺陷

**根因**：正文阅读层（`TextArticleReader`）是叠在目录页上的一个 `Column`，**没有底色**。
目录页的工具条与列表标题从下面透上来，和正文页自己的标题叠在一起。

**修法**：阅读层根容器加 `background(Ink)`，标题行加分隔线；正文取数/失败的骨架也画在同一底色上。

### 2) 图片没有展示 — 源站/网络侧，代码侧补可见性

**根因**（已取证）：
① 图片站域名在当前网络按 SNI 拦 TLS，Glide 失败后只换成 `img_bg` 占位，用户分不出
「加载中 / 失败 / 本来没图」；
② 每条卡片的 `baseurl`（来源站）在 `page()` 映射时**被丢掉了**，封面与列表都没带
per-entry Referer，源站防盗链时就是 403；
③ 失败日志默认不输出，排查时看不到是哪条 URL 挂的。

**修法**：`RemoteEntry` 透传 `baseurl`；封面请求按条目带 Referer（全局拦截器只在请求
没有 Referer 时补默认值）；失败落「小图标 + 深色底」的失败态并（`log.tag=* DEBUG` 时）打日志。
**durable 修法**（不在本期）：服务端图片代理，或换可用图床。

### 3) 音乐列表不播放 — 两个根因

① `playAt()` 在 `player == null`（控制器还在连/连失败）时**直接 return**，连状态带都不提示；
② 曲目地址含原始中文与空格，`Uri.parse` 原样塞给 ExoPlayer，`DefaultHttpDataSource`
在 URL 层就失败；服务端也没带 UA/Referer。

**修法**：点行先记「待播索引」，控制器一就绪自动开播；URL 先百分号编码再建 `MediaItem`；
`ScreeningAudioService` 的 HTTP 数据源统一带 App 的 UA/Referer 与超时；播放器错误进可重试状态。

### 4) 音乐列表默认选择位置不对，频道间串台

**根因**：`SaveableStateProvider` 的 key 是固定字符串（`"sound"` / `"text"` / `"gallery"`），
馆内的 `hub`、`currentIndex`、滚动位置在**换频道时被恢复成上一个频道的值**。

**修法**：key 带上频道参数（`"sound-<channel>"` 等），并在馆内给 `rememberSaveable` 加
`hubChannel` 键；同一频道来回仍恢复，不同频道各有一份。

### 5) 底部工具栏丑、大小不一、下一首不见了

**根因**：8 个控件塞进一行 `Row(SpaceEvenly)`，宽度不够，最右的「下一首」被裁掉；
`IconButton`（默认 48dp）和 `TextButton`（文字宽度）混排，视觉大小不一。

**修法**：改成业界通用的三层播放条：
① 曲目身份 + 收藏 / 分享 / 字幕（48dp 触控靶）；
② 当前时间 — 进度条 — 总时长；
③ 模式 / 上一首 / 播放（56dp 主键）/ 下一首 / 倍速，等距分布。
所有触控目标 ≥ 48dp，主键唯一突出。

### 6) 快进速度不对、没有时长与播放效果

**根因**：没有时间文案；滑动条直接把 `fraction × duration` 写进 `seekTo`，拖动过程中
200ms 轮询又把 `positionMs` 盖回去（滑条跟手跳）；`duration` 未知时用 `1L` 兜底，
一拖就 seek 到 ~0。

**修法**：`mm:ss` 时间文案；拖动期间用本地 `scrubMs` 驱动滑条，`onValueChangeFinished`
才 seek；时长未知（`<=0`）滑条禁用、总时长显示 `--:--`。

### 7) 华为后退键退出整个频道 — 状态机层级错

**根因**：`screeningBackStep` 与 `screen` 都把「频道内页」排在子页（图集/文字/声音）**之上**。
从频道内页点开一张图集卡时，图集被频道内页盖住（看不见），返回键清的却是频道内页——
用户看到的就是「退出了整个频道」。

**修法**：子页排在频道内页之上（它们本来就画在上面）；子页的下层页 = 当前频道内页
（没有才是首页）。返回键因此严格「退当前可见的那一层」。另加 `ScreeningBack` 调试日志
（`adb shell setprop log.tag.ScreeningBack DEBUG`），真机可逐层核对。
华为设备本身的复现仍待装机验证（本期无设备）。

### 8) 图集详情页默认选中第一张

**修法**：进册默认选中第 1 张（薄荷色描边），点任意缩略图即选中并全屏；从全屏回来仍保留
选中态。索引计算改为 `行号 × 3 + 列号`，不再用 `indexOf`（重复条目会永远命中第一处）。

### 9) 默认占位图太大、太丑；图片下展示 URL

**根因**：`img_bg`（756×761 线稿头像）被 `Crop` 满铺在整块卡片上。

**修法**：占位/失败一律画「深色底 + 居中 40dp 线稿小图标」，不再满铺；图集网格每张图
下方一行 9sp 的图片 URL（单行省略），长按可复制（后续）。

### 10) 缺少下载按钮

**设计**：图集（单张原图）、声音（mp3）、视频（mp4 直链 / m3u8 分段）三类下载，
统一入口在各自的操作行；进度与速度显示在同一个胶囊里；HLS 走分段下载 + 本地合并说明。
**已实现（第二期）**：`ScreeningDownloadService` 前台服务 + `ScreeningDownloads` 状态源，
图集全屏 / 声音播放条 / 电影播放页三处入口；直链流式落盘，m3u8 解析主列表→码率变体→
分段并发下载（AES-128 支持）→按序拼接；落盘 Android 10+ 到公共 `Download/Screening`，
Android 9 到 App 专属目录。

### 11) 图集展示样式：收纳盒 / 表格 / 当前瀑布流

**设计**：三种展示模式，模式持久化：
- 收纳盒（默认）：横向 Pager，卡片左右错位叠放、露下一张边缘，吸附对齐；
- 表格：等宽等高三列；
- 瀑布流：现状。
点击任一张全屏；全屏左右滑仍是前后一张；退出全屏回到进入前的模式。
开源参考：StfalconImageViewer、PhotoView + ViewPager2、usuiat/Zoomable、
Subsampling Scale Image View、Coil/Fresco 的懒加载；本项目的全屏已是 Compose
Pager + 双指缩放，**不引第三方**，只补「模式切换 + 叠卡动效」。
**已实现（第二期）**：`ScreeningGalleryModes.kt`（模式枚举 + 偏好解析）、页头三键切换条、
收纳盒横向 Pager（邻张缩小压暗 + 索引徽标）、表格三列序号网格；模式按设备持久化。

### 12) 图片详情页后退退出频道 — 同 7

修 7 之后，全屏 → 网格 → 图集封面 → （若有）频道内页 → 首页，逐层退。

### 13) 电影/音乐下载速度

**设计**：与 10 同一套下载中心；音乐单文件直下（可断点续传），电影 m3u8 按分片并发下载 +
本地拼接；展示瞬时速度与剩余时间。
**已实现（第二期）**：真实字节速度（250ms 窗口 + 指数平滑，B/s·KB/s·MB/s 文案），
直链按 Content-Length 算百分比、HLS 按已完成分段算百分比；断点续传本期未做。

### 14) 音乐播放的音频波形 UI

参考项目未能定位（本机只有 Cleveroad WaveInApp 这个「实时可视化」库，不是播放波形）。
**设计**：用 `MediaExtractor + MediaCodec` 离线解码出 RMS 峰值包络，画**真实波形**，
已播部分高亮、未播部分压暗，点击波形即 seek；峰值按 URL 缓存。
**已实现（第二期）**：`ScreeningWaveform`（50ms RMS 包络 → 96 根柱、内存+磁盘缓存、
失败退回滑条）+ `SoundWaveform`（Canvas 画柱、点/拖 seek、与滑条同一套 scrub 语义）。

## 2. 本期（第一期）改动清单

| 文件 | 改动 | 对应项 |
|---|---|---|
| `ScreeningText.kt` | 阅读层不透明底 + 标题行分隔 | 1 |
| `ScreeningActivity.kt` | 返回优先级 / `screen` / `previousScreen`、按频道 SaveableState key、返回日志 | 4,7,12 |
| `ScreeningFeedStore.kt` | `RemoteEntry.baseurl` 透传 | 2 |
| `ScreeningFeedUi.kt` | 紧凑占位/失败态、按条目 Referer、失败日志 | 2,9 |
| `ScreeningGallery.kt` | 默认选中第一张、URL 字幕、行号索引 | 8,9 |
| `ScreeningSound.kt` | 三层播放条、时间轴/拖动、待播队列、错误态 | 3,5,6 |
| `ScreeningAudioService.kt` | URL 编码、UA/Referer、超时 | 3 |
| `ScreeningMediaUrl.kt`（新） | 媒体 URL 百分号编码（纯函数） | 3 |
| `common/…/GlideHttpClient.java` | 已有 Referer 时不覆盖 | 2 |

## 2.1 第二期（10/11/13/14）改动清单

| 文件 | 改动 | 对应项 |
|---|---|---|
| `ScreeningGalleryModes.kt`（新） | 模式枚举/偏好解析（纯函数） | 11 |
| `ScreeningGallery.kt` | 页头切换条、收纳盒 Pager、表格三列、模式持久化 | 11 |
| `ScreeningHls.kt`（新） | m3u8 主/媒体列表解析、相对地址、AES IV（纯函数） | 10,13 |
| `ScreeningDownload.kt`（新） | 下载状态源 + 前台服务（直链流式 / HLS 分段拼接 / MediaStore 落盘 / 速度） | 10,13 |
| `ScreeningDownloadUi.kt`（新） | 下载控件（进度环 + 速度胶囊 + 完成打开 + 失败重试） | 10,13 |
| `ScreeningWaveform.kt`（新） | PCM→RMS 包络→固定柱数（纯函数）+ 解码缓存 | 14 |
| `ScreeningWaveformUi.kt`（新） | Canvas 波形、点/拖 seek | 14 |
| `ScreeningSound.kt` | 波形替换滑条（就绪时）、曲目 Referer 透传 | 13,14 |
| `ScreeningPlayback.kt` | 电影页两处下载入口 + `screeningDownloadUrl` | 10,13 |
| `ScreeningGallery.kt` | 全屏下载入口 | 10 |
| `feature-video/AndroidManifest.xml` | 下载服务 + FOREGROUND_SERVICE_DATA_SYNC | 10,13 |

## 3. 验收

单测（JVM）：
- 返回层级：子页 > 频道内页 > 首页；子页下层页是频道内页；
- `formatSoundTime` / `soundProgressFraction` / 时长未知；
- `encodeMediaUrl`（中文、空格、已转义、query）；
- 图集行号索引与默认选中；
- 封面 Referer 与占位结构钉子；
- 图集三种展示模式的解析与接线；
- HLS 主/媒体列表解析、相对地址、序号、AES IV、fMP4 init；
- 下载百分比/速度文案/落盘文件名；
- 波形 RMS 包络/归一化/已播根数。

真机（待设备）：
1. 华为真机：频道内页 → 图集 → 全屏，逐层后退各退一层；
2. 声音馆：冷启动立刻点第一首（控制器未就绪）→ 连上后自动播；中文路径曲目可播；
3. 图集：占位为小图标；每张图下有 URL；进册第一张有选中描边；
4. 文字正文：标题不再与目录标题重叠；
5. 图集三种展示样式切换并持久化，点击都进全屏、全屏左右滑仍是前后一张；
6. 音乐/电影下载：进度与速度可见，完成后可在文件管理器打开（电影为拼接后的 ts/mp4）；
7. 声音馆：波形在解码完成后出现，点/拖波形跳转，失败时回退滑条。
