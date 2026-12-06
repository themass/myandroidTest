package com.openapi.ks.myapp.companion

/**
 * 通话首屏 15 秒演示的纯决策层（设计稿 `docs/design/2026-12-06-first-call-15s-demo.md`）。
 *
 * 只决定「此刻该发生什么」，不碰 Compose、不碰网络、不自己计时：时间由调用方每次
 * tick 传进来（`SystemClock.elapsedRealtime()` 与 t0 的差）。这样规则可以用 JVM 测试
 * 逐一钉死，接线只负责把动作接到既有通道（[Action.Wave] → gesture 总线，
 * [Action.ShowHint]/[Action.HideHint] → 字幕上方的单行提示，[Action.Finish] → 记「已看过」）。
 *
 * 为什么不是一个 `LaunchedEffect` 里按顺序 delay：连接抖动、后台回前台、重组都会让
 * 单条协程晚到甚至丢掉一拍；按「时刻 → 该有的状态」推导，任何一次 tick 落到哪个时间点
 * 都能得到正确结果，且同一次 tick 不重复发同一个动作。
 */
sealed interface FirstCallDemoAction {
    /** 她抬手挥一下：走既有 gesture 总线（`emitStageGesture("wave")`）。 */
    data object Wave : FirstCallDemoAction

    /** 出现单行提示（1.5s 第一次，8.0s 若仍未互动再播一次）。 */
    data object ShowHint : FirstCallDemoAction

    /** 收起提示（5.5s 第一次收；结束/用户互动时也收）。 */
    data object HideHint : FirstCallDemoAction

    /** 演示结束；调用方据此把「这个角色已看过」落盘。 */
    data object Finish : FirstCallDemoAction
}

class FirstCallDemoPolicy(
    private val waveAtMs: Long = 1_200,
    private val hintAtMs: Long = 1_500,
    private val hintHideAtMs: Long = 5_500,
    private val secondHintAtMs: Long = 8_000,
    private val finishAtMs: Long = 15_000,
) {
    private var finished = false
    private var waved = false
    private var hintVisible = false

    /** 演示是否已经结束（结束后的 tick / 互动一律无动作）。 */
    val isFinished: Boolean get() = finished

    /**
     * 按当前时刻推进演出。
     *
     * @param nowMs 距 t0（接通且她的第一句字幕出现）的毫秒数。
     * @param cancelled 用户已经用别的方式表态（说话/点控件/打开面板）；与 [alreadyShown]
     *   分开只是为了让调用方读得懂，行为一致：收起提示并结束。
     * @param reducedMotion 系统减弱动态：不挥手，只保留提示。
     * @param alreadyShown 同一设备同一角色已经看过：什么都不演，直接结束。
     */
    fun onTick(
        nowMs: Long,
        cancelled: Boolean = false,
        reducedMotion: Boolean = false,
        alreadyShown: Boolean = false,
    ): List<FirstCallDemoAction> {
        if (finished) return emptyList()
        if (alreadyShown || cancelled) return end()
        // 一拍就跨过了整个演示（后台回来、主线程卡顿）：不补演挥手和提示，
        // 否则用户会看到一个「突然自己演起来」的画面。
        if (nowMs >= finishAtMs) return end()

        val actions = mutableListOf<FirstCallDemoAction>()
        if (!reducedMotion && !waved && nowMs >= waveAtMs) {
            waved = true
            actions += FirstCallDemoAction.Wave
        }
        // 提示有两个窗口：1.5–5.5s 与 8.0s 之后到结束。用「时刻 → 该不该显示」推导，
        // 而不是按顺序 case，tick 跳帧也不会出现「先显示再立刻收起」的怪顺序。
        val wantHint = nowMs >= hintAtMs &&
            (nowMs < hintHideAtMs || nowMs >= secondHintAtMs)
        if (wantHint && !hintVisible) {
            hintVisible = true
            actions += FirstCallDemoAction.ShowHint
        } else if (!wantHint && hintVisible) {
            hintVisible = false
            actions += FirstCallDemoAction.HideHint
        }
        return actions
    }

    /**
     * 用户自己动了（点她、说话、按控件、打开面板）。演示必须立刻让路，
     * 不允许和真实对话抢动作。
     */
    fun onUserInteraction(): List<FirstCallDemoAction> {
        if (finished) return emptyList()
        return end()
    }

    private fun end(): List<FirstCallDemoAction> {
        finished = true
        val actions = mutableListOf<FirstCallDemoAction>()
        if (hintVisible) {
            hintVisible = false
            actions += FirstCallDemoAction.HideHint
        }
        actions += FirstCallDemoAction.Finish
        return actions
    }
}
