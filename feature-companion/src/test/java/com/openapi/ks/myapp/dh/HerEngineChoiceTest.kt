package com.openapi.ks.myapp.dh

import com.openapi.ks.myapp.companion.HerSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 客户端第二刀的纯决策（persona/her 分层架构 §4「进房」her 半）：
 * 服务端 her 摘要的 renderer 决定通话舞台用哪个引擎。
 *
 * 三条钉死的规则：
 * 1. `simple` 就是**现在的默认路径**（分层立绘 / 圆头像），所以回 null = 不换舞台，
 *    生产两行 her 都是 simple，落地后线上行为逐字节不变；
 * 2. 未知 / 空 renderer 一律回 null（回落默认，不猜）——这是「不能因为拉取失败白屏」的另一半；
 * 3. 用户在引擎菜单里手动选过（callStage 非 null）时**不被服务端覆盖**。
 *
 * 配对判据（2026-12-01 起）：服务端绑定字段 `role`（`ca_character_her`，list+detail 都带）。
 * id 桥 `roleKeyFromHerId` **已删**（删除触发器 = 104 部署 `0fa20e6c` 成立）：这里的 fixture
 * 因此显式带 `roleId`，且 id 长得像不像旧约定都不影响配对——「id 长得像但不匹配 → 按 role 走」
 * 由 `HerRoleBindingTest` 钉同一语义（服务端 `test_her_id_contract` 的端侧镜像）。
 */
class HerEngineChoiceTest {

    @Test
    fun `simple renderer keeps the current default stage`() {
        assertNull(engineIdForRenderer("simple"))
    }

    @Test
    fun `known renderers map to their registered engine`() {
        assertEquals(DhEngineId.LIVE2D, engineIdForRenderer("live2d"))
        assertEquals(DhEngineId.VRM, engineIdForRenderer("vrm"))
    }

    @Test
    fun `renderer matching is case insensitive`() {
        assertEquals(DhEngineId.LIVE2D, engineIdForRenderer("Live2D"))
    }

    @Test
    fun `unknown or missing renderer falls back to the default path`() {
        assertNull(engineIdForRenderer("hologram"))
        assertNull(engineIdForRenderer(""))
        assertNull(engineIdForRenderer(null))
    }

    private fun her(
        id: String,
        renderer: String,
        status: String = "published",
        roleId: String? = null,
    ) = HerSummary(
        id = id, name = "", tagline = "", renderer = renderer, status = status, roleId = roleId,
    )

    @Test
    fun `the role's default her picks the engine when the user chose nothing`() {
        val hers = listOf(
            her("her-pack-11", "simple", roleId = "linche"),
            her("her-pack-12", "live2d", roleId = "sudai"),
        )
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, roleId = "sudai", hers = hers))
    }

    @Test
    fun `a simple her leaves the stage as it is`() {
        val hers = listOf(her("her-pack-11", "simple", roleId = "linche"))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = "linche", hers = hers))
    }

    @Test
    fun `a role with no her falls back to the current default`() {
        val hers = listOf(her("her-pack-11", "simple", roleId = "linche"))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = "someone-else", hers = hers))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = null, hers = hers))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = "linche", hers = emptyList()))
    }

    @Test
    fun `an unbound her drives nothing whoever its id looks like`() {
        // 桥已删的守卫：id 恰好是旧播种约定的样子，但 role=null（权威未绑定）→ 不驱动舞台。
        val hers = listOf(her("live2d-sudai-v1", "live2d", roleId = null))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = "sudai", hers = hers))
    }

    @Test
    fun `the user's explicit engine choice is never overridden by the server`() {
        val hers = listOf(her("her-pack-13", "live2d", roleId = "linche"))
        assertEquals(DhEngineId.VRM, resolveCallStage(StageChoice.Engine(DhEngineId.VRM), roleId = "linche", hers = hers))
    }

    @Test
    fun `an explicit choice of the original image is never overridden either`() {
        // 用户显式点过「原来的形象」：将来服务端给 linche 挂 live2d her，也不许换她的脸。
        val hers = listOf(her("her-pack-13", "live2d", roleId = "linche"))
        assertNull(resolveCallStage(StageChoice.Original, roleId = "linche", hers = hers))
    }

    @Test
    fun `only published her packs drive the stage`() {
        val hers = listOf(her("her-pack-13", "live2d", status = "draft", roleId = "linche"))
        assertNull(resolveCallStage(StageChoice.Unset, roleId = "linche", hers = hers))
    }
}
