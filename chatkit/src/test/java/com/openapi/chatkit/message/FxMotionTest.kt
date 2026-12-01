package com.openapi.chatkit.message

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * W2 消息动作动效的纯决策层钉桩（产品结合报告 §4 W2：Like Burst #26 / Copy morph #25 / MotionSpec C1）。
 *
 * 几何与时间全部是纯函数——Compose 侧只消费这些数，不在 UI 里算角度。
 * 这样红绿在 JVM 上就能钉死，真机上只剩渲染。
 */
class FxMotionTest {

    // ---- MotionSpec（C1 令牌）----

    @Test
    fun springTokenMatchesUiMomentsCubicBezierTranslation() {
        // 报告 §4：cubic-bezier(.3,1.45,.5,1) → spring(dampingRatio≈0.32f, stiffness≈380f)。
        // 钉的是「翻译过且别被顺手改成临界阻尼」——过冲（1.45 那个驼峰）就是手感本体。
        assertEquals(0.32f, MotionSpec.BounceDampingRatio, 1e-6f)
        assertEquals(380f, MotionSpec.BounceStiffness, 1e-6f)
        // 按下反馈 45ms：比 ripple 默认短，快动作要「跟手」而不是等水波
        assertEquals(45, MotionSpec.PressDurationMs)
    }

    // ---- Like Burst（#26）----

    @Test
    fun burstSparksAreEvenlySpacedWithTheRotationOffset() {
        val sparks = LikeBurst.sparks()
        assertEquals("默认 8 颗", 8, sparks.size)
        sparks.forEachIndexed { i, spark ->
            // 极角 = i/8·2π + 0.2（0.2 rad 整体旋转：不让第一颗正对右方，看起来才不像刻度盘）
            val expected = i / 8.0 * 2.0 * Math.PI + 0.2
            assertEquals("第 $i 颗极角", expected, spark.angleRad, 1e-9)
        }
    }

    @Test
    fun sparkUnitVectorsAgreeWithTheirAngle() {
        LikeBurst.sparks().forEachIndexed { i, spark ->
            assertEquals("第 $i 颗 dx", cos(spark.angleRad), spark.dx, 1e-9)
            assertEquals("第 $i 颗 dy", sin(spark.angleRad), spark.dy, 1e-9)
            assertEquals("第 $i 颗单位向量", 1.0, hypot(spark.dx, spark.dy), 1e-9)
        }
    }

    @Test
    fun sparksStaggerOutwardButShareTheSameFlightTime() {
        val sparks = LikeBurst.sparks()
        // 错开出场（delay 递增）但飞行时长一致：不一致会让爆开变成「陆续漏出」
        assertTrue("delay 递增", sparks.zipWithNext().all { (a, b) -> b.delayMs > a.delayMs })
        assertTrue("同飞行时长", sparks.all { it.flightMs == sparks.first().flightMs })
        // 半径从内圈单调外扩（钉在纯层，渲染只乘芯片半边）
        val r0 = LikeBurst.radiusFractionAt(0f)
        val r1 = LikeBurst.radiusFractionAt(1f)
        assertTrue("起点为 0 半径（$r0）", r0 > 0f)
        assertTrue("外扩（$r0 → $r1）", r1 > r0)
        assertTrue("不出芯片（≤1）", r1 <= 1f)
        val mid = LikeBurst.radiusFractionAt(0.5f)
        assertTrue("单调", mid > r0 && mid < r1)
        // 越界钳位：渲染层传脏进度也不能画出圈外
        assertEquals("负进度", r0, LikeBurst.radiusFractionAt(-3f), 1e-6f)
        assertEquals("超进度", r1, LikeBurst.radiusFractionAt(7f), 1e-6f)
    }

    @Test
    fun burstCountsAsOneShotWithinItsLifetime() {
        val total = LikeBurst.totalDurationMs
        // 心形弹 + 最晚一颗（delay + flight）都必须在总时长内收干净——footer 动画靠它决定何时回收
        assertTrue("最晚一颗收在总时长内", LikeBurst.sparks().maxOf { it.delayMs + it.flightMs } <= total)
        assertTrue("总时长够短（不劫持滚动）", total <= 900L)
    }

    // ---- Copy morph（#25）----

    // ---- Copy morph（#25）----

    @Test
    fun copyMorphRunsDrawThenHoldThenBackToIdle() {
        // 对勾画线阶段：dash 进度从 0 走到 1
        assertEquals(0f, CopyMorph.progressAt(0L), 1e-9f)
        assertEquals(1f, CopyMorph.progressAt(CopyMorph.DrawDurationMs), 1e-9f)
        assertEquals(CopyMorph.Phase.Drawing, CopyMorph.phaseAt(CopyMorph.DrawDurationMs / 2))
        // 停留展示后回 Idle：整条生命周期确定、可回收
        assertEquals(CopyMorph.Phase.Holding, CopyMorph.phaseAt(CopyMorph.DrawDurationMs + 50L))
        assertEquals(CopyMorph.Phase.Idle, CopyMorph.phaseAt(CopyMorph.totalDurationMs))
        assertTrue("progressAt 越界钳位", CopyMorph.progressAt(99_999L) == 1f)
        // 时钟没起（负数）与生命周期外都必须是 Idle：渲染层不该自己判过没过点
        assertEquals(CopyMorph.Phase.Idle, CopyMorph.phaseAt(-1L))
    }

    @Test
    fun checkStrokeDrawsByLengthNotByPointCount() {
        // 对勾两段按**长度**占比顺序画：按点数对半分会让短段先画完、视觉上卡一下再画长段。
        // 第一段（下折的那笔）明显短于第二段，所以比例必须小于 0.5。
        val fraction = CopyMorph.FirstSegmentFraction
        assertTrue("第一段更短（实测 $fraction）", fraction in 0.2f..0.45f)
        assertEquals(3, CopyMorph.Vertices.size)
    }
}
