package com.openapi.feature.video.screening

/**
 * 媒体地址的百分号编码（items 3「音乐列表不播放」的根因之一）。
 *
 * 服务端曲目地址是**原始中文路径**：
 * `https://mmssxs1.com/短篇有声小说/201904/娘子之情.mp3`。
 * `Uri.parse` 对这类字符串只做拆分不做编码，`DefaultHttpDataSource` 拿去建请求时
 * 路径里是非 ASCII + 空格，请求在建连前就失败——列表有 30 行、点了却一首都不播。
 *
 * 只做最小必要编码：非 ASCII、空格、以及会截断/破坏 URL 的字符；
 * 已有的 `%XX` 原样保留（避免把 `%E4……` 二次编码成 `%25E4……`）。
 * 纯函数，JVM 单测见 ScreeningMediaUrlTest。
 */
internal fun encodeMediaUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return trimmed
    val sb = StringBuilder(trimmed.length + 16)
    var i = 0
    while (i < trimmed.length) {
        val c = trimmed[i]
        // `%` 一律原样：服务端可能已经给过转义序列，再编一次就换了地址。
        if (c == '%') {
            sb.append(c)
            i++
            continue
        }
        if (c.code < 0x80 && c in SAFE_URL_CHARS) {
            sb.append(c)
            i++
            continue
        }
        val codePoint = trimmed.codePointAt(i)
        val bytes = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append('%')
            sb.append(HEX_DIGITS[v shr 4])
            sb.append(HEX_DIGITS[v and 0x0F])
        }
        i += Character.charCount(codePoint)
    }
    return sb.toString()
}

/** URL 里合法、且不会改变请求目标的 ASCII（RFC 3986 的 unreserved + 各段允许的分隔符）。 */
private const val SAFE_URL_CHARS =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789" +
        "-._~:/?#[]@!$&'()*+,;="

private const val HEX_DIGITS = "0123456789ABCDEF"
