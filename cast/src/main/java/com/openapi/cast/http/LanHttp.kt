package com.openapi.cast.http

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 局域网里的一次性明文 HTTP（GET 设备描述 / POST SOAP 控制）。
 *
 * **为什么不用 OkHttp**：应用的网络安全配置全局禁明文（Google Play 要求），而 NSC
 * 不支持按 IP 放行——DLNA 设备只有 `http://192.168.x.x:port` 这种地址，OkHttp 会直接抛
 * `Cleartext HTTP traffic to 192.168.x.x not permitted`（2026-12-02 真机投屏失败的
 * 第二个根因，第一个见 [com.openapi.cast.ssdp.SsdpClient] 的组播锁注释）。
 * 与其为局域网把整个应用的明文开关打开，不如在这里用裸 Socket 手写最小 HTTP/1.1：
 * 协议只有两型请求，一次一问一答。
 *
 * **读法**：UPnP 设备发完响应常常**不关连接**，所以不能 `readBytes()` 一路读到 EOF
 * （会一直等到超时、把已经成功的响应丢掉）。这里按 `Content-Length` 读满即返回，
 * 拿不到长度时才退回「读到 chunked 结束或连接关闭」。
 *
 * 只走 http：DLNA 设备描述与 AVTransport 控制从来不上 https（UPnP 规范如此），
 * 遇到 https 地址直接拒绝而不是悄悄明文。
 */
internal object LanHttp {

    private const val TAG = "LanHttp"

    data class Response(val status: Int, val body: String)

    fun get(url: String, timeoutMs: Int = 3000): Response? = runCatching {
        request(url, "GET", null, null, timeoutMs)
    }.onFailure { Log.w(TAG, "GET $url 失败", it) }.getOrNull()

    /** SOAP 控制：POST xml + SOAPACTION 头。 */
    fun postXml(url: String, xml: String, soapAction: String, timeoutMs: Int = 5000): Response? = runCatching {
        request(url, "POST", xml, soapAction, timeoutMs)
    }.onFailure { Log.w(TAG, "POST $url 失败", it) }.getOrNull()

    private fun request(
        rawUrl: String,
        method: String,
        body: String?,
        soapAction: String?,
        timeoutMs: Int,
    ): Response? {
        val u = java.net.URL(rawUrl)
        if (u.protocol.lowercase() != "http") return null
        val port = if (u.port != -1) u.port else 80

        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(u.host, port), timeoutMs)
            socket.soTimeout = timeoutMs

            val bodyBytes = body?.toByteArray(Charsets.UTF_8)
            val head = buildString {
                append("$method ${u.file.ifEmpty { "/" }} HTTP/1.1\r\n")
                append("Host: ${u.host}:$port\r\n")
                append("Connection: close\r\n")
                if (bodyBytes != null) {
                    append("Content-Type: text/xml; charset=\"utf-8\"\r\n")
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                if (soapAction != null) append("SOAPACTION: \"$soapAction\"\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply {
                write(head.toByteArray(Charsets.US_ASCII))
                bodyBytes?.let { write(it) }
                flush()
            }

            val input = socket.getInputStream()
            val headerText = readHead(input) ?: return null
            val statusLineEnd = headerText.indexOf("\r\n")
            val headerEnd = headerText.indexOf("\r\n\r\n")
            if (statusLineEnd < 0 || headerEnd < 0) return null
            val status = headerText.substring(0, statusLineEnd)
                .split(" ").getOrNull(1)?.toIntOrNull() ?: return null
            val headers = headerText.substring(0, headerEnd).lowercase()

            val bodyBytes2 = when {
                Regex("transfer-encoding:\\s*chunked").containsMatchIn(headers) -> readChunked(input)
                else -> {
                    val declared = Regex("content-length:\\s*(\\d+)")
                        .find(headers)?.groupValues?.get(1)?.toIntOrNull()
                    if (declared != null) readExactly(input, declared)
                    else readUntilEof(input)
                }
            }
            // 显式 return：块体函数末尾是 try/finally 时，Kotlin 不会隐式返回 try 的值。
            return Response(status, String(bodyBytes2, Charsets.UTF_8))
        } finally {
            runCatching { socket.close() }
        }
    }

    /**
     * 读到头部空行（含）为止；连接先断或超时返回 null。
     *
     * 状态机匹配 `\r\n\r\n` 四字节序列（老写法「连续两个 \n」永远数不到 2：
     * 中间的 \r 会把计数清零，头部检测失效、白等到超时）。
     */
    private fun readHead(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        val one = ByteArray(1)
        var state = 0 // 已匹配 "\r\n\r\n" 的前缀长度
        while (true) {
            val read = try {
                input.read(one)
            } catch (e: Exception) {
                return null // 含 soTimeout：头部没读全就当失败
            }
            if (read <= 0) return null
            val b = one[0]
            state = when {
                b == '\r'.code.toByte() -> if (state == 1 || state == 3) 1 else if (state == 2) 3 else 1
                b == '\n'.code.toByte() && state == 1 -> 2
                b == '\n'.code.toByte() && state == 3 -> 4
                else -> 0
            }
            out.write(b.toInt())
            if (state >= 4) return String(out.toByteArray(), Charsets.ISO_8859_1)
            if (out.size() > 64 * 1024) return null // 头部超限视为坏设备
        }
    }

    private fun readExactly(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var off = 0
        while (off < count) {
            val n = try {
                input.read(buf, off, count - off)
            } catch (e: Exception) {
                break
            }
            if (n <= 0) break
            off += n
        }
        return if (off == count) buf else buf.copyOf(off)
    }

    /** chunked：十六进制长度行 + 数据 + CRLF，长度 0 结束。 */
    private fun readChunked(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val line = readLineAscii(input) ?: break
            val size = line.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) break
            out.write(readExactly(input, size))
            readLineAscii(input) // 吃掉块尾 CRLF
        }
        return out.toByteArray()
    }

    private fun readLineAscii(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val n = try {
                input.read()
            } catch (e: Exception) {
                return null
            }
            if (n < 0) return if (sb.isEmpty()) null else sb.toString()
            val c = n.toChar()
            if (c == '\n') return sb.toString().trimEnd('\r')
            sb.append(c)
            if (sb.length > 4096) return sb.toString()
        }
    }

    private fun readUntilEof(input: InputStream): ByteArray = try {
        input.readBytes()
    } catch (e: Exception) {
        ByteArray(0)
    }
}
