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
        val renderingControlUrl: String? = null,
        val renderingControlServiceType: String? = null,
        val avTransportScpdUrl: String? = null,
        val renderingControlScpdUrl: String? = null,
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

    internal fun parse(xml: String, location: String): Parsed? {
        // 防 XXE：描述文档来自局域网里的任意设备，属于不可信输入。
        // 真机教训（2026-12-02）：Android 内置解析器**不支持** disallow-doctype-decl，
        // setFeature 直接抛 ParserConfigurationException——SSDP responses=3 却一台都进不了列表
        // 就是栽在这。这里不用那个开关（JVM 上它会连合法带 DOCTYPE 的设备描述一起拒掉）：
        // 拦截放在实体层——外部实体特征关掉 + EntityResolver 一律返回空，DOCTYPE 声明
        // 即使存在也加载不到任何外部内容。
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ ->
            org.xml.sax.InputSource("".byteInputStream())
        }
        val doc = builder.parse(xml.byteInputStream(Charsets.UTF_8))
        doc.documentElement.normalize()

        val base = java.net.URL(location)

        fun text(tag: String): String? =
            doc.getElementsByTagName(tag).item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

        if (doc.getElementsByTagName("device").length == 0) return null
        val services = doc.getElementsByTagName("service")
        var controlUrl: String? = null
        var renderingControlUrl: String? = null
        var renderingControlServiceType: String? = null
        var avtScpd: String? = null
        var rcScpd: String? = null
        fun child(node: org.w3c.dom.Node, name: String): String? =
            node.childNodes.let { nodes ->
                (0 until nodes.length)
                    .map { nodes.item(it) }
                    .firstOrNull { it.nodeName == name }
                    ?.textContent?.trim()
            }
        for (i in 0 until services.length) {
            val service = services.item(i)
            val type = child(service, "serviceType") ?: continue
            val url = child(service, "controlURL")
            if (url.isNullOrEmpty()) continue
            if (type.contains("AVTransport", ignoreCase = true) && controlUrl == null) {
                controlUrl = url
                avtScpd = child(service, "SCPDURL")
            }
            if (type.contains("RenderingControl", ignoreCase = true) && renderingControlUrl == null) {
                renderingControlUrl = url
                renderingControlServiceType = type.trim()
                rcScpd = child(service, "SCPDURL")
            }
        }

        val resolvedControl = controlUrl?.let { resolve(base, it) } ?: return null

        return Parsed(
            friendlyName = text("friendlyName").orEmpty(),
            modelName = text("modelName"),
            manufacturer = text("manufacturer"),
            controlUrl = resolvedControl,
            renderingControlUrl = renderingControlUrl?.let { resolve(base, it) },
            renderingControlServiceType = renderingControlServiceType,
            avTransportScpdUrl = avtScpd?.takeIf { it.isNotBlank() }?.let { resolve(base, it) },
            renderingControlScpdUrl = rcScpd?.takeIf { it.isNotBlank() }?.let { resolve(base, it) },
        )
    }

    /**
     * controlURL 可能是相对路径（`/upnp/control/...`）也可能是绝对 URL。
     *
     * 手工拼接而不用 `java.net.URL(base, spec)`：真机海信电视的 controlURL 是
     * `_urn:schemas-upnp-org:service:AVTransport_control`——段里带冒号，`URL` 会把开头
     * 的 `_urn:` 当协议去猜（猜不通就整串丢弃或抛异常），按 RFC3986 它就是一条
     * 从根开始的路径。UPnP 设备的相对 controlURL 一律挂到根下即可。
     */
    private fun resolve(base: java.net.URL, controlUrl: String): String {
        val cu = controlUrl.trim()
        if (cu.startsWith("http://") || cu.startsWith("https://")) return cu
        val path = if (cu.startsWith("/")) cu else "/$cu"
        val port = if (base.port != -1) base.port else 80
        return "${base.protocol}://${base.host}:$port$path"
    }
}
