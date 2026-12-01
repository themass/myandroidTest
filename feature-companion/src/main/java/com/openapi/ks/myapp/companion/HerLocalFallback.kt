package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.Live2dModels
import com.openapi.ks.myapp.dh.StageChoice
import com.openapi.ks.myapp.dh.TrialModels

/**
 * 「她长什么样」列表（OpenDesign 稿 02）里**非服务端**形象的两档投影。
 *
 * - **本机形象**（用户 2026-11-29：服务端只上架 1 条 pack，列表显得空——把设备上已装的
 *   第三方 Live2D 模型列出来，标「本机」）：名单仍是 [Live2dModels.LOCAL]；
 * - **试验形象**（用户 2026-11-30：「把我找给你的以及我们原来有的都要集成」，看各 renderer
 *   的效果天花板；数量优先，模型本身测试态、不进生产）：名单单一事实源是
 *   [TrialModels.ALL]，按 renderer 分节（Live2D / VRM）。
 *
 * 单一事实源纪律：可用性仍是 `live2dPresentModels()`（目录存在 + 版本闸）+
 * [com.openapi.ks.myapp.dh.TrialVrmModels.readyIds]——本层只做展示投影，不新造名单。
 * 选择也仍是那一份：[StageChoice]（+ live2d 的 [com.openapi.ks.myapp.dh.DhLabPreferences.live2dModel]），
 * 这里不存「选中的本机/试验卡」。
 *
 * 文案不在这里：卡片给的是 [HerStatusKeys] 里的**稳定标识**，由 UI 侧（`HerCardLabels`）
 * 映射到 `values/` + `values-zh/` 的 string 资源——与 FX 面板同一条生产纪律，
 * 漏登记由 `HerListStringsTest` 钉红。
 */

/** 本机形象卡（现逻辑不动）。 */
data class LocalHerCard(
    /** cacheRoot(LIVE2D) 下的模型目录名（名单内的原始标识，不编名字）。 */
    val modelDir: String,
    val label: String,
    /** 状态角标标识（[HerStatusKeys]）：这张卡不是服务端上架的，是本机自装的。 */
    val statusKey: String,
)

/**
 * 试验形象卡（按 renderer 分节展示；协调会话 2026-11-30：「每卡带来源名（模型名+项目名缩写）」）。
 * [source] 是上游项目缩写（CWS / OLLV / BongoCat / three-vrm / lab），直接显示不翻译——
 * 它是出处标识，不是文案。
 */
data class TrialHerCard(
    /** cacheRoot 下的模型目录名（live2d）或 VRM 槽位标识。 */
    val modelDir: String,
    val label: String,
    val source: String,
    /** 分节键（[HerSectionKeys]）：renderer 决定卡片落在哪一节、点它写哪条 [StageChoice]。 */
    val sectionKey: String,
    val statusKey: String,
)

/** 卡片状态标识。加一条必须同步 `values/` 与 `values-zh/` 的 `her_status_*`。 */
object HerStatusKeys {
    /** 这台设备上早就有的第三方模型（开发机推送/随包）。 */
    const val LOCAL = "local"

    /** 试验模型已就位（live2d 在 cacheRoot / VRM 在槽位），点了直接换。 */
    const val TRIAL_READY = "trial_ready"

    /** 试验模型还没就位：点一下先装（debug 资产 → 引擎缓存）再用。 */
    const val TRIAL_NOT_INSTALLED = "trial_not_installed"

    /**
     * 这张卡靠**引擎素材包**（APK 里没有它的字节），而素材包现在不在设备上
     * （没下载 / 被清理）。点了不硬撞——卡片把原因写在脸上（协调会话 2026-11-30 走查
     * 口径：素材状态变化时要给诚实不可用原因，不是白屏死卡）。
     */
    const val TRIAL_NEEDS_ENGINE_ASSETS = "trial_needs_engine_assets"
}

/** 分节键。加一节必须同步 `values/` 与 `values-zh/` 的 `her_list_section_*`。 */
object HerSectionKeys {
    const val LOCAL = "local"
    const val TRIAL_LIVE2D = "trial_live2d"
    const val TRIAL_VRM = "trial_vrm"
}

/** 设备真实存在的本机模型 → 卡片（名单顺序稳定；含 debug 装过的 OriginalDemo——它落在缓存里就是本机已有）。 */
fun localHerCards(present: List<String>): List<LocalHerCard> =
    Live2dModels.LOCAL
        .filter { it in present }
        .map { LocalHerCard(modelDir = it, label = it, statusKey = HerStatusKeys.LOCAL) }

/**
 * **试验形象**卡（[TrialModels.ALL] 全量列出——还没装的也列，点了先装再用）。
 * [ready] = 已在引擎缓存里就位（live2d ∩ present；VRM 槽位现装的那个），决定角标
 * 「已就绪 / 试验」。[needsEngineAssets] = 这张卡靠**引擎素材包**（APK 里没它的字节）而
 * 素材包现在不在设备上 → 角标改成「要先有引擎素材」，点了不假装能换。
 * 名单**一条也不经过服务端**：注册表里有几条 her、状态是什么，都不改变这里列谁
 * （钉在 [HerTrialCardsTest]）。没有「已发布」这种服务端语义的角标，也进不了 her
 * 详情抽屉（它没有 her id）。
 */
fun trialHerCards(ready: Set<String>, needsEngineAssets: Set<String> = emptySet()): List<TrialHerCard> =
    TrialModels.ALL.map { entry ->
        TrialHerCard(
            modelDir = entry.id,
            label = entry.id,
            source = entry.source,
            sectionKey = when (entry.renderer) {
                DhEngineId.VRM -> HerSectionKeys.TRIAL_VRM
                else -> HerSectionKeys.TRIAL_LIVE2D
            },
            statusKey = when {
                entry.id in ready -> HerStatusKeys.TRIAL_READY
                entry.id in needsEngineAssets -> HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS
                else -> HerStatusKeys.TRIAL_NOT_INSTALLED
            },
        )
    }

/**
 * 本机/试验卡此刻是不是「使用中」。真源仍是 [StageChoice]（+ live2d 模型偏好）那一份：
 * - 只有**显式**选了这张卡对应的引擎、且模型对得上，才亮这张卡；
 * - Unset（服务端决定舞台）时不亮——亮的是服务端默认那张；
 * - 服务端卡能兑现同一个选择时高亮归服务端卡，非服务端卡不抢（一页只描一张边）。
 */
fun localCardSelected(
    choice: StageChoice,
    cardModelDir: String,
    currentModel: String,
    serverCardCoversChoice: Boolean,
): Boolean {
    if (choice != StageChoice.Engine(DhEngineId.LIVE2D)) return false
    if (serverCardCoversChoice) return false
    return cardModelDir == currentModel
}

/**
 * 试验卡的高亮：live2d 卡沿用 [localCardSelected]（引擎 + 模型名两份都对上才亮）；
 * VRM 槽位只有一个，所以「引擎是 VRM 且这张卡就是槽位里现装的那个」才亮。
 */
fun trialCardSelected(
    choice: StageChoice,
    card: TrialHerCard,
    currentModel: String,
    vrmSlotModel: String?,
    serverCardCoversChoice: Boolean,
): Boolean {
    if (serverCardCoversChoice) return false
    return when (card.sectionKey) {
        HerSectionKeys.TRIAL_VRM ->
            choice == StageChoice.Engine(DhEngineId.VRM) && card.modelDir == vrmSlotModel
        else -> localCardSelected(choice, card.modelDir, currentModel, serverCardCoversChoice)
    }
}
