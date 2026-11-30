package com.openapi.ks.myapp.dh

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 换形象的切换策略回归（真机 2026-12-01 V2279A 黑屏）。
 *
 * 核心不变量：**任何**不同形象的切换都只能返回 [Live2dModelSwitchAction.REBUILD_ENGINE]，
 * 不允许出现「同 View 原地热切换」——native changeModel 断开 EGL 表面后不重连，舞台
 * 永久黑屏。切到不可用形象时保留旧画面（KEEP_CURRENT），而不是黑屏。
 */
class Live2dModelSwitchTest {

    private val policy = Live2dModelSwitchPolicy

    @Test
    fun `不同且可用则必须重建引擎实例（禁止原地热切换）`() {
        assertEquals(
            Live2dModelSwitchAction.REBUILD_ENGINE,
            policy.decide(DhEngineId.LIVE2D, "ATRI", "Amadeus", targetAvailable = true),
        )
    }

    @Test
    fun `同一个形象不切（首跳与重复请求都 no-op）`() {
        assertEquals(
            Live2dModelSwitchAction.NONE,
            policy.decide(DhEngineId.LIVE2D, "ATRI", "ATRI", targetAvailable = true),
        )
    }

    @Test
    fun `非 Live2D 引擎不切（目标包可用与否都不影响当前舞台）`() {
        assertEquals(
            Live2dModelSwitchAction.NONE,
            policy.decide(DhEngineId.SIMPLE, "ATRI", "Amadeus", targetAvailable = true),
        )
        assertEquals(
            Live2dModelSwitchAction.NONE,
            policy.decide(DhEngineId.DUIX, "ATRI", "Amadeus", targetAvailable = false),
        )
    }

    @Test
    fun `空目标不切`() {
        assertEquals(
            Live2dModelSwitchAction.NONE,
            policy.decide(DhEngineId.LIVE2D, "ATRI", "  ", targetAvailable = true),
        )
    }

    @Test
    fun `目标不可用则保留当前画面（不黑屏）`() {
        assertEquals(
            Live2dModelSwitchAction.KEEP_CURRENT,
            policy.decide(DhEngineId.LIVE2D, "ATRI", "Yuuka", targetAvailable = false),
        )
    }

    /**
     * 连续切换（真机复现路径 ATRI→Amadeus→ATRI）：每一次都是重建，且重建后新实例的
     * modelLabel 就是目标——模拟宿主执行完动作后的状态，再以它做下一次决策。
     */
    @Test
    fun `连续切换多次每次都重建且最终落在目标形象`() {
        var active = "ATRI"
        val targets = listOf("Amadeus", "ATRI", "Amadeus", "ATRI")
        targets.forEach { target ->
            val action = policy.decide(DhEngineId.LIVE2D, active, target, targetAvailable = true)
            assertEquals(
                "active=$active -> $target 必须重建引擎实例",
                Live2dModelSwitchAction.REBUILD_ENGINE,
                action,
            )
            // 宿主执行：新实例烧入 target。
            active = target
        }
        assertEquals("ATRI", active)
    }

    @Test
    fun `切换途中有不可用目标也不污染后续可用切换`() {
        var active = "ATRI"
        // ATRI → Amadeus（可用）：重建。
        assertEquals(
            Live2dModelSwitchAction.REBUILD_ENGINE,
            policy.decide(DhEngineId.LIVE2D, active, "Amadeus", targetAvailable = true),
        )
        active = "Amadeus"
        // → Yuuka（不可用）：保留 Amadeus，状态不变。
        assertEquals(
            Live2dModelSwitchAction.KEEP_CURRENT,
            policy.decide(DhEngineId.LIVE2D, active, "Yuuka", targetAvailable = false),
        )
        // 再 → ATRI（可用）：照常重建，不被上一次失败卡住。
        assertEquals(
            Live2dModelSwitchAction.REBUILD_ENGINE,
            policy.decide(DhEngineId.LIVE2D, active, "ATRI", targetAvailable = true),
        )
    }
}
