package com.openapi.feature.video.screening.kernel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KernelFallbackTest {
    @Test fun `fallback tries each remaining kernel once`() {
        // 2026-12-02 起 VLC 插在 IJK 后：IJK 上游停维护，冷门片源的最后兜底换 libVLC。
        val tried = mutableSetOf(Kernel.EXO)
        assertEquals(Kernel.IJK, nextFallback(tried))
        tried += Kernel.IJK
        assertEquals(Kernel.VLC, nextFallback(tried))
        tried += Kernel.VLC
        assertEquals(Kernel.SYSTEM, nextFallback(tried))
        tried += Kernel.SYSTEM
        assertNull(nextFallback(tried))
    }

    @Test fun `candidate failure only claims previous kernel is playing when healthy`() {
        assertEquals("换到 IJK 失败：what=1 extra=-2；仍在 Exo 上播放", candidateFailureMessage(Kernel.IJK, Kernel.EXO, true, "what=1 extra=-2"))
        assertEquals("IJK 播放失败：what=1 extra=-2", candidateFailureMessage(Kernel.IJK, Kernel.EXO, false, "what=1 extra=-2"))
    }

    @Test fun `ijk errors retain both native codes`() {
        assertEquals("IJK 解码失败 (what=1, extra=-1004)", ijkFailureReason(1, -1004))
    }

    @Test fun `vlc 只进回退链不进偏好`() {
        // POC 裁决（2026-12-02）：VLC 不写 PlaybackEnginePrefs——-1 会被钳成 Exo，
        // 把用户真正的选择盖掉。设置页下拉（按 pref 索引）同样看不到它。
        assertEquals(-1, Kernel.VLC.pref)
        // 偏好里存过的任何合法值都不会解析成 VLC。
        for (saved in listOf(-2, -1, 0, 1, 2, 3, 4)) {
            assertTrue("pref=$saved 不该映射到 VLC", Kernel.ofPref(saved) != Kernel.VLC)
        }
    }

    @Test fun `内核切换写偏好的两处都要挡掉无偏好内核`() {
        // handoff/restore 的 persist 路径是写回全 App 偏好的唯一出口；新加的无偏好内核
        // （pref<0）若漏过守卫就会污染设置。源码守卫钉调用点，KernelHost 要 Context 构造不出。
        val src = File("src/main/java/com/openapi/feature/video/screening/kernel/KernelHost.kt").readText()
        assertEquals("handoff 写偏好要带 pref>=0 守卫", 1,
            Regex("""persist && kind\.pref >= 0""").findAll(src).count())
        assertEquals("restore 写偏好要带 pref>=0 守卫", 1,
            Regex("""slot\.kind\.pref >= 0""").findAll(src).count())
    }
}
