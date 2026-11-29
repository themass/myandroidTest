package com.openapi.ks.myapp.dh

import com.openapi.ks.myapp.companion.HerSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 触摸 payload 的**选取**（哪个 her 的声明喂给舞台）——复用 [resolveCallStage] 的同一条
 * 配对判据，不新起一份、更不扩展 `roleKeyFromHerId`（§3.1a 钉死：它是过渡实现，不得再推
 * renderer / version / asset / 别的东西）。
 *
 * 这里钉的是「选取」而不是「解析」：解析与校验在贴包一侧（[HerTouchPayload]）。
 */
class HerTouchPayloadSelectionTest {

    private fun her(
        id: String,
        renderer: String,
        status: String = "published",
        touchZonesJson: String = "",
    ) = HerSummary(
        id = id, name = id, tagline = "", renderer = renderer, status = status,
        touchZonesJson = touchZonesJson,
    )

    private val zones = """[{"id":"head","rects":[[0,0,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}]"""

    @Test
    fun `published her for the role supplies its touch zones`() {
        val hers = listOf(her("live2d-linche-v2", "live2d", touchZonesJson = zones))
        assertEquals(zones, herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `unpublished her supplies nothing (published 闸与引擎选择同一判据)`() {
        val hers = listOf(her("live2d-linche-v2", "live2d", status = "draft", touchZonesJson = zones))
        assertNull(herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `old server without the field yields null = local wardrobe-spec keeps ruling`() {
        val hers = listOf(her("live2d-linche-v2", "live2d"))
        assertNull(herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `no role, no her, or blank json all yield null, never a guess`() {
        assertNull(herTouchPayloadForRole(null, listOf(her("live2d-linche-v2", "live2d", touchZonesJson = zones))))
        assertNull(herTouchPayloadForRole("nobody", listOf(her("live2d-linche-v2", "live2d", touchZonesJson = zones))))
        assertNull(herTouchPayloadForRole("linche", listOf(her("live2d-linche-v2", "live2d", touchZonesJson = "   "))))
    }

    @Test
    fun `engine choice and touch payload always resolve from the same her (no split-brain)`() {
        // 服务端 `ca_character_her` 每角色只有一个默认 her；过渡期端上按命名约定取
        // **第一个**已发布的匹配项。两边必须取同一个：画面用 A 的引擎、触摸用 B 的声明
        // 就是「两个来源同字段不同值」的另一副面孔。
        val hers = listOf(
            her("live2d-linche-v2", "live2d", touchZonesJson = zones),
            her("live2d-linche-v3", "live2d", touchZonesJson = """[{"id":"other"}]"""),
        )
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "linche", hers))
        assertEquals("声明必须来自同一个 her（第一个匹配的）", zones, herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `when the matched her is simple, engine is the default path AND no payload override`() {
        // 生产现状（两行 her 都是 simple）：引擎回 null = 原分层立绘，触摸声明也必须 null =
        // 本地 wardrobe-spec。绝不能出现「引擎是默认路径、触摸却被某个 her 改写」。
        val hers = listOf(
            her("simple-linche-v1", "simple"),
            her("live2d-linche-v2", "live2d", touchZonesJson = zones),
        )
        assertNull(resolveCallStage(StageChoice.Unset, "linche", hers))
        assertNull(herTouchPayloadForRole("linche", hers))
    }
}
