package com.openapi.feature.chat.roles.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SillyTavern 角色卡导入：V1/V2/V3 三种形状 + 服务端上限的裁剪。
 *
 * 契约：成功时 name/description/prompt 必须能原样通过服务端 `POST /v1/roles` 的校验
 * （1..40 / ≤280 / 1..4000），失败时 reason 是人话而不是异常信息。
 */
class SillyTavernCardImporterTest {

    private fun success(json: String): CardImport.Success =
        SillyTavernCardImporter.import(json) as? CardImport.Success
            ?: error("expected success, got ${SillyTavernCardImporter.import(json)}")

    @Test
    fun `v2 card reads fields from the data object`() {
        val json = """
            {"spec":"chara_card_v2","spec_version":"2.0","data":{
              "name":"林澈","description":"冷静的图书管理员。","personality":"克制、话少",
              "scenario":"深夜的图书馆","first_mes":"你还没走？","mes_example":"<START>","system_prompt":""}}
        """.trimIndent()
        val card = success(json)
        assertEquals("林澈", card.name)
        assertEquals("冷静的图书管理员。", card.description)
        assertTrue(card.prompt.contains("【性格】\n克制、话少"))
        assertTrue(card.prompt.contains("【场景】\n深夜的图书馆"))
        assertTrue(card.prompt.contains("【开场白】\n你还没走？"))
        assertTrue(card.warnings.isEmpty())
    }

    @Test
    fun `v3 card is read the same way`() {
        val json = """{"spec":"chara_card_v3","data":{"name":"阿岚","description":"旅人。","personality":"洒脱"}}"""
        val card = success(json)
        assertEquals("阿岚", card.name)
        assertTrue(card.prompt.contains("洒脱"))
    }

    @Test
    fun `v1 card with fields at the root is still accepted`() {
        val json = """{"name":"Old","description":"旧格式卡。","personality":"安静"}"""
        val card = success(json)
        assertEquals("Old", card.name)
        assertEquals("旧格式卡。", card.description)
    }

    @Test
    fun `description falls back to personality when empty`() {
        val json = """{"name":"阿岚","description":"","personality":"总是先笑再说话"}"""
        assertEquals("总是先笑再说话", success(json).description)
    }

    @Test
    fun `macros become the role name and the user`() {
        val json = """{"name":"阿岚","description":"{{char}} 会等 {{USER}} 先开口。"}"""
        assertTrue(success(json).description.contains("阿岚 会等 用户 先开口"))
        assertFalse(success(json).description.contains("{{"))
    }

    @Test
    fun `name over the server limit is truncated with a warning`() {
        val json = """{"name":"${"长".repeat(60)}","description":"设定"}"""
        val card = success(json)
        assertEquals(SillyTavernCardImporter.MAX_NAME, card.name.length)
        assertTrue(card.warnings.any { it.contains("名字超过") })
    }

    @Test
    fun `long description is flattened and truncated with a warning`() {
        val json = """{"name":"阿岚","description":"第一行\n\n第二行 ${"长".repeat(400)}"}"""
        val card = success(json)
        assertEquals(SillyTavernCardImporter.MAX_DESCRIPTION, card.description.length)
        assertFalse(card.description.contains("\n"))
        assertTrue(card.warnings.any { it.contains("简介超过") })
    }

    @Test
    fun `oversized prompt is cut below the server limit with a warning`() {
        val json = """{"name":"阿岚","description":"设定","personality":"${"性".repeat(5000)}"}"""
        val card = success(json)
        assertTrue(card.prompt.length <= SillyTavernCardImporter.MAX_PROMPT)
        assertTrue(card.warnings.any { it.contains("设定超过") })
        // 截断必须保留开头那句「你现在扮演」——那是角色身份本身
        assertTrue(card.prompt.startsWith("你现在扮演「阿岚」。"))
    }

    @Test
    fun `invalid json is a human readable failure`() {
        val result = SillyTavernCardImporter.import("not json")
        assertTrue(result is CardImport.Failure)
        assertTrue((result as CardImport.Failure).reason.contains("JSON"))
    }

    @Test
    fun `missing name is rejected`() {
        val result = SillyTavernCardImporter.import("""{"description":"有设定但没名字"}""")
        assertTrue(result is CardImport.Failure)
        assertTrue((result as CardImport.Failure).reason.contains("名字"))
    }

    @Test
    fun `a card with no usable content is rejected`() {
        val result = SillyTavernCardImporter.import("""{"name":"只有名字"}""")
        assertTrue(result is CardImport.Failure)
        assertTrue((result as CardImport.Failure).reason.contains("设定"))
    }
}
