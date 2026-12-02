package com.openapi.cast.ssdp

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * SSDP 发现（UPnP 设备发现的传输层）。
 *
 * 协议很小，没必要为它引一个通用 UPnP 栈：向 239.255.255.250:1900 发一条
 * `M-SEARCH`，把一段时间内收到的 `HTTP/1.1 200 OK` 响应收集起来即可。
 *
 * 三条 ST 都要发：`MediaRenderer:1` 是标准的媒体渲染器类型，但不少电视只响应
 * `ssdp:all`；少数只认 `AVTransport:1`。漏掉任一都会出现"某些电视搜不到"。
 *
 * ## 组播锁（真机 2026-12-02「投屏找不到电视」的第一根因）
 *
 * Android 在 Wi-Fi 上默认**丢弃组播接收**：不加 `MulticastLock`，M-SEARCH 发得出去
 * （发送不受限），电视的回包永远进不来——表现就是「同网电视在线、爱奇艺能搜到、
 * 我们搜不到」。锁必须在整个监听窗口里持有，拿到结果才释放；`CHANGE_WIFI_MULTICAST_STATE`
 * 权限声明在本模块清单里（随 AAR 合并进应用）。
 */
object SsdpClient {

    private const val TAG = "SsdpClient"
    private const val SSDP_ADDR = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private const val MX_SECONDS = 3

    private val searchTargets = listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:service:AVTransport:1",
        "ssdp:all",
    )

    /**
     * 搜索局域网内的设备。
     *
     * @param context 用于拿 [WifiManager] 组播锁（见类注释）。
     * @param timeoutMs 总共监听多久；至少要有 MX_SECONDS 秒，否则设备还没来得及响应就收工了
     * @return location → 响应头（含 `ST`/`USN`），由上层再 GET 描述文档拿控制地址
     */
    suspend fun search(context: Context, timeoutMs: Int = 4000, onLocation: (String) -> Unit = {}): Map<String, Map<String, String>> =
        withContext(Dispatchers.IO) {
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            // 注意是 createMulticastLock（WifiManager 没有 multicastLock 属性）。
            val lock: WifiManager.MulticastLock? = wifi?.createMulticastLock("ssdp")
            val found = ConcurrentHashMap<String, Map<String, String>>()
            try {
                lock?.acquire()
            } catch (e: Exception) {
                Log.w(TAG, "组播锁申请失败（没有 CHANGE_WIFI_MULTICAST_STATE？）", e)
            }
            try {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 300

                    val group = InetAddress.getByName(SSDP_ADDR)
                    // 每个 ST 一条独立请求：以前三条发的是同一条 buildSearchRequest()，
                    // 等于只有 MediaRenderer:1 真的发出去过，ssdp:all 那两路从未生效。
                    searchTargets.forEach { st ->
                        val payload = buildSearchRequest(st).toByteArray(Charsets.UTF_8)
                        runCatching {
                            socket.send(
                                DatagramPacket(payload, payload.size, InetSocketAddress(group, SSDP_PORT)),
                            )
                        }.onFailure { Log.w(TAG, "M-SEARCH($st) 发送失败", it) }
                    }

                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buffer = ByteArray(4096)
                    while (System.currentTimeMillis() < deadline) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                        } catch (e: SocketTimeoutException) {
                            continue
                        } catch (e: Exception) {
                            Log.w(TAG, "接收失败", e)
                            break
                        }
                        val response = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val headers = parseHeaders(response)
                        val location = headers["location"] ?: continue
                        if (found.putIfAbsent(location, headers) == null) onLocation(location)
                    }
                }
            } finally {
                runCatching { lock?.release() }
            }
            Log.i(TAG, "SSDP 搜索完成 responses=${found.size}")
            found
        }

    /** 一个 ST 一条请求（[searchTargets] 逐个传入）。 */
    internal fun buildSearchRequest(searchTarget: String): String = buildString {
        append("M-SEARCH * HTTP/1.1\r\n")
        append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
        append("MAN: \"ssdp:discover\"\r\n")
        append("MX: $MX_SECONDS\r\n")
        append("ST: $searchTarget\r\n")
        append("\r\n")
    }

    /** 解析响应头，键统一小写（不同设备的头大小写不一致）。 */
    fun parseHeaders(response: String): Map<String, String> =
        response.lineSequence()
            .drop(1) // 状态行
            .filter { it.contains(':') }
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                if (key.isEmpty()) null else key to value
            }
            .toMap()
}
