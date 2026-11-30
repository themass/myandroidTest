package com.openapi.feature.companion.fx

/**
 * 「这条特效此刻到底怎么画」的唯一决策点（纯函数，验收判据钉在这里）。
 *
 * 两条降级都是方案 §2.4 的验收判据，写成可测函数而不是散在 composable 里：
 * - reducedMotion（系统动画缩放=0）→ 降级为静态帧（progress scrubbing 停在代表帧）
 *   或完全不播；粒子/氛围类在减弱动态下直接不播——静态花瓣等于屏幕贴纸片。
 * - particles 关（通话页飘散粒子同开关）→ 粒子/氛围类不播，事件响应类仍播。
 *
 * 放大态退化（方案 §2.3）：特效层不跟舞台捏合变换，放大后锚点基准点对不上人物，
 * 锚点类特效退化为「不播」（全屏类不受影响——它本来就是视口构图）。
 */
object FxRenderPolicy {

    /** 渲染形态：动画播一遍/循环，或停在代表帧的静态图。 */
    enum class Mode { PLAY, STATIC_FRAME, SKIP }

    data class Decision(val mode: Mode, val reason: SkipReason? = null)

    /**
     * `ZOOMED_ANCHOR` **已退役**（真机缺陷 2026-11-30，协调线拍板方案 a）。
     *
     * 原口径是「舞台放大 → 锚点特效不播」，因为叠加层只拿到一个布尔、锚点对不上人物。
     * 现在叠加层吃 [FxStageTransform.Snapshot] 跟随变换，锚点在任意缩放/平移下都落在人物
     * 真实位置，这条顾虑从根上消掉。当时的代价很实在：LabHost 对 LIVE2D 默认
     * `scale = 1.22f`，于是 10 条非 FULL 锚点特效（猫耳/星星眼/脸红/气泡/光环/指尖闪光/
     * 音乐音符/摸头爱心/挥手光弧/蝴蝶）在默认态下一条都不画，且全部**静默**。
     * 枚举值保留是为了让旧日志/旧文档里的 reason 串仍能解读，不再有代码返回它。
     */
    enum class SkipReason { REDUCED_MOTION_AMBIENCE, PARTICLES_OFF, ZOOMED_ANCHOR, PARTICLE_CHANNEL_DISABLED, PARTICLE_CHANNEL_REDUCED_MOTION }

    /**
     * @param reducedMotion 系统「移除动画」（ANIMATOR_DURATION_SCALE=0），与舞台脉冲同源。
     * @param particles     通话页飘散粒子开关（options.particles）。
     *
     * 舞台捏合**不再是判据**：它曾以 `stageZoomed: Boolean` 进来并 SKIP 锚点类，现已由
     * 「叠加层跟随变换」取代（见 [FxStageTransform]）。判据只剩降级两类。
     */
    fun decide(
        effect: StageEffect.Play,
        reducedMotion: Boolean,
        particles: Boolean,
    ): Decision {
        val spec = FxAssets.lookup(effect.assetId) ?: return Decision(Mode.SKIP, null)
        val ambience = spec.category == FxCategory.AMBIENCE

        // 6a CPU 粒子通道：它**本身就是粒子**——降级口径比普通事件类更严：
        // particles 关一律全停（不论类别），reducedMotion 下不播（点数图没有可退的
        // 静态帧，糊一张静止点阵比不画更糟）。Lottie 事件类的「仍播/降帧」对通道不成立。
        if (spec.particleChannel) {
            if (!particles) return Decision(Mode.SKIP, SkipReason.PARTICLE_CHANNEL_DISABLED)
            if (reducedMotion) return Decision(Mode.SKIP, SkipReason.PARTICLE_CHANNEL_REDUCED_MOTION)
        }

        // 减弱动态：氛围类不播；事件响应类降静态帧（保留「发生了什么」的反馈）。
        if (reducedMotion && ambience) return Decision(Mode.SKIP, SkipReason.REDUCED_MOTION_AMBIENCE)

        // particles 关：只禁粒子/氛围类；事件响应类是动作反馈，不是装饰。
        if (!particles && ambience) return Decision(Mode.SKIP, SkipReason.PARTICLES_OFF)

        // 放大态**不再 SKIP**：锚点跟随舞台变换（FxStageTransform），放大看人物时
        // 爱心仍落在人物身上。旧分支把 10 条特效在 LIVE2D 默认 1.22 下静默吃掉。

        return if (reducedMotion) Decision(Mode.STATIC_FRAME) else Decision(Mode.PLAY)
    }
}
