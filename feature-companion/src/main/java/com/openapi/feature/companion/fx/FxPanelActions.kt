package com.openapi.feature.companion.fx

/**
 * FX 面板（OpenDesign 稿 03 #overlay）的行点击语义——生产态（用户 2026-11-29 实机投诉：
 * 「再点一次不消失」「很多没反应」「sticker 找不到」）。
 *
 * 三条口径：
 * 1. **氛围类（[FxCategory.AMBIENCE]）= 可再点取消的循环**。选中态显示 ✓，再点发停止。
 *    氛围只有**一个槽位**：换第二条会把第一条换掉——渲染层本来就只画最近一条
 *    （叠帽约束），面板允许两个氛围同时「开」就是在谎报屏幕上有什么。
 * 2. **事件类 = 一次性重播**：每次点播一遍，没有 ✓（它不留在屏幕上，画个勾等于
 *    承诺一件不会发生的事）。
 * 3. **不可用的行点了不响应**（[FxRowAction.NONE]），原因由面板显示——「点了没反应」的
 *    正确形态是置灰 + 说明差在哪一步，而不是安静吞掉点击（投诉 3）。
 *
 * 停止不是新事件总线：[fxActiveAmbienceAfterTap] 回 null 时调用方只清循环槽位
 * （`CompanionRoute` 的 `fxLoopAssetId`），渲染层见槽位清空即停——不发 gesture。
 */
enum class FxRowAction {
    /** 氛围：起循环（发一次 gesture + 置循环槽）。 */
    PLAY,

    /** 氛围：再点当前选中的那条 → 停循环（清槽，不发 gesture）。 */
    STOP,

    /** 事件类：播一遍（发 gesture）。 */
    REPLAY,

    /** 不可用：什么都不发生（原因显示在行上）。 */
    NONE,
}

fun fxRowAction(assetId: String, activeAmbience: String?, enabled: Boolean = true): FxRowAction {
    if (!enabled) return FxRowAction.NONE
    val spec = FxAssets.lookup(assetId) ?: return FxRowAction.NONE
    return when {
        spec.category == FxCategory.AMBIENCE && assetId == activeAmbience -> FxRowAction.STOP
        spec.category == FxCategory.AMBIENCE -> FxRowAction.PLAY
        else -> FxRowAction.REPLAY
    }
}

/** 点完一行后循环槽位的新值（单槽：换氛围 = 换掉前一条；再点自己 = 清）。 */
fun fxActiveAmbienceAfterTap(assetId: String, current: String?, enabled: Boolean = true): String? {
    if (!enabled) return current
    val spec = FxAssets.lookup(assetId) ?: return current
    if (spec.category != FxCategory.AMBIENCE) return current
    return if (assetId == current) null else assetId
}

/**
 * 「用户贴纸」一节的一条候选（生产数据源 = 当前 her 详情的 stickers）。
 * fx 包不认识 her 协议（HerAssetItem 在 companion 包），这里只收 id + 名字——
 * 名字是服务端给的产品内容，没给退回 id（与 her 列表页「不编名字」同一口径）。
 */
data class HerStickerEntry(val assetId: String, val label: String)

/** 贴纸一节的四态（口径同 [com.openapi.ks.myapp.companion.PersonaLandingContent]：加载/失败/空/列表分开）。 */
enum class FxStickerSection { LOADING, FAILED, EMPTY, LIST }

/** 贴纸一节画哪一块：加载中 > 失败 > 空 > 列表。**空不是隐藏整节的理由**（生产口径 2026-11-29）。 */
fun fxStickerSection(loading: Boolean, failed: Boolean, stickerCount: Int): FxStickerSection = when {
    loading -> FxStickerSection.LOADING
    failed -> FxStickerSection.FAILED
    stickerCount <= 0 -> FxStickerSection.EMPTY
    else -> FxStickerSection.LIST
}

/**
 * 贴纸一节的行（radio）。[supportedIds] 是**崩溃闸**：`feature-camera-fx` 的
 * `CameraFxOverlayPolicy` 对 stickerAssetId 有 `require(id in StickerAssetIds.ALLOWED)`——
 * her 包可能上架端上没有 json 的新贴纸，直接喂进去就是运行时抛。认不出的 id 照样列出
 * （用户看得见她有什么），但置灰带原因，不假装能贴。
 */
fun fxUserStickerOptions(
    stickers: List<HerStickerEntry>,
    supportedIds: Set<String>,
    cameraAvailable: Boolean,
    cameraReason: String?,
): List<FxOption> = stickers.map { entry ->
    val supported = entry.assetId in supportedIds
    FxOption(
        assetId = entry.assetId,
        // label 兜底在这里而不是调用方：决策层不许把空标签递给 UI（没名字就报 id）。
        label = entry.label.trim().takeIf { it.isNotEmpty() } ?: entry.assetId,
        target = FxTarget.USER,
        category = FxCategory.EVENT_RESPONSE,
        gestureId = null,
        enabled = supported && cameraAvailable,
        unavailableReason = when {
            !supported -> UNSUPPORTED_STICKER_REASON
            !cameraAvailable -> cameraReason
            else -> null
        },
    )
}

/** 端上没有这条贴纸的资产（UI 侧按标记换 string 资源文案）。 */
const val UNSUPPORTED_STICKER_REASON: String = "FX_STICKER_UNSUPPORTED"

/**
 * 面板两节（稿 03 的分区顺序：HER 特效在前、用户贴纸在后）。
 * 标题由调用方传（生产文案走 string 资源，决策层不硬编码任何一种语言）——
 * 这里钉的是**分区顺序与每行的开/关态**，不是措辞。
 */
fun fxPanelSections(
    herOptions: List<FxOption>,
    userOptions: List<FxOption>,
    activeAmbience: String?,
    selectedSticker: String?,
    herSectionTitle: String,
    userSectionTitle: String,
): List<FxPanelSection> = listOf(
    FxPanelSection(
        title = herSectionTitle,
        rows = herOptions.map {
            FxPanelRow(
                assetId = it.assetId,
                label = it.label,
                // 氛围看循环槽；事件类不显示选中（一次性）。
                on = it.category == FxCategory.AMBIENCE && it.assetId == activeAmbience,
                enabled = it.enabled,
                reason = it.unavailableReason,
            )
        },
    ),
    FxPanelSection(
        title = userSectionTitle,
        rows = userOptions.map {
            FxPanelRow(
                assetId = it.assetId,
                label = it.label,
                on = it.assetId == selectedSticker,
                enabled = it.enabled,
                reason = it.unavailableReason,
            )
        },
    ),
)

data class FxPanelRow(
    val assetId: String,
    val label: String,
    /** 氛围 = 循环槽选中（再点会停）；事件 = 恒 false；贴纸 = radio 选中。 */
    val on: Boolean,
    val enabled: Boolean,
    val reason: String?,
)

data class FxPanelSection(val title: String, val rows: List<FxPanelRow>)
