package com.openapi.ks.myapp.companion

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 字幕/波形让位态（设计稿 2026-11-30-callpage-interaction-design.md §2.3）。
 *
 * 「一屏只保留一组运动元素」在舞台变换场景的延伸：拖她时人是唯一运动元素，字幕与波形
 * 让位——**文字不位移、不改内容、滚动位置不动**（§2.3-3），只有带底衬底与 alpha 在动。
 * 驱动源 = stage 快照流（scale/offset + 时间戳），停手判据 = 快照连续 [STAGE_QUIET_MS]
 * 无变化。输入快照序列 → 让位态 / 衬底 alpha / 旧句系数，全是纯函数。
 */
class CaptionStageYieldTest {

    // ── 让位判据：变化中 = 让位；停 160ms = 回常态 ──────────────────────────

    @Test
    fun `static stage means normal state - no extra scrim, no dim`() {
        val frames = listOf(StageFrame(uptimeMs = 1_000, scale = 1f, offsetX = 0f, offsetY = 0f))
        assertEquals(StageYield.NORMAL, stageYieldFromSnapshots(frames, nowMs = 5_000))
        val v = yieldVisuals(StageYield.NORMAL)
        assertEquals(0f, v.bandScrimAlpha, 0f)
        assertEquals(1f, v.captionFactor, 0f)
        assertEquals(1f, v.waveFactor, 0f)
    }

    @Test
    fun `a single snapshot is an observation, not motion`() {
        // 刚进通话页（Live2D 默认 1.22 那一跳）不能凭空让位一次：没有「上一帧」就没有变化。
        val frames = listOf(StageFrame(uptimeMs = 100, scale = 1.22f, offsetX = 0f, offsetY = 0f))
        assertEquals(StageYield.NORMAL, stageYieldFromSnapshots(frames, nowMs = 100))
    }

    @Test
    fun `no frames at all means normal`() {
        assertEquals(StageYield.NORMAL, stageYieldFromSnapshots(emptyList(), nowMs = 10_000))
    }

    @Test
    fun `scale changing means yield - scrim deepens, old captions and wave back off`() {
        val frames = listOf(
            StageFrame(uptimeMs = 1_000, scale = 1f, offsetX = 0f, offsetY = 0f),
            StageFrame(uptimeMs = 1_050, scale = 1.3f, offsetX = 0f, offsetY = 0f),
        )
        assertEquals(StageYield.YIELD, stageYieldFromSnapshots(frames, nowMs = 1_050))
        // §2.3-2：带内 ~60% 黑衬底；旧句再乘 0.6；§2.3-4：波形再乘 0.5。
        val v = yieldVisuals(StageYield.YIELD)
        assertEquals(YIELD_BAND_SCRIM_ALPHA, v.bandScrimAlpha, 0f)
        assertEquals(0.60f, v.bandScrimAlpha, 0f)
        assertEquals(YIELD_CAPTION_FACTOR, v.captionFactor, 0f)
        assertEquals(0.6f, v.captionFactor, 0f)
        assertEquals(YIELD_WAVE_FACTOR, v.waveFactor, 0f)
        assertEquals(0.5f, v.waveFactor, 0f)
    }

    @Test
    fun `a pure pan (offsets only) counts as motion too`() {
        val offsetX = listOf(
            StageFrame(uptimeMs = 0, scale = 2f, offsetX = 10f, offsetY = 20f),
            StageFrame(uptimeMs = 40, scale = 2f, offsetX = 30f, offsetY = 20f),
        )
        assertEquals(StageYield.YIELD, stageYieldFromSnapshots(offsetX, nowMs = 40))
        val offsetY = listOf(
            StageFrame(uptimeMs = 0, scale = 2f, offsetX = 10f, offsetY = 20f),
            StageFrame(uptimeMs = 40, scale = 2f, offsetX = 10f, offsetY = 90f),
        )
        assertEquals(StageYield.YIELD, stageYieldFromSnapshots(offsetY, nowMs = 40))
    }

    @Test
    fun `hand still after 160ms restores normal, one ms earlier it does not`() {
        // 最后一跳在 t=100（t=200 那帧没变化）：静默不足 160ms 仍让位，满 160ms 回常态。
        val frames = listOf(
            StageFrame(uptimeMs = 0, scale = 1f, offsetX = 0f, offsetY = 0f),
            StageFrame(uptimeMs = 100, scale = 1.5f, offsetX = 0f, offsetY = 0f),
            StageFrame(uptimeMs = 200, scale = 1.5f, offsetX = 0f, offsetY = 0f),
        )
        assertEquals(StageYield.YIELD, stageYieldFromSnapshots(frames, nowMs = 259))
        assertEquals(StageYield.NORMAL, stageYieldFromSnapshots(frames, nowMs = 260))
        // 边界常量就是判据本身——改 STAGE_QUIET_MS 这两条断言跟着走。
        assertEquals(160L, STAGE_QUIET_MS)
    }

    @Test
    fun `the newest change wins when several happened in one stream`() {
        val frames = listOf(
            StageFrame(uptimeMs = 0, scale = 1f, offsetX = 0f, offsetY = 0f),
            StageFrame(uptimeMs = 100, scale = 1.5f, offsetX = 0f, offsetY = 0f),
            StageFrame(uptimeMs = 900, scale = 1.5f, offsetX = 40f, offsetY = 0f),
            StageFrame(uptimeMs = 1_000, scale = 1.5f, offsetX = 40f, offsetY = 0f),
        )
        // t=1010：距 t=900 的变化只有 110ms → 仍在让位（不能按 t=100 判「早静了」）。
        assertEquals(StageYield.YIELD, stageYieldFromSnapshots(frames, nowMs = 1_010))
        assertEquals(StageYield.NORMAL, stageYieldFromSnapshots(frames, nowMs = 1_060))
    }

    // ── 让位只改 alpha：最新句全亮、旧句整梯度退让、位置永不参与 ────────────

    @Test
    fun `newest caption stays fully bright in both states`() {
        assertEquals(1f, captionTargetAlpha(fromNewest = 0, yield = StageYield.NORMAL), 0f)
        assertEquals(1f, captionTargetAlpha(fromNewest = 0, yield = StageYield.YIELD), 0f)
    }

    @Test
    fun `older captions scale the existing 0-82 0-68 gradient`() {
        // 常态梯度保持现值（原 CaptionStack 的 0.82 / 0.68）。
        assertEquals(0.82f, captionTargetAlpha(fromNewest = 1, yield = StageYield.NORMAL), 1e-4f)
        assertEquals(0.68f, captionTargetAlpha(fromNewest = 2, yield = StageYield.NORMAL), 1e-4f)
        assertEquals(0.68f, captionTargetAlpha(fromNewest = 7, yield = StageYield.NORMAL), 1e-4f)
        // 让位态 = 现梯度 × 0.6（§2.3-2「在现有梯度基础上整体退让」，最新句除外）。
        assertEquals(0.82f * 0.6f, captionTargetAlpha(fromNewest = 1, yield = StageYield.YIELD), 1e-4f)
        assertEquals(0.68f * 0.6f, captionTargetAlpha(fromNewest = 2, yield = StageYield.YIELD), 1e-4f)
        assertEquals(0.68f * 0.6f, captionTargetAlpha(fromNewest = 7, yield = StageYield.YIELD), 1e-4f)
    }

    @Test
    fun `yield view model carries only alphas - no position or scroll terms`() {
        // §2.3-3「让位不改 followTail/滚动位置」在类型上的形状：让位对外只产出三个 alpha
        // 系数，没有任何 offset / x / y / scroll / position 字段——字幕的位移不进这条通道，
        // 所以「拖她时字幕跟着晃」不可能从这条通道发生（§2.3-1 的封死点）。
        val declared = YieldVisuals::class.java.declaredFields.filterNot { it.name.startsWith("$") }
        assertEquals(
            listOf("bandScrimAlpha", "captionFactor", "waveFactor"),
            declared.map { it.name },
        )
        assertEquals(3, declared.count { it.type == Float::class.javaPrimitiveType })
    }

    @Test
    fun `scrim animation is in the caption fade family`() {
        // §2.3-2：衬底加深动画 240ms，与字幕淡入 CAPTION_FADE_MS 同族（260ms）——同一次
        // 让位里衬底与句子要在同一拍读完，不能一个先到一个后到。
        assertEquals(240, YIELD_SCRIM_MS)
        assertEquals(true, kotlin.math.abs(CAPTION_FADE_MS - YIELD_SCRIM_MS) <= 40)
    }
}
