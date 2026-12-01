package com.openapi.ks.myapp.companion

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 通话页阅读带的同说话人相邻段合并（见 `mergeAdjacentCaptions` 注释）。
 *
 * 真机 2026-12-01：一句回复被服务端按文本流拆段，阅读带显示成
 * 「林澈：精神不好，那」「林澈：是」「林澈：咋」三行、前缀重复三遍。
 */
class MergeAdjacentCaptionsTest {

    private fun c(text: String, speaker: String = "林澈", streaming: Boolean = false) =
        CallCaption(text = text, speaker = speaker, streaming = streaming)

    @Test
    fun `same speaker consecutive lines merge into one`() {
        val merged = mergeAdjacentCaptions(
            listOf(c("精神不好，那"), c("是"), c("咋")),
        )
        assertEquals(listOf(c("精神不好，那是咋")), merged)
    }

    @Test
    fun `speaker change starts a new line`() {
        val merged = mergeAdjacentCaptions(
            listOf(c("好呀。"), c("你说什么？", speaker = "你"), c("没听清。")),
        )
        assertEquals(
            listOf(c("好呀。"), c("你说什么？", speaker = "你"), c("没听清。")),
            merged,
        )
    }

    @Test
    fun `blank lines are dropped, not merged`() {
        val merged = mergeAdjacentCaptions(
            listOf(c("A"), c("   "), c("B")),
        )
        assertEquals(listOf(c("AB")), merged)
    }

    @Test
    fun `streaming flag follows the newest segment`() {
        val merged = mergeAdjacentCaptions(
            listOf(c("前半句", streaming = true), c("后半句", streaming = false)),
        )
        assertEquals(1, merged.size)
        assertEquals(false, merged.single().streaming)
    }

    @Test
    fun `trailing spaces are trimmed before joining`() {
        val merged = mergeAdjacentCaptions(listOf(c("好的。 "), c("还有呢")))
        assertEquals(listOf(c("好的。还有呢")), merged)
    }
}
