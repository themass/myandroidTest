package com.openapi.app.fxlab

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 「选哪条 AGSL 特效」必须是页面上一排可点的 chip，且停在 LabUiState 里。 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = android.app.Application::class,
    qualifiers = "zh-rCN-w411dp-h891dp",
)
class AgslEffectSelectionTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun defaultAgslEffectIsTheOriginalHalo() {
        assertEquals(AgslEffectId.HALO, defaultAgslEffectId())
    }

    @Test
    fun pickingAnAgslEffectChipUpdatesStateWithoutChangingSceneOrEngine() {
        var observed: LabUiState? = null
        compose.setContent { EffectsLabScreen(onStateChange = { observed = it }) }
        compose.onNodeWithTag("fx_engine_AGSL_SHADER").performClick()
        compose.waitUntil(5_000) { observed?.engine == FxEngineId.AGSL_SHADER }
        val engineSet = requireNotNull(observed)

        compose.onNodeWithTag("fx_agsl_effect_AURORA").performClick()
        compose.waitUntil(5_000) { observed?.agslEffect == AgslEffectId.AURORA }
        val after = requireNotNull(observed)
        assertEquals(AgslEffectId.AURORA, after.agslEffect)
        assertEquals(engineSet.engine, after.engine)
        assertEquals(engineSet.scene, after.scene)
    }

    /** 芯片只在选到 AGSL 时出现——别的引擎下没有这排控件，避免误导。 */
    @Test
    fun effectChipsAppearOnlyWhileAgslEngineIsSelected() {
        var observed: LabUiState? = null
        compose.setContent { EffectsLabScreen(onStateChange = { observed = it }) }
        compose.onNodeWithTag("fx_agsl_effect_AURORA").assertDoesNotExist()
        compose.onNodeWithTag("fx_engine_AGSL_SHADER").performClick()
        compose.waitUntil(5_000) { observed?.engine == FxEngineId.AGSL_SHADER }
        // 只检查控件存在，不需要推进形象的持续帧动画。
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("fx_agsl_effect_AURORA").assertExists()
    }

    /** 停 → 同一 cue 再触发必须从零重播（AGSL 的时间轴跟着 replayTick 归零）。 */
    @Test
    fun stopThenRetriggerRestartsAgslTimeline() {
        var observed: LabUiState? = null
        compose.setContent { EffectsLabScreen(onStateChange = { observed = it }) }
        compose.onNodeWithTag("fx_engine_AGSL_SHADER").performClick()
        compose.waitUntil(5_000) { observed?.engine == FxEngineId.AGSL_SHADER }

        compose.onNodeWithTag("fx_cue_pat_head").performClick()
        compose.waitUntil(5_000) { observed?.gestureId == "pat_head" }
        val fired = requireNotNull(observed)

        compose.onNodeWithTag("fx_stop").performClick()
        // 实测（Robolectric）：「停」的 onClick 已执行，但手动/自动时钟下它要下一次输入事件
        // 才会发布出 recomposition。点一下特效 chip 当前者——顺带也验证 cue 进行中芯片仍可点。
        compose.onNodeWithTag("fx_agsl_effect_RIPPLE").performClick()
        compose.waitUntil(5_000) {
            observed?.stopSeq == fired.stopSeq + 1 && observed.agslEffect == AgslEffectId.RIPPLE
        }
        val stopped = requireNotNull(observed)
        assertNull("停 must clear the cue", stopped.gestureId)
        // 「停」本身就改变 replayTick：下一次触发必然是新 key。
        assertTrue(
            replayTick(fired.gestureSeq, stopped.stopSeq) > replayTick(fired.gestureSeq, fired.stopSeq),
        )

        compose.onNodeWithTag("fx_cue_pat_head").performClick()
        compose.waitUntil(5_000) { observed?.gestureId == "pat_head" && observed.gestureSeq > fired.gestureSeq }
        val again = requireNotNull(observed)
        assertTrue(again.gestureSeq > fired.gestureSeq)
        // replayTick 变了 = 渲染层 key 变了 = 从零重播。
        assertTrue(
            replayTick(again.gestureSeq, again.stopSeq) > replayTick(fired.gestureSeq, fired.stopSeq),
        )
    }
}
