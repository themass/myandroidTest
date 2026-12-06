package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A24（后退直接退出 app）状态机返回判定。
 *
 * 根因：ScreeningHome 原来只在「频道内页」一层挂了 BackHandler，
 * 图集封面列表级 / 文字·声音馆选择器级自己深层的 BackHandler 在这些级是 disabled 的，
 * 返回键没人接 → 穿透到系统默认 → 结束任务回桌面。
 * 修复后的出口必须覆盖全部非根态、一次只清一层，且优先级与 `screen` 的 when 分支一致
 * （播放 > 频道内页 > 图集 > 文字馆 > 声音馆）。
 */
class ScreeningBackNavigationTest {

    @Test
    fun `根层（全部 flag 平）返回交回系统默认`() {
        assertEquals(ScreeningBackStep.NONE, step())
    }

    // —— 回归主体：开任务里判掉的那三种级，现在都必须有一层可退 ——

    @Test
    fun `图集封面列表级返回退回顾层 不再穿透退出`() {
        assertEquals(ScreeningBackStep.GALLERY, step(galleryOpen = true))
    }

    @Test
    fun `文字馆选择器级返回退回顾层`() {
        assertEquals(ScreeningBackStep.TEXT_HUB, step(textHubOpen = true))
    }

    @Test
    fun `声音馆选择器级返回退回顾层`() {
        assertEquals(ScreeningBackStep.SOUND_HUB, step(soundHubOpen = true))
    }

    @Test
    fun `频道内页返回退回顾层（原出口语义保留）`() {
        assertEquals(ScreeningBackStep.CHANNEL_PAGE, step(channelPageOpen = true))
    }

    // —— 播放器态：由内层无条件 BackHandler 消费，外层判成 PLAYER 供 enabled 排除 ——

    @Test
    fun `播放器态交还给播放器自己的出口 外层不抢`() {
        assertEquals(ScreeningBackStep.PLAYER, step(playing = true))
    }

    @Test
    fun `播放器在栈上时优先于其它任何层`() {
        assertEquals(ScreeningBackStep.PLAYER,
            step(playing = true, channelPageOpen = true, galleryOpen = true, textHubOpen = true, soundHubOpen = true))
    }

    // —— 播放页滑出必须垫真实下层（用户 2026-12-03「不要透明背景」源码守卫）——

    @Test
    fun `播放态也要算出真实下层页 不再给空底`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningActivity.kt").readText()
        // previousScreen 的 when 里 PLAYER 分支要真给页面对象（子页优先，否则频道栈顶/首页）。
        assertTrue("previousScreen 的 PLAYER 分支要算真实下层",
            Regex("""ScreeningBackStep\.PLAYER -> when \{[\s\S]{0,400}?else -> belowChannels""").containsMatchIn(src))
        // leaveList 要接住 PLAYER：右滑确认=退出播放页（清 selection），不再是 no-op。
        assertEquals("leaveList 要处理 PLAYER", 1,
            Regex("""ScreeningBackStep\.PLAYER -> selection = null""").findAll(src).count())
        // 系统返回离页走 back（转场状态机），不裸清状态绕过揭层动画。
        assertEquals("PlayScreen 的 onExit 要走 back", 1,
            Regex("""onExit = back, onSave""").findAll(src).count())
    }

    // —— 优先级与 `screen` when 分支一致：一次只退最上面一层 ——

    // —— 2026-12-06（items 7/12）：子页画在打开它的频道内页之上，返回先退子页 ——

    @Test
    fun `频道内页上打开图集时先退图集 不是退出整个频道`() {
        assertEquals(ScreeningBackStep.GALLERY, step(channelPageOpen = true, galleryOpen = true))
    }

    @Test
    fun `频道内页上打开文字馆时先退文字馆`() {
        assertEquals(ScreeningBackStep.TEXT_HUB, step(channelPageOpen = true, textHubOpen = true))
    }

    @Test
    fun `频道内页上打开声音馆时先退声音馆`() {
        assertEquals(ScreeningBackStep.SOUND_HUB, step(channelPageOpen = true, soundHubOpen = true))
    }

    @Test
    fun `子页下层页是当前频道内页 从首页打开才垫首页`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningActivity.kt").readText()
        assertTrue("子页下层页要取频道栈顶",
            src.contains("val belowChannels: Any = current?.let { channelStack.last() } ?: HomeScreen"))
        assertTrue("三个子馆的下层页都走 belowChannels",
            Regex("""ScreeningBackStep\.GALLERY, ScreeningBackStep\.TEXT_HUB, ScreeningBackStep\.SOUND_HUB -> belowChannels""")
                .containsMatchIn(src))
        // screen 的叠放顺序：子页必须排在频道内页之前，否则子页被盖住、返回退错层。
        val gallery = src.indexOf("gallery -> GalleryScreen(galleryChannel)\n        textHub")
        val channel = src.indexOf("current != null -> channelStack.last()")
        assertTrue("screen 里图集要排在频道内页之前", gallery in 0 until channel)
    }

    @Test
    fun `图集级优先于文字·声音馆级`() {
        assertEquals(ScreeningBackStep.GALLERY, step(galleryOpen = true, textHubOpen = true, soundHubOpen = true))
    }

    @Test
    fun `文字馆级优先于声音馆级`() {
        assertEquals(ScreeningBackStep.TEXT_HUB, step(textHubOpen = true, soundHubOpen = true))
    }

    private fun step(
        playing: Boolean = false,
        channelPageOpen: Boolean = false,
        galleryOpen: Boolean = false,
        textHubOpen: Boolean = false,
        soundHubOpen: Boolean = false,
    ) = screeningBackStep(playing, channelPageOpen, galleryOpen, textHubOpen, soundHubOpen)
}
