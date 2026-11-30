package com.openapi.feature.companion.fx.particles

import com.openapi.feature.companion.fx.FxAssets
import com.openapi.feature.companion.fx.FxCategory
import com.openapi.feature.companion.fx.FxRenderPolicy
import com.openapi.feature.companion.fx.FxTarget
import com.openapi.feature.companion.fx.StageEffect
import com.openapi.feature.companion.fx.StageEffectMapper
import com.openapi.feature.companion.fx.StageFxOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6a CPU 粒子通道（W3）的**转正纪律**钉在这里（协调线 2026-11-30）：
 * 通道实现在主线上，但 perf 取数（p03：LIVE2D+512 点 ΔCPU≤+8pts、ΔPSS≤+10MB、SF fps≥55）
 * 之前**不进正式 FX 面板**——门默认关，只由 debug 判定打开。
 *
 * 降级口径也钉死：粒子通道的特效在 `particles` 关时**一律全停**（不论类别——通道本身就是
 * 粒子，「事件响应仍播」对 CPU 通道不成立）；`reducedMotion` 下**不播**（点数图没有可退的
 * 静态帧，糊一张静止点阵比不画更糟）；锚点类放大态照旧不播。
 */
class StageParticleChannelTest {

    // ---- 门：debug 判定，默认关 ------------------------------------------------

    @Test
    fun `channel is off unless debuggable or the debug pref is set`() {
        // 正式包（非 debuggable、没写过 pref）= 门关。这是「取数前不进正式面板」的执行点。
        assertTrue(!StageParticleChannel.decision(debuggable = false, prefOn = false))
        // Lab/调试包默认开——取数就靠 debug 包跑这条通道。
        assertTrue(StageParticleChannel.decision(debuggable = true, prefOn = false))
        // pref 单独也能开（debuggable 关掉也能复测）。
        assertTrue(StageParticleChannel.decision(debuggable = false, prefOn = true))
    }

    // ---- 词表：fx_butterfly 走粒子通道，不进 Lottie 白名单 ----------------------

    @Test
    fun `butterfly is registered on the particle channel`() {
        val spec = FxAssets.lookup(FxAssets.BUTTERFLY)
        assertNotNull("fx_butterfly 不在词表", spec)
        assertTrue("fx_butterfly 必须登记为粒子通道", spec!!.particleChannel)
        // 锚点压测件：BODY（报告 S5「HEAD→BODY 之间」v1 拍板 BODY；SCREEN 不跟随部件，
        // 文案禁「停在肩上」类承诺）。
        assertEquals(StageEffect.Anchor.BODY, spec.anchor)
        assertEquals(FxCategory.EVENT_RESPONSE, spec.category)
    }

    @Test
    fun `particle channel entries carry no lottie json - the simulator draws them`() {
        // 通道特效由 FxParticleSim 出图，不产 json；混进 json 就是两份事实源。
        for (spec in FxAssets.all.filter { it.particleChannel }) {
            assertTrue(
                "${spec.assetId} 是粒子通道，不该有 Lottie json（通道用模拟图）",
                !FxAssets.hasLottieAsset(spec.assetId),
            )
        }
    }

    @Test
    fun `butterfly trigger words map back to it`() {
        val primary = StageEffectMapper.primaryGesture(FxAssets.BUTTERFLY)
        assertNotNull(primary)
        val effect = StageEffectMapper.fromGesture(primary) as? StageEffect.Play
        assertNotNull("触发词没翻成特效", effect)
        assertEquals(FxAssets.BUTTERFLY, effect!!.assetId)
        assertEquals(StageEffect.Anchor.BODY, effect.anchor)
    }

    // ---- 降级：particles 关全停 / 减弱动态不播 / 放大态锚点不播 ------------------

    private val butterfly = StageEffect.Play(FxAssets.BUTTERFLY, StageEffect.Anchor.BODY)

    @Test
    fun `particles off stops the particle channel whatever the category`() {
        val d = FxRenderPolicy.decide(butterfly, reducedMotion = false, particles = false)
        assertEquals(FxRenderPolicy.Mode.SKIP, d.mode)
        // 注意：不是普通事件类的 PASS——CPU 通道在 particles 关时必须全停。
        assertEquals(FxRenderPolicy.SkipReason.PARTICLE_CHANNEL_DISABLED, d.reason)
    }

    @Test
    fun `reduced motion never plays the particle channel - no static frame to fall back to`() {
        val d = FxRenderPolicy.decide(butterfly, reducedMotion = true, particles = true)
        assertEquals(FxRenderPolicy.Mode.SKIP, d.mode)
        assertEquals(FxRenderPolicy.SkipReason.PARTICLE_CHANNEL_REDUCED_MOTION, d.reason)
    }

    /**
     * 断言**反转**过的旧钉子（真机 2026-11-30，方案 a）：旧断言是放大态 SKIP(ZOOMED_ANCHOR)，
     * 而 LabHost 对 LIVE2D 默认 `scale = 1.22f` ——于是蝴蝶在默认态下永远不画，perf 取数三轮
     * 全是空转读数。现在叠加层跟随舞台变换（[com.openapi.feature.companion.fx.FxStageTransform]），
     * 放大不再是判据；缩放下的对齐由 FxStageTransformTest 钉。
     */
    @Test
    fun `a zoomed stage still plays the swarm because the layer now follows the stage`() {
        val d = FxRenderPolicy.decide(butterfly, reducedMotion = false, particles = true)
        assertEquals(FxRenderPolicy.Mode.PLAY, d.mode)
        assertNull(d.reason)
    }

    @Test
    fun `all three inputs open plays it`() {
        val d = FxRenderPolicy.decide(butterfly, reducedMotion = false, particles = true)
        assertEquals(FxRenderPolicy.Mode.PLAY, d.mode)
        assertNull(d.reason)
    }

    // ---- 面板：默认看不到，门开才出现 ------------------------------------------

    @Test
    fun `production panel hides the particle channel and the debug gate reveals it`() {
        val production = StageFxOptions.options(FxTarget.HER)
        assertTrue(
            "粒子通道特效在取数前不得进正式面板",
            production.none { it.assetId == FxAssets.BUTTERFLY },
        )
        val debug = StageFxOptions.options(FxTarget.HER, particleEnabled = true)
        val row = debug.firstOrNull { it.assetId == FxAssets.BUTTERFLY }
        assertNotNull("debug 门面该能测到 fx_butterfly", row)
        // 面板行要能直发：gestureId 非空走同一条 Gesture 词表，不另起总线。
        assertNotNull(row!!.gestureId)
        // 其余 28 条 Lottie 特效两边都在——过滤只针对通道条目。
        assertEquals(FxAssets.lottieCount + 1, debug.size)
        assertEquals(FxAssets.lottieCount, production.size)
    }
}
