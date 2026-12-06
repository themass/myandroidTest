package com.openapi.ks.myapp.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首屏 15 秒演示的时间轴与退出条件。动作顺序、次数、以及「用户一动就让路」
 * 都在这里钉死，接线层只负责把动作接到既有通道。
 */
class FirstCallDemoPolicyTest {

    private fun tick(
        policy: FirstCallDemoPolicy,
        nowMs: Long,
        cancelled: Boolean = false,
        reducedMotion: Boolean = false,
        alreadyShown: Boolean = false,
    ) = policy.onTick(nowMs, cancelled, reducedMotion, alreadyShown)

    @Test
    fun `nothing happens in the first second`() {
        val policy = FirstCallDemoPolicy()
        assertTrue(tick(policy, 0).isEmpty())
        assertTrue(tick(policy, 1_000).isEmpty())
    }

    @Test
    fun `waves exactly once at 1_2s`() {
        val policy = FirstCallDemoPolicy()
        assertTrue(tick(policy, 1_199).isEmpty())
        assertEquals(listOf(FirstCallDemoAction.Wave), tick(policy, 1_200))
        // 后面任何一拍都不再挥手，哪怕跳帧到很晚。
        assertTrue(tick(policy, 1_300).none { it == FirstCallDemoAction.Wave })
        assertTrue(tick(policy, 3_000).none { it == FirstCallDemoAction.Wave })
    }

    @Test
    fun `reduced motion skips the wave but keeps the hint`() {
        val policy = FirstCallDemoPolicy()
        assertEquals(emptyList<FirstCallDemoAction>(), tick(policy, 1_300, reducedMotion = true))
        assertEquals(listOf(FirstCallDemoAction.ShowHint), tick(policy, 1_500, reducedMotion = true))
        assertTrue(tick(policy, 2_000, reducedMotion = true).none { it == FirstCallDemoAction.Wave })
    }

    @Test
    fun `hint shows, hides, and replays once`() {
        val policy = FirstCallDemoPolicy()
        tick(policy, 1_200) // 先消化挥手，后面只看提示节奏
        assertEquals(listOf(FirstCallDemoAction.ShowHint), tick(policy, 1_500))
        // 提示在 5.5s 收起，中间不重复弹。
        assertTrue(tick(policy, 4_000).isEmpty())
        assertEquals(listOf(FirstCallDemoAction.HideHint), tick(policy, 5_500))
        assertTrue(tick(policy, 7_900).isEmpty())
        assertEquals(listOf(FirstCallDemoAction.ShowHint), tick(policy, 8_000))
        assertTrue(tick(policy, 9_000).isEmpty())
    }

    @Test
    fun `finishes at 15s and hides a visible hint`() {
        val policy = FirstCallDemoPolicy()
        tick(policy, 8_000) // 第二次提示在场
        assertEquals(
            listOf(FirstCallDemoAction.HideHint, FirstCallDemoAction.Finish),
            tick(policy, 15_000),
        )
        assertTrue(policy.isFinished)
        assertTrue(tick(policy, 16_000).isEmpty())
    }

    @Test
    fun `a tick that lands after the window finishes without replaying`() {
        val policy = FirstCallDemoPolicy()
        // 后台回来 / 主线程卡顿，第一次 tick 就已经越过 15s：不能补演挥手和提示。
        assertEquals(listOf(FirstCallDemoAction.Finish), tick(policy, 20_000))
        assertTrue(policy.isFinished)
    }

    @Test
    fun `already shown finishes immediately and silently`() {
        val policy = FirstCallDemoPolicy()
        assertEquals(listOf(FirstCallDemoAction.Finish), tick(policy, 0, alreadyShown = true))
        assertTrue(tick(policy, 2_000).isEmpty())
    }

    @Test
    fun `user interaction hides the hint and ends the demo`() {
        val policy = FirstCallDemoPolicy()
        tick(policy, 1_500)
        assertEquals(
            listOf(FirstCallDemoAction.HideHint, FirstCallDemoAction.Finish),
            policy.onUserInteraction(),
        )
        assertTrue(policy.isFinished)
        assertTrue(policy.onUserInteraction().isEmpty())
        assertTrue(tick(policy, 2_000).isEmpty())
    }

    @Test
    fun `interaction before the hint appears only finishes`() {
        val policy = FirstCallDemoPolicy()
        assertEquals(listOf(FirstCallDemoAction.Finish), policy.onUserInteraction())
        assertTrue(tick(policy, 2_000).isEmpty())
    }

    @Test
    fun `cancelled tick ends the demo like an interaction`() {
        val policy = FirstCallDemoPolicy()
        tick(policy, 1_500)
        assertEquals(
            listOf(FirstCallDemoAction.HideHint, FirstCallDemoAction.Finish),
            tick(policy, 2_000, cancelled = true),
        )
        assertTrue(policy.isFinished)
    }

    @Test
    fun `repeated ticks at the same time are idempotent`() {
        val policy = FirstCallDemoPolicy()
        assertEquals(listOf(FirstCallDemoAction.Wave, FirstCallDemoAction.ShowHint), tick(policy, 2_000))
        assertTrue(tick(policy, 2_000).isEmpty())
        assertTrue(tick(policy, 2_100).isEmpty())
    }

    @Test
    fun `is not finished while it is running`() {
        val policy = FirstCallDemoPolicy()
        tick(policy, 2_000)
        assertFalse(policy.isFinished)
    }
}
