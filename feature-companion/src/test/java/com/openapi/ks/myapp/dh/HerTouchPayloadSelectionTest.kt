package com.openapi.ks.myapp.dh

import com.openapi.ks.myapp.companion.HerSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 触摸 payload 的**选取**（哪个 her 的声明喂给舞台）——复用 [resolveCallStage] 的同一条
 * 配对判据（服务端绑定字段 `role`），不新起一份。id 桥 `roleKeyFromHerId` **已删**
 * （§3.1a：它是过渡实现，104 部署 `0fa20e6c` 后删除触发器成立，2026-12-01）。
 *
 * 这里钉的是「选取」而不是「解析」：解析与校验在贴包一侧（[HerTouchPayload]）。
 */
class HerTouchPayloadSelectionTest {

    private fun her(
        id: String,
        renderer: String,
        status: String = "published",
        touchZonesJson: String = "",
        roleId: String? = null,
    ) = HerSummary(
        id = id, name = id, tagline = "", renderer = renderer, status = status,
        touchZonesJson = touchZonesJson, roleId = roleId,
    )

    private val zones = """[{"id":"head","rects":[[0,0,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}]"""

    @Test
    fun `published her for the role supplies its touch zones`() {
        val hers = listOf(her("her-pack-14", "live2d", touchZonesJson = zones, roleId = "linche"))
        assertEquals(zones, herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `unpublished her supplies nothing (published 闸与引擎选择同一判据)`() {
        val hers = listOf(her("her-pack-14", "live2d", status = "draft", touchZonesJson = zones, roleId = "linche"))
        assertNull(herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `a her without touch zones yields null = local wardrobe-spec keeps ruling`() {
        val hers = listOf(her("her-pack-14", "live2d", roleId = "linche"))
        assertNull(herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `no role, no her, or blank json all yield null, never a guess`() {
        assertNull(herTouchPayloadForRole(null, listOf(her("her-pack-14", "live2d", touchZonesJson = zones, roleId = "linche"))))
        assertNull(herTouchPayloadForRole("nobody", listOf(her("her-pack-14", "live2d", touchZonesJson = zones, roleId = "linche"))))
        assertNull(herTouchPayloadForRole("linche", listOf(her("her-pack-14", "live2d", touchZonesJson = "   ", roleId = "linche"))))
    }

    @Test
    fun `an unbound her never feeds the stage, whatever its id looks like`() {
        // 桥已删的守卫：id 恰好像旧播种约定，但 role=null（权威未绑定）→ 声明不许喂进来。
        val hers = listOf(her("live2d-linche-v2", "live2d", touchZonesJson = zones, roleId = null))
        assertNull(herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `engine choice and touch payload always resolve from the same her (no split-brain)`() {
        // 服务端 `ca_character_her` 每角色只有一个默认 her；端上取**第一个**已发布的绑定项。
        // 两边必须取同一个：画面用 A 的引擎、触摸用 B 的声明
        // 就是「两个来源同字段不同值」的另一副面孔。
        val hers = listOf(
            her("her-pack-14", "live2d", touchZonesJson = zones, roleId = "linche"),
            her("her-pack-17", "live2d", touchZonesJson = """[{"id":"other"}]""", roleId = "linche"),
        )
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "linche", hers))
        assertEquals("声明必须来自同一个 her（第一个匹配的）", zones, herTouchPayloadForRole("linche", hers))
    }

    @Test
    fun `when the matched her is simple, engine is the default path AND no payload override`() {
        // 生产现状（两行 her 都是 simple）：引擎回 null = 原分层立绘，触摸声明也必须 null =
        // 本地 wardrobe-spec。绝不能出现「引擎是默认路径、触摸却被某个 her 改写」。
        val hers = listOf(
            her("her-pack-11", "simple", roleId = "linche"),
            her("her-pack-14", "live2d", touchZonesJson = zones, roleId = "linche"),
        )
        assertNull(resolveCallStage(StageChoice.Unset, "linche", hers))
        assertNull(herTouchPayloadForRole("linche", hers))
    }
}
