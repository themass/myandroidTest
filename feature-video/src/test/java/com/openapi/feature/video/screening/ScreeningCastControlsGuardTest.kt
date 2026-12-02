package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 投屏音量/倍速的源码守卫（用户 2026-12-03 点名：「倍速没效果」「声音太灵敏、无法静音」）。
 *
 * 根因都在「拿默认值硬调、不取证不校验」：
 * - 海信 VIDAA 的 TransportPlaySpeed 只声明 `1`，Play(Speed:2) 被静默忽略，
 *   界面还乐观显示 2× —— 必须按 SCPD 白名单拦 + CurrentSpeed 回读。
 * - 音量滑条按设备声明的范围画、吸附到档；静音走 SetMute 独立开关。
 * 解析层本体在 cast 模块有真样本单测（ScpdParseTest / RenderingControlTest），
 * 这里钉的是 UI 接线不退回旧行为。
 */
class ScreeningCastControlsGuardTest {

    private val playback = File("src/main/java/com/openapi/feature/video/screening/ScreeningPlayback.kt").readText()
    private val cast = File("src/main/java/com/openapi/feature/video/screening/ScreeningCast.kt").readText()

    @Test
    fun `投屏倍速要先过设备白名单再回读CurrentSpeed校验`() {
        // 白名单拦截：声明了且不含这一档，不发注定被忽略的请求。
        assertEquals("changeSpeed 里要查 castSpeeds 白名单", 1,
            Regex("""declared\.none""").findAll(playback).count())
        // 回读校验：setSpeed 成功后必须 currentSpeed 回读，失败/不符要说实话。
        assertEquals("要回读 CurrentSpeed", 1, Regex("""caster\.currentSpeed \{""").findAll(playback).count())
    }

    @Test
    fun `音量条按设备范围画并吸附到档`() {
        // valueRange 不能再写死 0f..100f（要按取证范围）。
        assertEquals("音量滑条不能再写死 0..100", 0, Regex("""valueRange = 0f\.\.100f""").findAll(playback).count())
        assertEquals("滑条要用取证范围", 1, Regex("""valueRange = castState\.volumeMin""").findAll(playback).count())
        // 拖动/± 都走 snappedVolume（吸附粒度 + 夹范围），不能裸发。
        assert(Regex("""castState\.snappedVolume\(""").findAll(playback).count() >= 2)
    }

    @Test
    fun `静音走SetMute独立开关`() {
        assertEquals("要有静音按钮调 setMute", 1, Regex("""setMute\(target\)""").findAll(playback).count())
        assertEquals("状态里要有 supportsMute/muted", 1, Regex("""var supportsMute""").findAll(cast).count())
    }

    @Test
    fun `投成功要取证能力`() {
        assertEquals("pick 成功后要 fetchCaps", 1, Regex("""caster\.fetchCaps""").findAll(cast).count())
        assertEquals("pick 成功后要读初始静音态", 1, Regex("""caster\.getMute""").findAll(cast).count())
    }
}
