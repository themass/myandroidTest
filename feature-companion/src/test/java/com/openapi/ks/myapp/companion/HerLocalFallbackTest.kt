package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.StageChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「她长什么样」列表（OpenDesign 02）的**本机形象回落**纯决策（用户 2026-11-29：
 * 列表只有服务端 1 条 pack，显得空——把设备端已装的第三方 Live2D 模型列进来）。
 *
 * 钉五条纪律：
 * 1. **只列白名单 ∩ 设备真实存在**的模型：present 列表由 `live2dPresentModels()` 给
 *    （目录存在 + 过版本闸），本函数再过一遍 [com.openapi.ks.myapp.dh.Live2dModels.ALLOWED]
 *    ——上游哪天松了口径，这里也不把 cacheRoot 的杂目录当形象卖给用户；
 * 2. **debug-only 的 OriginalDemo 不进用户列表**（那是引擎实验室的样例，不是她的脸）；
 * 3. 顺序 = 白名单顺序（稳定，不因 present 扫描顺序跳）；
 * 4. 名字不编：label 就是模型目录名（与通话页「换形象」标签同一标识）；
 * 5. 「使用中」高亮仍只认 [StageChoice] + live2d 模型偏好那一份真源：
 *    - 只有**显式**选了 Live2D 引擎、且模型对得上，本机卡才亮；
 *    - Unset（服务端决定）时本机卡不亮——服务端 her 才是被选的那张；
 *    - 服务端已有卡能兑现同一选择时，高亮归服务端卡，本机卡不抢。
 */
class HerLocalFallbackTest {

    // ---- 列表内容 ----

    @Test
    fun `present models become cards in whitelist order`() {
        val cards = localHerCards(present = listOf("Yuuka", "ATRI"))
        assertEquals(listOf("ATRI", "Yuuka"), cards.map { it.modelDir })
    }

    @Test
    fun `anything outside the whitelist never becomes a card`() {
        val cards = localHerCards(present = listOf("ATRI", "evil-dir", "", "  "))
        assertEquals(listOf("ATRI"), cards.map { it.modelDir })
    }

    @Test
    fun `debug-only OriginalDemo never enters the user list`() {
        val cards = localHerCards(present = listOf("ATRI", "OriginalDemo", "Amadeus"))
        assertEquals(listOf("ATRI", "Amadeus"), cards.map { it.modelDir })
    }

    @Test
    fun `empty present list means no local cards`() {
        assertTrue(localHerCards(present = emptyList()).isEmpty())
    }

    @Test
    fun `label is the model dir name - no invented names`() {
        val cards = localHerCards(present = listOf("Amadeus"))
        assertEquals("Amadeus", cards.single().label)
        assertEquals("本机", cards.single().statusLabel)
    }

    // ---- 高亮真源 ----

    @Test
    fun `a local card is in use only for an explicit live2d stage with the matching model`() {
        assertTrue(localCardSelected(StageChoice.Engine(DhEngineId.LIVE2D), "ATRI", "ATRI", false))
        assertFalse(localCardSelected(StageChoice.Engine(DhEngineId.LIVE2D), "ATRI", "Yuuka", false))
        assertFalse(localCardSelected(StageChoice.Engine(DhEngineId.SIMPLE), "ATRI", "ATRI", false))
        assertFalse(localCardSelected(StageChoice.Original, "ATRI", "ATRI", false))
    }

    @Test
    fun `unset means the server decides - local cards never claim the highlight`() {
        assertFalse(localCardSelected(StageChoice.Unset, "ATRI", "ATRI", false))
    }

    @Test
    fun `a server card that can deliver the same choice keeps the highlight`() {
        assertFalse(localCardSelected(StageChoice.Engine(DhEngineId.LIVE2D), "ATRI", "ATRI", true))
    }
}
