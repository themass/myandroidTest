package com.openapi.feature.chat.roles.domain

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater

/**
 * 从 SillyTavern 的 PNG 角色卡里取出内嵌 JSON。
 *
 * 卡片分发的主流格式就是 PNG：图本身是头像，角色数据写在 `tEXt` 或 `iTXt` 块里，
 * keyword 是 `chara`（V2）或 `ccv3`（V3），内容是 base64 编码的 JSON。只读块，不
 * 解码图片——我们不需要像素。
 *
 * 纯 JVM（[Base64] / [Inflater]），可以在单测里用合成 PNG 覆盖两种块。
 */
object PngCharaCard {

    private val SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private const val KEY_CHARA = "chara"
    private const val KEY_CCV3 = "ccv3"

    fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= SIGNATURE.size && SIGNATURE.indices.all { bytes[it] == SIGNATURE[it] }

    /**
     * 返回内嵌的角色卡 JSON；没有、损坏、或不是 PNG 都返回 null。
     *
     * `ccv3` 优先于 `chara`：同一个文件里两份都写时，前者才是 V3 的正式字段。
     */
    fun extract(bytes: ByteArray): String? {
        if (!isPng(bytes)) return null
        var ccv3: String? = null
        var chara: String? = null
        var offset = SIGNATURE.size
        while (offset + 12 <= bytes.size) {
            val length = readInt(bytes, offset)
            // 长度字段是 32 位无符号；负值只可能来自损坏文件，直接停。
            if (length < 0) return ccv3 ?: chara
            val typeStart = offset + 4
            val dataStart = offset + 8
            val dataEnd = dataStart + length
            if (dataEnd + 4 > bytes.size) return ccv3 ?: chara
            val type = String(bytes, typeStart, 4, Charsets.US_ASCII)
            when (type) {
                "tEXt" -> textChunk(bytes, dataStart, dataEnd)?.let { (key, value) ->
                    when (key) {
                        KEY_CCV3 -> if (ccv3 == null) ccv3 = value
                        KEY_CHARA -> if (chara == null) chara = value
                    }
                }
                "iTXt" -> itxtChunk(bytes, dataStart, dataEnd)?.let { (key, value) ->
                    when (key) {
                        KEY_CCV3 -> if (ccv3 == null) ccv3 = value
                        KEY_CHARA -> if (chara == null) chara = value
                    }
                }
                "IEND" -> break
            }
            offset = dataEnd + 4
        }
        return ccv3 ?: chara
    }

    /** `keyword\0text`。 */
    private fun textChunk(bytes: ByteArray, start: Int, end: Int): Pair<String, String>? {
        val zero = indexOfZero(bytes, start, end) ?: return null
        val key = String(bytes, start, zero - start, Charsets.ISO_8859_1)
        return key to decodeText(bytes, zero + 1, end)
    }

    /**
     * `keyword\0 compressionFlag compressionMethod languageTag\0 translatedKeyword\0 text`。
     * compressionFlag = 1 时 text 是 zlib 压缩的。
     */
    private fun itxtChunk(bytes: ByteArray, start: Int, end: Int): Pair<String, String>? {
        val keyZero = indexOfZero(bytes, start, end) ?: return null
        val key = String(bytes, start, keyZero - start, Charsets.ISO_8859_1)
        var cursor = keyZero + 1
        if (cursor + 2 > end) return null
        val compressed = bytes[cursor].toInt() == 1
        cursor += 2
        val languageZero = indexOfZero(bytes, cursor, end) ?: return null
        cursor = languageZero + 1
        val translatedZero = indexOfZero(bytes, cursor, end) ?: return null
        cursor = translatedZero + 1
        val text = if (compressed) inflate(bytes, cursor, end) ?: return null
        else String(bytes, cursor, end - cursor, Charsets.UTF_8)
        return key to decodeBase64OrRaw(text)
    }

    private fun decodeText(bytes: ByteArray, start: Int, end: Int): String =
        decodeBase64OrRaw(String(bytes, start, end - start, Charsets.ISO_8859_1))

    /**
     * 规范要求 base64，但有些工具直接写 JSON。解出来不是对象就退回原文，
     * 交给导入器报「这不是角色卡」，而不是在这里静默丢掉。
     */
    private fun decodeBase64OrRaw(text: String): String {
        val decoded = runCatching {
            String(Base64.getMimeDecoder().decode(text.trim()), Charsets.UTF_8)
        }.getOrNull()
        return if (decoded != null && decoded.trimStart().startsWith("{")) decoded else text
    }

    private fun inflate(bytes: ByteArray, start: Int, end: Int): String? = runCatching {
        val inflater = Inflater()
        try {
            inflater.setInput(bytes, start, end - start)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) break
                out.write(buffer, 0, read)
            }
            String(out.toByteArray(), Charsets.UTF_8)
        } finally {
            inflater.end()
        }
    }.getOrNull()

    private fun indexOfZero(bytes: ByteArray, start: Int, end: Int): Int? {
        for (i in start until end) if (bytes[i].toInt() == 0) return i
        return null
    }

    private fun readInt(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)
}
