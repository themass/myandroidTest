package com.openapi.ks.myapp.companion.protocol

/**
 * 一次「够格打断」的取证快照（D6 处置）。
 *
 * 服务端那侧看不到端侧触发时刻的电平（取证报告 interruption-forensics-20261130 §3
 * 「拿不直的部分」：`control.barge_in` 的 args 与 selfLevel 时序都没落日志），
 * 回声 vs 环境噪声的二选一因此永远定不了。这几个数是下次归因的唯一入口，
 * 发送点必须原样打出来（见 LiveKitCompanionTransport 的 `event=barge_forensics`）。
 *
 * @param speechId 该作废的那句
 * @param peakRms 这段越阈期间观测到的最大归一化 RMS（门限之外的原始采集量纲）
 * @param sustainedMs 从上升沿起算的持续越阈毫秒；门槛（[BargeInGate.holdMs]）按这个数判
 */
data class BargeInTrigger(
    val speechId: String,
    val peakRms: Float,
    val sustainedMs: Long,
)

/**
 * 本地打断闸（§10.1）：她在说 + 你开始出声 → 触发一次 barge_in。
 *
 * 纯状态机、不碰 LiveKit：**持续时长门槛** + 上升沿 + 冷却。冷却挡住 VAD 抖动；
 * 上升沿避免持续说话时每帧都发。没有活跃 speech 时不触发——本地没什么可作废的，
 * 服务端 interrupt 空转也没意义。
 *
 * ## 为什么要时长门槛（D6 归因处置）
 *
 * 旧实现是「原始采集 RMS > 噪声门的上升沿即发」。取证报告
 * （interruption-forensics-20261130）§1/§3 里 C2/C4/C6 三次打断全部落在她 TTS
 * 起播后 0.84~1.01s 内，服务端窗口内 silero VAD 与火山 ASR **双静音**——能产生
 * `voice turn cancel sent` 的只剩这条闸。时序与「扬声器播放 → 麦克风回采的短瞬态
 * 越过 0.003」完全吻合。
 *
 * 门槛加在**时长**上而不是电平上：0.003（≈−50dBFS）这个电平本身不能动——它是实测
 * 底噪的 ~10 倍，抬它会先吃掉用户的轻声插话，而「响应慢诱发用户自己开口」已经是
 * 打断的另一条主因（报告 §2）。合法插话至少持续几百 ms，回声回采/敲桌/衣物摩擦
 * 是几十 ms 量级的瞬态，150ms 这条线切的是形态不是音量，对合法插话最多延迟 150ms
 * 响应（冷却 400ms 本来就比它长）。
 */
class BargeInGate(
    private val cooldownMs: Long = 400L,
    /**
     * 上升沿之后 RMS 必须**连续**越阈满这个毫秒数才发 barge_in。
     *
     * 150ms 的取值依据：取证里三次自触发的声学事件都在她起播后 1s 内、且服务端
     * VAD（min_duration=0.9s）完全不认它是语音；同时要比「边想边说」的最小合法
     * 插话短。取 150ms 相当于要求至少 ~2~3 个采集回调连续越阈（LiveKit 的 sink
     * 回调粒度约 10ms 级），足以滤掉单帧毛刺，又远短于任何人说话的长度。
     * 传 0 退回旧的「上升沿即发」行为（留作对照/回滚开关）。
     */
    private val holdMs: Long = 150L,
) {
    private var lastAt: Long = 0L
    private var wasSpeaking: Boolean = false

    /** 当前这段越阈的起点（上升沿时刻）；落回门限以下即作废。 */
    private var holdStartedAt: Long = 0L

    /** 当前这段越阈期间的 RMS 峰值，取证要用。 */
    private var peakRms: Float = 0f

    /** 这段越阈是否已经判过一次（成功或被冷却挡掉都不再判第二次）。 */
    private var holdConsumed: Boolean = false

    /**
     * 本地扰动静默期的截止时刻（[suppressFor] 写入）。窗口内电平再高也不判打断：
     * 这段声音是端侧自己弄出来的（例：开关人脸相机预览重建了采集会话），不是用户开口。
     */
    private var suppressUntil: Long = 0L

    /**
     * @param selfLevel 本地采集归一化电平（与 [LiveKitCompanionTransport] 的 selfLevel 同量纲）
     * @param noiseGate 噪声门；低于此视为没开口
     * @param activeSpeechId 当前 PLAYING 的 speech（t0 已标定）；没有就不打断
     * @param now 单调毫秒（`SystemClock.elapsedRealtime()`），与 [cooldownMs] 同一时钟
     * @return 该打断的 [BargeInTrigger]；本帧不该打断则 null
     */
    fun onSelfLevel(
        selfLevel: Float,
        noiseGate: Float,
        activeSpeechId: String?,
        now: Long,
    ): BargeInTrigger? {
        val speaking = selfLevel > noiseGate
        val rising = speaking && !wasSpeaking
        wasSpeaking = speaking

        // 端侧自己刚扰动过采集（相机预览开/关重建会话）：这段电平不是用户开口。
        // 窗口内不进 hold——既不能让扰动峰值把计时凑满，也不能把它留到窗口结束后结算；
        // 每帧把 hold 起点推到当帧，窗口一结束就要重新连续越阈满 holdMs 才可能触发。
        if (now < suppressUntil) {
            holdStartedAt = now
            peakRms = 0f
            holdConsumed = false
            return null
        }
        // 静默期刚结束的第一帧：窗口末尾的残留电平不能顺延成「用户已经说了一阵」，
        // hold 从这一帧重新起算。
        if (suppressUntil != 0L) {
            suppressUntil = 0L
            holdStartedAt = now
            peakRms = if (speaking) selfLevel else 0f
            holdConsumed = false
        }

        // 落回门限以下：这段越阈作废——回声瞬态就是靠这条被丢弃的。
        if (!speaking) {
            holdConsumed = false
            peakRms = 0f
            return null
        }

        if (rising) {
            holdStartedAt = now
            peakRms = selfLevel
            holdConsumed = false
        } else if (selfLevel > peakRms) {
            peakRms = selfLevel
        }

        val sustainedMs = now - holdStartedAt
        if (sustainedMs < holdMs) return null
        if (holdConsumed) return null

        // 没有活跃 speech 时**不消耗**这段计时：她还没起播，我这口气等她起播了
        // 照样该掐（与旧实现「没有就不发」的意图一致，只是不再依赖上升沿那一刻）。
        val id = activeSpeechId ?: return null

        if (cooldownMs > 0L && lastAt != 0L && now - lastAt < cooldownMs) {
            // 冷却挡住就消耗掉这段：与旧实现「上升沿撞上冷却 = 整段作废」保持同一
            // 语义，省得同一段话在冷却结束后再发一次（上一发已经作废了她，重试无意义）。
            holdConsumed = true
            return null
        }
        holdConsumed = true
        lastAt = now
        return BargeInTrigger(speechId = id, peakRms = peakRms, sustainedMs = sustainedMs)
    }

    /**
     * 端侧自己做了一件会扰动麦克风采集的事，从 [now] 起 [durationMs] 内不判打断。
     *
     * 为什么需要这条：相机预启动会重建音频采集会话，真实设备上出现过「开关相机后
     * 状态变已打断、用户没说话」的现象（`docs/design/2026-12-01-call-page-device-acceptance.md`
     * §待查 P2）。这类瞬态在电平与时长上都可能刚好越过 holdMs 门槛，靠调门限
     * 区分不开；闸需要知道「这段声音是本机自己造成的」。
     */
    fun suppressFor(now: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        val until = now + durationMs
        if (until > suppressUntil) suppressUntil = until
        // 扰动前的越阈段落作废：不能拿它当「用户已经说了多久」。
        holdStartedAt = now
        peakRms = 0f
        holdConsumed = false
    }

    /** 此刻扰动静默期还剩多少毫秒（0 = 不在静默期）。取证日志用。 */
    fun suppressRemainingMs(now: Long): Long = (suppressUntil - now).coerceAtLeast(0L)

    /** 此刻冷却还剩多少毫秒（0 = 不在冷却）。取证日志打这个数。 */
    fun cooldownRemainingMs(now: Long): Long =
        if (cooldownMs <= 0L || lastAt == 0L) 0L
        else (cooldownMs - (now - lastAt)).coerceAtLeast(0L)

    /** 重连 / 挂断时清状态，避免下一通把上一通的冷却带过去。 */
    fun reset() {
        lastAt = 0L
        wasSpeaking = false
        holdStartedAt = 0L
        peakRms = 0f
        holdConsumed = false
        suppressUntil = 0L
    }
}
