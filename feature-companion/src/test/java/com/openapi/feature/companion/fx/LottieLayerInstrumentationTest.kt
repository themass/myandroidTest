package com.openapi.feature.companion.fx

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lottie 特效层的**仪器**钉子（2026-11-30，协调线装机走查指出的对称缺口）。
 *
 * 走查现场：10 条非 FULL 特效要在默认 1.22 态下逐条确认可见，但这条层**只有失败日志**
 * （prewarm failed / dedupe / drop）——成功路径一行不打。于是「这条特效没显示」只能是
 * 「素材没加载 / 策略挡了 / 画了看不见」三选一猜，只能靠像素差分（而贴脸特效的像素差分
 * 又常被角色本身的颜色淹没，cat_ears 那条就是这么卡在「未确证」的）。
 *
 * 粒子通道那轮已经确立同一条纪律：**成功路径也必须自证**。这里把同一口径钉到 Lottie 层。
 */
class LottieLayerInstrumentationTest {

    @Test
    fun `prewarm reports how many assets became usable`() {
        val src = readMainSource("fx/LottieFxLayer.kt")
        // 汇总行：没有它，某条不显示时连「素材可用吗」都答不出来。
        assertTrue("缺 prewarm 汇总日志", src.contains("prewarm done:"))
        // 失败仍必须带原因（fx_sakura/fx_sunlight 那轮的教训）。
        assertTrue("prewarm 失败没带 parser 原因", src.contains("cause="))
    }

    @Test
    fun `a trigger and a gate decision both leave a line`() {
        val src = readMainSource("fx/LottieFxLayer.kt")
        assertTrue("缺触发日志", src.contains("\"trigger \$gestureId seq=\$gestureSeq"))
        assertTrue("SKIP 不打日志", src.contains("skip \${effect.assetId} mode="))
        assertTrue("SKIP 少了 reason", src.contains("reason=\${decision.reason}"))
        assertTrue(
            "SKIP 少了降级入参快照",
            src.contains("particles=\$particles reducedMotion=\$reducedMotion"),
        )
    }

    @Test
    fun `the render start reports where on screen it landed`() {
        val src = readMainSource("fx/LottieFxLayer.kt")
        assertTrue("缺渲染启动日志", src.contains("\"render \${effect.assetId}"))
        // 落位盒 + 跟随快照都要报：走查据此知道该盯屏幕哪一块（贴头部的特效看错区域=假阴性），
        // 也能看出跟随变换是否真在生效（stage=1.22x）。
        assertTrue("没报落位盒", src.contains("box=["))
        assertTrue("没报跟随快照", src.contains("stage=\${stage.scale}"))
    }

    private fun readMainSource(relative: String): String {
        val roots = listOf(
            "src/main/java/com/openapi/feature/companion/",
            "src/main/java/com/openapi/ks/myapp/",
            "../feature-companion/src/main/java/com/openapi/feature/companion/",
            "../feature-companion/src/main/java/com/openapi/ks/myapp/",
        )
        val hit = roots.map { File(it, relative) }.firstOrNull { it.isFile }
        requireNotNull(hit) { "读不到源码 $relative（试了 ${roots.size} 个根）" }
        return hit.readText()
    }
}
