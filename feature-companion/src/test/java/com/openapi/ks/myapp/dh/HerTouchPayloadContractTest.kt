package com.openapi.ks.myapp.dh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 服务端 payload 的 `touch_zones`（§3.1b 定稿形状）→ 端侧触摸声明的 mapper（§3.5 最后一行）。
 *
 * 这是**新增工作而不是改名工作**：detail 的 `touch_zones` 经 [HerTouchPayload.parse] 喂给
 * [WardrobeTouchReactions] **同一套**解析+校验——payload 侧没有第二份解析器，
 * 「坏声明报错不静默」的纪律因此天然同源。fixture 即契约测试数据（服务端出字段前不依赖它）。
 *
 * 钉五条：
 * 1. 字段缺失 / 空数组 = 兼容旧服务端（空语义：未声明，退 wardrobe-spec/兜底分区）；
 * 2. 定稿形状（id/label/priority/rects/reactions/hit_area_ids）完整解析，rect 判据复用
 *    [TouchRect.inAxis]（半开 + 贴边含端点），mapper 里不重新定义；
 * 3. 校验词表与 spec 侧同一个：未知 kind / 重复区 id / 未知 slot / 发明 token 全部报错不静默；
 * 4. `hit_area_ids` 必须在包内存在（[Live2dPackFacts] 读的 `HitAreas[].Id`），缺失报错；
 *    **只认 `Id`，绝不认 `Name`**（空名/重名塌表——§3.1b）；
 * 5. 坏 payload = declaration null + 错误列表非空（调用方退兜底分区，不按坏数据乱播）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HerTouchPayloadContractTest {

    /** 与 §3.1b 逐字段对应的定稿 fixture。 */
    private val touchZonesFixture = """
        [
          {
            "id": "head", "label": "头", "priority": 0,
            "rects": [[0, 0, 1, 0.42]],
            "hit_area_ids": ["Head"],
            "reactions": [
              { "kind": "cycle", "slot": "face", "weight": 6 },
              { "kind": "variant", "slot": "face", "token": "blush", "weight": 3 }
            ]
          },
          {
            "id": "hand", "label": "手", "priority": 1,
            "rects": [[0, 0.42, 0.38, 0.57], [0.62, 0.42, 1, 0.57]],
            "reactions": [ { "kind": "cycle", "slot": "held", "weight": 1 } ]
          }
        ]
    """.trimIndent()

    /** 与 wardrobe-spec 同款的最小槽位词表（payload 的 cue 只能引用它，不发明资产）。 */
    private val slots = mapOf(
        "face" to WardrobeTouchReactions.SlotInfo(
            "face", "表情", "head",
            mapOf("blush" to WardrobeTouchReactions.TokenInfo("blush", "脸红", "active")),
        ),
        "held" to WardrobeTouchReactions.SlotInfo(
            "held", "手持", "hand", emptyMap(),
        ),
    )

    private fun parse(raw: String?, packHitAreaIds: Set<String>?) =
        HerTouchPayload.parse(raw, slots, packHitAreaIds)

    // ---- 1. 兼容旧服务端 ----

    @Test
    fun `absent field is compatible with old servers and declares nothing`() {
        assertNull("missing field = no payload declaration", parse(null, setOf("Head")))
        assertNull("blank = same as missing", parse("  ", setOf("Head")))
    }

    @Test
    fun `empty array is the declared-empty semantics, no errors`() {
        val r = parse("[]", setOf("Head"))
        assertNotNull("empty array is present-but-empty, distinguishable from missing", r)
        assertEquals(emptyList<String>(), checkNotNull(r).errors)
        assertNull(r.declaration)
    }

    // ---- 2. 定稿形状完整解析，几何判据同源 ----

    @Test
    fun `final contract shape parses into zones with hit_area_ids`() {
        val r = checkNotNull(parse(touchZonesFixture, setOf("Head")))
        assertEquals("errors: ${r.errors}", emptyList<String>(), r.errors)
        val decl = checkNotNull(r.declaration)
        assertEquals(listOf("head", "hand"), decl.zones.map { it.id })
        assertEquals(listOf(0, 1), decl.zones.map { it.priority })
        assertEquals("head 挂一条 rect", 1, decl.zones[0].rects.size)
        assertEquals("hand 一个区两条 rect（§10 判定 ④）", 2, decl.zones[1].rects.size)
        assertEquals(listOf("Head"), decl.zones[0].hitAreaIds)
        assertEquals(emptyList<String>(), decl.zones[1].hitAreaIds)
        assertEquals(2, decl.zones[0].reactions.size)
        assertEquals("blush", decl.zones[0].reactions[1].token)
    }

    @Test
    fun `parsed zones reuse the same hit semantics as the spec side`() {
        // 贴边含端点（max==1 判据在 TouchRect.inAxis，mapper 不重新定义）：
        // 把 head 区改成铺满再点右下角，必须命中。
        val r = checkNotNull(
            parse("""[{"id":"all","rects":[[0,0,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}]""", null),
        )
        assertEquals(emptyList<String>(), r.errors)
        val hit = TouchZoneRouter.hit(checkNotNull(r.declaration), 1.0f, 1.0f)
        assertEquals("all", hit?.id)
    }

    // ---- 3. 校验词表与 spec 侧同一套（没有第二份解析器） ----

    @Test
    fun `unknown kind fails loudly exactly like the wardrobe-spec parser`() {
        val r = checkNotNull(
            parse("""[{"id":"head","rects":[[0,0,1,1]],"reactions":[{"kind":"cycly","slot":"face"}]}]""", null),
        )
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.any { it.contains("未知 kind") })
    }

    @Test
    fun `duplicate zone ids fail loudly（语义 id 是仲裁的 key）`() {
        val r = checkNotNull(
            parse(
                """[
                   {"id":"head","rects":[[0,0,1,0.5]],"reactions":[{"kind":"cycle","slot":"face"}]},
                   {"id":"head","rects":[[0,0.5,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}
                 ]""".trimIndent(),
                null,
            ),
        )
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.any { it.contains("重复 id") })
    }

    @Test
    fun `cue cannot invent a token the slot does not declare`() {
        val r = checkNotNull(
            parse("""[{"id":"head","rects":[[0,0,1,1]],"reactions":[{"kind":"variant","slot":"face","token":"sparkle"}]}]""", null),
        )
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.any { it.contains("没有 token") })
    }

    // ---- 4. hit_area_ids 校验：只认 Id，缺失报错不静默 ----

    @Test
    fun `declared hit_area_ids must exist in the pack, missing errors loudly`() {
        val r = checkNotNull(parse(touchZonesFixture, setOf("Body"))) // 包里没有 "Head"
        assertNull(r.declaration)
        assertTrue(
            "errors: ${r.errors}",
            r.errors.any { it.contains("Head") && it.contains("hit_area") },
        )
    }

    @Test
    fun `hit_area validation matches Id not Name（Name 相同不算命中）`() {
        // fixture 声明 "Head"；包事实只有 Id="HA1"（Name 恰好叫 Head 也不算——只认 Id，§3.1b）。
        val r = checkNotNull(parse(touchZonesFixture, setOf("HA1")))
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.any { it.contains("Head") })
    }

    @Test
    fun `zones without hit_area_ids need no pack verification`() {
        val r = checkNotNull(
            parse("""[{"id":"head","rects":[[0,0,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}]""", null),
        )
        assertEquals(emptyList<String>(), r.errors)
        assertNotNull(r.declaration)
    }

    @Test
    fun `declaring hit_area_ids against an unreadable model3 errors instead of silently passing`() {
        val r = checkNotNull(parse(touchZonesFixture, null)) // packHitAreaIds=null = model3 读不到
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.any { it.contains("无法核验") })
    }

    @Test
    fun `malformed hit_area_ids entry errors loudly`() {
        val r = checkNotNull(
            parse("""[{"id":"head","rects":[[0,0,1,1]],"hit_area_ids":[""],"reactions":[{"kind":"cycle","slot":"face"}]}]""", setOf("x")),
        )
        assertNull(r.declaration)
        assertTrue("errors: ${r.errors}", r.errors.isNotEmpty())
    }

    // ---- 5. 与 detail JSON 的接合：HerSummary.touchZonesJson → mapper ----

    @Test
    fun `detail touch_zones json lands in HerSummary and feeds the mapper unchanged`() {
        val detail = com.openapi.ks.myapp.companion.HerDetail.from(
            org.json.JSONObject(
                """
                {
                  "id": "live2d-linche-v2", "renderer": "live2d", "status": "published",
                  "touch_zones": $touchZonesFixture
                }
                """.trimIndent(),
            ),
        )
        val summary = detail.asSummary()
        assertTrue("summary must carry the raw payload for the mapper", summary.touchZonesJson.isNotBlank())
        val r = checkNotNull(HerTouchPayload.parse(summary.touchZonesJson, slots, setOf("Head")))
        assertEquals("errors: ${r.errors}", emptyList<String>(), r.errors)
        assertEquals("head", checkNotNull(r.declaration).zones.first().id)
    }
}
