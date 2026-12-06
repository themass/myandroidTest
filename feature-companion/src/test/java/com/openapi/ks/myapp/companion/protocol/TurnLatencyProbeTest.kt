package com.openapi.ks.myapp.companion.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 「用户说完 → 她出声」的端上测量：静音保持门槛、最短说话时长、回声/打断不测、
 * 链接一次性与跨连接清空。
 */
class TurnLatencyProbeTest {

    private val gate = 0.01

    private fun TurnLatencyProbe.voice(nowMs: Long, herSpeaking: Boolean = false) =
        onSelfRms(rms = 0.2, noiseGate = gate, nowMs = nowMs, herSpeaking = herSpeaking)

    private fun TurnLatencyProbe.silence(nowMs: Long, herSpeaking: Boolean = false) =
        onSelfRms(rms = 0.0, noiseGate = gate, nowMs = nowMs, herSpeaking = herSpeaking)

    @Test
    fun `silence alone never reports a speech end`() {
        val probe = TurnLatencyProbe()
        assertNull(probe.silence(0))
        assertNull(probe.silence(1_000))
    }

    @Test
    fun `a normal utterance ends after the silence hold and reports its length`() {
        val probe = TurnLatencyProbe()
        assertNull(probe.voice(1_000))
        assertNull(probe.voice(1_200))
        assertNull(probe.voice(1_800))
        // 静音还没够 500ms：不判定。
        assertNull(probe.silence(2_100))
        val end = probe.silence(2_300)
        assertEquals(800L, end?.speechMs)
        assertEquals(500L, end?.silenceHeldMs)
    }

    @Test
    fun `speech end time is the last voiced frame not the detection time`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_400)
        probe.silence(1_900) // 刚好 500ms
        // 她说第一帧的时刻（3_000）减最后一帧有声（1_400）= 1_600，而不是减 1_900。
        assertEquals(1_600L, probe.onHerFirstAudio(3_000))
    }

    @Test
    fun `a blip shorter than the minimum is not a turn`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_100) // 只说了 100ms
        assertNull(probe.silence(1_700))
        assertNull(probe.onHerFirstAudio(3_000))
    }

    @Test
    fun `speech that began while she was talking is not measured`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000, herSpeaking = true)
        probe.voice(1_500, herSpeaking = true)
        // 回采/打断不产出链路基准，但状态要收干净：之后的正常说话照常测。
        assertNull(probe.silence(2_100))
        assertNull(probe.onHerFirstAudio(3_000))

        probe.voice(5_000)
        probe.voice(5_500)
        val end = probe.silence(6_100)
        assertEquals(500L, end?.speechMs)
        assertEquals(1_700L, probe.onHerFirstAudio(7_200))
    }

    @Test
    fun `the link is consumed once`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_500)
        probe.silence(2_100)
        assertEquals(1_500L, probe.onHerFirstAudio(3_000))
        assertNull(probe.onHerFirstAudio(3_100))
    }

    @Test
    fun `a stale link is dropped`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_500)
        probe.silence(2_100)
        // 20s 之后才出声：中间已经隔了别的回合，不能算成一次全链路。
        assertNull(probe.onHerFirstAudio(30_000))
    }

    @Test
    fun `speaking again before her reply clears the pending link`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_500)
        probe.silence(2_100)
        probe.voice(2_500) // 又说了一句，之前的「说完」不作数
        probe.voice(2_800)
        probe.silence(3_500)
        assertEquals(1_700L, probe.onHerFirstAudio(4_500))
    }

    @Test
    fun `continuous speech keeps updating the end time`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_500)
        probe.voice(2_000)
        probe.voice(2_500)
        assertNull(probe.silence(2_700))
        assertEquals(500L, probe.silence(3_000)?.silenceHeldMs)
        assertEquals(2_500L, probe.onHerFirstAudio(5_000))
    }

    @Test
    fun `reset clears everything`() {
        val probe = TurnLatencyProbe()
        probe.voice(1_000)
        probe.voice(1_500)
        probe.silence(2_100)
        probe.reset()
        assertNull(probe.onHerFirstAudio(3_000))
        // 重置后再说一句，链路仍然可用。
        probe.voice(5_000)
        probe.voice(5_500)
        probe.silence(6_100)
        assertEquals(1_700L, probe.onHerFirstAudio(7_200))
    }
}
