package com.openapi.feature.companion.fx.particles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 粒子**模拟**是行为被钉死的地方（纯 JVM）；渲染层（Canvas 或 Lab 的 GL）只负责画它返回的东西。
 *
 * 来历：这套钉子原在 `app/src/testDebug/fxlab`（Lab 试验期）。6a 通道的内核 2026-11-30
 * 挪进主线后，钉子跟着内核走——测的必须是将来会上线的那一份。
 */
class FxParticleSimTest {

    @Test
    fun burstEmitsParticlesThenDiesWithinLifetime() {
        val sim = FxParticleSim(ParticleKind.PAT_HEAD_BURST, seed = 42L)
        assertTrue(sim.step(0.016f).count > 0)
        var t = 0.016f
        var guard = 0
        while (sim.alive() && guard++ < 600) {
            sim.step(0.016f)
            t += 0.016f
        }
        assertTrue("burst should end in <10s, ended at ${t}s", t < 10f)
    }

    @Test
    fun sameSeedGivesSameTraceSoScreensAreReproducible() {
        val a = FxParticleSim(ParticleKind.PAT_HEAD_BURST, 7L)
        val b = FxParticleSim(ParticleKind.PAT_HEAD_BURST, 7L)
        repeat(20) {
            assertEquals(a.step(0.016f).positions.toList(), b.step(0.016f).positions.toList())
        }
    }

    @Test
    fun butterflySwarmIsDeterministicTooSoPerfNumbersAreReplayable() {
        // 转正判据（ΔCPU/ΔPSS/fps）要能复跑：同 seed 逐帧一致是取数口径的一部分。
        val a = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 101L)
        val b = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 101L)
        repeat(40) {
            assertEquals(a.step(0.016f).positions.toList(), b.step(0.016f).positions.toList())
        }
    }

    @Test
    fun butterflySwarmEndsLikeAnEventAndStaysAtItsPointBudget() {
        val sim = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 5L)
        val first = sim.step(0.016f)
        // 群规模是量测口径：64 点绕 BODY。别悄悄扩——性能数就是按这个点数取的。
        assertEquals(64, first.count)
        var t = 0.016f
        var guard = 0
        while (sim.alive() && guard++ < 600) {
            sim.step(0.016f)
            t += 0.016f
        }
        // 事件类：飞完自己停（不是循环），且停得住。
        assertTrue("swarm should end in <10s, ended at ${t}s", t < 10f)
        assertEquals(0, sim.step(0.016f).count)
    }

    @Test
    fun ambientLoopStaysAliveUntilStopped() {
        val sim = FxParticleSim(ParticleKind.AMBIENT_LOOP, 1L)
        repeat(120) { sim.step(0.016f) }
        assertTrue(sim.alive())
    }

    @Test
    fun waveArcFadesOutAndEnds() {
        val sim = FxParticleSim(ParticleKind.WAVE_ARC, seed = 3L)
        assertTrue(sim.step(0.016f).count > 0)
        var t = 0.016f
        var guard = 0
        while (sim.alive() && guard++ < 600) {
            sim.step(0.016f)
            t += 0.016f
        }
        assertTrue("arc should end in <10s, ended at ${t}s", t < 10f)
    }

    // ---- b 段取数旋钮（协调线 2026-11-30：512 与 64 两个规模都要读）----------

    @Test
    fun factoryScaleIsWhatShipsAndWhatPerfNotesMustCite() {
        // 出厂规模是唯一事实源：取数笔记里「给用户的那个数」按这些读，不在测试里改。
        assertEquals(64, FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 1L).step(0.016f).count)
        assertEquals(96, FxParticleSim(ParticleKind.AMBIENT_LOOP, 1L).step(0.016f).count)
        assertEquals(64, FxParticleSim.BUTTERFLY_COUNT)
        assertEquals(512, FxParticleSim.MAX_COUNT)
    }

    @Test
    fun pointOverrideScalesTheSameShapeWithoutTouchingFactoryConstants() {
        // 测 512 不需要改代码重打包：同一个包上把规模抬到判据边界。
        val big = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 1L, pointOverride = 512)
        assertEquals(512, big.step(0.016f).count)
        // 出厂那份不受影响（同一个类，参数不同）。
        assertEquals(64, FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 1L).step(0.016f).count)
    }

    @Test
    fun pointOverrideIsClampedToTheChannelCap() {
        // 抬过上限不越界：缓冲区只有 MAX_COUNT，越界就是崩或脏读。
        val sim = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 3L, pointOverride = 4096)
        repeat(10) { assertTrue(sim.step(0.016f).count <= FxParticleSim.MAX_COUNT) }
        assertEquals(FxParticleSim.MAX_COUNT, sim.step(0.016f).count)
    }

    @Test
    fun ambientLoopHoldsTheOverrideScaleInsteadOfDriftingBackToFactoryCount() {
        // 这条是取数正确性的钉子：refill 若仍按出厂 96 补，「512 点的读数」其实只有
        // 96 个点活着——差分会好看但读数作废。
        val sim = FxParticleSim(ParticleKind.AMBIENT_LOOP, 2L, pointOverride = 512)
        repeat(200) {
            val frame = sim.step(0.016f)
            assertTrue("count must stay <= 512", frame.count <= 512)
            if (frame.count < 512) {
                org.junit.Assert.fail("ambient loop dropped below the requested 512 at some step")
            }
        }
    }

    @Test
    fun overriddenScaleIsStillDeterministicSoBothRunsOfOneScaleAreComparable() {
        val a = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 55L, pointOverride = 512)
        val b = FxParticleSim(ParticleKind.BUTTERFLY_SWARM, 55L, pointOverride = 512)
        repeat(30) {
            assertEquals(a.step(0.016f).positions.toList(), b.step(0.016f).positions.toList())
        }
    }

    @Test
    fun burstEndsAtCapSoSmallWindowCannotSpike() {
        val sim = FxParticleSim(ParticleKind.PAT_HEAD_BURST, seed = 9L)
        repeat(30) {
            assertTrue(
                "count must stay <= 512",
                sim.step(0.016f).count <= 512,
            )
        }
    }

    @Test
    fun positionsAreNormalizedInViewSpace() {
        val sim = FxParticleSim(ParticleKind.PAT_HEAD_BURST, seed = 11L)
        repeat(40) {
            val frame = sim.step(0.016f)
            for (i in 0 until frame.count) {
                val x = frame.positions[i * 2]
                val y = frame.positions[i * 2 + 1]
                assertTrue("x out of 0..1: $x", x.isFinite() && x in 0f..1f)
                assertTrue("y out of 0..1: $y", y.isFinite() && y in 0f..1f)
            }
        }
    }

    @Test
    fun stoppedAmbientLoopDies() {
        val sim = FxParticleSim(ParticleKind.AMBIENT_LOOP, 1L)
        repeat(10) { sim.step(0.016f) }
        sim.stop()
        repeat(3) { sim.step(0.016f) }
        assertEquals(0, sim.step(0.016f).count)
        assertTrue(!sim.alive())
    }
}
