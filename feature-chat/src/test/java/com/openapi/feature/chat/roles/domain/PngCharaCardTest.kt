package com.openapi.feature.chat.roles.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

/**
 * PNG 角色卡：SillyTavern 分发的主流格式是「头像 PNG + tEXt/iTXt 内嵌 base64 JSON」。
 * 这里用合成 PNG 覆盖两种块（不校验 CRC，解析器也不看），以及损坏/无卡的情况。
 */
class PngCharaCardTest {

    private val cardJson = """{"name":"林澈","description":"冷静","personality":"话少"}"""

    private fun png(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunks.forEach(out::write)
        return out.toByteArray()
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArray(4 + 4 + data.size + 4)
        writeInt(out, 0, data.size)
        type.toByteArray(Charsets.US_ASCII).copyInto(out, 4)
        data.copyInto(out, 8)
        // CRC 保持 0：解析器只读块类型与内容，不做校验。
        return out
    }

    private fun writeInt(target: ByteArray, at: Int, value: Int) {
        target[at] = (value ushr 24).toByte()
        target[at + 1] = (value ushr 16).toByte()
        target[at + 2] = (value ushr 8).toByte()
        target[at + 3] = value.toByte()
    }

    private fun base64(text: String): ByteArray =
        Base64.getEncoder().encodeToString(text.toByteArray()).toByteArray(Charsets.US_ASCII)

    private fun textChunk(keyword: String, payload: ByteArray): ByteArray =
        chunk("tEXt", keyword.toByteArray(Charsets.US_ASCII) + byteArrayOf(0) + payload)

    private fun itxtChunk(keyword: String, text: ByteArray, compressed: Boolean): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(keyword.toByteArray(Charsets.US_ASCII))
        body.write(0)
        body.write(if (compressed) 1 else 0)
        body.write(0)
        body.write(0) // 空语言标签
        body.write(0) // 空翻译关键字
        body.write(text)
        return chunk("iTXt", body.toByteArray())
    }

    @Test
    fun `reads base64 chara from a tEXt chunk`() {
        val bytes = png(
            chunk("IHDR", ByteArray(13)),
            textChunk("chara", base64(cardJson)),
            chunk("IEND", ByteArray(0)),
        )
        assertTrue(PngCharaCard.isPng(bytes))
        assertEquals(cardJson, PngCharaCard.extract(bytes))
    }

    @Test
    fun `ccv3 wins when both keys exist`() {
        val newer = cardJson.replace("林澈", "阿岚")
        val bytes = png(
            textChunk("chara", base64(cardJson)),
            textChunk("ccv3", base64(newer)),
        )
        assertEquals(newer, PngCharaCard.extract(bytes))
    }

    @Test
    fun `reads a compressed iTXt chunk`() {
        val deflater = Deflater()
        deflater.setInput(cardJson.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val compressed = ByteArray(1024)
        val size = deflater.deflate(compressed)
        deflater.end()
        val bytes = png(itxtChunk("chara", compressed.copyOf(size), compressed = true))
        assertEquals(cardJson, PngCharaCard.extract(bytes))
    }

    @Test
    fun `a png without a card extracts nothing`() {
        assertNull(PngCharaCard.extract(png(chunk("IHDR", ByteArray(13)))))
        assertNull(PngCharaCard.extract("plain text".toByteArray()))
    }

    @Test
    fun `importer accepts png and json bytes`() {
        val pngBytes = png(textChunk("chara", base64(cardJson)))
        val fromPng = SillyTavernCardImporter.importFile(pngBytes)
        assertEquals("林澈", (fromPng as CardImport.Success).name)

        val fromJson = SillyTavernCardImporter.importFile(cardJson.toByteArray())
        assertEquals("林澈", (fromJson as CardImport.Success).name)
    }

    @Test
    fun `a png without a card fails with a readable reason`() {
        val result = SillyTavernCardImporter.importFile(png(chunk("IHDR", ByteArray(13))))
        assertTrue(result is CardImport.Failure)
        assertTrue((result as CardImport.Failure).reason.contains("PNG"))
    }
}
