package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.companion.protocol.PresentationCue
import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.StageChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通话页（OpenDesign 稿 03「COMPANION 通话页」）头部与底排的纯决策。
 *
 * 钉三件事：
 * 1. **状态芯片组 = 稿上的四枚**（idle/listening/thinking/speaking），它们都是
 *    [PresentationCue.STATES] 的子集——芯片词表不另起一份，只在协议词表内取稿要的四枚；
 *    状态不认识（含协议里的 interrupted）时**谁都不亮**，而不是把不认识的值硬塞给某一枚
 *    （与协议「不认识就丢弃不透传」同一口径：硬点一枚 = 谎报她在做什么）。
 * 2. **底排 her 版本 pill 的高亮真源仍是 [StageChoice]**（与 her 列表页同一份）：
 *    pill 文案 = 那张能兑现当前舞台的 her 的 id；解不出回 null，由调用方决定兜底文案，
 *    本函数绝不编一个 her id。
 * 3. 芯片点亮只认当前状态字符串；连接未通时调用方喂 null/旧值都不该让多枚同时亮。
 */
class CallPresentationHeaderTest {

    @Test
    fun `chip set is exactly the design's four and a subset of the protocol states`() {
        assertEquals(listOf("idle", "listening", "thinking", "speaking"), CALL_STATE_CHIPS)
        assertTrue(PresentationCue.STATES.containsAll(CALL_STATE_CHIPS))
    }

    @Test
    fun `the matching chip lights and no other does`() {
        for (chip in CALL_STATE_CHIPS) {
            val active = callStateChipActive(chip, state = "thinking")
            assertEquals(chip == "thinking", active)
        }
    }

    @Test
    fun `protocol state outside the four (interrupted) lights nothing`() {
        for (chip in CALL_STATE_CHIPS) {
            assertEquals(false, callStateChipActive(chip, state = "interrupted"))
        }
    }

    @Test
    fun `null or unknown state lights nothing`() {
        for (state in listOf(null, "", "  ", "dancing")) {
            for (chip in CALL_STATE_CHIPS) {
                assertEquals(false, callStateChipActive(chip, state))
            }
        }
    }

    // ---- 底排版本 pill ----

    private fun her(id: String, renderer: String, status: String = "published") =
        HerSummary(id = id, name = "", tagline = "", renderer = renderer, status = status)

    @Test
    fun `unset pill shows the server default her id`() {
        val hers = listOf(her("simple-linche-v1", "simple"), her("simple-sudai-v1", "simple"))
        assertEquals("simple-linche-v1", callHerVersionPill(StageChoice.Unset, "linche", hers))
    }

    @Test
    fun `explicit engine choice pills the server card that can deliver it`() {
        val hers = listOf(her("simple-linche-v1", "simple"), her("live2d-linche-v2", "live2d"))
        assertEquals("live2d-linche-v2", callHerVersionPill(StageChoice.Engine(DhEngineId.LIVE2D), "linche", hers))
    }

    @Test
    fun `no server card means no pill - the caller decides the fallback`() {
        assertNull(callHerVersionPill(StageChoice.Unset, "linche", emptyList()))
        assertNull(callHerVersionPill(StageChoice.Engine(DhEngineId.LIVE2D), "linche", emptyList()))
        // 选了「原来的形象」而没有任何 simple 卡：同样回 null。
        assertNull(callHerVersionPill(StageChoice.Original, "linche", listOf(her("live2d-linche-v2", "live2d"))))
    }
}
