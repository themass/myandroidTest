package com.openapi.chatkit.message

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2（字幕 Line Mask Reveal + 流式 shimmer）与 R3（通话计时 odometer）的**纯决策层**钉子
 * （产品结合报告 §4 W4 的零设备门槛退路）。
 *
 * 这一刀只落决策层与组件、**没挂进通话页**——协调线正要在通话页取粒子通道的
 * ΔCPU/ΔPSS/SF fps 差分，SF fps 是绝对值判据，通话页多一条每帧动画就会污染那条读数。
 * 钉子钉的是「挂载时消费的那组数与格式」，不是真机观感（真机未验，见报告落地记录）。
 *
 * 许可口径：技法参照 react-bits 的 Odometer / ui-moments 的 line-mask——**只取参数类别，
 * 不取码**（react-bits 带 Commons Clause，调研文 §7.2）。下面的数值是本地定的。
 */
class RevealAndOdometerTest {

    // ---- R2a LineReveal：揭罩进度 ----

    @Test
    fun `reveal starts closed opens over the duration and ends fully open`() {
        assertEquals(0f, LineReveal.revealedFraction(0L, reducedMotion = false), 1e-6f)
        assertEquals(1f, LineReveal.revealedFraction(LineReveal.DurationMs, reducedMotion = false), 1e-6f)
        val mid = LineReveal.revealedFraction(LineReveal.DurationMs / 2, reducedMotion = false)
        assertTrue("mid should be past linear for an ease-out, was $mid", mid > 0.5f)
    }

    @Test
    fun `reveal is monotonic non-decreasing and clamped`() {
        var prev = -1f
        var t = -50L // 负 elapsed = 还没开始：钳到 0，不能负也不能跳
        while (t <= LineReveal.DurationMs + 200) {
            val v = LineReveal.revealedFraction(t, reducedMotion = false)
            assertTrue("reveal must stay in 0..1, got $v", v >= 0f && v <= 1f)
            assertTrue("reveal must not go backwards ($prev -> $v)", v >= prev)
            prev = v
            t += 10
        }
    }

    @Test
    fun `reduced motion shows the line immediately with no mask`() {
        // 减弱动态：文字直接到位，不跑遮罩（也不允许停在半揭状态）。
        assertEquals(1f, LineReveal.revealedFraction(0L, reducedMotion = true), 1e-6f)
        assertEquals(1f, LineReveal.revealedFraction(1L, reducedMotion = true), 1e-6f)
    }

    // ---- R2b TextShimmer：扫光带位置 ----

    @Test
    fun `shimmer band starts off the left edge and ends off the right edge`() {
        val half = TextShimmer.BandWidthFraction / 2f
        assertEquals(-half, TextShimmer.bandCenterFraction(0L), 1e-6f)
        assertEquals(0.5f, TextShimmer.bandCenterFraction(TextShimmer.PeriodMs / 2), 1e-6f)
        // 带子要完整进出：起点全在左边外，终点全在右边外。
        assertTrue(TextShimmer.bandCenterFraction(0L) < 0f)
        assertTrue(TextShimmer.bandCenterFraction(TextShimmer.PeriodMs - 1) > 1f)
    }

    @Test
    fun `shimmer wraps so the loop restarts cleanly`() {
        val a = TextShimmer.bandCenterFraction(0L)
        val b = TextShimmer.bandCenterFraction(TextShimmer.PeriodMs)
        val c = TextShimmer.bandCenterFraction(TextShimmer.PeriodMs * 3 + 120)
        val d = TextShimmer.bandCenterFraction(120L)
        assertEquals(a, b, 1e-6f)
        assertEquals(c, d, 1e-6f)
    }

    @Test
    fun `shimmer is off entirely under reduced motion`() {
        assertFalse(TextShimmer.shimmerActive(reducedMotion = true))
        assertTrue(TextShimmer.shimmerActive(reducedMotion = false))
        assertNull(TextShimmer.bandCenterOrNull(500L, reducedMotion = true))
        assertEquals(
            TextShimmer.bandCenterFraction(500L),
            TextShimmer.bandCenterOrNull(500L, reducedMotion = false)!!,
            1e-6f,
        )
    }

    // ---- R3 odometer：数字格式与翻位 ----

    @Test
    fun `digits match the call screen format exactly`() {
        // 通话页 formatDuration 就是 "%02d:%02d"、分钟可滚过 59、不做小时拆分。
        // 这里钉同一组数：挂载后 odometer 与文字口径不能分家（5:00 vs 05:00 是最难查的分叉）。
        assertEquals("00:00", CallClock.digits(0L))
        assertEquals("01:05", CallClock.digits(65L))
        assertEquals("59:59", CallClock.digits(3_599L))
        assertEquals("60:00", CallClock.digits(3_600L)) // 照旧滚分钟，不切成 1:00:00
        assertEquals("00:00", CallClock.digits(-7L))     // 负值钳到 0，不显示 -00:-00
    }

    @Test
    fun `only the columns that changed roll`() {
        val cols = CallClock.columns("00:59", "01:00", elapsedMs = 0L, reducedMotion = false)
        assertEquals("01:00".length, cols.size)
        // 分钟个位 '0'->'1' 翻；冒号不翻；十位秒 '5'->'0' 与个位秒 '9'->'0' 都翻。
        assertEquals(null, cols[0].from)
        assertEquals('0', cols[1].from)
        assertEquals(null, cols[2].from) // 冒号
        assertEquals('5', cols[3].from)
        assertEquals('9', cols[4].from)
        assertEquals(0f, cols[1].progress, 1e-6f)
        assertEquals(1f, cols[0].progress, 1e-6f) // 没变的列一律已就位
    }

    @Test
    fun `a rolling column settles at the roll duration`() {
        val mid = CallClock.columns("00:59", "01:00", 100L, reducedMotion = false)[1]
        assertTrue(mid.progress in 0f..1f)
        val done = CallClock.columns("00:59", "01:00", CallClock.RollDurationMs, reducedMotion = false)[1]
        assertEquals(1f, done.progress, 1e-6f)
    }

    @Test
    fun `a change in digit count settles at once instead of morphing columns`() {
        // 99:59 -> 100:00：长度变了，按位对齐会把冒号翻成数字（错位一列就是花屏）。
        // 诚实规则：长度变化不翻牌，整串直接落定。
        val cols = CallClock.columns("99:59", "100:00", 0L, reducedMotion = false)
        assertEquals(6, cols.size)
        assertEquals("100:00", cols.map { it.current }.joinToString(""))
        cols.forEach { assertNull(it.from) }
        cols.forEach { assertEquals(1f, it.progress, 1e-6f) }
    }

    @Test
    fun `reduced motion never rolls - digits just change`() {
        val cols = CallClock.columns("00:59", "01:00", 0L, reducedMotion = true)
        cols.forEach { assertEquals(1f, it.progress, 1e-6f) }
        cols.forEach { assertNull(it.from) }
    }

    @Test
    fun `same value twice reports no rolling at all`() {
        val cols = CallClock.columns("01:05", "01:05", 0L, reducedMotion = false)
        cols.forEach { assertNull(it.from) }
    }
}
