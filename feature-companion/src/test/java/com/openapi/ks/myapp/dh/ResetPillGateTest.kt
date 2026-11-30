package com.openapi.ks.myapp.dh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「复位」胶囊的出现条件（D10，2026-11-30 真机走查 /tmp/verify-20261130/q1-screen.png）。
 *
 * 现象：用户没捏过任何东西，胶囊常驻——因为它按**绝对** scale>1 判，而 Live2D 引擎出厂就是
 * 1.22（「人太小看不清唇形」那次定的默认档）。在用户眼里这就是 1x，于是出现一枚点了没意义的控件。
 *
 * 裁决：出现与否按**偏离出厂档**判——[resetPillVisible] 吃当前 scale 与该引擎的 home scale。
 * 默认 home=1f 时语义与「scale>1 才显示」一致（未放大不显示）；Live2D 传 home=1.22f，
 * 停在出厂档就不显示，真捏合过才显示。复位回到同一出厂档并清除平移。
 */
class ResetPillGateTest {
    @Test
    fun `reset restores engine home and clears translation`() {
        for (home in listOf(1f, LIVE2D_HOME_SCALE)) {
            val stage = AvatarStageTransformState()
            stage.scale = 2f
            stage.offsetX = 42f
            stage.offsetY = -27f
            stage.reset(home)
            assertEquals(home, stage.scale, 0f)
            assertEquals(0f, stage.offsetX, 0f)
            assertEquals(0f, stage.offsetY, 0f)
            assertFalse(resetPillVisible(stage.scale, home))
        }
    }

    @Test
    fun `translation at either engine home exposes reset and reset hides it`() {
        for (home in listOf(1f, LIVE2D_HOME_SCALE)) {
            val stage = AvatarStageTransformState()
            stage.reset(home)
            assertFalse(resetPillVisible(stage.scale, home, offsetX = stage.offsetX, offsetY = stage.offsetY))
            stage.offsetX = 12f
            assertTrue(resetPillVisible(stage.scale, home, offsetX = stage.offsetX, offsetY = stage.offsetY))
            stage.offsetX = 0f
            stage.offsetY = -12f
            assertTrue(resetPillVisible(stage.scale, home, offsetX = stage.offsetX, offsetY = stage.offsetY))
            stage.reset(home)
            assertFalse(resetPillVisible(stage.scale, home, offsetX = stage.offsetX, offsetY = stage.offsetY))
        }
    }

    @Test
    fun `at 1x the pill is hidden - an inactive control must not sit on stage`() {
        assertFalse(resetPillVisible(scale = 1f))
    }

    @Test
    fun `once zoomed in the pill shows`() {
        assertTrue(resetPillVisible(scale = 1.2f))
        assertTrue(resetPillVisible(scale = 4f))
    }

    @Test
    fun `a small epsilon above home is noise, not zoom`() {
        assertFalse(resetPillVisible(scale = 1.005f))
    }

    @Test
    fun `live2d home preset does not count as zoom - the D10 case`() {
        val home = LIVE2D_HOME_SCALE
        assertFalse("停在出厂 1.22 档就显示 = D10 原样复发", resetPillVisible(scale = home, homeScale = home))
        // 从出厂档真的捏合过，才给 undo。
        assertTrue(resetPillVisible(scale = 1.5f, homeScale = home))
        // 往回捏比出厂还小，同样是偏离，也要能一键回出厂档。
        assertTrue(resetPillVisible(scale = 1.05f, homeScale = home))
    }

    @Test
    fun `the live2d home preset is the documented 1-22`() {
        assertTrue(LIVE2D_HOME_SCALE > 1.01f)
    }
}
