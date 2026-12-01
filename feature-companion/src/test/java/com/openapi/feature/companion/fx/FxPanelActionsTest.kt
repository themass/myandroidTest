package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 面板一行的点击语义（用户 2026-11-29 实机投诉：「再点一次不消失」「很多没反应」）。
 *
 * 三条口径：
 * 1. **氛围类 = 可再点取消的循环**。选中态显示 ✓，再点发停止。氛围只有**一个槽位**：
 *    选第二条会把第一条换掉——渲染层本来就只画最近一条（叠帽约束），面板允许两个
 *    氛围同时「开」就是在谎报屏幕上有什么。
 * 2. **事件类 = 一次性重播**：每次点都播一遍，没有 ✓ 选中态（它不留在屏幕上，
 *    画个勾等于承诺一件不会发生的事）。
 * 3. **不可用的行点了不响应**（回 NONE），原因由面板显示——「点了没反应」的正确形态是
 *    置灰 + 说明差在哪一步，而不是安静地吞掉点击。
 */
class FxPanelActionsTest {

    private val ambience = listOf(
        FxAssets.SNOW, FxAssets.RAIN, FxAssets.HEART_RAIN, FxAssets.SPOTLIGHT,
    )

    @Test
    fun `tapping an unselected ambience starts it, tapping it again stops it`() {
        for (assetId in ambience) {
            assertEquals(FxRowAction.PLAY, fxRowAction(assetId, activeAmbience = null))
            assertEquals(FxRowAction.STOP, fxRowAction(assetId, activeAmbience = assetId))
        }
    }

    @Test
    fun `the active ambience slot is singular - switching replaces the previous one`() {
        assertEquals(FxAssets.SNOW, fxActiveAmbienceAfterTap(FxAssets.SNOW, current = null))
        assertNull(fxActiveAmbienceAfterTap(FxAssets.SNOW, current = FxAssets.SNOW))
        // 从雪花换到雨：雪花停，雨起（屏幕上只有一条氛围）。
        assertEquals(FxAssets.RAIN, fxActiveAmbienceAfterTap(FxAssets.RAIN, current = FxAssets.SNOW))
    }

    @Test
    fun `tapping an event effect replays it and never leaves a selection`() {
        assertEquals(FxRowAction.REPLAY, fxRowAction(FxAssets.PAT_HEAD, activeAmbience = null))
        assertEquals(FxRowAction.REPLAY, fxRowAction(FxAssets.PAT_HEAD, activeAmbience = FxAssets.SNOW))
        // 点事件类不动氛围槽。
        assertEquals(FxAssets.SNOW, fxActiveAmbienceAfterTap(FxAssets.PAT_HEAD, current = FxAssets.SNOW))
    }

    @Test
    fun `an unavailable row responds with nothing`() {
        // 粒子关闭时的氛围类：enabled=false。
        val dimmed = StageFxOptions.options(FxTarget.HER, particles = false)
            .first { it.assetId == FxAssets.SNOW }
        assertEquals(false, dimmed.enabled)
        assertEquals(FxRowAction.NONE, fxRowAction(dimmed.assetId, activeAmbience = null, enabled = false))
        assertNull(fxActiveAmbienceAfterTap(FxAssets.SNOW, current = null, enabled = false))
    }
}
