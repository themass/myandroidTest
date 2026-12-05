package com.openapi.ks.myapp.companion.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §10.1 本地打断闸：持续时长门槛 + 上升沿 + 冷却 + 必须有活跃 speech。
 *
 * 时长门槛（D6 归因处置，取证报告 interruption-forensics-20261130 §3）：
 * 3 次非用户语音的打断（C2/C4/C6）全部落在她 TTS 起播后 0.8~1.0s 内，服务端
 * VAD/ASR 双静音——只有「越过 0.003 的采集上升沿」能解释。门槛加在**时长**上
 * （≥150ms 持续越阈）而不是电平上：回声回采是短瞬态，合法插话至少持续几百 ms，
 * 抬电平会先吃掉轻声插话，抬时长不会。
 */
class BargeInGateTest {

    private val gate = BargeInGate(cooldownMs = 400)

    @Test
    fun `rising edge alone does not fire, hold must elapse`() {
        assertNull(gate.onSelfLevel(0.001f, 0.003f, "sp_1", now = 1_000))
        // 上升沿：只 arm 计时，不发
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_010))
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_060))
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_120))
        // 满 150ms 才发
        val fired = gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_160)
        assertEquals("sp_1", fired?.speechId)
        // 同一段说话继续：不再发第二次
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_170))
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_600))
    }

    @Test
    fun `transient blip under 150ms never fires`() {
        // 回声回采的形态：越过门限 ~100ms 就落回去
        assertNull(gate.onSelfLevel(0.001f, 0.003f, "sp_1", now = 1_000))
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_010))
        assertNull(gate.onSelfLevel(0.05f, 0.003f, "sp_1", now = 1_040))
        assertNull(gate.onSelfLevel(0.05f, 0.003f, "sp_1", now = 1_070))
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_099))
        // 落回门限以下：计时作废，这一辈子都不该发出去
        assertNull(gate.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_110))
        assertNull(gate.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_400))
    }

    @Test
    fun `blip then real speech holds from the new rising edge`() {
        // 先一个 100ms 瞬态
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000))
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_050))
        assertNull(gate.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_100))
        // 真插话从 1_200 起：门槛从这条上升沿重新数，瞬态的时长不算
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_200))
        assertNull(gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_300))
        assertEquals("sp_1", gate.onSelfLevel(0.03f, 0.003f, "sp_1", now = 1_350)?.speechId)
    }

    @Test
    fun `trigger carries rms peak and sustained ms for forensics`() {
        assertNull(gate.onSelfLevel(0.004f, 0.003f, "sp_1", now = 1_000))
        assertNull(gate.onSelfLevel(0.012f, 0.003f, "sp_1", now = 1_050))
        assertNull(gate.onSelfLevel(0.050f, 0.003f, "sp_1", now = 1_100))
        val fired = gate.onSelfLevel(0.009f, 0.003f, "sp_1", now = 1_160)
        assertEquals("sp_1", fired?.speechId)
        assertEquals(0.050f, fired!!.peakRms, 1e-6f)
        // 持续时长从上升沿起算，不是从发出去那一帧起算
        assertEquals(160L, fired.sustainedMs)
    }

    @Test
    fun `no active speech means no barge, a later one still can fire`() {
        assertNull(gate.onSelfLevel(0.02f, 0.003f, activeSpeechId = null, now = 1_000))
        // 门槛满了但她没在说：没有可作废的东西，不发也不消耗计时
        assertNull(gate.onSelfLevel(0.02f, 0.003f, activeSpeechId = null, now = 1_200))
        // 她刚起播、我还在说 → 该发
        assertEquals("sp_1", gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_250)?.speechId)
    }

    @Test
    fun `cooldown blocks a second sustained run`() {
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000))
        assertEquals("sp_1", gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_150)?.speechId)
        // 先静音再开口：门槛满了，但还在冷却里（1_150 发的 + 400ms）
        gate.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_200)
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_250))
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_400))
        // 冷却过了：新的一段重新数满 150ms 就发
        gate.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_450)
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_500))
        assertEquals("sp_1", gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_650)?.speechId)
    }

    @Test
    fun `reset clears hold latch and cooldown`() {
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000))
        assertEquals("sp_1", gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_150)?.speechId)
        gate.reset()
        // 下一通：门槛重新数，上一通的冷却不带过来（1_350-1_150=200 < 400）
        assertNull(gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_200))
        assertEquals("sp_1", gate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_350)?.speechId)
    }

    @Test
    fun `holdMs zero restores the old immediate rising edge behaviour`() {
        val immediate = BargeInGate(cooldownMs = 400, holdMs = 0)
        val fired = immediate.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000)
        assertEquals("sp_1", fired?.speechId)
        assertEquals(0L, fired!!.sustainedMs)
        assertTrue(immediate.cooldownRemainingMs(1_100) > 0L)
    }

    @Test
    fun `cooldownRemainingMs reports the live cooldown window`() {
        val g = BargeInGate(cooldownMs = 400)
        assertEquals(0L, g.cooldownRemainingMs(1_000))
        g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000)
        g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_150)
        assertEquals(400L, g.cooldownRemainingMs(1_150))
        assertEquals(150L, g.cooldownRemainingMs(1_400))
        assertEquals(0L, g.cooldownRemainingMs(1_550))
    }

    @Test
    fun `suppression window ignores a camera transient however long it lasts`() {
        val g = BargeInGate(cooldownMs = 400)
        // 开关相机预览前的安静
        assertNull(g.onSelfLevel(0.0f, 0.003f, "sp_1", now = 1_000))
        g.suppressFor(now = 1_000, durationMs = 800)
        // 相机重建采集会话的瞬态：电平高、持续 300ms——没有静默期就会触发
        assertNull(g.onSelfLevel(0.06f, 0.003f, "sp_1", now = 1_050))
        assertNull(g.onSelfLevel(0.06f, 0.003f, "sp_1", now = 1_200))
        assertNull(g.onSelfLevel(0.06f, 0.003f, "sp_1", now = 1_350))
        assertEquals(0L, g.suppressRemainingMs(1_900))
        // 真的高电平一直是本机噪声：整段静默期都不发
        assertNull(g.onSelfLevel(0.06f, 0.003f, "sp_1", now = 1_750))
    }

    @Test
    fun `after the suppression window a real sustained interruption fires`() {
        val g = BargeInGate(cooldownMs = 400)
        g.suppressFor(now = 1_000, durationMs = 800)
        // 静默期内的噪声不留下计时常量
        assertNull(g.onSelfLevel(0.06f, 0.003f, "sp_1", now = 1_700))
        // 窗口结束后用户真的持续开口：从这一帧重新数满 150ms
        assertNull(g.onSelfLevel(0.05f, 0.003f, "sp_1", now = 1_810))
        assertNull(g.onSelfLevel(0.05f, 0.003f, "sp_1", now = 1_900))
        assertEquals("sp_1", g.onSelfLevel(0.05f, 0.003f, "sp_1", now = 1_970)?.speechId)
    }

    @Test
    fun `suppression cancels a hold that started before the toggle`() {
        val g = BargeInGate(cooldownMs = 400)
        // 静默期开始前已经越阈 100ms（还不够 150ms）
        assertNull(g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_000))
        assertNull(g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_100))
        g.suppressFor(now = 1_100, durationMs = 800)
        // 窗口结束立刻还在高电平：那 100ms 不能算，必须再满 150ms
        assertNull(g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 1_905))
        assertNull(g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 2_000))
        assertEquals("sp_1", g.onSelfLevel(0.02f, 0.003f, "sp_1", now = 2_060)?.speechId)
    }

    @Test
    fun `reset also clears the suppression window`() {
        val g = BargeInGate(cooldownMs = 400)
        g.suppressFor(now = 1_000, durationMs = 800)
        assertEquals(800L, g.suppressRemainingMs(1_000))
        g.reset()
        assertEquals(0L, g.suppressRemainingMs(1_000))
    }
}
