package com.openapi.feature.companion.fx

/**
 * 特效面板的可测决策层（用户 2026-11-27：「区分特效和 stiker……区分给 her 使用还是用户的」；
 * 2026-11-28 追加：「特效只有 4 个……贴纸你也没搞啊」）。
 *
 * 面板只列白名单资产，且按目标分组：
 * - [FxTarget.HER]：画在角色舞台上的叠加层，走既有 gesture 词表（cmp.cue 同路）；
 * - [FxTarget.USER]：贴在**本机相机画面**上的贴纸，依赖相机权限与人脸/手跟踪。
 *
 * 不可用的组合不隐藏、也不假装可点：[FxOption.enabled]=false 时给出
 * [FxOption.unavailableReason]，由 UI 置灰并显示原因。
 *
 * 词表跟着白名单走：HER 侧直接读 [FxAssets.all]（加一行就进面板），USER 侧是
 * [cameraStickerAssets]——feature 之间不建依赖边，所以那份 id 是从 `feature-camera-fx`
 * 的 `StickerAssetIds.ALLOWED` **镜像**过来的，由 [StickerPanelMirrorTest] 扫源码钉住
 * 两边一致（漂移 = 面板可点但相机侧 require 抛，是这里最贵的错）。
 */
internal fun fxLoadOrder(assets: List<String>, requested: String?): List<String> =
    if (requested in assets) listOf(requested!!) + assets.filterNot { it == requested } else assets

internal fun fxStageGestureSeq(sequence: Long, baseline: Long): Long =
    if (sequence <= baseline) 0L else sequence

enum class FxTarget { HER, USER }

data class FxOption(
    val assetId: String,
    /** 面板文案。 */
    val label: String,
    val target: FxTarget,
    val category: FxCategory,
    /** HER 用：点击时写进既有 gesture 词表的 id；USER 不发送舞台 cue。 */
    val gestureId: String?,
    val enabled: Boolean,
    val unavailableReason: String?,
)

/**
 * 不可用原因的标记串（决策层只回标记，措辞由 UI 侧从 string 资源换）。
 * 既有两条从硬编码中文迁成标记——面板与 Lab 面板两边各自换文案；断言这两条文案非空的
 * 既有测试（StageFxOptionsTest / FxWordTableTest）改成断言标记串非空。
 */
object FxReasons {
    const val REDUCED_MOTION = "FX_REDUCED_MOTION"
    const val PARTICLES_OFF = "FX_PARTICLES_OFF"
}

/** 面板选项的唯一来源。纯函数，JVM 单测钉死。 */
object StageFxOptions {

    /**
     * HER（舞台特效）label 表。与 [userLabels] **分开**：`fx_pat_head` 同时是舞台特效
     * 「摸头爱心」和相机贴纸「爱心」的 asset id（历史同名，见 [CameraStickers]），
     * 混在一张 map 里后者会覆盖前者——真机验收（2026-11-30）就数不到「摸头爱心」了
     * （`StageFxOptionsTest.fx_pat_head …` 钉住）。
     */
    private val herLabels = mapOf(
        // HER·既有
        FxAssets.PAT_HEAD to "摸头爱心",
        FxAssets.WAVE to "挥手光弧",
        FxAssets.CONNECTED to "接通花瓣",
        FxAssets.SWIPE to "滑动流光",
        // HER·头部
        FxAssets.CAT_EARS to "猫耳",
        FxAssets.STAR_EYES to "星星眼",
        FxAssets.BLUSH to "脸红",
        // HER·身体
        FxAssets.BUBBLES to "气泡",
        FxAssets.HALO to "光环",
        // HER·手部
        FxAssets.SPARKLE to "指尖闪光",
        // HER·全屏事件
        FxAssets.FIREWORKS to "烟花",
        FxAssets.COINS to "金币雨",
        FxAssets.LIGHTNING to "闪电",
        FxAssets.GIVE_FLOWERS to "送花",
        // HER·全屏氛围
        FxAssets.HEART_RAIN to "爱心雨",
        FxAssets.SNOW to "雪花飘落",
        FxAssets.RAIN to "雨滴",
        FxAssets.SPOTLIGHT to "追光",
        FxAssets.THUNDER to "打雷雷雨",
        FxAssets.WIND to "刮风",
        FxAssets.SUNLIGHT to "阳光",
        FxAssets.RAINBOW to "彩虹",
        FxAssets.SHOOTING_STARS to "流星坠落",
        FxAssets.FIREFLIES to "萤火虫",
        FxAssets.SAKURA to "樱花飘落",
        FxAssets.STARRY_SKY to "星空银河",
        FxAssets.RED_ENVELOPE to "红包雨",
        FxAssets.MUSIC_NOTES to "音乐音符",
        // W3 6a 粒子通道。措辞红线（报告 S5）：SCREEN 锚点不跟随部件，
        // 「蝴蝶绕身」可以说，「停在肩上」是承诺一件不会发生的事。
        FxAssets.BUTTERFLY to "蝴蝶绕身",
    )

    /** USER（相机贴纸）label 表——只走贴纸词表，不与舞台特效共享。 */
    private val userLabels = mapOf(
        CameraStickers.PAT_HEAD to "爱心",
        CameraStickers.CAT_EARS to "猫耳贴纸",
        CameraStickers.CROWN to "皇冠",
        CameraStickers.FLOWER_WREATH to "花环",
        CameraStickers.SUNGLASSES to "墨镜",
        CameraStickers.MUSTACHE to "胡子",
        CameraStickers.HAND_HEART to "手持比心",
    )

    /** 资产 → gesture 词表 id（与 [StageEffectMapper] 的别名表同源，取主词）。 */
    private fun gestureIdFor(assetId: String): String? = StageEffectMapper.primaryGesture(assetId)

    /**
     * dh-lab「特效测试」面板的显示顺序：**6a 通道条目排最前**。
     *
     * 真机教训（2026-11-30 装机走查）：那个面板嵌在通话页一角、带内部滚动上限，V2279A 上
     * 从「摸头爱心」滚到「指尖闪光」就到底了——通道条目按注册顺序排在最后，
     * 「蝴蝶绕身」多轮 swipe 都点不到，**粒子通道的 b 段取数被卡在触发这一步**。
     * 顺序挪到最前是可达性问题，不是语义问题：正式面板本来就不列通道条目（转正门），
     * 所以这条只影响调试面。做成纯函数是为了钉测试——可达性不能靠「我看着顺眼」。
     */
    fun debugPanelOrder(options: List<FxOption>): List<FxOption> {
        val (channel, lottie) = options.partition { FxAssets.lookup(it.assetId)?.particleChannel == true }
        return channel + lottie
    }

    /**
     * 相机贴纸白名单镜像（唯一事实源在 `feature-camera-fx` 的 `StickerAssetIds.ALLOWED`；
     * 见 [StickerPanelMirrorTest]）。只列真正的贴纸：舞台特效词（光弧/流光）**不**进这一列——
     * 用户 2026-11-28「贴纸只是挪用其中 3 个」的纠正。
     */
    private val cameraStickerAssets = listOf(
        CameraStickers.PAT_HEAD,
        CameraStickers.CAT_EARS,
        CameraStickers.CROWN,
        CameraStickers.FLOWER_WREATH,
        CameraStickers.SUNGLASSES,
        CameraStickers.MUSTACHE,
        CameraStickers.HAND_HEART,
    )

    fun options(
        target: FxTarget,
        cameraGranted: Boolean = false,
        particles: Boolean = true,
        reducedMotion: Boolean = false,
        /**
         * 6a CPU 粒子通道的面板可见性门（调用方传 [particles.StageParticleChannel.isEnabled]）。
         * 默认 false = 正式面板不列通道条目——转正判据（p03 真机取数过线）没完成之前，
         * 通道只在 debug 门内可测。钉在 `StageParticleChannelTest`。
         */
        particleEnabled: Boolean = false,
    ): List<FxOption> = when (target) {
        FxTarget.HER -> FxAssets.all
            .filter { particleEnabled || !it.particleChannel }
            .map { spec ->
                // 通道条目与氛围同类降级：particles 关必须置灰（[FxRenderPolicy] 那边是真 SKIP，
                // 面板不给能点了没反应的行）。事件类 Lottie 不受 particles 影响——反馈不是装饰。
                FxOption(
                    assetId = spec.assetId,
                    label = herLabels[spec.assetId] ?: spec.assetId,
                    target = target,
                    category = spec.category,
                    gestureId = gestureIdFor(spec.assetId),
                    enabled = !reducedMotion &&
                        (particles || (spec.category != FxCategory.AMBIENCE && !spec.particleChannel)),
                    unavailableReason = when {
                        reducedMotion -> FxReasons.REDUCED_MOTION
                        particles.not() &&
                            (spec.category == FxCategory.AMBIENCE || spec.particleChannel) -> FxReasons.PARTICLES_OFF
                        else -> null
                    },
                )
            }

        // 贴纸是用户主动选的装饰，不受 particles/reducedMotion 影响（相机预览本身不是动画降级对象）；
        // 缺的是相机权限——整区置灰给原因，不隐藏。
        FxTarget.USER -> cameraStickerAssets.map { assetId ->
            FxOption(
                assetId = assetId,
                label = userLabels[assetId] ?: assetId,
                target = target,
                category = FxCategory.EVENT_RESPONSE,
                gestureId = null,
                enabled = cameraGranted,
                unavailableReason = if (cameraGranted) null else "需要相机权限",
            )
        }
    }
}

/**
 * `feature-camera-fx` 贴纸 id 的字面镜像（不建模块依赖边）。
 * 改这里必须同步改那边，[StickerPanelMirrorTest] 会红。
 */
object CameraStickers {
    const val PAT_HEAD = "fx_pat_head"
    const val CAT_EARS = "sticker_cat_ears"
    const val CROWN = "sticker_crown"
    const val FLOWER_WREATH = "sticker_flower_wreath"
    const val SUNGLASSES = "sticker_sunglasses"
    const val MUSTACHE = "sticker_mustache"
    const val HAND_HEART = "sticker_hand_heart"

    val ALL: List<String> = listOf(PAT_HEAD, CAT_EARS, CROWN, FLOWER_WREATH, SUNGLASSES, MUSTACHE, HAND_HEART)
}
