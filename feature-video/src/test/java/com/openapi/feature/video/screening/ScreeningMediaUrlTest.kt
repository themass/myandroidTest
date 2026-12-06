package com.openapi.feature.video.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * items 3 的根因钉子：服务端曲目地址是原始中文路径，ExoPlayer 的 HTTP 数据源按原样
 * 建请求会失败。编码必须只做必要的部分，且不能动已经转义过的地址。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ScreeningMediaUrlTest {

    @Test
    fun `纯 ASCII 地址原样返回`() {
        val url = "https://audio.example.test/rain.mp3?from=channel&start=0"
        assertEquals(url, encodeMediaUrl(url))
    }

    @Test
    fun `中文路径按 UTF-8 百分号编码`() {
        assertEquals(
            "https://mmssxs1.com/%E7%9F%AD%E7%AF%87%E6%9C%89%E5%A3%B0%E5%B0%8F%E8%AF%B4/201904/%E5%A8%98%E5%AD%90%E4%B9%8B%E6%83%85.mp3",
            encodeMediaUrl("https://mmssxs1.com/短篇有声小说/201904/娘子之情.mp3"),
        )
    }

    @Test
    fun `空格编码为 %20，中文标点同样编码`() {
        assertEquals(
            "https://a.test/a%20b/%EF%BC%8C.mp3",
            encodeMediaUrl("https://a.test/a b/，.mp3"),
        )
    }

    @Test
    fun `已经转义过的地址不二次编码`() {
        val url = "https://a.test/%E4%B8%AD%E6%96%87%20name.mp3"
        assertEquals(url, encodeMediaUrl(url))
    }

    @Test
    fun `首尾空白先去掉`() {
        assertEquals("https://a.test/x.mp3", encodeMediaUrl("  https://a.test/x.mp3 \n"))
    }

    @Test
    fun `空地址还是空`() {
        assertEquals("", encodeMediaUrl("   "))
    }

    @Test
    fun `MediaItem 用编码后的地址、mediaId 仍保留服务端原值`() {
        // 纯 JVM 单测里 android.net.Uri.parse 是空桩（返回 null），MediaItem 的
        // localConfiguration 拿不到值；这里钉构造链本身：mediaId 用服务端原值，
        // 交给数据源的 URI 必须经过 encodeMediaUrl。
        val src = java.io.File(
            "src/main/java/com/openapi/feature/video/screening/ScreeningAudioService.kt",
        ).readText()
        assertTrue("mediaId 必须保留服务端原值（进度/收藏/歌词按它挂轨）",
            src.contains(".setMediaId(fileUrl)"))
        assertTrue("数据源 URI 必须编码，原始中文路径建连会失败",
            src.contains(".setUri(Uri.parse(encodeMediaUrl(fileUrl)))"))
    }
}
