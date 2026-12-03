package com.openapi.feature.video.screening.kernel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放请求头（Referer/User-Agent）——用户 2026-12-03「所有视频都播不出来」的取证结论之一：
 * 旧页面（`VideoUtil.headersForRecommend`）一直带 Referer + 浏览器 UA，放映场四个内核
 * 以前全部裸发。这里钉两件事：
 * 1. referer 选择规则（来源站 baseurl 优先、退回播放地址站点根、本地源无 referer）；
 * 2. 四个内核的 open 都要真把 headers 传进去（源码守卫——KernelPlayer 要 Context，构造不出）。
 */
class PlayHeadersTest {

    @Test
    fun `referer 优先用服务端来源站并补尾斜杠`() {
        assertEquals(
            "https://hsex.tv/",
            playReferer("https://cdn.hdcdn.store/1796258573/hls/1215247/index.m3u8", "https://hsex.tv"),
        )
        assertEquals(
            "https://hsex.tv/",
            playReferer("https://cdn.hdcdn.store/1796258573/hls/1215247/index.m3u8", "https://hsex.tv/"),
        )
    }

    @Test
    fun `没有来源站时按播放地址自身站点根`() {
        assertEquals(
            "https://s1.1080pzy.co/",
            playReferer("https://s1.1080pzy.co/20210826/5YhZ1q36/index.m3u8", null),
        )
        // baseurl 不是 http（脏数据）也退回播放地址根
        assertEquals(
            "https://s1.1080pzy.co/",
            playReferer("https://s1.1080pzy.co/20210826/5YhZ1q36/index.m3u8", "ftp://x"),
        )
    }

    @Test
    fun `本地源没有 referer`() {
        assertNull(playReferer("file:///sdcard/movie.mp4", null))
        assertNull(playReferer("content://media/external/video/1", "https://hsex.tv/"))
    }

    @Test
    fun `headersForPlay 恒带浏览器 UA 与 referer`() {
        val h = headersForPlay("https://cdn.hdcdn.store/a/index.m3u8", "https://hsex.tv/")
        assertEquals("https://hsex.tv/", h.referer)
        assertTrue("UA 要是浏览器串", h.userAgent.startsWith("Mozilla/5.0"))
    }

    @Test
    fun `四个内核的 open 都要吃到 headers`() {
        // 只补 Exo 不够：兜底换到 IJK/VLC/系统又会裸发（同一条失败链换内核不换身份）。
        // 各实现都要在 open 里用 headers（HTTP 头真传进去），源码守卫钉调用点。
        val exo = File("src/main/java/com/openapi/feature/video/screening/kernel/KernelImpls.kt").readText()
        val vlc = File("src/main/java/com/openapi/feature/video/screening/kernel/VLCKernel.kt").readText()
        // Exo：DefaultHttpDataSource 带上默认请求头
        assertEquals("Exo 要装带 Referer 的 HttpDataSource", 1,
            Regex("""setDefaultRequestProperties""").findAll(exo).count())
        // Exo 1.10：Builder 上没有 setHttpDataSourceFactory——数据源工厂要经
        // setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(...))) 挂进去。
        assertEquals("Exo 工厂要挂进 setMediaSourceFactory", 1,
            Regex("""setMediaSourceFactory""").findAll(exo).count())
        // IJK：FFmpeg 的 FORMAT headers 选项（"Referer: …\r\nUser-Agent: …\r\n"）
        // findAll 返回 Iterable<MatchResult>，isNotEmpty 只在 Collection 上——转 list 再判。
        assertTrue("IJK 要带 headers 选项", Regex(""""headers"""").findAll(exo).toList().isNotEmpty())
        assertTrue("IJK headers 里要拼 Referer", Regex("""Referer: """).findAll(exo).toList().isNotEmpty())
        // VLC：http-referrer / http-user-agent
        assertTrue("VLC 要带 http-referrer", Regex("""http-referrer""").findAll(vlc).toList().isNotEmpty())
        assertTrue("VLC 要带 http-user-agent", Regex("""http-user-agent""").findAll(vlc).toList().isNotEmpty())
    }
}
