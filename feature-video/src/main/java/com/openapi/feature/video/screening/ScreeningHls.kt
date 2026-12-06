package com.openapi.feature.video.screening

import java.net.URI

/**
 * HLS（m3u8）→ 本地文件的下载支持（items 10/13「下载按钮」「下载速度」）。
 *
 * 电影频道的片源实测全是 m3u8（`/video/channel/items.json` 的 actionUrl：
 * ddys 站 `…/index.m3u8`、第三方 CDN `/xxx/hls/index.m3u8`），系统 DownloadManager
 * 只会把播放列表文件本身存下来，所以必须自己解析：主列表选码率 → 分段列表 →
 * 逐段下载 → 拼成一个文件。这里是**不含网络的纯解析层**，JVM 单测钉住。
 */

/** 主列表里的一个码率变体。 */
internal data class HlsVariant(val bandwidth: Long, val url: String)

/** 分段列表里的一段。 */
internal data class HlsSegment(
    val url: String,
    val durationSec: Double,
    /** 该段使用的密钥；`null` = 不加密（实测多数源是 `METHOD=NONE`）。 */
    val key: HlsKey?,
    /** 段在播放列表里的序号——AES-128 没有显式 IV 时，IV 就是它的 16 字节大端。 */
    val sequence: Long,
)

internal data class HlsKey(val method: String, val uri: String?, val ivHex: String?)

internal data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    /** fMP4 的初始化段（`#EXT-X-MAP`）；TS 源为 null。 */
    val initSegment: String?,
) {
    val totalDurationSec: Double get() = segments.sumOf { it.durationSec }
    val encrypted: Boolean get() = segments.any { it.key != null }
    /** fMP4 拼出来是 mp4，TS 拼出来是 ts——决定落盘扩展名与 MIME。 */
    val isFragmentedMp4: Boolean get() = initSegment != null
}

/** 地址（去掉 query）以 .m3u8 结尾即按 HLS 处理。 */
internal fun hlsIsPlaylist(url: String): Boolean =
    url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true)

/**
 * 按播放列表的规则解析相对地址：绝对地址原样、`//host` 补协议、`/path` 补 origin、
 * 其余相对当前目录。用 [URI.resolve]（RFC 3986），失败时退回字符串拼装。
 */
internal fun hlsResolveUri(baseUrl: String, ref: String): String {
    val r = ref.trim()
    if (r.isEmpty()) return baseUrl
    if (r.startsWith("http://", true) || r.startsWith("https://", true)) return r
    return runCatching { URI(baseUrl).resolve(r).toString() }
        .getOrElse {
            when {
                r.startsWith("//") -> baseUrl.substringBefore("//") + r
                r.startsWith("/") -> {
                    val origin = Regex("^(https?://[^/]+)").find(baseUrl)?.value ?: baseUrl.substringBeforeLast('/', "")
                    origin + r
                }
                else -> baseUrl.substringBeforeLast('/') + "/" + r
            }
        }
}

/**
 * 解析 `#EXT-X-STREAM-INF:…` 的主列表。
 * 没有变体（直接就是媒体列表）返回空。
 */
internal fun parseHlsMaster(text: String, baseUrl: String): List<HlsVariant> {
    val out = mutableListOf<HlsVariant>()
    var bandwidth = 0L
    // 只有紧跟 EXT-X-STREAM-INF 的地址行才是变体；媒体列表的分段地址不能被误当成变体。
    var expectVariantUri = false
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        when {
            line.startsWith("#EXT-X-STREAM-INF:") -> {
                bandwidth = BANDWIDTH.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                expectVariantUri = true
            }
            line.startsWith("#") -> Unit
            else -> {
                if (expectVariantUri) out += HlsVariant(bandwidth, hlsResolveUri(baseUrl, line))
                bandwidth = 0L
                expectVariantUri = false
            }
        }
    }
    return out
}

/** 解析媒体列表（TS 或 fMP4 都走这里）。 */
internal fun parseHlsMedia(text: String, baseUrl: String): HlsMediaPlaylist {
    var pendingDuration = 0.0
    var key: HlsKey? = null
    var init: String? = null
    var firstSequence = 0L
    val segments = mutableListOf<HlsSegment>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        when {
            line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                firstSequence = line.substringAfter(':').toLongOrNull() ?: 0L
            line.startsWith("#EXT-X-KEY:") -> {
                val attrs = parseHlsAttrs(line.substringAfter(':'))
                val method = attrs["METHOD"] ?: "NONE"
                key = if (method.equals("NONE", ignoreCase = true)) {
                    null
                } else {
                    HlsKey(method, attrs["URI"]?.let { hlsResolveUri(baseUrl, it) }, attrs["IV"])
                }
            }
            line.startsWith("#EXT-X-MAP:") -> {
                val attrs = parseHlsAttrs(line.substringAfter(':'))
                init = attrs["URI"]?.let { hlsResolveUri(baseUrl, it) }
            }
            line.startsWith("#EXTINF:") ->
                pendingDuration = line.substringAfter(':').substringBefore(',').toDoubleOrNull() ?: 0.0
            line.startsWith("#") -> Unit
            else -> {
                segments += HlsSegment(
                    url = hlsResolveUri(baseUrl, line),
                    durationSec = pendingDuration,
                    key = key,
                    sequence = firstSequence + segments.size,
                )
                pendingDuration = 0.0
            }
        }
    }
    return HlsMediaPlaylist(segments, init)
}

/**
 * 解析 `KEY=value,KEY="quoted,with,commas"` 形式的属性表：逗号只在引号外分隔。
 */
internal fun parseHlsAttrs(input: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    val parts = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    for (c in input) {
        when {
            c == '"' -> { inQuotes = !inQuotes; sb.append(c) }
            c == ',' && !inQuotes -> { parts += sb.toString(); sb.clear() }
            else -> sb.append(c)
        }
    }
    if (sb.isNotBlank()) parts += sb.toString()
    for (part in parts) {
        val eq = part.indexOf('=')
        if (eq <= 0) continue
        val name = part.substring(0, eq).trim().uppercase()
        val value = part.substring(eq + 1).trim().trim('"')
        out[name] = value
    }
    return out
}

/**
 * AES-128 分段解密的 IV：播放列表显式给了 IV 就用它（`0x…` 十六进制），
 * 否则用分段序号的 16 字节大端（RFC 8216 §5.2）。
 */
internal fun hlsAesIv(ivHex: String?, sequence: Long): ByteArray {
    val explicit = ivHex?.trim()?.removePrefix("0x")?.removePrefix("0X")
    if (!explicit.isNullOrEmpty() && explicit.length % 2 == 0) {
        val bytes = ByteArray(explicit.length / 2)
        var i = 0
        while (i < explicit.length && i / 2 < bytes.size) {
            val hi = Character.digit(explicit[i], 16)
            val lo = Character.digit(explicit[i + 1], 16)
            if (hi < 0 || lo < 0) break
            bytes[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        if (i == explicit.length) return bytes
    }
    val iv = ByteArray(16)
    var value = sequence
    var index = 15
    while (index >= 0) {
        iv[index] = (value and 0xFF).toByte()
        value = value shr 8
        index--
    }
    return iv
}

private val BANDWIDTH = Regex("BANDWIDTH=(\\d+)")
