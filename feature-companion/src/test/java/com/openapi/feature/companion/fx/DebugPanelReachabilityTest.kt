package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dh-lab「特效测试」面板的**可达性**钉子（真机 2026-11-30，协调线装机走查）。
 *
 * 现象：V2279A 上面板从「摸头爱心」滚到「指尖闪光」就到底，「蝴蝶绕身」多轮不同起点的
 * swipe 都点不到 → **6a 粒子通道的 b 段取数被卡在触发这一步**（发文字消息也不触发：
 * 用户输入不走 cmp.cue → Gesture 那条流，日志零 ParticleFx 痕迹）。
 *
 * 修法是「通道条目排最前」，但可达性这件事必须钉住：以后再加通道条目、或有人按字母序
 * 重排面板，取数就会再卡一次，而且下次没人记得原因。
 */
class DebugPanelReachabilityTest {

    @Test
    fun `particle channel rows come first in the debug panel`() {
        val ordered = StageFxOptions.debugPanelOrder(
            StageFxOptions.options(FxTarget.HER, particleEnabled = true),
        )
        val channelCount = FxAssets.all.count { it.particleChannel }
        assertTrue("词表里没有通道条目，这条契约会空过", channelCount > 0)
        val channelIds = ordered.take(channelCount).map { it.assetId }.toSet()
        assertEquals(
            "面板前 N 条必须正好是全部粒子通道条目（蝴蝶要滚得到）",
            FxAssets.all.filter { it.particleChannel }.map { it.assetId }.toSet(),
            channelIds,
        )
        assertEquals(
            "顺序改了不能丢条目",
            FxAssets.all.size,
            ordered.size,
        )
    }

    @Test
    fun `the butterfly row is within the first few taps of the panel`() {
        val ordered = StageFxOptions.debugPanelOrder(
            StageFxOptions.options(FxTarget.HER, particleEnabled = true),
        )
        val index = ordered.indexOfFirst { it.assetId == FxAssets.BUTTERFLY }
        assertTrue("面板里没有蝴蝶行（正式面板不该有——这条钉的是 particleEnabled=true）", index >= 0)
        assertTrue("蝴蝶行仍在面板尾部，滚不到（index=$index）", index < 4)
        // 该行必须可直发：点了要走同一条 Gesture 词表。
        assertTrue(ordered[index].gestureId != null)
    }

    @Test
    fun `production panel order is untouched by the debug reorder`() {
        // debugPanelOrder 只给 Lab 面板用；正式 FX 面板（FxPanelSheet）按注册顺序渲染，
        // 而且默认根本不列通道条目（转正门，StageParticleChannelTest 钉着）。
        val production = StageFxOptions.options(FxTarget.HER)
        assertEquals(FxAssets.lottieCount, production.size)
        assertTrue(
            "正式面板不该出现通道条目",
            production.none { FxAssets.lookup(it.assetId)?.particleChannel == true },
        )
    }
}
