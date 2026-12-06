package com.openapi.feature.video.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 下载中心（items 10/13）的可测纯逻辑：百分比、速度文案、落盘文件名/扩展名。
 * 真正的网络与落盘在 [ScreeningDownloadService] 里，JVM 单测只钉决策层。
 */
class ScreeningDownloadFormatTest {

    @Test
    fun `HLS 按已完成分段算百分比`() {
        assertEquals(50, downloadPercent(ScreeningDownloadState("x", segmentsDone = 5, segmentsTotal = 10)))
        assertEquals(100, downloadPercent(ScreeningDownloadState("x", segmentsDone = 10, segmentsTotal = 10)))
    }

    @Test
    fun `直链按字节算百分比 分母未知时为 null`() {
        assertEquals(25, downloadPercent(ScreeningDownloadState("x", bytes = 250, totalBytes = 1000)))
        assertNull(downloadPercent(ScreeningDownloadState("x", bytes = 250)))
        // 分段数优先于字节（HLS 的字节分母不可靠）
        assertEquals(100, downloadPercent(
            ScreeningDownloadState("x", bytes = 1, totalBytes = 9999, segmentsDone = 3, segmentsTotal = 3),
        ))
    }

    @Test
    fun `速度文案按量级换算`() {
        assertEquals("", formatDownloadSpeed(0))
        assertEquals("512 B/s", formatDownloadSpeed(512))
        assertEquals("1.5 KB/s", formatDownloadSpeed(1536))
        assertEquals("2.0 MB/s", formatDownloadSpeed(2L * 1024 * 1024))
    }

    @Test
    fun `文件名去掉非法字符并保留扩展名`() {
        assertEquals("追女36房.ts", screeningDownloadFileName("追女36房", "https://a/x.m3u8", "ts"))
        assertEquals(
            "a_b_c_d.mp3",
            screeningDownloadFileName("a/b:c*d", "https://a/x.mp3", "mp3"),
        )
        assertEquals("screening.mp4", screeningDownloadFileName("   ", "https://a/x", "mp4"))
    }

    @Test
    fun `扩展名从地址取 忽略 query 认不出用兜底`() {
        assertEquals("mp3", screeningDownloadExt("https://a.test/x/娘子之情.mp3?t=1", "bin"))
        assertEquals("jpg", screeningDownloadExt("https://i1.test/a/b.JPG", "bin"))
        assertEquals("ts", screeningDownloadExt("https://a.test/play?id=1", "ts"))
    }

    @Test
    fun `下载控件三处都接上了且带来源站`() {
        val ui = java.io.File("src/main/java/com/openapi/feature/video/screening/ScreeningDownloadUi.kt").readText()
        assertTrue("下载中要显示速度", ui.contains("formatDownloadSpeed"))
        assertTrue("完成后点开文件", ui.contains("Intent.ACTION_VIEW"))

        val gallery = java.io.File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        assertTrue("图集全屏有下载", gallery.contains("ScreeningDownloadKind.IMAGE"))
        assertTrue("图集下载带 Referer", gallery.contains("referer = downloadShot.baseurl"))

        val sound = java.io.File("src/main/java/com/openapi/feature/video/screening/ScreeningSound.kt").readText()
        assertTrue("声音馆有下载", sound.contains("ScreeningDownloadKind.AUDIO"))

        val playback = java.io.File("src/main/java/com/openapi/feature/video/screening/ScreeningPlayback.kt").readText()
        assertTrue("电影播放页有下载", playback.contains("ScreeningDownloadKind.VIDEO"))
        assertTrue("下载地址只认 http(s)", playback.contains("screeningDownloadUrl"))
    }
}
