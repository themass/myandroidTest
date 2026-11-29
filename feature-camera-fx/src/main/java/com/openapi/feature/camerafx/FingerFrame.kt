package com.openapi.feature.camerafx

/**
 * 手指框几何：双手拇指尖 + 食指尖围出的可裁切四边形（纯函数，JVM 单测钉死）。
 *
 * 交互参考 finger-frame-effect-ai 的「手指比框，框内出画面」——**只借交互设计，
 * 不引它的代码/素材**（该仓库无许可证文件，见许可审查
 * `docs/superpowers/specs/2026-11-24-camera-fx-capability-and-licensing-review.md` §A：
 * 手指区域可用普通 MediaPipe landmark + 多边形裁切自写复现）。
 *
 * 三条口径钉死：
 *
 * 1. **宽单位计算**。归一化坐标各自除以宽/高，竖屏 3:4 下同样的归一化数值纵向实际更长，
 *    直接算出来的「正方形」在屏幕上是长方形。所以几何一律在宽单位
 *    （`x` 不变、`y × imgH/imgW`）里做，出结果再除回归一化——与 [FingerSwipeTracker]
 *    同一套换算，两处不会互相打架。
 * 2. **四角取凸包顺序**。不假设「哪只是左手哪只是右手」（MediaPipe  handedness 在镜像预览里
 *    本来就不可靠），只把四个点按凸包排 → 构造上不可能出现自交四边形，Canvas clip 才安全。
 * 3. **退化一律回 null，不猜**（与 [handAnchor]、[FingerSwipeTracker] 同纪律）：
 *    手不足 21 点不用；单手两根指尖重合（距离 < [tipEpsilon]）不用；
 *    四点共线或不足 4 个凸包顶点 → 没有可裁的内部；面积 < [minAreaWidthUnits] 同理。
 *
 * 单手容错：只有一只手可用时，用它自己的两根指尖当**对角线**补一个屏幕正方形。
 * 这不是「猜」另一只手的位置——框的主体仍是用户真实指尖决定的，只是少了一边约束，
 * 用户把手比成 L 形时不至于整效果消失。
 */
data class FingerFrame(
    /** 凸包顺序的四角（归一化正立图像，与 [Point2d] 其余用法一致）。 */
    val corners: List<Point2d>,
)

fun fingerFrame(
    hands: List<HandFx>,
    imgW: Int,
    imgH: Int,
    /** 框的最小面积（宽单位²）；小于它等于指尖几乎重合，画出来没内部可裁。 */
    minAreaWidthUnits: Float = 0.01f,
    /** 同一只手两指尖的最小距离（宽单位）；小于它判定这只手没比出框。 */
    tipEpsilon: Float = 0.02f,
): FingerFrame? {
    if (imgW <= 0 || imgH <= 0) return null
    val aspect = imgH.toFloat() / imgW.toFloat()

    // 逐手取拇指尖/食指尖，先换算到宽单位。
    val tips = ArrayList<Pair<Float, Float>>(4)
    for (h in hands) {
        if (h.points.size < HAND_LANDMARK_COUNT) continue
        val a = h.points[THUMB_TIP]
        val b = h.points[INDEX_TIP]
        if (!a.x.isFinite() || !a.y.isFinite() || !b.x.isFinite() || !b.y.isFinite()) continue
        val wa = toWidthUnits(a, aspect)
        val wb = toWidthUnits(b, aspect)
        if (distW(wa, wb) < tipEpsilon) continue // 两根指尖黏在一起 = 这只手没比框
        tips.add(wa)
        tips.add(wb)
    }

    val quad = when (tips.size) {
        4 -> convexQuad(tips)
        2 -> squareOnDiagonal(tips[0], tips[1])
        else -> null
    } ?: return null

    if (polygonAreaW(quad) < minAreaWidthUnits) return null
    return FingerFrame(quad.map { Point2d(it.first, it.second / aspect) })
}

private fun toWidthUnits(p: Point2d, aspect: Float): Pair<Float, Float> = p.x to p.y * aspect

private fun distW(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
    kotlin.math.hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble()).toFloat()

/** Andrew 单调链凸包；`<= 0` 剔除共线点，因此共线输入会塌到 < 4 顶点。只接受恰好四边形。 */
private fun convexQuad(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>>? {
    val sorted = pts.sortedWith(compareBy({ it.first }, { it.second }))
    fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)

    val lower = ArrayList<Pair<Float, Float>>()
    for (p in sorted) {
        while (lower.size >= 2 &&
            cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f
        ) {
            lower.removeAt(lower.size - 1)
        }
        lower.add(p)
    }
    val upper = ArrayList<Pair<Float, Float>>()
    for (i in sorted.indices.reversed()) {
        val p = sorted[i]
        while (upper.size >= 2 &&
            cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f
        ) {
            upper.removeAt(upper.size - 1)
        }
        upper.add(p)
    }
    val hull = lower.dropLast(1) + upper.dropLast(1)
    return hull.takeIf { it.size == 4 }
}

/** 以 [a]-[b] 为对角线补一个正方形（宽单位），返回逆时针四角 A, C, B, D。 */
private fun squareOnDiagonal(a: Pair<Float, Float>, b: Pair<Float, Float>): List<Pair<Float, Float>> {
    val mx = (a.first + b.first) / 2f
    val my = (a.second + b.second) / 2f
    val dx = (b.first - a.first) / 2f
    val dy = (b.second - a.second) / 2f
    // 半对角线转 90° = 另一半对角线。
    val px = -dy
    val py = dx
    return listOf(a, (mx + px) to (my + py), b, (mx - px) to (my - py))
}

/** 鞋带公式面积（绝对值，宽单位²）。 */
private fun polygonAreaW(pts: List<Pair<Float, Float>>): Float {
    if (pts.size < 3) return 0f
    var s = 0f
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        s += a.first * b.second - b.first * a.second
    }
    return kotlin.math.abs(s) / 2f
}
