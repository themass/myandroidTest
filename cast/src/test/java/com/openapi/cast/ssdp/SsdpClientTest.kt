package com.openapi.cast.ssdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSDP 请求构造与响应解析。
 *
 * 2026-12-02 真机「投屏找不到电视」这条线上，SSDP 有两个能静态钉住的错：
 * ①三条 ST 实际发的是同一条请求（只有 `MediaRenderer:1` 真发出去过）；
 * ②请求必须逐 ST 构造。这里钉请求形状，组播锁那条只能真机验（见验收文档）。
 */
class SsdpClientTest {

    @Test
    fun `each search target gets its own ST line`() {
        val targets = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
            "ssdp:all",
        )
        targets.forEach { st ->
            val req = SsdpClient.buildSearchRequest(st)
            assertTrue("ST 行必须就是 $st", req.contains("ST: $st\r\n"))
            assertTrue(req.startsWith("M-SEARCH * HTTP/1.1\r\n"))
            assertTrue(req.contains("MAN: \"ssdp:discover\""))
            assertTrue("请求必须以空行收尾", req.endsWith("\r\n\r\n"))
        }
    }

    @Test
    fun `three targets produce three distinct requests`() {
        val reqs = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
            "ssdp:all",
        ).map { SsdpClient.buildSearchRequest(it) }
        assertEquals("三条请求必须互不相同（旧实现三条是同一份）", 3, reqs.distinct().size)
    }

    @Test
    fun `location header is extracted case-insensitively`() {
        val resp = "HTTP/1.1 200 OK\r\n" +
            "CACHE-CONTROL: max-age=1800\r\n" +
            "LOCATION: http://192.168.0.107:49152/description.xml\r\n" +
            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
            "USN: uuid:x::urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
        val headers = SsdpClient.parseHeaders(resp)
        assertEquals("http://192.168.0.107:49152/description.xml", headers["location"])
        assertEquals("urn:schemas-upnp-org:device:MediaRenderer:1", headers["st"])
    }

    @Test
    fun `response without location yields no location`() {
        val headers = SsdpClient.parseHeaders("HTTP/1.1 200 OK\r\nST: ssdp:all\r\n\r\n")
        assertEquals(null, headers["location"])
    }
}
