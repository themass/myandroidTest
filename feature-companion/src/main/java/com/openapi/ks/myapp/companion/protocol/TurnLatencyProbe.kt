package com.openapi.ks.myapp.companion.protocol

/**
 * 端上「用户说完 → 她的第一帧音频」的测量（质量线 Q2 / 延迟刀 C3）。
 *
 * `turn_first_audio` 只覆盖「服务端声明一句话 → 端上听见第一帧」；用户说完到服务端
 * 决策之间的那段时间在端上没有任何打点，所以 P95 一直测不出来。这个探针补的就是
 * 起点：用**本地麦克风的原始 RMS** 判「你说完了」——越过噪声门算在说，连续
 * [silenceHoldMs] 低于门槛算说完——再和她下一句的第一帧音频对上，得到全链路毫秒差。
 *
 * 三条刻意的取舍：
 * - **从她说的时候开始的这段不测**：要么是打断（语义不同），要么是扬声器回采
 *   （电平与真人几乎一样，端上分不开）。宁可不测，也不把回声算成你的说话。
 * - **说完时刻取最后一帧有声，不是检测到静音的那一刻**：检测有 [silenceHoldMs]
 *   延迟，用检测时刻会把每次延迟都虚增 500ms。
 * - **不自己计时**：所有时刻由调用方传入（`SystemClock.elapsedRealtime()`），
 *   规则可以用 JVM 测试逐一钉死。
 *
 * 纯逻辑，不碰音频、不写日志：调用方按返回的 [SpeechEnd] 与毫秒差打点。
 */
class TurnLatencyProbe(
    private val silenceHoldMs: Long = 500L,
    private val minSpeechMs: Long = 300L,
    private val maxLinkMs: Long = 20_000L,
) {
    /** 一次被认定的「说完」：这段说了多久、静音保持了多久（判定的依据）。 */
    data class SpeechEnd(val speechMs: Long, val silenceHeldMs: Long)

    private var speaking = false
    private var speechStartedAt = 0L
    private var lastVoiceAt = 0L
    private var speechBeganWhileSheSpoke = false

    /** 最近一次「说完」的时刻，等她的第一帧音频来对接。 */
    private var pendingSpeechEndAt: Long? = null

    /**
     * 每个本地音频回调喂一次原始 RMS（与 [BargeInGate.onSelfLevel] 同一条数据、同一个噪声门）。
     *
     * @param herSpeaking 这段声音开始时她是否正在说话；为真时整段只用于打断/回声判断，
     *   不产出链接基准。
     * @return 刚判定「你说完了」时返回这次说话的信息，否则 null。
     */
    fun onSelfRms(rms: Double, noiseGate: Double, nowMs: Long, herSpeaking: Boolean): SpeechEnd? {
        if (rms > noiseGate) {
            if (!speaking) {
                speaking = true
                speechStartedAt = nowMs
                speechBeganWhileSheSpoke = herSpeaking
                // 你又开口了：上一次「说完」和她下一句的链接不再成立（中间夹了一句新的）。
                pendingSpeechEndAt = null
            }
            lastVoiceAt = nowMs
            return null
        }
        if (!speaking) return null
        val silence = nowMs - lastVoiceAt
        if (silence < silenceHoldMs) return null
        speaking = false
        if (speechBeganWhileSheSpoke) return null
        val speechMs = lastVoiceAt - speechStartedAt
        // 一声咳嗽/碰话筒不该被当成一个回合的起点。
        if (speechMs < minSpeechMs) return null
        pendingSpeechEndAt = lastVoiceAt
        return SpeechEnd(speechMs = speechMs, silenceHeldMs = silence)
    }

    /**
     * 她这句话的第一帧音频到达（与 `turn_first_audio` 同一个判据）。
     *
     * @return 「你说完 → 她出声」的毫秒差；没有可对接的「说完」、或中间隔得太久
     *   （不是同一条回合）时为 null。链接是一次性的。
     */
    fun onHerFirstAudio(nowMs: Long): Long? {
        val endedAt = pendingSpeechEndAt ?: return null
        pendingSpeechEndAt = null
        if (nowMs < endedAt || nowMs - endedAt > maxLinkMs) return null
        return nowMs - endedAt
    }

    /** 新连接 / 重连 / 断开：所有时间点作废，不留跨连接的脏链接。 */
    fun reset() {
        speaking = false
        speechStartedAt = 0L
        lastVoiceAt = 0L
        speechBeganWhileSheSpoke = false
        pendingSpeechEndAt = null
    }
}
