package com.openapi.cast.soap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 设备描述解析——2026-12-02 真机投屏「SSDP responses=3 但设备列表是空」的两个根因：
 * ①解析器 setFeature(disallow-doctype-decl) 在 Android 上直接抛
 *   ParserConfigurationException，每份描述在碰设备之前就失败；
 * ②海信 controlURL 是 `_urn:...:control`，段里带冒号，java.net.URL 按协议猜它，
 *   拼出来的控制地址是错的。
 * 夹具取自家里海信电视 `http://192.168.0.107:49152/description.xml`（2026-12-02 抓取）。
 */
class DeviceDescriptionTest {

    private val hisenseLocation = "http://192.168.0.107:49152/description.xml"

    private val hisenseXml = """
        <?xml version="1.0"?>
        <root xmlns="urn:schemas-upnp-org:device-1-0">
        <specVersion><major>1</major><minor>0</minor></specVersion>
        <device>
        <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
        <friendlyName>VIDAA-00</friendlyName>
        <manufacturer>LEBO</manufacturer>
        <modelName>HappyCast</modelName>
        <UDN>uuid:F7CA5454-3F48-4390-8009-e017c3cb0c1e</UDN>
        <serviceList>
        <service>
        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
        <controlURL>_urn:schemas-upnp-org:service:AVTransport_control</controlURL>
        </service>
        <service>
        <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
        <controlURL>_urn:schemas-upnp-org:service:RenderingControl_control</controlURL>
        </service>
        </serviceList>
        </device>
        </root>
    """.trimIndent()

    @Test
    fun `hisense description yields AVTransport control url`() {
        val p = DeviceDescription.parse(hisenseXml, hisenseLocation)
        assertNotNull(p)
        assertEquals("http://192.168.0.107:49152/_urn:schemas-upnp-org:service:RenderingControl_control", p!!.renderingControlUrl)
        assertEquals("urn:schemas-upnp-org:service:RenderingControl:1", p.renderingControlServiceType)
        assertEquals("VIDAA-00", p.friendlyName)
        // 带冒号的相对 controlURL 必须挂到根下，而不是被当成协议吃掉。
        assertEquals(
            "http://192.168.0.107:49152/_urn:schemas-upnp-org:service:AVTransport_control",
            p.controlUrl,
        )
    }

    @Test
    fun `description with doctype still parses on this parser`() {
        // Android 不支持 disallow-doctype-decl 开关；带 DOCTYPE 的机型（不少国产盒子有）
        // 必须能解析，外部内容由 EntityResolver 兜底为空。
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE root SYSTEM "http://evil.example.com/never-fetched.dtd">
            <root><device><friendlyName>Box</friendlyName>
            <serviceList><service>
            <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
            <controlURL>/upnp/control/avt</controlURL>
            </service></serviceList></device></root>
        """.trimIndent()
        val p = DeviceDescription.parse(xml, "http://192.168.0.9:1234/desc.xml")
        assertNotNull("带 DOCTYPE 的描述不能整份拒掉", p)
        assertEquals("http://192.168.0.9:1234/upnp/control/avt", p!!.controlUrl)
    }

    @Test
    fun `external entity is never loaded`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE root [<!ENTITY xxe SYSTEM "file:///dev/urandom">]>
            <root><device><friendlyName>&xxe;evil</friendlyName>
            <serviceList><service>
            <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
            <controlURL>/c</controlURL>
            </service></serviceList></device></root>
        """.trimIndent()
        val p = DeviceDescription.parse(xml, "http://192.168.0.9:1/d.xml")
        assertNotNull(p)
        assertEquals("evil", p!!.friendlyName) // 实体解析成空，不读外部内容
    }

    @Test
    fun `absolute control url passes through and missing service fails`() {
        val abs = hisenseXml.replace(
            "_urn:schemas-upnp-org:service:AVTransport_control",
            "http://10.0.0.5:9000/avt",
        )
        assertEquals("http://10.0.0.5:9000/avt", DeviceDescription.parse(abs, hisenseLocation)?.controlUrl)
        val noAvt = hisenseXml.replace("AVTransport", "Bogus")
        assertNull(DeviceDescription.parse(noAvt, hisenseLocation))
    }
}
