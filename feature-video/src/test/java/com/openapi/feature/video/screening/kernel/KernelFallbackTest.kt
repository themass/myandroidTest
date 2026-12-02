package com.openapi.feature.video.screening.kernel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KernelFallbackTest {
    @Test fun `fallback tries each remaining kernel once`() {
        val tried = mutableSetOf(Kernel.EXO)
        assertEquals(Kernel.IJK, nextFallback(tried))
        tried += Kernel.IJK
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
}
