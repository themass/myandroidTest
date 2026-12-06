# 通话首屏 15 秒演示设计

日期：2026-12-06
状态：已实现（策略 `FirstCallDemoPolicy` + 接线 `CompanionRoute`/`CompanionCallScreen`，
单测 `FirstCallDemoPolicyTest`；真机验收未做——设备未连接）。
对应质量线：Q4「看得见、玩得到」。

## 1. 要解决什么

竞品（AIRI、Open-LLM-VTuber）的首屏是「一个会动、会对你有反应的形象」；我们的通话页首次进入时
如果只是她在说话、画面静止，用户感知不到「这是数字人，不是语音助手」。目标不是教程弹窗，
而是让用户在 **15 秒内自己发现三件事**：

1. 她是活的（会动、会看你）；
2. 她会对你有反应（点一下有反馈）；
3. 画面有可玩的东西（特效）。

## 2. 时间轴（连接成功起算）

| 时刻 | 发生什么 | 细节 |
|---|---|---|
| 0–1.0s | 什么都不做 | 等连接稳定、等她的第一句；不抢戏 |
| 1.2s | 她抬手挥一下 | 走既有 gesture 总线（`emitStageGesture("wave")`），引擎不支持时跳过，**不降级成特效假装** |
| 1.5–5.5s | 一行提示：**点她一下试试** | 底部字幕区上方 8dp，单行、半透明底；不遮挡字幕与通话控制 |
| 用户点她 | 既有触摸反应 + 一次 `pat_head` 特效 | 复用现有触摸反应与 FX 通道，不新增手感 |
| 8.0s | 若仍未互动，提示重播一次（最多两次） | 只重播提示，不重复挥手 |
| 15.0s | 结束 | 提示淡出；同一角色同一设备不再出现 |

## 3. 取消与例外（必须实现）

- 用户说话（本地电平越过打断闸）、发文字、点任何通话控件、打开 FX/画面面板 → 立即结束演示，
  标记已看过；**不允许演示和真实对话抢动作**。
- 减弱动态效果开启 → 不挥手，只保留提示。
- 不在通话中（连接断开/接通中）→ 不启动；重连不重放。
- 字幕为空时不显示提示（避免「点她一下」压在空白上）。
- 同一角色每天最多一次？否——同一设备每角色**一生一次**，避免打扰；用户可在设置里重置（后续）。

## 4. 决策层（纯逻辑，TDD）

```kotlin
sealed interface FirstCallDemoAction {
    data object Wave : FirstCallDemoAction
    data object ShowHint : FirstCallDemoAction
    data object HideHint : FirstCallDemoAction
    data object Finish : FirstCallDemoAction
}

class FirstCallDemoPolicy(
    private val waveAtMs: Long = 1_200,
    private val hintAtMs: Long = 1_500,
    private val secondHintAtMs: Long = 8_000,
    private val finishAtMs: Long = 15_000,
) {
    fun onTick(nowMs: Long, cancelled: Boolean, reducedMotion: Boolean, alreadyShown: Boolean): List<FirstCallDemoAction>
    fun onUserInteraction(): List<FirstCallDemoAction>
}
```

状态：未开始 / 进行中（发出过哪些动作）/ 已结束。`onTick` 幂等：同一次 tick 不重复发同一动作。
`alreadyShown` 为真时直接 Finish（不弹任何东西）。持久化按 `characterId` 存一个布尔，与
`CompanionFaceCameraPrefs` 同一存储方式。

实现补充（决策都落在策略里，UI 只画）：

- 提示有两个窗口：1.5–5.5s 与 8.0s 到 15s；按「时刻 → 该不该显示」推导，跳帧不会出现
  「先显示再立刻收起」的顺序。
- 一次 tick 直接跨过 15s（后台回来、主线程卡顿）只发 Finish，不补演挥手和提示。
- 取消信号取既有状态，不额外拦触摸：用户说话（`selfLevel` 持续 400ms 越过 0.10）、
  出现新的用户消息、静音、相机开关、断线；打开面板/composer/动作托盘统一走
  `closeOtherPopups()`；点她走既有的 `onTapped`，演示期间额外补一次 `pat_head`。
- 提示画在字幕阅读带的最上方（`CaptionStack` 的 `hint` 参数），不可点、不压最新一句；
  字幕关了（`captionsVisible=false`）提示也随之不出现。

## 5. 验收（真机）

1. 新角色首次进通话：录屏 15 秒内出现 挥手 → 提示 → 点她 → 触摸反应/特效；字幕与控件全程可用；
2. 第二次进同一角色：没有任何演示动作；
3. 演示中途说话：演示立即消失，她正常回应；
4. 开启减弱动态：无挥手，只有提示；
5. 特效显示不被面板或其他浮层遮挡（同 Q4 的遮挡验收）。

## 6. 风险

- 引擎手势支持不一致：`wave` 只有部分引擎有；不支持时宁可不做，不能用一个假动画冒充。
- 与「她先说第一句」的时序冲突：提示必须等字幕出现后再出，否则看起来像教程而不是对话。
- 首次进入常在弱网下，1.2s 的挥手可能落在连接抖动里；时刻以「连接成功且首条字幕出现」为 t0。
