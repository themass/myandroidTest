package com.openapi.feature.video.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * items 10/13 的 HLS 解析层：电影源全是 m3u8，下载器能不能拼出可播文件，
 * 取决于这几条解析规则。样例都取自真机实测的源（主列表 + 码率变体 + 3175 段的媒体列表）。
 */
class ScreeningHlsTest {

    @Test
    fun `m3u8 判定忽略 query 与大小写`() {
        assertTrue(hlsIsPlaylist("https://a.test/x/index.m3u8"))
        assertTrue(hlsIsPlaylist("https://a.test/x/INDEX.M3U8?token=1"))
        assertFalse(hlsIsPlaylist("https://a.test/x/index.mp4"))
    }

    @Test
    fun `相对地址按播放列表规则解析`() {
        val base = "https://vod.360zyx.vip/20250204/tWnCZnZB/index.m3u8"
        assertEquals(
            "https://vod.360zyx.vip/20250204/tWnCZnZB/1639kb/hls/index.m3u8",
            hlsResolveUri(base, "/20250204/tWnCZnZB/1639kb/hls/index.m3u8"),
        )
        assertEquals(
            "https://vod.360zyx.vip/20250204/tWnCZnZB/sub/x.ts",
            hlsResolveUri(base, "sub/x.ts"),
        )
        assertEquals("https://cdn.test/x.ts", hlsResolveUri(base, "//cdn.test/x.ts"))
        assertEquals("https://other.test/y.ts", hlsResolveUri(base, "https://other.test/y.ts"))
    }

    @Test
    fun `主列表按 BANDWIDTH 挑出码率变体`() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:PROGRAM-ID=1,BANDWIDTH=1639000,RESOLUTION=1440x600
            /20250204/tWnCZnZB/1639kb/hls/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            /20250204/tWnCZnZB/800kb/hls/index.m3u8
        """.trimIndent()
        val variants = parseHlsMaster(text, "https://vod.360zyx.vip/20250204/tWnCZnZB/index.m3u8")
        assertEquals(2, variants.size)
        assertEquals(1639000L, variants[0].bandwidth)
        assertEquals(
            "https://vod.360zyx.vip/20250204/tWnCZnZB/1639kb/hls/index.m3u8",
            variants[0].url,
        )
        assertEquals(variants.maxByOrNull { it.bandwidth }, variants[0])
    }

    @Test
    fun `直接是媒体列表时没有变体`() {
        val text = "#EXTM3U\n#EXTINF:2,\n/x.ts"
        assertTrue(parseHlsMaster(text, "https://a.test/i.m3u8").isEmpty())
    }

    @Test
    fun `媒体列表带出序号 时长 与总时长`() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:10
            #EXTINF:2,
            ZuV3jhlC.ts
            #EXTINF:2.5,
            3oAfCrIT.ts
        """.trimIndent()
        val playlist = parseHlsMedia(text, "https://vod.360zyx.vip/x/hls/index.m3u8")
        assertEquals(2, playlist.segments.size)
        assertEquals(10L, playlist.segments[0].sequence)
        assertEquals(11L, playlist.segments[1].sequence)
        assertEquals(2.0, playlist.segments[0].durationSec, 0.001)
        assertEquals(4.5, playlist.totalDurationSec, 0.001)
        assertEquals(
            "https://vod.360zyx.vip/x/hls/ZuV3jhlC.ts",
            playlist.segments[0].url,
        )
        assertNull(playlist.segments[0].key)
        assertFalse(playlist.encrypted)
        assertFalse(playlist.isFragmentedMp4)
    }

    @Test
    fun `AES-128 密钥挂到段上 NONE 清除密钥`() {
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x0123456789ABCDEF0123456789ABCDEF
            #EXTINF:2,
            a.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:2,
            b.ts
        """.trimIndent()
        val playlist = parseHlsMedia(text, "https://a.test/hls/index.m3u8")
        assertEquals("AES-128", playlist.segments[0].key?.method)
        assertEquals("https://a.test/hls/key.bin", playlist.segments[0].key?.uri)
        assertNull(playlist.segments[1].key)
        assertTrue(playlist.encrypted)
    }

    @Test
    fun `fMP4 的初始化段被识别出来`() {
        val text = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:2,
            seg1.m4s
        """.trimIndent()
        val playlist = parseHlsMedia(text, "https://a.test/hls/index.m3u8")
        assertEquals("https://a.test/hls/init.mp4", playlist.initSegment)
        assertTrue(playlist.isFragmentedMp4)
    }

    @Test
    fun `没有显式 IV 时用分段序号的十六字节大端`() {
        val iv = hlsAesIv(null, 0x0102L)
        assertEquals(16, iv.size)
        assertEquals(0x01, iv[14].toInt() and 0xFF)
        assertEquals(0x02, iv[15].toInt() and 0xFF)
        iv.take(14).forEach { assertEquals(0, it.toInt()) }
    }

    @Test
    fun `显式 IV 优先于序号`() {
        val iv = hlsAesIv("0x000102030405060708090A0B0C0D0E0F", 99)
        assertEquals(0x00, iv[0].toInt())
        assertEquals(0x0F, iv[15].toInt() and 0xFF)
        assertEquals(0x05, iv[5].toInt())
    }

    @Test
    fun `属性表里引号内的逗号不算分隔`() {
        val attrs = parseHlsAttrs("METHOD=AES-128,URI=\"key,with,commas.bin\",IV=0x00")
        assertEquals("AES-128", attrs["METHOD"])
        assertEquals("key,with,commas.bin", attrs["URI"])
        assertEquals("0x00", attrs["IV"])
    }
}
