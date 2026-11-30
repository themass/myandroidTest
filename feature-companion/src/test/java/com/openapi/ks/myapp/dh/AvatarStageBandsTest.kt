package com.openapi.ks.myapp.dh

import com.openapi.ks.myapp.companion.HANDLE_HEIGHT_DP
import com.openapi.ks.myapp.companion.HANDLE_WIDTH_DP
import com.openapi.ks.myapp.companion.HERO_BOTTOM_SCRIM_DP
import com.openapi.ks.myapp.companion.HERO_CONTROL_BAR_DP
import com.openapi.ks.myapp.companion.HERO_TOP_SCRIM_DP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通话页触点分区 + 冻结（设计稿 2026-11-30-callpage-interaction-design.md §2.2/§2.4/§2.5）。
 *
 * 「拖动数字人和对话冲突」的正题：**哪些屏幕区域属于舞台**从未被定义过——判定器挂在
 * 引擎视口上，等于「除顶栏/底排外全是舞台」，字幕带也是舞台，翻字幕就在拖她。
 * 裁决是把三条水平带画出来（R1 落带即定身份），唯一判定器（AvatarStageTransform）
 * 内部仲裁**一字不改**，只在入口加带界与冻结开关（§5：2026-11-23「捏合必死」战果不可回退）。
 *
 * 带界只用既有 dp 常量表达（HERO_TOP_SCRIM_DP / HERO_BOTTOM_SCRIM_DP+HERO_CONTROL_BAR_DP），
 * 不新增魔法数；density=1f 时 dp 数值 == px，边界就是常量本身。
 */
class AvatarStageBandsTest {

    // ── bandOf：三条水平带，边界用 dp 常量钉死 ──────────────────────────────

    @Test
    fun `down on the top scrim belongs to the info band not the stage`() {
        // 带 1 = 顶栏区，高度就是顶 scrim 高（HERO_TOP_SCRIM_DP）：防止把 header 卡当成「人物的一部分」拖走。
        assertEquals(StageBand.INFO, bandOf(y = 0f, viewportH = 2400f, density = 1f))
        assertEquals(StageBand.INFO, bandOf(y = HERO_TOP_SCRIM_DP - 1f, viewportH = 2400f, density = 1f))
        assertEquals(StageBand.STAGE, bandOf(y = HERO_TOP_SCRIM_DP, viewportH = 2400f, density = 1f))
    }

    @Test
    fun `reading band spans the bottom scrim above the control bar`() {
        // 带 3 = 阅读带（字幕+波形）：垂直范围 = VoiceStage 底部渐变遮罩本身
        // （HERO_BOTTOM_SCRIM_DP 在底排 HERO_CONTROL_BAR_DP 之上），与绘制矩形同源（R3：带界即命中界）。
        val top = 2400f - (HERO_BOTTOM_SCRIM_DP + HERO_CONTROL_BAR_DP)
        assertEquals(StageBand.STAGE, bandOf(y = top - 1f, viewportH = 2400f, density = 1f))
        assertEquals(StageBand.READING, bandOf(y = top, viewportH = 2400f, density = 1f))
        assertEquals(StageBand.READING, bandOf(y = 2399f, viewportH = 2400f, density = 1f))
    }

    @Test
    fun `band bounds are density independent`() {
        // 真机 px：dp 常量 × density。带界不能按 px 写死（不同 dpi 会漂）。
        val d = 2.75f
        val vh = 2400f
        // 边界语义与 density=1 用例一致：带 2 从其上界开始（y == 顶 scrim 高已是舞台带）。
        assertEquals(StageBand.INFO, bandOf(y = HERO_TOP_SCRIM_DP * d - 1f, viewportH = vh, density = d))
        assertEquals(StageBand.STAGE, bandOf(y = HERO_TOP_SCRIM_DP * d, viewportH = vh, density = d))
        assertEquals(StageBand.READING, bandOf(y = vh - HERO_CONTROL_BAR_DP * d, viewportH = vh, density = d))
        assertEquals(StageBand.STAGE, bandOf(y = vh - (HERO_BOTTOM_SCRIM_DP + HERO_CONTROL_BAR_DP) * d - 1f, viewportH = vh, density = d))
    }

    // ── R3：工具列（收纳盒把手）自成一档 ────────────────────────────────────

    @Test
    fun `drawer handle rectangle is its own tool band across all three bands`() {
        val vw = 1080f
        val vh = 2400f
        // 把手贴右缘、垂直居中（HeroSideDrawer align CenterEnd）：其矩形内全部 clickable，舞台不接收。
        assertEquals(StageBand.TOOL, toolColumnBandOf(vw - 1f, vh / 2f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP))
        assertEquals(
            StageBand.TOOL,
            toolColumnBandOf(vw - HANDLE_WIDTH_DP, vh / 2f - HANDLE_HEIGHT_DP / 2f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP),
        )
        // 矩形外回落普通带判定（把手宽窄有界，不许把整条右缘都吞成工具列）。
        assertEquals(StageBand.STAGE, toolColumnBandOf(vw - HANDLE_WIDTH_DP - 1f, vh / 2f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP))
        assertEquals(StageBand.STAGE, toolColumnBandOf(vw - 1f, vh / 2f + HANDLE_HEIGHT_DP / 2f + 1f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP))
        assertEquals(StageBand.READING, toolColumnBandOf(vw - 1f, vh - 1f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP))
        assertEquals(StageBand.INFO, toolColumnBandOf(vw - 1f, 0f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP))
    }

    // ── §2.4 冻结：键盘升起 / 换形象进行中 → 判定器整体冻结 ──────────────────

    @Test
    fun `composer open or model swap freezes the stage decider`() {
        assertTrue(stageGesturesFrozen(composerOpen = true, swapping = false))
        assertTrue(stageGesturesFrozen(composerOpen = false, swapping = true))
        assertTrue(stageGesturesFrozen(composerOpen = true, swapping = true))
        assertFalse(stageGesturesFrozen(composerOpen = false, swapping = false))
    }

    // ── 判定器入口闸门（经入口的回归例）────────────────────────────────────

    @Test
    fun `reading band down never reaches tap or pan arbitration`() {
        // 回归（§2.5-2「翻字幕不误触她」）：字幕带内落指在**判定器入口**就被挡下——
        // 闸门不放行，这笔永远走不到 pan 步进（stage scale/offset 不变）也走不到
        // 抬手 tap 仲裁（onTap 不会被调），纵滑原样落给字幕 LazyColumn。
        val vw = 1080f
        val vh = 2400f
        // 字幕浮层的落点：bottom padding = HERO_CONTROL_BAR_DP + 110f，高上限 150dp（CompanionCallScreen :1494），
        // 取带中段一个点——整条字幕带都落在 READING 里。
        val captionDown = vh - (HERO_CONTROL_BAR_DP + 110f + 75f)
        val band = toolColumnBandOf(vw / 2f, captionDown, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP)
        assertEquals(StageBand.READING, band)
        assertFalse(stageGestureGate(band, enabled = true))
        // 带 1 同样被挡（header 卡不能被当人物拖走）。
        assertFalse(stageGestureGate(toolColumnBandOf(vw / 2f, 40f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP), enabled = true))
        // 工具列被挡（R3）。
        assertFalse(stageGestureGate(toolColumnBandOf(vw - 1f, vh / 2f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP), enabled = true))
        // 带 2 语义一字不改：闸门在舞台带放行，之后的仲裁仍是既有唯一判定器。
        assertTrue(stageGestureGate(toolColumnBandOf(vw / 2f, vh / 2f, vw, vh, 1f, HANDLE_WIDTH_DP, HANDLE_HEIGHT_DP), enabled = true))
        // 冻结期（§2.4-4「打字期冻结」/ §2.5-5 换形象冻结）：带 2 的合法落指也不响应。
        assertFalse(stageGestureGate(StageBand.STAGE, enabled = false))
    }
}
