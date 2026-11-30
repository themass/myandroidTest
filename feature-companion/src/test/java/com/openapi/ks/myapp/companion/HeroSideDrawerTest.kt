package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.Live2dWardrobeAxis
import com.openapi.ks.myapp.dh.Live2dWardrobeRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 工具盒行结构（设计稿 2026-11-30 §3.2/§3.4/§4.2 + D10 追加）：三段一行一动作、
 * 行尾当前值、禁用行必带原因槽（FxStickerPanelTest 钉的四态纪律推广）。
 *
 * 收编后工具盒是通话页唯一的「设置类」入口：WaveStyleMenu 退场（波形样式/粒子成行）、
 * 背景行点开 = 型 A sheet（原 CallThemePickerDialog 降级）、「形象」切换只有 SWITCH_MODEL
 * 一处、「实验室·人脸贴纸」进末段（生产口径沿用）、试听只在 debug 门。
 * D10：「特效测试」浮字收进关于调试段一行；her 版本 pill 在关于她段同语义一行。
 */
class HeroSideDrawerTest {

    private fun base(
        previewAvailable: Boolean = false,
        previewSpeaker: String? = null,
        captionsVisible: Boolean = true,
        theme: CallTheme = CallTheme.Default,
        voiceLabel: String? = null,
        wardrobeRows: List<Live2dWardrobeRow> = emptyList(),
        modelLabel: String? = null,
        modelSwitchEnabled: Boolean = false,
        modelSwitchHint: String? = null,
        waveStyleAvailable: Boolean = true,
        bottomStyle: BottomWaveStyle = BottomWaveStyle.Wave,
        particlesOn: Boolean = true,
        faceStickerAvailable: Boolean = false,
        faceStickerOn: Boolean = false,
        labFxAvailable: Boolean = false,
        herVersionLabel: String? = null,
    ) = heroDrawerRows(
        previewAvailable = previewAvailable,
        previewSpeaker = previewSpeaker,
        captionsVisible = captionsVisible,
        theme = theme,
        voiceLabel = voiceLabel,
        wardrobeRows = wardrobeRows,
        modelLabel = modelLabel,
        modelSwitchEnabled = modelSwitchEnabled,
        modelSwitchHint = modelSwitchHint,
        waveStyleAvailable = waveStyleAvailable,
        bottomStyle = bottomStyle,
        particlesOn = particlesOn,
        faceStickerAvailable = faceStickerAvailable,
        faceStickerOn = faceStickerOn,
        labFxAvailable = labFxAvailable,
        herVersionLabel = herVersionLabel,
    )

    // ── 三段结构（关于她 / 关于画面 / 关于调试）─────────────────────────────

    @Test
    fun `release build shows the picture section with caption style particles background`() {
        val rows = base()
        assertEquals(
            listOf(
                DrawerSection.PICTURE, DrawerSection.PICTURE, DrawerSection.PICTURE, DrawerSection.PICTURE,
            ),
            rows.map { it.section },
        )
        assertEquals(
            listOf(
                DrawerAction.TOGGLE_CAPTIONS, DrawerAction.WAVE_STYLE,
                DrawerAction.PARTICLES, DrawerAction.THEME,
            ),
            rows.map { it.action },
        )
        assertEquals(listOf("字幕 · 开", "波形样式 · 叠浪", "粒子 · 开", "背景 · 深海"), rows.map { it.label })
    }

    @Test
    fun `sections order her then picture then debug`() {
        val wardrobe = listOf(Live2dWardrobeRow(Live2dWardrobeAxis.TOP, "上衣", "睡衣"))
        val rows = base(
            previewAvailable = true, voiceLabel = "痣妖姐姐", wardrobeRows = wardrobe,
            modelLabel = "demo", modelSwitchEnabled = true,
            faceStickerAvailable = true, labFxAvailable = true, herVersionLabel = "live2d-linche-v1",
        )
        val order = rows.map { it.section }.distinct()
        assertEquals(listOf(DrawerSection.HER, DrawerSection.PICTURE, DrawerSection.DEBUG), order)
        assertEquals(
            listOf(
                DrawerAction.SWITCH_MODEL, DrawerAction.WARDROBE_AXIS,
                DrawerAction.HER_VERSION, DrawerAction.VOICE,
                DrawerAction.TOGGLE_CAPTIONS, DrawerAction.WAVE_STYLE,
                DrawerAction.PARTICLES, DrawerAction.THEME,
                DrawerAction.LISTEN_USER, DrawerAction.LISTEN_AI,
                DrawerAction.FACE_STICKER, DrawerAction.LAB_FX,
            ),
            rows.map { it.action },
        )
    }

    // ── 关于她：换形象只有一个入口；版本行是 truth 展示不是动作 ─────────────

    @Test
    fun `model switch row appears when label set - only entry point`() {
        val rows = base(modelLabel = "demo", modelSwitchEnabled = true)
        val switches = rows.filter { it.action == DrawerAction.SWITCH_MODEL }
        assertEquals(1, switches.size)
        assertEquals("换形象 · demo →", switches.first().label)
        assertTrue(switches.first().enabled)
    }

    @Test
    fun `single model build shows the hint as the disabled row reason`() {
        val rows = base(modelLabel = "demo", modelSwitchEnabled = false, modelSwitchHint = "只推了这一个形象")
        val row = rows.first { it.action == DrawerAction.SWITCH_MODEL }
        assertEquals(false, row.enabled)
        // 四态纪律：enabled=false 必带原因槽（不藏在 label 里）。
        assertEquals("只推了这一个形象", row.unavailableReason)
    }

    @Test
    fun `wardrobe rows sit in the her section with current value at row end`() {
        val wardrobe = listOf(
            Live2dWardrobeRow(Live2dWardrobeAxis.TOP, "上衣", "睡衣"),
            Live2dWardrobeRow(Live2dWardrobeAxis.UNDERWEAR, "内衣", "待素材",
                enabled = false, disabledReason = "需要 Cubism 重制"),
        )
        val rows = base(wardrobeRows = wardrobe)
        val w = rows.filter { it.action == DrawerAction.WARDROBE_AXIS }
        // 启用行行尾是当前值；禁用行行尾换成原因（§3.4「不隐藏、显示原因」——抽屉只渲染
        // label，所以原因必须落在 label 尾部，同时 unavailableReason 槽可断言）。
        assertEquals(listOf("上衣 · 睡衣", "内衣 · 需要 Cubism 重制"), w.map { it.label })
        assertEquals(Live2dWardrobeAxis.TOP, w[0].wardrobeAxis)
        assertTrue(w[0].enabled)
        assertEquals(false, w[1].enabled)
        assertEquals("需要 Cubism 重制", w[1].unavailableReason)
        assertTrue(w.all { it.section == DrawerSection.HER })
    }

    @Test
    fun `voice row is read-only with the interface reason`() {
        val noVoice = base(voiceLabel = null)
        assertTrue(noVoice.none { it.action == DrawerAction.VOICE })
        val rows = base(voiceLabel = "痣妖姐姐")
        val voice = rows.first { it.action == DrawerAction.VOICE }
        assertEquals("声音 · 痣妖姐姐", voice.label)
        assertEquals(false, voice.enabled)
        assertNotNull(voice.unavailableReason)
    }

    @Test
    fun `her version row mirrors the bottom pill semantics in the her section`() {
        // D10：版本 pill 语义不变、页面位置保留；工具盒「关于她」段同语义出现一行。
        val rows = base(herVersionLabel = "live2d-linche-v1")
        val v = rows.first { it.action == DrawerAction.HER_VERSION }
        assertEquals("在岗版本 · live2d-linche-v1", v.label)
        assertEquals(DrawerSection.HER, v.section)
        // 信息行不是禁用动作：没有「为什么不能点」，它压根不是按钮。
        assertEquals(false, v.enabled)
        assertEquals(true, v.informational)
        val none = base(herVersionLabel = null)
        assertTrue(none.none { it.action == DrawerAction.HER_VERSION })
    }

    // ── 关于画面：样式/粒子从 WaveStyleMenu 收编，行尾当前值 ────────────────

    @Test
    fun `wave style row carries the current bottom style`() {
        val rows = base(bottomStyle = BottomWaveStyle.Bars)
        val s = rows.first { it.action == DrawerAction.WAVE_STYLE }
        assertEquals("波形样式 · 竖条", s.label)
        assertTrue(s.enabled)
    }

    @Test
    fun `particles row is a toggle with current state at row end`() {
        val on = base(particlesOn = true).first { it.action == DrawerAction.PARTICLES }
        assertEquals("粒子 · 开", on.label)
        assertTrue(on.enabled)
        val off = base(particlesOn = false).first { it.action == DrawerAction.PARTICLES }
        assertEquals("粒子 · 关", off.label)
    }

    @Test
    fun `no wave channel means no style rows at all`() {
        val rows = base(waveStyleAvailable = false)
        assertTrue(rows.none { it.action == DrawerAction.WAVE_STYLE })
        assertTrue(rows.none { it.action == DrawerAction.PARTICLES })
    }

    @Test
    fun `background row still opens the picker - now a sheet not a dialog`() {
        val preset = base(theme = CallTheme.Presets.first { it.id == "warm_night" })
        val themeRow = preset.first { it.action == DrawerAction.THEME }
        assertEquals("背景 · 暖夜", themeRow.label)
        assertEquals(false, themeRow.active)
        val custom = base(theme = customCallTheme(120f))
        val customRow = custom.first { it.action == DrawerAction.THEME }
        assertEquals("背景 · 自定义 120°", customRow.label)
        assertEquals(true, customRow.active)
    }

    // ── 关于调试：试听只在 debug 门；人脸贴纸沿用现口径；特效测试收编 ───────

    @Test
    fun `debug build lists both listen clips in the debug section`() {
        val rows = base(previewAvailable = true, captionsVisible = false)
        val dbg = rows.filter { it.section == DrawerSection.DEBUG }
        assertEquals(listOf(DrawerAction.LISTEN_USER, DrawerAction.LISTEN_AI), dbg.map { it.action })
        assertEquals(listOf("▶ 用户试听", "▶ AI 试听"), dbg.map { it.label })
    }

    @Test
    fun `playing clip row turns into a stop button`() {
        val rows = base(previewAvailable = true, previewSpeaker = "ai")
        assertEquals("▶ 用户试听", rows.first { it.action == DrawerAction.LISTEN_USER }.label)
        val ai = rows.first { it.action == DrawerAction.LISTEN_AI }
        assertEquals("■ 停止 AI 试听", ai.label)
        assertEquals(true, ai.active)
    }

    @Test
    fun `face sticker row follows the existing lab gate`() {
        val rows = base(faceStickerAvailable = true, faceStickerOn = true)
        val s = rows.first { it.action == DrawerAction.FACE_STICKER }
        assertEquals("人脸贴纸 · 开", s.label)
        assertTrue(s.section == DrawerSection.DEBUG)
        val off = base(faceStickerAvailable = true, faceStickerOn = false)
            .first { it.action == DrawerAction.FACE_STICKER }
        assertEquals("人脸贴纸 · 关", off.label)
        // 现生产口径：入口没接线（非 lab）就没有行——逻辑沿用，别改相机链路。
        val none = base(faceStickerAvailable = false)
        assertTrue(none.none { it.action == DrawerAction.FACE_STICKER })
    }

    @Test
    fun `lab fx test row replaces the floating text entry`() {
        val rows = base(labFxAvailable = true)
        val fx = rows.first { it.action == DrawerAction.LAB_FX }
        assertEquals("特效测试", fx.label)
        assertEquals(DrawerSection.DEBUG, fx.section)
        val none = base(labFxAvailable = false)
        assertTrue(none.none { it.action == DrawerAction.LAB_FX })
    }

    // ── 四态纪律：一切禁用动作行必有非空原因 ────────────────────────────────

    @Test
    fun `every disabled action row carries a non-empty reason`() {
        val rows = base(
            previewAvailable = true, voiceLabel = "痣妖姐姐",
            wardrobeRows = listOf(
                Live2dWardrobeRow(Live2dWardrobeAxis.TOP, "上衣", "待素材",
                    enabled = false, disabledReason = "素材未推送"),
            ),
            modelLabel = "demo", modelSwitchEnabled = false,
            faceStickerAvailable = true, labFxAvailable = true, herVersionLabel = "x",
        )
        val disabledActions = rows.filter { !it.enabled && !it.informational }
        assertTrue(disabledActions.isNotEmpty())
        disabledActions.forEach { row ->
            assertNotNull("$row 缺 unavailableReason", row.unavailableReason)
            assertTrue(
                "$row 原因为空",
                !row.unavailableReason.isNullOrBlank(),
            )
        }
    }

    // ── 面板高度（§3.5：固定 248dp → 屏高−40%）──────────────────────────────

    @Test
    fun `panel max height is screen height minus forty percent`() {
        // 2400px 屏 → 1440px 上限；行数增长不裁切。
        assertEquals(1440f, drawerPanelMaxPx(screenHeightPx = 2400f), 0f)
        assertEquals(0f, drawerPanelMaxPx(screenHeightPx = 0f), 0f)
    }
}
