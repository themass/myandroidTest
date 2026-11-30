package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FX 面板「用户贴纸」一节的决策钉（OpenDesign 03 #overlay 第二节 + 生产口径 2026-11-29）。
 *
 * 1. **四态齐**：加载 > 失败 > 空 > 列表。空态不是隐藏整节的理由——用户投诉
 *    「sticker 找不到」的一半原因是看不见这一节存在；
 * 2. **[fxUserStickerOptions] 的 supportedIds 是崩溃闸**：相机模块的
 *    `CameraFxOverlayPolicy` 对 stickerAssetId 有 `require(id in StickerAssetIds.ALLOWED)`，
 *    her 包上架端上没有 json 的新贴纸时直接喂进去就是运行时抛。认不出的必须
 *    enabled=false 带 UNSUPPORTED 原因（列出来但不假装能贴）；
 * 3. 两节顺序按稿：HER 特效在前、用户贴纸在后；标题由调用方传（文案走 string 资源）。
 */
class FxStickerPanelTest {

    // ---- 四态 ----

    @Test
    fun `section states - loading beats failed beats empty beats list`() {
        assertEquals(FxStickerSection.LOADING, fxStickerSection(loading = true, failed = true, stickerCount = 3))
        assertEquals(FxStickerSection.FAILED, fxStickerSection(loading = false, failed = true, stickerCount = 3))
        assertEquals(FxStickerSection.EMPTY, fxStickerSection(loading = false, failed = false, stickerCount = 0))
        assertEquals(FxStickerSection.LIST, fxStickerSection(loading = false, failed = false, stickerCount = 2))
    }

    // ---- 崩溃闸 ----

    private val stickers = listOf(
        HerStickerEntry(CameraStickers.CROWN, "皇冠"),
        // her 包新上的一条：端上没有 fx json。
        HerStickerEntry("sticker_next_season", ""),
    )

    @Test
    fun `unknown sticker ids are listed but never enabled - camera require would throw`() {
        val options = fxUserStickerOptions(
            stickers = stickers,
            supportedIds = CameraStickers.ALL.toSet(),
            cameraAvailable = true,
            cameraReason = null,
        )
        assertEquals(2, options.size)
        val known = options.first { it.assetId == CameraStickers.CROWN }
        assertTrue("白名单内 + 相机已开 → 可选", known.enabled)
        val unknown = options.first { it.assetId == "sticker_next_season" }
        assertFalse("端上没有的素材不得可点（相机侧 require 会抛）", unknown.enabled)
        assertEquals(UNSUPPORTED_STICKER_REASON, unknown.unavailableReason)
    }

    @Test
    fun `camera off dims the whole section with the reason instead of hiding it`() {
        val options = fxUserStickerOptions(
            stickers = stickers,
            supportedIds = CameraStickers.ALL.toSet(),
            cameraAvailable = false,
            cameraReason = "FX_CAMERA_OFF",
        )
        assertTrue(options.none { it.enabled })
        // 已知素材的原因=相机；未知的原因=缺素材（两个原因不能混，修法不同）。
        assertEquals("FX_CAMERA_OFF", options.first { it.assetId == CameraStickers.CROWN }.unavailableReason)
        assertEquals(UNSUPPORTED_STICKER_REASON, options.first { it.assetId == "sticker_next_season" }.unavailableReason)
    }

    @Test
    fun `label falls back to the id when the server gave no name`() {
        val options = fxUserStickerOptions(stickers, CameraStickers.ALL.toSet(), true, null)
        assertEquals("皇冠", options.first { it.assetId == CameraStickers.CROWN }.label)
        assertEquals("sticker_next_season", options.first { it.assetId == "sticker_next_season" }.label)
    }

    // ---- 分区顺序与行态 ----

    @Test
    fun `sections follow the design order with titles supplied by the caller`() {
        val sections = fxPanelSections(
            herOptions = StageFxOptions.options(FxTarget.HER),
            userOptions = fxUserStickerOptions(stickers, CameraStickers.ALL.toSet(), true, null),
            activeAmbience = FxAssets.SNOW,
            selectedSticker = CameraStickers.CROWN,
            herSectionTitle = "HER 舞台特效",
            userSectionTitle = "用户贴纸",
        )
        assertEquals(listOf("HER 舞台特效", "用户贴纸"), sections.map { it.title })
        assertEquals(
            "HER 节必须列全白名单（含不可播的，置灰带原因）",
            // 6a 粒子通道条目在转正取数前不进正式面板（默认 particleEnabled=false）——
            // 「列全」钉的是 Lottie 通道；门开可见性钉在 StageParticleChannelTest。
            FxAssets.all.filter { !it.particleChannel }.map { it.assetId },
            sections[0].rows.map { it.assetId },
        )
        // 氛围槽：只有选中那一条 on；事件类永远不 on。
        assertEquals(listOf(FxAssets.SNOW), sections[0].rows.filter { it.on }.map { it.assetId })
        assertEquals(listOf(CameraStickers.CROWN), sections[1].rows.filter { it.on }.map { it.assetId })
    }
}
