package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * FxRenderPolicy 验收判据：reducedMotion / particles。
 *
 * **判据只剩这两条**（真机缺陷 2026-11-30，协调线拍板方案 a）：原先还有第三条「舞台放大
 * → 锚点类不播」（`stageZoomed: Boolean` + `SkipReason.ZOOMED_ANCHOR`）。那条闸的立论是
 * 「叠加层对不上放大后的人物」，而代价是 LabHost 对 LIVE2D 默认 `scale = 1.22f` 时
 * 10 条特效（猫耳/星星眼/脸红/气泡/光环/指尖闪光/音乐音符/摸头爱心/挥手光弧/蝴蝶）
 * 全部**静默**不画。现在叠加层吃 [FxStageTransform.Snapshot] 跟随变换，锚点在任意缩放/
 * 平移下都落在人物身上——顾虑从根上消掉，闸退役。下面那条 `zoomed_…` 钉子保留但**断言
 * 反转**（放大态照播），语义变更必须留在测试里，不能悄悄删。
 */
class FxRenderPolicyTest {

    private val heart = StageEffect.Play(FxAssets.PAT_HEAD, StageEffect.Anchor.HEAD)
    private val petals = StageEffect.Play(FxAssets.CONNECTED, StageEffect.Anchor.FULL)

    @Test
    fun eventResponse_playsNormally() {
        val d = FxRenderPolicy.decide(heart, reducedMotion = false, particles = true)
        assertEquals(FxRenderPolicy.Mode.PLAY, d.mode)
        assertNull(d.reason)
    }

    @Test
    fun reducedMotion_eventBecomesStatic_ambienceSkipped() {
        val heartD = FxRenderPolicy.decide(heart, reducedMotion = true, particles = true)
        assertEquals(FxRenderPolicy.Mode.STATIC_FRAME, heartD.mode)

        val petalsD = FxRenderPolicy.decide(petals, reducedMotion = true, particles = true)
        assertEquals(FxRenderPolicy.Mode.SKIP, petalsD.mode)
        assertEquals(FxRenderPolicy.SkipReason.REDUCED_MOTION_AMBIENCE, petalsD.reason)
    }

    @Test
    fun particlesOff_skipsAmbience_keepsEvent() {
        val heartD = FxRenderPolicy.decide(heart, reducedMotion = false, particles = false)
        assertEquals(FxRenderPolicy.Mode.PLAY, heartD.mode)

        val petalsD = FxRenderPolicy.decide(petals, reducedMotion = false, particles = false)
        assertEquals(FxRenderPolicy.Mode.SKIP, petalsD.mode)
        assertEquals(FxRenderPolicy.SkipReason.PARTICLES_OFF, petalsD.reason)
    }

    /**
     * 断言**反转**过的旧钉子：放大态锚点类照播。
     *
     * 旧断言是 `SKIP / ZOOMED_ANCHOR`（HEAD 锚点的爱心在放大态被挡）。它当时防的是锚点漂移，
     * 但真机上它把 LIVE2D 默认 1.22 放大态下的贴脸特效全清了，而且不打日志。
     * 漂移现在由 [FxStageTransform] 的仿射换算解决（FxStageTransformTest 钉 1x/1.22/2x 对齐）。
     */
    @Test
    fun zoomed_playsAnchors_nowThatTheyFollowTheStage() {
        val heartD = FxRenderPolicy.decide(heart, reducedMotion = false, particles = true)
        assertEquals("锚点类不再因放大被挡（跟随变换已落地）", FxRenderPolicy.Mode.PLAY, heartD.mode)
        assertNull(heartD.reason)

        val petalsD = FxRenderPolicy.decide(petals, reducedMotion = false, particles = true)
        assertEquals(FxRenderPolicy.Mode.PLAY, petalsD.mode)
    }

    /** 闸退役后不能有任何代码再返回它（枚举值只为旧日志可读而保留）。 */
    @Test
    fun retired_reason_is_never_returned() {
        for (spec in FxAssets.all) {
            for (reducedMotion in booleanArrayOf(false, true)) {
                for (particles in booleanArrayOf(false, true)) {
                    val d = FxRenderPolicy.decide(
                        StageEffect.Play(spec.assetId, spec.anchor),
                        reducedMotion,
                        particles,
                    )
                    org.junit.Assert.assertNotEquals(
                        "${spec.assetId} 仍可能返回已退役的 ZOOMED_ANCHOR",
                        FxRenderPolicy.SkipReason.ZOOMED_ANCHOR,
                        d.reason,
                    )
                }
            }
        }
    }

    @Test
    fun unknownAsset_skipped() {
        val unknown = StageEffect.Play("fx_nope", StageEffect.Anchor.HEAD)
        assertEquals(FxRenderPolicy.Mode.SKIP, FxRenderPolicy.decide(unknown, false, true).mode)
    }
}
