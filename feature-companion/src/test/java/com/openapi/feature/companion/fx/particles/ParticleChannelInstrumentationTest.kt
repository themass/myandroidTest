package com.openapi.feature.companion.fx.particles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 粒子通道**仪器**的钉子（2026-11-30，协调线 b 段三轮读数有效性存疑）。
 *
 * 起因：设备上「蝴蝶不可见」，而这条层此前**一行日志都没有**——「日志零 ParticleFx 痕迹」
 * 既不能证明没画，也不能证明没触发，因为仪器本身不在。现在三层都可观察：
 * 触发（含词表命中）、闸决策（SKIP 带 reason 与三条入参快照）、运行心跳（live 点数 +
 * Canvas 真画过没有 + 锚盒/点径 px）。这里钉纯函数部分与「日志真的存在」。
 */
class ParticleChannelInstrumentationTest {

    @Test
    fun `heartbeat fires every two seconds and never early`() {
        // 首帧（lastBeat=-2000）必须立刻打一条，之后严格 2s 一条。
        assertTrue(heartbeatDue(16L, -2_000L))
        assertTrue(heartbeatDue(2_000L, 0L))
        assertFalse("不足间隔不能打（会把 30s 窗口刷成噪声）", heartbeatDue(1_900L, 0L))
        // 照抄渲染循环的推进方式（16ms 一步、跑到 30s）数拍子。
        // 首拍的 lastBeat 用 -2000（与 ParticleFxLayer 里的初始值同一口径——那边是 private
        // 常量读不到，这里写死并在渲染层注释里成对说明，两处改动必须一起改）。
        var last = -2_000L
        var beats = 0
        var elapsed = 0L
        while (elapsed < 30_000L) {
            elapsed += 16L
            if (heartbeatDue(elapsed, last)) {
                last = elapsed
                beats++
            }
        }
        assertEquals("30s 窗口应看到 15 条心跳", 15, beats)
        assertTrue("末拍必须在窗口末段（否则最后一秒无证据）", last >= 28_000L)    }

    @Test
    fun `the layer logs trigger gate decision and heartbeat`() {
        val src = readMainSource("fx/particles/ParticleFxLayer.kt")
        // 触发：证明 gesture 到了通道层。
        assertTrue("缺触发日志", src.contains("\"trigger \$gestureId seq=\$gestureSeq"))
        // 闸：SKIP 必须带 reason 与降级入参，否则「被挡」与「没画」还是分不开。
        // 入参只剩 particles/reducedMotion 两条——zoomed 已随「叠加层跟随舞台变换」退役
        // （真机 2026-11-30：LIVE2D 默认 1.22 把蝴蝶整条静默挡掉，三轮取数全空转）。
        assertTrue("SKIP 不打日志", src.contains("skip \${effect.assetId} mode="))
        assertTrue("SKIP 少了 reason", src.contains("reason=\${decision.reason}"))
        assertTrue(
            "SKIP 少了入参快照（particles/reducedMotion）",
            src.contains("particles=\$particles reducedMotion=\$reducedMotion"),
        )
        // 心跳与起止：取数窗口里这条时间轴就是「真在画」的证据。
        assertTrue("缺心跳日志", src.contains("heartbeat \${effect.assetId}"))
        assertTrue("心跳没报 live 点数", src.contains("live=\${frame.count}"))
        assertTrue("缺 swarm 起止日志", src.contains("swarm start") && src.contains("swarm end"))
    }

    @Test
    fun `the canvas proves it drew and reports its geometry`() {
        val src = readMainSource("fx/particles/ParticleFxLayer.kt")
        // Canvas 进没进绘制必须可观察（探针），锚盒/点径 px 必须报出来——
        // 「64 点在这个尺寸的屏幕上本来就看不见」也要能被一次读数回答。
        assertTrue("Canvas 没有绘制探针", src.contains("probe.set("))
        assertTrue("探针没报锚盒尺寸", src.contains("box="))
        assertTrue("探针没报点径", src.contains("dotR="))
        assertTrue("心跳必须带上探针结果", src.contains("canvas=\${probe.get()"))
    }

    /** 门关闭时也必须留痕：否则「没挂载」在日志里等同于「没触发」。 */
    @Test
    fun `a closed gate reports itself instead of going silent`() {
        val src = readMainSource("dh/DigitalHumanLabHost.kt")
        val at = src.indexOf("if (particleChannelOn) {")
        assertTrue("Lab host 里找不到通道挂载分支", at >= 0)
        // 留痕挂在挂载分支**之前**的 LaunchedEffect 里（门关时分支根本不执行，
        // 写在分支里就永远打不出来）——所以窗口往前看。
        val block = src.substring(maxOf(0, at - 600), at)
        assertTrue("门关时没有任何日志（没挂载与没触发分不开）", block.contains("Log."))
        assertTrue(
            "门关日志没说清是门关（而不是没触发）",
            block.contains("gate CLOSED") && block.contains("not mounted"),
        )
    }

    /**
     * 读源码。**两条包路径都要试**：fx 在 `com/openapi/feature/companion/fx`，
     * 而 Lab host 在 `com/openapi/ks/myapp/dh`——只按一条拼会「读不到」，
     * 那种失败长得像「日志不存在」，其实是路径错（本次就踩过）。
     */
    private fun readMainSource(relative: String): String {
        val roots = listOf(
            "src/main/java/com/openapi/feature/companion/",
            "src/main/java/com/openapi/ks/myapp/",
            "../feature-companion/src/main/java/com/openapi/feature/companion/",
            "../feature-companion/src/main/java/com/openapi/ks/myapp/",
        )
        val hit = roots.map { java.io.File(it, relative) }.firstOrNull { it.isFile }
        requireNotNull(hit) { "读不到源码 $relative（试了 ${roots.size} 个根）" }
        return hit.readText()
    }
}
