package com.openapi.feature.companion.fx

/**
 * 三态。顶层枚举而非嵌套：M3 的调用点在 `LiveKitCompanionTransport` 那侧（fx 包之外），
 * `FxRenderPolicy.Mode` 已经是同包另一个 `Mode`，复用名字会读错。
 */
enum class SendEffectsMode {
    /** 能力齐、用户已同意：可以推流（本地预览与发送同时成立）。 */
    ALLOWED,

    /** 能力齐但用户没同意（或已撤销）：只画本地预览，一律不外发。 */
    LOCAL_ONLY,

    /** 能力不具备：连「只发原画面」都不成立，UI 显示不可用 + 原因。 */
    UNAVAILABLE,
}

/** 三态的原因码。文案由 [SendEffectsPolicy.Decision.reasonText] 给出，UI 不自己编。 */
enum class SendEffectsReason {
    /** 同意未给出或已撤销。 */
    CONSENT_NOT_GIVEN,

    /** 相机没开（预览都不存在，谈不上发送）。 */
    CAMERA_OFF,

    /** [SendEffectsPolicy.MIN_API_FOR_SEND] 以下。 */
    API_TOO_LOW,

    /** 推流尚未编入本次发布（release 包里 M3 未接线）。 */
    NOT_SHIPPED,
}

/**
 * 「带特效的画面要不要发给对方」的唯一决策点（纯函数，JVM 单测钉死）。
 *
 * 为什么要单独一层：通话现在只发布音频轨（`LiveKitCompanionTransport` 里只有
 * `Track.Kind.AUDIO` 路径，没有任何视频轨/capturer），所以「对方也能看到特效」目前是
 * 一个**不存在的能力**。her-pack 设计（2026-11-27）已定语义：「预览与发送视频是不同能力，
 * 发送前须另行接入并说明」；开源特效方案（2026-11-28）把它列进 M3。在推流接线之前先把
 * 「能不能发、凭什么发、凭什么不发」钉成可测的纯逻辑，M3 的 capturer 只许读这里的结论，
 * 不许自己判断——否则隐私闸门会长在 UI 里，测不到。
 *
 * 三态，**每一态都必须带可展示的原因**（与 [StageFxOptions]/[StickerAvailability] 同一口径：
 * 不可用不隐藏、置灰并说清缺什么）。静默回退是这里最贵的错：用户看见「特效已开」而对方什么都没
 * 收到，比明确报错难排查一个数量级。
 *
 * 只吃布尔值快照，不认识 Room/Track/CameraX/Compose——和 [FxRenderPolicy] 一个纪律。
 */
object SendEffectsPolicy {

    /**
     * 发送画面的最低 Android API。
     *
     * 取 33（Android 13）的理由是渲染侧而不是 SDK 侧：LiveKit 2.29.0 的 `VideoFrameCapturer`
     * 本身在 minSdk 28 上就能跑，但 M3 的链路是「CameraX 帧 → 特效合成 → capturer」，
     * 主力合成后端 AGSL `RuntimeShader` 是 API 33+（方案 §3，且「AGSL 正向渲染未在 API 33+
     * 真机验证」仍是待办）。v1 不在 28–32 的设备上承诺一条没验证过的合成路径。
     *
     * 若 M3 改为只用 Lottie/GLES 合成，把这一处降回 [version.gradle] 的 minSdk 即可——
     * 只有这一个常量，别在调用点各写一套数字。
     */
    const val MIN_API_FOR_SEND = 33

    data class Decision(
        val mode: SendEffectsMode,
        /** 永远非空：ALLOWED 也要说清「依据哪次同意」，界面上要能回放。 */
        val reasonText: String,
        /** 结构化原因码；[SendEffectsMode.ALLOWED] 时为 null。 */
        val reason: SendEffectsReason? = null,
        /** 决策快照，调用方据此判断 particles/白名单是否参与，见 [participates]。 */
        val input: SendEffectsInput? = null,
    )

    fun decide(input: SendEffectsInput): Decision {
        // 能力先于意愿：能力缺失时「同意」是个无意义的开关，不能让它把 UI 点亮成可发送。
        if (!input.cameraOn) {
            return Decision(
                SendEffectsMode.UNAVAILABLE,
                "相机未开启：没有画面可发送，特效只能画在本机预览里",
                SendEffectsReason.CAMERA_OFF,
                input,
            )
        }
        if (input.apiLevel < MIN_API_FOR_SEND) {
            return Decision(
                SendEffectsMode.UNAVAILABLE,
                "本机 Android API ${input.apiLevel} 低于发送画面所需的 $MIN_API_FOR_SEND，" +
                    "暂不支持把特效画面发给对方",
                SendEffectsReason.API_TOO_LOW,
                input,
            )
        }
        // M3 未接线：release 包里不许出现「已发送」的假承诺。debug Lab 例外，
        // 让实验能跑；但 Lab 只放开技术入口，**不**放开同意（见下）。
        if (!input.labEnabled && !input.sendFeatureShipped) {
            return Decision(
                SendEffectsMode.UNAVAILABLE,
                "发送特效画面尚未在本次版本开放，当前只在本地预览",
                SendEffectsReason.NOT_SHIPPED,
                input,
            )
        }
        // 意愿：默认不发送。撤销后回到这里，与从没同意过完全同一状态。
        val consent = input.consent
        if (consent !is SendConsent.Granted) {
            return Decision(
                SendEffectsMode.LOCAL_ONLY,
                "未开启「把特效画面发给对方」：现在只有你能看到特效",
                SendEffectsReason.CONSENT_NOT_GIVEN,
                input,
            )
        }
        return Decision(
            SendEffectsMode.ALLOWED,
            "已同意发送（同意序号 ${consent.grantId}）：对方能看到带特效的画面",
            null,
            input,
        )
    }

    /**
     * 这条特效参不参与发送。纯查询，不改 [SendEffectsMode]——particles 关闭**不会**让整条决定变成
     * 不可用，它只是把氛围类特效从发送内容里筛掉（口径同 [FxRenderPolicy]/[StageFxOptions]：
     * 事件响应类是反馈，不是装饰）。
     *
     * 白名单外的 id 一律不参与，不抛异常（fail-silent 由调用方丢弃并记日志）。
     */
    fun participates(decision: Decision, assetId: String): Boolean {
        val input = decision.input ?: return false
        if (decision.mode != SendEffectsMode.ALLOWED) return false
        val spec = FxAssets.lookup(assetId) ?: return false
        return input.particles || spec.category != FxCategory.AMBIENCE
    }
}

/**
 * 决策输入快照。全部是调用方已经持有的布尔值/枚举——决策层不读系统、不读偏好盘，
 * 所以它能被 JVM 单测直接构造（偏好读写见 [SendEffectsConsent]，Lab 判定见
 * `CameraFxLabGate`，都在这一层之外）。
 *
 * @param cameraOn           本机相机预览此刻是否在工作（权限已给且已开）。
 * @param consent            用户「把带特效的画面发给对方」的授权状态。
 * @param apiLevel           `Build.VERSION.SDK_INT` 的快照。
 * @param labEnabled         是否 debug Lab（`CameraFxLabGate`/`DhLabGate` 那套判定）。
 * @param particles          通话页飘散粒子开关（options.particles）。
 * @param sendFeatureShipped 推流是否已编入本次发布。默认 false——M3 未接线前不许假装已支持。
 */
data class SendEffectsInput(
    val cameraOn: Boolean = false,
    val consent: SendConsent = SendConsent.NotGiven,
    val apiLevel: Int = SendEffectsPolicy.MIN_API_FOR_SEND,
    val labEnabled: Boolean = true,
    val particles: Boolean = true,
    val sendFeatureShipped: Boolean = false,
)

/**
 * 用户授权本身：一次性、显式、可撤销（用户 2026-11-27「发送前须另行接入并说明」）。
 *
 * 语义钉死三条：
 * - **默认 [NotGiven]**——没有表达过就是没同意，不从「他打开了相机」推断；
 * - **一次性**：[grant] 已同意后不再更新时间戳（重复点击不该刷新授权历史）；
 * - **可撤销，撤销即清空**：撤销不是暂停——[revoke] 之后重新发送必须再确认一次。
 *
 * 与 [SendEffectsPolicy] 分开：这里管「用户说过什么」，那里管「此刻据此能做什么」。
 * 落盘（SharedPreferences）由调用方做，保持这一层可测；写法参照 `DhLabPreferences` 的
 * sealed-state 存法（`StageChoice`）。
 */
class SendEffectsConsent {
    /** 当前授权状态。默认 [SendConsent.NotGiven]。 */
    var current: SendConsent = SendConsent.NotGiven
        private set

    /** 显式同意。已同意时不覆盖首次 [grantId]——那是「哪一次同意在起作用」的凭据。 */
    fun grant(grantId: Long) {
        if (current is SendConsent.Granted) return
        current = SendConsent.Granted(grantId)
    }

    /** 撤销：立刻回到 [SendConsent.NotGiven]，不留「暂停中」这种中间态。 */
    fun revoke() {
        current = SendConsent.NotGiven
    }
}

/** 授权的两态。没有「模糊/继承」态——有就是 [Granted]，没有就是 [NotGiven]。 */
sealed interface SendConsent {
    /** 从没同意，或已撤销。 */
    data object NotGiven : SendConsent

    /** 已同意；[grantId] 是那次确认的标识（时间戳或偏好版本号），用于文案回放与撤回归因。 */
    data class Granted(val grantId: Long) : SendConsent
}
