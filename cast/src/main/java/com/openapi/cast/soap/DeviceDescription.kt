package com.openapi.cast.soap

import android.util.Log
import com.openapi.cast.http.LanHttp
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 设备描述文档解析。
 *
 * SSDP 只告诉我们"设备在这个 URL 有描述"，真正的控制地址藏在描述文档的
 * `<serviceList>` 里：要找 `AVTransport` 服务，取它的 `<controlURL>`。
 * 这一步不能省——不同品牌的 controlURL 路径完全不一样，没有任何规律可循。
 *
 * 走 [LanHttp] 而不是 OkHttp：设备描述永远是 `http://局域网IP`，会被全局禁明文的
 * 网络安全配置直接拒掉（见 [LanHttp] 注释）。
 */
object DeviceDescription {

    private const val TAG = "DeviceDescription"

    data class Parsed(
        val friendlyName: String,
        val modelName: String?,
        val manufacturer: String?,
        val controlUrl: String,
    )

    /**
     * @param location SSDP 响应里的 LOCATION 头
     * @param baseUrl 取 LOCATION 的 scheme+host+port，用于把相对 controlURL 拼成绝对地址
     */
    fun fetch(location: String): Parsed? {
        val resp = LanHttp.get(location)
        if (resp == null || resp.status !in 200..299) {
            Log.w(TAG, "取描述失败 $location status=${resp?.status}")
            return null
        }
        val xml = resp.body

        return runCatching { parse(xml, location) }
            .onFailure { Log.w(TAG, "解析描述失败 $location", it) }
            .getOrNull()
    }

    private fun parse(xml: String, location: String): Parsed? {
        // 关掉外部实体解析：描述文档来自局域网里的任意设备，属于不可信输入
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val doc = factory.newDocumentBuilder()
            .parse(xml.byteInputStream(Charsets.UTF_8))
        doc.documentElement.normalize()

        val base = java.net.URL(location)

        fun text(tag: String): String? =
            doc.getElementsByTagName(tag).item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

        if (doc.getElementsByTagName("device").length == 0) return null
        val services = doc.getElementsByTagName("service")
        var controlUrl: String? = null
        for (i in 0 until services.length) {
            val service = services.item(i)
            val type = service.childNodes.let { nodes ->
                (0 until nodes.length)
                    .map { nodes.item(it) }
                    .firstOrNull { it.nodeName == "serviceType" }
                    ?.textContent
            } ?: continue
            if (!type.contains("AVTransport", ignoreCase = true)) continue
            controlUrl = service.childNodes.let { nodes ->
                (0 until nodes.length)
                    .map { nodes.item(it) }
                    .firstOrNull { it.nodeName == "controlURL" }
                    ?.textContent
                    ?.trim()
            }
            if (!controlUrl.isNullOrEmpty()) break
        }

        val resolvedControl = controlUrl?.let { resolve(base, it) } ?: return null

        return Parsed(
            friendlyName = text("friendlyName").orEmpty(),
            modelName = text("modelName"),
            manufacturer = text("manufacturer"),
            controlUrl = resolvedControl,
        )
    }

    /** controlURL 可能是相对路径（`/upnp/control/...`）也可能是绝对 URL。 */
    private fun resolve(base: java.net.URL, controlUrl: String): String = runCatching {
        java.net.URL(base, controlUrl).toString()
    }.getOrDefault(controlUrl)
}
