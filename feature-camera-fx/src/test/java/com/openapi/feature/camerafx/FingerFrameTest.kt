package com.openapi.feature.camerafx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 手指框几何（纯函数）。
 *
 * 交互参考 finger-frame-effect-ai「双手拇指+食指比一个框」——**只借交互设计，
 * 不引它的代码/素材**（该仓库无许可证文件，见许可审查 §A）。
 *
 * 口径钉死三件事：
 * 1. 计算全部在**宽单位**（y × imgH/imgW）里做，否则竖屏 3:4 下「正方形」在屏幕上不是正方形；
 * 2. 四角一律取**凸包顺序**——不靠「左右手」假设排序，因此自交四边形在构造上不可能出现；
 * 3. 退化一律回 null 不猜：手不足 21 点、四点凸包不足 4 顶点（一只手落在另一只手的框里）、
 *    面积小于阈值（指尖几乎重合）。
 */
class FingerFrameTest {

    /** 21 点全填同一点，只覆写拇指尖(4)/食指尖(8)——与 CameraSwipeTrackerTest 同风格。 */
    private fun hand(thumb: Point2d, index: Point2d): HandFx {
        val pts = MutableList(21) { Point2d(0f, 0f) }
        pts[4] = thumb
        pts[8] = index
        return HandFx(segments = emptyList(), gesture = HandGestureKind.UNKNOWN, points = pts)
    }

    @Test
    fun twoHandsGiveFourCornersInConvexOrder() {
        // 左手（画布左）拇指/食指、右手（画布右）拇指/食指，围成一个明显的四边形。
        val left = hand(Point2d(0.20f, 0.40f), Point2d(0.20f, 0.60f))
        val right = hand(Point2d(0.70f, 0.35f), Point2d(0.70f, 0.65f))
        val frame = fingerFrame(listOf(left, right), 720, 960)
        assertNotNull(frame)
        assertEquals(4, frame!!.corners.size)
        // 凸多边形：四个叉积同号。
        val signs = (0..3).map { i ->
            val a = frame.corners[i]
            val b = frame.corners[(i + 1) % 4]
            val c = frame.corners[(i + 2) % 4]
            ((b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x))
        }
        assertTrue("all cross products must share a sign", signs.all { it > 0f } || signs.all { it < 0f })
    }

    @Test
    fun handWithFewerThan21PointsIsNotUsed() {
        val bogus = HandFx(
            segments = emptyList(),
            gesture = HandGestureKind.UNKNOWN,
            points = listOf(Point2d(0.2f, 0.4f), Point2d(0.2f, 0.6f)),
        )
        val good = hand(Point2d(0.55f, 0.30f), Point2d(0.55f, 0.70f))
        // 一只不可用 + 一只可用 → 退化成单手框（可用那只算），不抛。
        val frame = fingerFrame(listOf(bogus, good), 720, 960)
        assertNotNull(frame)
        // 两只都不可用 → null。
        assertNull(fingerFrame(listOf(bogus, bogus), 720, 960))
        assertNull(fingerFrame(emptyList(), 720, 960))
    }

    @Test
    fun singleHandSquareIsSquareInDisplayUnits() {
        // 拇指/食指尖的连线作为对角线；720x960（aspect 4/3）下屏幕正方形意味着
        // 归一化 dy ≠ dx，而是 dy = dx × (imgH/imgW)。
        val h = hand(Point2d(0.40f, 0.45f), Point2d(0.55f, 0.55f))
        val frame = fingerFrame(listOf(h), 720, 960)
        assertNotNull(frame)
        val c = frame!!.corners
        val aspect = 960f / 720f
        fun wuX(p: Point2d): Float = p.x
        fun wuY(p: Point2d): Float = p.y * aspect
        // 四角应构成正方形（对角线相等且四边相等）——在宽单位下判定。
        fun d(i: Int, j: Int): Float =
            kotlin.math.hypot((wuX(c[i]) - wuX(c[j])).toDouble(), (wuY(c[i]) - wuY(c[j])).toDouble()).toFloat()
        assertEquals(d(0, 2), d(1, 3), 1e-4f)
        val sides = listOf(d(0, 1), d(1, 2), d(2, 3), d(3, 0))
        sides.forEach { assertEquals(sides[0], it, 1e-4f) }
    }

    @Test
    fun tipsNearlyCoincidentGivesNull() {
        val left = hand(Point2d(0.5f, 0.5f), Point2d(0.5f, 0.5f))
        val right = hand(Point2d(0.5f, 0.5f), Point2d(0.5f, 0.5f))
        assertNull(fingerFrame(listOf(left, right), 720, 960))
        // 单手两根指尖重合同样无框可画。
        assertNull(fingerFrame(listOf(hand(Point2d(0.5f, 0.5f), Point2d(0.5f, 0.5f))), 720, 960))
    }

    @Test
    fun fourTipsCollinearGiveNull() {
        // 四指尖共线 → 凸包只有 2 顶点，补出的「框」面积为 0，没有可裁的内部。
        val left = hand(Point2d(0.2f, 0.4f), Point2d(0.4f, 0.4f))
        val right = hand(Point2d(0.6f, 0.4f), Point2d(0.8f, 0.4f))
        assertNull(fingerFrame(listOf(left, right), 720, 960))
    }

    @Test
    fun cornersStayInsideNormalizedUnitSquareWhenPossible() {
        // 框贴近画面边缘时允许出界（调用方自然裁掉），但必须是有限值，不能 NaN/Inf。
        val left = hand(Point2d(0.02f, 0.02f), Point2d(0.02f, 0.98f))
        val right = hand(Point2d(0.98f, 0.02f), Point2d(0.98f, 0.98f))
        val frame = fingerFrame(listOf(left, right), 720, 960)
        assertNotNull(frame)
        frame!!.corners.forEach {
            assertTrue("corner must be finite: $it", it.x.isFinite() && it.y.isFinite())
        }
    }

    private fun dist(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        kotlin.math.hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble()).toFloat()
}
