package com.openapi.feature.companion.fx

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * adb 触发入口的取数契约（b 段被卡住的直接后果，2026-11-30 协调线走查）。
 *
 * 蝴蝶群寿命只有 ~4s，所以 perf 取数要的「30s 稳定负载」靠周期性重发——
 * 排程错了（窗口没盖满 / 上限失守）整批 PSS·CPU 数字就是废的，而在设备上看不出来。
 * 因此排程是纯函数，这里钉死；注册安全边界用源码扫描钉（参照 MotionPreworkNotMountedTest
 * 的口径：扫的是本模块的编译输入，不是别的模块）。
 */
class StageGestureDebugTriggerTest {

    @Test
    fun `a 30s window is fully covered by repeats`() {
        val delays = StageGestureDebugTrigger.repeatDelaysMs(30)
        // 首发自发，之后每 2s 一次；最后一条必须盖到 30s 整（不是 28s 就断）。
        assertEquals(15, delays.size)
        assertEquals(2_000L, delays.first())
        assertEquals(30_000L, delays.last())
        assertEquals("排程必须是等间隔", (1..15).map { it * 2_000L }, delays)
    }

    @Test
    fun `no duration means one shot`() {
        assertEquals(emptyList<Long>(), StageGestureDebugTrigger.repeatDelaysMs(0))
        assertEquals(emptyList<Long>(), StageGestureDebugTrigger.repeatDelaysMs(-5))
    }

    @Test
    fun `the window is capped so a typo cannot leave a long run on the device`() {
        val delays = StageGestureDebugTrigger.repeatDelaysMs(9999)
        assertEquals(60, delays.size)
        assertEquals(120_000L, delays.last())
    }

    @Test
    fun `butterfly is the word the coordinator can send over adb`() {
        // 入口发的是 Gesture 词表 id；butterfly → fx_butterfly 必须已经在词表里
        // （这条与 Lab 面板点行同路，入口不会造第二条总线）。
        val effect = StageEffectMapper.fromGesture("butterfly") as? StageEffect.Play
        assertTrue("adb 发 butterfly 落不到 fx_butterfly", effect != null)
        assertEquals(FxAssets.BUTTERFLY, effect!!.assetId)
    }

    @Test
    fun `the trigger is registered only behind the debuggable gate`() {
        val src = File(
            "../feature-companion/src/main/java/com/openapi/ks/myapp/companion/CompanionRoute.kt",
        ).readText()
        val at = src.indexOf("StageGestureDebugTrigger.register(")
        assertTrue("CompanionRoute 里找不到 adb 触发注册（b 段取数入口没了）", at >= 0)
        val around = src.substring(maxOf(0, at - 400), minOf(src.length, at + 120))
        assertTrue(
            "注册没有包在 isAvailable（debuggable）门里——release 包会带一个外部可发的广播入口",
            around.contains("StageGestureDebugTrigger.isAvailable"),
        )
    }
}
