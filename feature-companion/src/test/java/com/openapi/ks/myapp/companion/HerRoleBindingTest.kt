package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.StageChoice
import com.openapi.ks.myapp.dh.herRoleKey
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
 * her 的 **role 绑定字段**（服务端 agent-docs `14342912`：`/v1/hers` list 项与 detail 都带
 * `role: string|null`，值取 `ca_character_her`）的读入与配对（§3.1a / §3.5）。
 *
 * 三态是这一刀的全部要点，混起来就是「两个来源同字段不同值」的另一副面孔：
 * 1. **BOUND**（键在、值是角色 id）→ 权威绑定，**只用它**，哪怕 id 完全不按命名约定；
 * 2. **UNBOUND**（键在、值 null）→ **权威未绑定**：绝不回退到 `roleKeyFromHerId` 的 id 桥。
 *    否则「服务端明确说她没绑」会被 id 里恰好写着 `-linche-v1` 又救回来，绑定表就白建了；
 * 3. **MISSING**（根本没有这个键 = 旧服务端 / **104 还没部署**）→ 才允许桥兜底，
 *    线上行为与这一刀之前逐字节相同。
 *
 * 所以判据只能是 `has("role")`，不能是「值是不是空」——这是 §3.1a 写的精确口径。
 * Robolectric 跑：`org.json` 是真实实现，`has` / `JSONObject.NULL` 的语义才算数（与
 * [HerRegistryTest] / [HerDetailTest] 同款）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HerRoleBindingTest {

    // ---- 1. 解析：三态分开读 ----

    private fun summary(jsonText: String) = HerSummary.from(JSONObject(jsonText))

    private fun listJson(roleField: String) = """
        {"id":"her-opaque-77","name":"林澈","tagline":"","renderer":"live2d",
         "status":"published","pack_version":2${if (roleField.isEmpty()) "" else ",\"role\":$roleField"}}
    """.trimIndent()

    @Test
    fun `role value is read as the binding, regardless of the id shape`() {
        // id 完全不按 `<renderer>-<role>-vN>` 约定：绑定字段到手就不需要桥。
        val her = summary(listJson("\"linche\""))
        assertEquals(HerRoleBinding.BOUND, her.roleBinding)
        assertEquals("linche", her.roleId)
        assertEquals("linche", herRoleKey(her))
    }

    @Test
    fun `role null is the authoritative unbound state, not a missing field`() {
        val her = summary(listJson("null"))
        assertEquals("键在值 null = 权威未绑定（不是旧服务端）", HerRoleBinding.UNBOUND, her.roleBinding)
        assertNull(her.roleId)
    }

    @Test
    fun `role key absent is the old-server state (104 未部署)`() {
        val her = summary(listJson(""))
        assertEquals(HerRoleBinding.MISSING, her.roleBinding)
        assertNull(her.roleId)
    }

    @Test
    fun `role present but empty string is not a binding either`() {
        // 服务端不该发空串，但发了就不能当绑定，也不能因此去走桥（键在 = 服务端说过了）。
        val her = summary(listJson("\"\""))
        assertEquals(HerRoleBinding.UNBOUND, her.roleBinding)
        assertNull(her.roleId)
    }

    // ---- 2. 配对：桥只在 MISSING 时活着 ----

    @Test
    fun `bound her pairs by role even when its id cannot be reverse-parsed`() {
        val hers = listOf(summary(listJson("\"sudai\"")))
        // id "her-opaque-77" 走桥必然回 null：能配上就证明用的是绑定字段。
        assertEquals("sudai", herRoleKey(hers.first()))
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "sudai", hers))
    }

    @Test
    fun `authoritatively unbound her is never rescued by the id bridge`() {
        // id 恰好符合桥的约定（会被解成 linche），但服务端明确说 role=null。
        val json = """
            {"id":"live2d-linche-v1","name":"林澈","tagline":"","renderer":"live2d",
             "status":"published","role":null}
        """.trimIndent()
        val her = summary(json)
        assertEquals(HerRoleBinding.UNBOUND, her.roleBinding)
        assertNull("null 是权威未绑定，绝不走桥", herRoleKey(her))
        assertNull("未绑定的 her 不许驱动舞台", resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
        assertNull("也不许改写触摸声明", herTouchPayloadForRole("linche", listOf(her)))
    }

    @Test
    fun `missing role key keeps the bridge alive so behaviour is unchanged pre-deploy`() {
        // 旧服务端（104 未部署）：没有 role 键 → 桥照旧，线上行为逐字节不变。
        val her = summary("""
            {"id":"live2d-linche-v1","name":"林澈","tagline":"","renderer":"live2d","status":"published"}
        """.trimIndent())
        assertEquals(HerRoleBinding.MISSING, her.roleBinding)
        assertEquals("linche", herRoleKey(her))
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
    }

    @Test
    fun `explicit binding wins over a contradicting id`() {
        // 服务端绑定表说了算：id 里写着 sudai，绑定是 linche。按 id 走就会把她换成别人的形象。
        val her = summary("""
            {"id":"live2d-sudai-v1","renderer":"live2d","status":"published","role":"linche"}
        """.trimIndent())
        assertEquals("linche", herRoleKey(her))
        assertNull("对 sudai 而言她没有 her", resolveCallStage(StageChoice.Unset, "sudai", listOf(her)))
        assertEquals(DhEngineId.LIVE2D, resolveCallStage(StageChoice.Unset, "linche", listOf(her)))
    }

    // ---- 3. detail 同源：解析 + asSummary 带过去 ----

    @Test
    fun `detail carries the role and asSummary keeps the tri-state`() {
        val detail = HerDetail.from(
            JSONObject(
                """
                {"id":"live2d-linche-v2","renderer":"live2d","status":"published",
                 "pack_version":2,"role":"linche"}
                """.trimIndent(),
            ),
        )
        assertEquals(HerRoleBinding.BOUND, detail.roleBinding)
        assertEquals("linche", detail.roleId)
        val summary = detail.asSummary()
        assertEquals("asSummary 不许把绑定降级成 MISSING", HerRoleBinding.BOUND, summary.roleBinding)
        assertEquals("linche", summary.roleId)
    }

    @Test
    fun `detail without the role key and detail with null role stay distinguishable`() {
        val missing = HerDetail.from(JSONObject("""{"id":"x","renderer":"live2d","status":"published"}"""))
        val unbound = HerDetail.from(JSONObject("""{"id":"x","renderer":"live2d","status":"published","role":null}"""))
        assertEquals(HerRoleBinding.MISSING, missing.roleBinding)
        assertEquals(HerRoleBinding.UNBOUND, unbound.roleBinding)
        assertEquals(HerRoleBinding.MISSING, missing.asSummary().roleBinding)
        assertEquals(HerRoleBinding.UNBOUND, unbound.asSummary().roleBinding)
    }

    // ---- 4. 列表页三处消费点同一条判据（不分裂） ----

    @Test
    fun `list filtering uses the same tri-state as the stage choice`() {
        val bound = summary(listJson("\"linche\""))                 // id 反解不出来，但绑定了
        val unbound = summary(
            """{"id":"live2d-linche-v9","renderer":"live2d","status":"published","role":null}""".trimIndent(),
        )
        val bridged = summary(
            """{"id":"live2d-linche-v3","renderer":"live2d","status":"published"}""".trimIndent(),
        )
        assertEquals(listOf(bound.id, bridged.id), hersForRole(listOf(bound, unbound, bridged), "linche").map { it.id })
        assertEquals(
            "默认高亮必须落在同一判据选出的那一张",
            bound.id,
            herListSelection(StageChoice.Unset, "linche", listOf(bound, unbound, bridged)).selectedHerId,
        )
    }
}
