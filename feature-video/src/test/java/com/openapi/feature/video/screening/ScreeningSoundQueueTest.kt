package com.openapi.feature.video.screening

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户 2026-12-06 第 3 点「音乐播放 service 的 ui 不对，缺少了后一首」的钉子：
 * 通知栏的上一首/下一首由服务端自定义命令触发，队列镜像保证界面退出后也能换歌。
 */
class ScreeningSoundQueueTest {

    private val tracks = listOf(
        SoundTrackRef(0, "一", "https://x/1.mp3", "a"),
        SoundTrackRef(1, "二", "https://x/2.mp3", "b"),
        SoundTrackRef(2, "三", "https://x/3.mp3", "c"),
    )

    @After
    fun reset() {
        ScreeningSoundQueue.update(emptyList(), SoundPlaybackMode.LIST, -1)
    }

    @Test
    fun `列表循环的下一首从末尾回到第一首`() {
        ScreeningSoundQueue.update(tracks, SoundPlaybackMode.LIST, 2)
        assertEquals("https://x/1.mp3", ScreeningSoundQueue.next()?.fileUrl)
        assertEquals(0, ScreeningSoundQueue.index)
    }

    @Test
    fun `顺序播放在末尾没有下一首`() {
        ScreeningSoundQueue.update(tracks, SoundPlaybackMode.SEQUENTIAL, 2)
        assertNull(ScreeningSoundQueue.next())
    }

    @Test
    fun `上一首在队首没有前一首`() {
        ScreeningSoundQueue.update(tracks, SoundPlaybackMode.LIST, 0)
        assertNull(ScreeningSoundQueue.previous())
    }

    @Test
    fun `上一首沿队列后退`() {
        ScreeningSoundQueue.update(tracks, SoundPlaybackMode.LIST, 2)
        assertEquals("https://x/2.mp3", ScreeningSoundQueue.previous()?.fileUrl)
        assertEquals(1, ScreeningSoundQueue.index)
    }

    @Test
    fun `队列为空不崩也不给曲目`() {
        ScreeningSoundQueue.update(emptyList(), SoundPlaybackMode.LIST, -1)
        assertNull(ScreeningSoundQueue.next())
        assertNull(ScreeningSoundQueue.previous())
        assertNull(ScreeningSoundQueue.currentTrack())
    }

    @Test
    fun `服务端把通知配成上一首 播放暂停 下一首 三键`() {
        val service = File("src/main/java/com/openapi/feature/video/screening/ScreeningAudioService.kt").readText()
        assertTrue("上一首自定义键", service.contains("SCREENING_SOUND_ACTION_PREVIOUS, Bundle.EMPTY"))
        assertTrue("下一首自定义键", service.contains("SCREENING_SOUND_ACTION_NEXT, Bundle.EMPTY"))
        assertTrue("中央播放键", service.contains("setPlayerCommand(Player.COMMAND_PLAY_PAUSE)"))
        assertTrue("三键都进通知", service.contains("setMediaButtonPreferences(notificationButtons())"))
        assertTrue("按队列换歌", service.contains("ScreeningSoundQueue.next()"))
        assertTrue("按队列后退", service.contains("ScreeningSoundQueue.previous()"))
    }

    @Test
    fun `界面把队列同步给服务端 并跟随通知栏换歌`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningSound.kt").readText()
        assertTrue("同步队列", src.contains("ScreeningSoundQueue.update(tracks, playbackMode, currentIndex)"))
        assertTrue("通知栏换歌后选中项跟随", src.contains("onMediaItemTransition"))
    }

    @Test
    fun `曲目行尾有音符跳动 播放条有旋转唱片与播放页`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningSound.kt").readText()
        assertTrue("播放行尾均衡器", src.contains("NowPlayingEqualizer(playing = playing"))
        assertTrue("旋转唱片按钮", src.contains("SoundDiscButton("))
        assertTrue("唱片按播放状态旋转", src.contains("if (playing) angle = (angle + dt * 45f) % 360f"))
        assertTrue("全屏播放页", src.contains("private fun SoundPlayerPage("))
        assertTrue("播放页可收起", src.contains("BackHandler { onBack() }"))
    }
}
