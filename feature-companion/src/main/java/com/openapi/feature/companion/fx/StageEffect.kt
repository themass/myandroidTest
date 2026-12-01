package com.openapi.feature.companion.fx

/**
 * 舞台特效层的唯一事件词汇（方案 lottie-fx-plan-20261123.md §4）。
 *
 * 特效层只认这个类型 + 视口归一化坐标：不认识协议（AvatarCommand/cmp.cue）、
 * 不认识引擎（无任何 dh 符号）。触发走既有 Gesture 词表
 * （cmp.cue → AvatarEventMapper → AvatarCommand.Gesture → uiState.gestureSeq），
 * [StageEffectMapper.fromGesture] 翻成本类型再播——**不另起事件总线**。
 *
 * [assetId] 必须在 [FxAssets] 白名单内；白名单外的 id 被 mapper 回 null，永不进渲染。
 */
sealed interface StageEffect {

    /** 视口锚点。归一化基准点与尺寸换算见 [FxAnchors]（fx 包内自足，不读引擎）。 */
    enum class Anchor { HEAD, BODY, HAND, FULL }

    /** 循环次数：1 = 播一遍；[LOOP_UNTIL_CANCELLED] = 氛围类循环。 */
    companion object {
        const val LOOP_UNTIL_CANCELLED = -1
    }

    data class Play(
        /** bundle 内 Lottie 资产 id（[FxAssets] 词表），不含扩展名。 */
        val assetId: String,
        val anchor: Anchor,
        val repeat: Int = 1,
    ) : StageEffect
}

/** 特效的语义类别——降级开关按类别生效（[FxRenderPolicy]）。 */
enum class FxCategory {
    /** 事件响应类：对用户/服务端动作的直接反馈（摸头爱心、挥手光弧）。particles 关仍播。 */
    EVENT_RESPONSE,

    /** 粒子/氛围类：无事件也持续存在的装饰（接通花瓣）。particles 关不播。 */
    AMBIENCE,
}

/**
 * 锚点的**附着方式**——payload 契约 §3.1c 的封闭二选一落到端侧词表。
 *
 * - [SCREEN]：贴在**视口归一化坐标**上（[FxAnchors.point]）——部件动，特效不跟着动。
 *   今天 16 条全是这一类，含契约点名的 `fx_pat_head` / `fx_wave`
 *   （`2026-11-27-her-pack-camera-effects.md:25-26` 本就写着「舞台锚点为固定视口坐标」）。
 *   登记这一类不是敷衍：把固定视口说成「绑在她头上」是撒谎，登记成 screen 才是诚实。
 * - [MESH]：贴在**会动的部件**上（`art_mesh_id` + 三角形重心权重）。**尚未实现**——
 *   VTS 的数值坐标系约定（单位、原点、是否归一化）没验证过（§3.1c 的诚实限制），
 *   按猜测实现就是「特效跟着部件飘走」的源头。M 阶段自查定了约定之后，才有资格出现
 *   第一条 MESH，且必须同时补上 [FxAnchors] 侧的部件跟随实现与测试。
 *
 * [StageEffect.Anchor]（HEAD/BODY/HAND/FULL）说的是**画在哪个部位附近**，本类型说的是
 * **怎么附着**——两者正交：现在的 HEAD 是「视口里 y≈0.28 那个点」，不是「头部 ArtMesh」。
 */
enum class FxAnchorKind { SCREEN, MESH }

/**
 * 资产词表（白名单）与规格元数据。
 *
 * 词表只有这里登记的 id 能进渲染；新增特效 = 生成 JSON + 这里加一行 + mapper 加触发词。
 * 资产全部仓库自制（tools/gen_lottie_fx.py），许可与规格证据见 assets/fx/README.md。
 *
 * 规模口径（用户 2026-11-28：「特效只有 4 个……常规的短视频特效不是该有么」；
 * 2026-11-30 实机后再投诉「特效不够多」，点名闪电/打雷/刮风/阳光/送花）：
 * HER 侧 24 条，覆盖 头部 / 身体 / 手部 / 全屏 四类锚点 × 事件响应 / 氛围 两类语义。
 * [Spec.anchor] 登记在词表里（而不是散在 mapper 的 when 分支），这样「锚点 + 类别」
 * 一眼可审，降级判定与面板置灰都从同一处取。
 */
object FxAssets {
    // ---- 既有四条 ----------------------------------------------------------
    const val PAT_HEAD = "fx_pat_head"
    const val WAVE = "fx_wave"
    const val CONNECTED = "fx_connected"
    const val SWIPE = "fx_swipe"

    // ---- 头部锚点（人物头上）----------------------------------------------
    const val CAT_EARS = "fx_cat_ears"
    const val STAR_EYES = "fx_star_eyes"
    const val BLUSH = "fx_blush"

    // ---- 身体锚点 ----------------------------------------------------------
    const val BUBBLES = "fx_bubbles"
    const val HALO = "fx_halo"

    // ---- 手部锚点 ----------------------------------------------------------
    const val SPARKLE = "fx_sparkle"

    // ---- 全屏：事件响应 ----------------------------------------------------
    const val FIREWORKS = "fx_fireworks"
    const val COINS = "fx_coins"
    const val LIGHTNING = "fx_lightning"
    const val GIVE_FLOWERS = "fx_give_flowers"

    // ---- 全屏：氛围 --------------------------------------------------------
    const val HEART_RAIN = "fx_heart_rain"
    const val SNOW = "fx_snow"
    const val RAIN = "fx_rain"
    const val SPOTLIGHT = "fx_spotlight"
    const val THUNDER = "fx_thunder"
    const val WIND = "fx_wind"
    const val SUNLIGHT = "fx_sunlight"
    const val RAINBOW = "fx_rainbow"
    const val SHOOTING_STARS = "fx_shooting_stars"
    const val FIREFLIES = "fx_fireflies"
    // 2026-11-30 W1（产品结合报告 §3/§4）：樱花=雪通道变体；星空银河=夜景套装，
    // 萤火烤在本资产内（氛围循环单槽，星空与萤火虫不同时开）。
    const val SAKURA = "fx_sakura"
    const val STARRY_SKY = "fx_starry_sky"
    // 2026-11-30 W2（产品结合报告 §3/§4）：红包雨=fx_coins 的换形变体（节日/达成事件）；
    // 音乐音符=头部事件（她唱歌、听到音乐）。两条都是**事件响应**，particles 关仍要播。
    const val RED_ENVELOPE = "fx_red_envelope"
    const val MUSIC_NOTES = "fx_music_notes"

    // 2026-11-30 W3（报告 §4 + S5）：锚点管线压测件走 6a CPU 粒子通道——
    // 「蝴蝶」这种绕身乱飞的一群点，Lottie 要 60+ 图层关键帧才糊得出，通道一个
    // seeded 模拟器就够。BODY 锚点（报告 S5「HEAD→BODY 之间」v1 拍板 BODY）；
    // SCREEN 附着不跟随部件，所以文案绝不能写「停在肩上」。
    const val BUTTERFLY = "fx_butterfly"

    data class Spec(
        val assetId: String,
        val category: FxCategory,
        /** 该特效默认的画位锚点；[StageEffectMapper] 从这里取，不在分支里各写一套。 */
        val anchor: StageEffect.Anchor,
        /**
         * 附着方式（§3.1c）。默认 [FxAnchorKind.SCREEN] —— 见 [StageEffect] 顶部那段的
         * 诚实说明：词表里现在没有任何一条是 MESH，`fx_pat_head` / `fx_wave` 也不例外。
         */
        val anchorKind: FxAnchorKind = FxAnchorKind.SCREEN,
        /**
         * true = 这条由 **6a CPU 粒子通道**出图（[particles.FxParticleSim]），没有 Lottie json；
         * false（默认）= 走 Lottie 资产通道。词表是唯一分流点：渲染层按这一列决定挂哪层。
         * 通道条目还额外吃 [FxRenderPolicy] 的粒子降级（particles 关全停、减弱动态不播）——
         * 「事件响应仍播」对 CPU 通道不成立，通道本身就是粒子。
         */
        val particleChannel: Boolean = false,
    )

    private val registered = listOf(
        Spec(PAT_HEAD, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HEAD),
        // 光弧是对「挥手」这个动作的反馈，不是持续氛围——归事件响应类。
        Spec(WAVE, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HAND),
        Spec(CONNECTED, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        // 流光是对「手指滑动」cue（CameraSwipeCue）的反馈——事件响应类。
        Spec(SWIPE, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),

        // 猫耳/星星眼/脸红都是「对她做某件事」的即时反馈（摸头、夸、调戏），
        // 不是常驻装饰：particles 关也要播，放大态则不画（锚点对不上人）。
        Spec(CAT_EARS, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HEAD),
        Spec(STAR_EYES, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HEAD),
        Spec(BLUSH, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HEAD),

        // 气泡从身上冒出、光环围身体转——都是身体锚点上的一次性反馈。
        Spec(BUBBLES, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.BODY),
        Spec(HALO, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.BODY),

        Spec(SPARKLE, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HAND),

        // 烟花/金币：一次庆祝事件，铺满视口，particles 关仍播（它是反馈不是装饰）。
        Spec(FIREWORKS, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),
        Spec(COINS, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),
        // 闪电：一次天象反馈（全屏白闪+枝状放电），particles 关仍播——用户点名「要看得见」。
        Spec(LIGHTNING, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),
        // 送花：花瓣抛洒 + 底部落点开花，是「送礼/表白」事件的反馈，不是氛围。
        Spec(GIVE_FLOWERS, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),

        // 爱心雨/雪花/雨滴/追光：没有事件也一直存在的氛围——particles 关必须全停。
        Spec(HEART_RAIN, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(SNOW, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(RAIN, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(SPOTLIGHT, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        // 打雷/刮风/阳光/彩虹/流星坠落/萤火虫：进入某个「场景」的氛围，首尾同态可循环。
        // 打雷与闪电分工：闪电是事件（一次性），打雷是雷雨场景（乌云+闷闪+斜雨，循环）。
        Spec(THUNDER, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(WIND, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(SUNLIGHT, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(RAINBOW, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(SHOOTING_STARS, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(FIREFLIES, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        // 樱花=雪通道变体（下坠+摆动+自转+侧身挤压）；星空银河内含萤火——
        // 氛围循环是单槽（`LottieFxLayer`），夜景套装只能烤在一条资产里，
        // 所以本条与 fx_fireflies 不会同时出现在画面上（面板单槽语义）。
        Spec(SAKURA, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        Spec(STARRY_SKY, FxCategory.AMBIENCE, StageEffect.Anchor.FULL),
        // W2 两条都是事件（不是氛围）：particles 关仍播、减弱动态降静态帧。
        // 红包雨与 fx_coins 共用下落通道但语义不同（节日红包 vs 打赏金币），触发词分开。
        // 音乐音符锚在 HEAD：舞台放大态不播（FxRenderPolicy 的 ZOOMED_ANCHOR，基准点对不上人）。
        Spec(RED_ENVELOPE, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.FULL),
        Spec(MUSIC_NOTES, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.HEAD),
        // W3：CPU 粒子通道第一条（转正前只在 debug 门内可见，见 particles/StageParticleChannel）。
        Spec(BUTTERFLY, FxCategory.EVENT_RESPONSE, StageEffect.Anchor.BODY, particleChannel = true),
    )

    val all: List<Spec> get() = registered

    /** 走 Lottie 资产通道的条数（词表减通道条目）——面板规模钉子用它对齐「通道不进正式面板」。 */
    val lottieCount: Int get() = registered.count { !it.particleChannel }

    /** 白名单查询；未登记返回 null（fail-silent，调用方丢弃并记日志）。 */
    fun lookup(assetId: String): Spec? = registered.firstOrNull { it.assetId == assetId }

    fun assetPath(assetId: String): String = "fx/$assetId.json"

    /** 词表自检：这条是否声明了 Lottie 资产（通道条目必须 false——两份事实源是漂移源头）。 */
    fun hasLottieAsset(assetId: String): Boolean = lookup(assetId)?.let { !it.particleChannel } ?: false
}

/**
 * 锚点 → 视口归一化基准点与特效尺寸比例（纯数据，JVM 可测）。
 *
 * 特效层**不跟**舞台捏合变换（方案 §2.3：复刻 View 变换复杂度不值，v1 拍板固定
 * 视口坐标）。放大态下锚点基准点不再对应人物部位，由 [FxRenderPolicy] 决定不播。
 * 基准点是经验值：人物竖屏居中构图，头部约在 y 0.28、手约在 y 0.55——与
 * AvatarStageTap 的 0.42 头/身分界同源（那是判定用，这里是画用，允许不同）。
 */
object FxAnchors {
    data class Norm(val x: Float, val y: Float)

    /** 特效画布宽 = 视口宽 × 该比例。锚点类只盖局部，全屏类铺满。 */
    fun widthFraction(anchor: StageEffect.Anchor): Float = when (anchor) {
        StageEffect.Anchor.HEAD -> 0.62f
        StageEffect.Anchor.BODY -> 0.72f
        StageEffect.Anchor.HAND -> 0.56f
        StageEffect.Anchor.FULL -> 1f
    }

    /** 锚点基准点（视口归一化）。FULL 忽略内容，居中铺满。 */
    fun point(anchor: StageEffect.Anchor): Norm = when (anchor) {
        StageEffect.Anchor.HEAD -> Norm(0.5f, 0.28f)
        StageEffect.Anchor.BODY -> Norm(0.5f, 0.52f)
        StageEffect.Anchor.HAND -> Norm(0.5f, 0.55f)
        StageEffect.Anchor.FULL -> Norm(0.5f, 0.5f)
    }
}
