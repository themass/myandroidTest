package com.openapi.ks.myapp.dh

/**
 * Live2D 多形象切换的纯决策（用户 2026-11-23「demo里有好几个形象，是否可以都集成建立可切换」）。
 *
 * 上游 ChatWaifu_Mobile 带 ATRI / Amadeus / Yuuka 三个模型（8.6M / 6.6M / 7.1M，
 * 推设备毫无压力）。白名单钉死目录名——偏好里出现别的字符串一律回落 ATRI，
 * 防止把 cacheRoot 下的杂目录当模型加载。可用 = 白名单 ∩ cacheRoot 里真实存在
 * 的模型目录，另含 debug-only OriginalDemo；切换在可用列表里循环，只有一个可用时原地不动（不换 = 不闪屏）。
 */
object Live2dModels {
    /** 一个 live2d 模型的登记项。**id 就是 cacheRoot(LIVE2D) 下的目录名**（加载约定
     * `<目录名>.model3.json` 依赖这一点），`assetPath` 是它在 APK assets 里的位置。 */
    data class Entry(val id: String, val assetPath: String, val packVersion: String = "1")

    /**
     * 本机形象：第三方随包/开发机推送的模型（用户 2026-11-23 那条线）。
     * 与「试验形象」分开列，是因为「她长什么样」页要按来源分档——「本机」= 这台设备上
     * 早就有的，「试验」= 端上从 debug 资产现装的测试模型（用户 2026-11-30）。
     *
     * `OriginalDemo` 在本机档（协调会话 2026-11-30：「OriginalDemo 保持本机档」）：它由
     * [OriginalAvatarDemo.install] 从 debug 资产落进缓存，装过一次之后就是「本机已有」，
     * 与 ATRI/Amadeus/Yuuka 同一条 present 判定；仍只随 debug 构建存在。
     */
    val LOCAL = listOf("ATRI", "Amadeus", "Yuuka", OriginalAvatarDemo.MODEL_DIR)

    /**
     * **试验形象**：名单单一事实源在 [TrialModels]（含 VRM），这里只取 live2d 那一截，
     * 保证「白名单 ∩ present」与列表分档不会漂移。边界（不进名册/seed/TOS、只在 debug
     * 资产、目录带 SOURCES.md 且不含运行时）见 [TrialModels] 的注释。
     */
    val TRIAL: List<Entry> = TrialModels.ALL
        .filter { it.renderer == DhEngineId.LIVE2D }
        .map { Entry(it.id, checkNotNull(it.assetPath) { "live2d 试验模型必须带 debug 资产路径: ${it.id}" }, it.packVersion) }

    // OriginalDemo 既是本仓自产样例（[OriginalAvatarDemo]），也在试验名单里（点了从 debug
    // 资产现装）——去重，否则形象轮盘会把它数两遍。
    val ALLOWED: List<String> = (LOCAL + OriginalAvatarDemo.MODEL_DIR + TRIAL.map { it.id }).distinct()

    /** 试验名单的 id（白名单检查与列表过滤用这一份，不另起第二份名单）。 */
    val TRIAL_IDS: List<String> = TRIAL.map { it.id }

    fun trialEntry(modelDir: String): Entry? = TRIAL.firstOrNull { it.id == modelDir }

    fun sanitize(raw: String?): String = raw?.takeIf { it in ALLOWED } ?: "ATRI"

    /** 当前模型 → 下一个可用模型（ALLOWED 顺序循环；current 不在 present 里也照样接入轮盘）。 */
    fun next(current: String, present: List<String>): String {
        val ordered = ALLOWED.filter { it in present }
        if (ordered.isEmpty()) return current
        val idx = ordered.indexOf(sanitize(current))
        return ordered[(idx + 1) % ordered.size]
    }
}

/**
 * 设备上真实可用的模型（cacheRoot(LIVE2D)/<name> 目录存在且非空——与
 * Live2dRuntime.AndroidEnv.modelsReady 同一判据，**再过 [com.openapi.ks.dh.Live2dModelGate]
 * 版本闸**）。托盘「换形象」用它决定能不能切、切到谁；只有一个可用时置灰而不是假装能点。
 *
 * 版本闸不能省：目录存在但 moc3 比端侧 Core 新时，切过去就是下一帧 SIGSEGV
 * （真机 2026-11-24 就是 Core r4 × OriginalDemo r5；Core 升 5-r.5 后上限 r6，
 * 闸本身保留，见 Live2dModelGate）。json 名沿用切模型的同一约定
 * （<目录名>.model3.json，见 Live2dDigitalHumanEngine.modelJsonName / 设备缓存实测）。
 */
fun live2dPresentModels(context: android.content.Context): List<String> {
    val root = com.openapi.ks.dh.AssetStore(context.applicationContext)
        .cacheRoot(com.openapi.ks.dh.EngineAssets.LIVE2D)
    return Live2dModels.ALLOWED.filter { name ->
        java.io.File(root, name).let { it.isDirectory && it.list()?.isNotEmpty() == true } &&
            com.openapi.ks.dh.Live2dModelGate.rejectReason(root, name) == null
    }
}
