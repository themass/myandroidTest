package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * items 14「音乐播放的真实波形」的决策层钉子：包络 → 柱高 → 已播根数。
 * 解码（MediaExtractor/MediaCodec）只能在真机跑；这里钉住喂给它的数学。
 */
class ScreeningWaveformTest {

    @Test
    fun `静音窗口的 RMS 是零`() {
        val envelope = waveformEnvelope(ShortArray(64), channels = 1, windowSamples = 16)
        assertEquals(4, envelope.size)
        envelope.forEach { assertEquals(0f, it, 0.0001f) }
    }

    @Test
    fun `满幅方波的 RMS 接近一`() {
        val samples = ShortArray(32) { Short.MAX_VALUE }
        val envelope = waveformEnvelope(samples, channels = 1, windowSamples = 16)
        assertEquals(2, envelope.size)
        envelope.forEach { assertEquals(1f, it, 0.01f) }
    }

    @Test
    fun `多声道按平均混成单声道`() {
        // 左右声道反相：平均后是零，RMS 也必须是零（不是单声道的满幅）。
        val samples = shortArrayOf(Short.MAX_VALUE, Short.MIN_VALUE, Short.MAX_VALUE, Short.MIN_VALUE)
        val envelope = waveformEnvelope(samples, channels = 2, windowSamples = 2)
        assertEquals(1, envelope.size)
        assertEquals(0f, envelope[0], 0.0001f)
    }

    @Test
    fun `包络压成固定根数并归一化`() {
        val envelope = floatArrayOf(0f, 0.5f, 1f, 2f)
        val bars = waveformBuckets(envelope, 4)
        assertEquals(4, bars.size)
        assertEquals(0f, bars[0], 0.0001f)
        // 平方根压缩：0.5/2 = 0.25 → 0.5
        assertEquals(0.5f, bars[1], 0.001f)
        // 峰值归一化成 1
        assertEquals(1f, bars[3], 0.001f)
        bars.forEach { assertTrue(it in 0f..1f) }
    }

    @Test
    fun `空包络给出全零柱 而不是空列表`() {
        val bars = waveformBuckets(FloatArray(0), WAVEFORM_BARS)
        assertEquals(WAVEFORM_BARS, bars.size)
        bars.forEach { assertEquals(0f, it, 0f) }
    }

    @Test
    fun `已播根数按进度取整`() {
        assertEquals(0, waveformPlayedBars(0f, 96))
        assertEquals(48, waveformPlayedBars(0.5f, 96))
        assertEquals(96, waveformPlayedBars(1f, 96))
        assertEquals(0, waveformPlayedBars(-1f, 96))
        assertEquals(96, waveformPlayedBars(2f, 96))
    }

    @Test
    fun `播放条在波形就绪时用波形 否则保留滑条`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningSound.kt").readText()
        assertTrue("波形解码接在曲目切换上", src.contains("ScreeningWaveform.load"))
        assertTrue("波形可用时渲染 SoundWaveform", src.contains("SoundWaveform("))
        assertTrue("波形仍是 scrub + 松手 seek 的同一套语义", src.contains("onScrubEnd = commitScrub"))
        assertTrue("解码失败保留滑条", src.contains("} else {\n                        Slider("))

        val ui = File("src/main/java/com/openapi/feature/video/screening/ScreeningWaveformUi.kt").readText()
        assertTrue("波形是画出来的", ui.contains("Canvas("))
        assertTrue("已播柱子高亮", ui.contains("playedColor"))
    }
}
