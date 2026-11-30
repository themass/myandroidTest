package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.StageChoice
import com.openapi.ks.myapp.dh.herTouchPayloadForRole
import com.openapi.ks.myapp.dh.resolveCallStage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * her 的 **role 绑定字段**（服务端 `ca_character_her`；`/v1/hers` list 项与 detail 都带
 * `role: string|null`，agent-docs `14342912`）的读入与配对（§3.1a / §3.5）。
 *
 * **id 桥已删**（2026-12-01，删除触发器成立：104 部署 `0fa20e6c`，生产 list 8 条 published
 * 全带非空 `role`，外部 https 自证绿）。这一刀之后端上只剩一条判据：`role` 字段本身——
 * 于是三种响应形状都收敛成同一个语义，且**没有任何从 id 反推的路径**：
 * - 键在、值是角色 id → 绑定，只用它，id 长什么样都不再看（id 是不透明串，§3.1a 钉死）；
 * - 键在、值 null（或空串）→ 权威「没绑」：不列、不驱动舞台、不改写触摸声明；
 * - 缺键（旧服务端残影）→ 同样按「没绑」处理，不抛、不猜——桥删了就不许借尸还魂。
 *
 * 所以「id 长得像 `<renderer>-<role>-vN`」在本测试里是**反向判据**：恰好符合旧约定的 id
 * 配 role=null 时必须什么都不是（钉死桥不会被人加回来），与服务端 `test_her_id_contract` 同语义。
 * Robolectric 跑：`org.json` 是真实实现，`has` / `JSONObject.NULL` 的语义才算数（与
 * [HerRegistryTest] / [HerDetailTest] 同款）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HerRoleBindingTest {

    // ---- 1. 解析：role 就是绑定，其余一律 null ----

    private fun summary(jsonText: String) = HerSummary.from(JSONObject(jsonText))

    private fun listJson(roleField: String) = """
        {"id":"her-opaque-77","name":"林澈","tagline":"","renderer":"live2d",
         "status":"published","pack_version":2${if (roleField.isEmpty()) "" else ",\"role\":$roleField"}}
    """.trimIndent()

    @Test
    fun `role value is the binding, regardless of the id shape`() {
        // id 完全不按旧命名约定：配对只看绑定字段。
        val her = summary(listJson("\"linche\""))
        assertEquals("linche", her.roleId)
    }

    @Test
    fun `role null means unbound`() {
        assertNull(summary(listJson("null")).roleId)
    }

    @Test
    fun `role key absent is tolerated and means the same as unbound (no throw, no guess)`() {
        // 旧服务端残影：缺键不抛、不猜——桥已删，没有兜底路径。
        assertNull(summary(listJson("")).roleId)
    }

    @Test
    fun `role present but empty string is not a binding`() {
        // 服务端不该发空串，发了也不能当绑定（词表闸在服务端写入口，端上只兜坏数据）。
        assertNull(summary(listJson("\"\"")).roleId)
    }

    // ---- 2. 配对：只认 role，id 形状一律不看 ----

    @Test
    fun `bound her pairs by role even when its id cannot be reverse-parsed`() {
        val hers = listOf(summary(listJson("\"sudai\"")))
        // id "her-opaque-77" 在旧桥下必然解不出：能配上就证明只用了绑定字段。
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "sudai", hers))
    }

    @Test
    fun `a bridge-shaped id with role null is never rescued (桥已删的守卫)`() {
        // id 恰好符合被删的桥约定（旧实现会解成 linche），但服务端权威 role=null。
        // 这一条钉死「桥以别的名义回来」：任何按 id 反推的实现都会让它变绿。
        val her = summary("""
            {"id":"live2d-linche-v1","name":"林澈","tagline":"","renderer":"live2d",
             "status":"published","role":null}
        """.trimIndent())
        assertNull("null 是权威未绑定", her.roleId)
        assertNull("未绑定的 her 不许驱动舞台", resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
        assertNull("也不许改写触摸声明", herTouchPayloadForRole("linche", listOf(her)))
        assertEquals("列表也不许列它", emptyList<String>(), hersForRole(listOf(her), "linche").map { it.id })
    }

    @Test
    fun `bridge-shaped id without the role key is no longer reverse-parsed`() {
        // 旧服务端残影 + id 恰好像旧播种约定：桥已删，这条必须回 null（旧实现会解成 linche）。
        val her = summary("""
            {"id":"live2d-linche-v1","renderer":"live2d","status":"published"}
        """.trimIndent())
        assertNull("缺键不猜：没有任何按 id 反推的路径了", her.roleId)
        assertNull(resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
    }

    @Test
    fun `explicit binding wins over a contradicting id`() {
        // 服务端绑定表说了算：id 里写着 sudai，绑定是 linche。按 id 走就会把她换成别人的形象。
        val her = summary("""
            {"id":"live2d-sudai-v1","renderer":"live2d","status":"published","role":"linche"}
        """.trimIndent())
        assertEquals("linche", her.roleId)
        assertNull("对 sudai 而言她没有 her", resolveCallStage(StageChoice.Unset, "sudai", listOf(her)))
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
    }

    // ---- 3. detail 同源：解析 + asSummary 带过去 ----

    @Test
    fun `detail carries the role and asSummary keeps it`() {
        val detail = HerDetail.from(
            JSONObject(
                """
                {"id":"her-opaque-9","renderer":"live2d","status":"published",
                 "pack_version":2,"role":"linche"}
                """.trimIndent(),
            ),
        )
        assertEquals("linche", detail.roleId)
        assertEquals("linche", detail.asSummary().roleId)
    }

    @Test
    fun `detail with null or absent role yields no binding anywhere`() {
        val nullRole = HerDetail.from(JSONObject("""{"id":"x","renderer":"live2d","status":"published","role":null}"""))
        val missingKey = HerDetail.from(JSONObject("""{"id":"x","renderer":"live2d","status":"published"}"""))
        assertNull(nullRole.roleId)
        assertNull(missingKey.roleId)
        assertNull(nullRole.asSummary().roleId)
        assertNull(missingKey.asSummary().roleId)
    }

    // ---- 4. 列表页三处消费点同一条判据（不分裂） ----

    @Test
    fun `list filtering uses the same field as the stage choice`() {
        val bound = summary(listJson("\"linche\""))          // id 不透明，但绑定了
        val unbound = summary(
            """{"id":"live2d-linche-v9","renderer":"live2d","status":"published","role":null}""".trimIndent(),
        )
        assertEquals(listOf(bound.id), hersForRole(listOf(bound, unbound), "linche").map { it.id })
        assertEquals(
            "默认高亮必须落在同一判据选出的那一张",
            bound.id,
            herListSelection(StageChoice.Unset, "linche", listOf(bound, unbound)).selectedHerId,
        )
    }
}
