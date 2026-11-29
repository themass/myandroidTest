package com.openapi.ks.myapp.dh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 触摸声明双源的单一优先级仲裁（§3.5「改名 + 换源」行的第一纪律）。
 *
 * 两个源：服务端 payload 的 `touch_zones`（权威）与本地 wardrobe-spec 的 `touchReactions`
 * （换装期兜底）。**同一时刻只能有一个源生效**——NyaDeskPet 的 `DEFAULT_PARAM_DURATION`
 * 0-vs-3000 事故（`live2d-manager.ts:368` 对 `protocol-adapter:108`）就是「两个来源
 * 同字段不同值都生效」的下场，这条纪律防止它在这里重演。
 *
 * 纯 JVM（两个 ParseResult 直接构造，不碰 JSON——解析本身由 HerTouchPayloadContractTest /
 * WardrobeTouchReactionsTest 钉）。
 */
class TouchDeclarationSourcePolicyTest {

    private fun zone(id: String, token: String) = TouchReactionDeclaration(
        zones = listOf(
            TouchReactionZone(
                id = id, label = id, priority = 0,
                rects = listOf(TouchRect(0.0, 0.0, 1.0, 1.0)),
                reactions = listOf(TouchCue(TouchCueKind.VARIANT, slot = "face", token = token)),
            ),
        ),
    )

    private fun payloadToken(decl: TouchReactionDeclaration?): String? =
        decl?.zones?.firstOrNull()?.reactions?.firstOrNull()?.token

    @Test
    fun `payload declaration wins over a valid wardrobe-spec declaration`() {
        val r = TouchDeclarationSourcePolicy.resolve(
            payload = HerTouchPayload.ParseResult(zone("head", "payload_blush"), emptyList()),
            spec = WardrobeTouchReactions.ParseResult(zone("head", "spec_blush"), emptyList()),
        )
        assertEquals(TouchDeclarationSource.PAYLOAD, r.source)
        // 不是合并：同一个区同一个字段只有 payload 的值生效（payload 赢 = 整体换源）。
        assertEquals("payload_blush", payloadToken(r.declaration))
    }

    @Test
    fun `wardrobe-spec is the fallback when payload declares nothing`() {
        // 字段缺失（旧服务端）：调用方传 null；显式空数组解析成 (null, 无错误)——两者同语义。
        for (absent in listOf<HerTouchPayload.ParseResult?>(null, HerTouchPayload.ParseResult(null, emptyList()))) {
            val r = TouchDeclarationSourcePolicy.resolve(
                payload = absent,
                spec = WardrobeTouchReactions.ParseResult(zone("head", "spec_blush"), emptyList()),
            )
            assertEquals(TouchDeclarationSource.WARDROBE_SPEC, r.source)
            assertEquals("spec_blush", payloadToken(r.declaration))
            assertEquals(emptyList<String>(), r.errors)
        }
    }

    @Test
    fun `broken payload errors loudly and does NOT silently fall back to spec`() {
        // 「payload 有则 payload 赢」里的「有」= 有内容；坏内容≠没有。
        // 坏 payload 回落到 spec = 生效源取决于 payload 是否合法 = 两源都在决定 = 漂移温床。
        // 所以：报错（不静默）+ 声明为空（引擎退兜底分区，即「退回现状」）。
        val r = TouchDeclarationSourcePolicy.resolve(
            payload = HerTouchPayload.ParseResult(null, listOf("touch_zones[0]: 未知 kind \"cycly\"")),
            spec = WardrobeTouchReactions.ParseResult(zone("head", "spec_blush"), emptyList()),
        )
        assertEquals(TouchDeclarationSource.PAYLOAD, r.source)
        assertNull("broken payload must not yield a declaration", r.declaration)
        assertEquals(1, r.errors.size)
        assertTrue(r.errors[0].contains("未知 kind"))
    }

    @Test
    fun `broken spec without payload also errors and yields nothing`() {
        val r = TouchDeclarationSourcePolicy.resolve(
            payload = null,
            spec = WardrobeTouchReactions.ParseResult(null, listOf("zones 缺失或为空")),
        )
        assertEquals(TouchDeclarationSource.WARDROBE_SPEC, r.source)
        assertNull(r.declaration)
        assertEquals(1, r.errors.size)
    }

    @Test
    fun `both absent means no declaration and no errors`() {
        val r = TouchDeclarationSourcePolicy.resolve(
            payload = HerTouchPayload.ParseResult(null, emptyList()),
            spec = WardrobeTouchReactions.ParseResult(null, emptyList()),
        )
        assertEquals(TouchDeclarationSource.NONE, r.source)
        assertNull(r.declaration)
        assertEquals(emptyList<String>(), r.errors)
    }
}
