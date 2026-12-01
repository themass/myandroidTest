package com.openapi.feature.companion.fx

/**
 * 特效叠加层**跟随舞台变换**的换算（纯函数，JVM 钉死）。
 *
 * 为什么需要它（真机缺陷 2026-11-30，协调线拍板方案 a）：`DigitalHumanLabHost` 对 LIVE2D
 * 无条件 `stage.scale = 1.22f`（默认略放大才看得清唇形），于是通话页 LIVE2D 档从第一帧起
 * 就是「放大态」。而 fx 层当初只拿到一个布尔快照（`stageZoomed`），拿不到变换本身，
 * 锚点基准点在放大后对不上人物——`FxRenderPolicy` 于是用 `ZOOMED_ANCHOR` 把全部非 FULL
 * 锚点特效**静默**挡掉。真机后果：10 条特效（猫耳/星星眼/脸红/气泡/光环/指尖闪光/音乐音符/
 * 摸头爱心/挥手光弧/蝴蝶）在默认态下一条都不画，且蝴蝶的 perf 取数三轮全是空转读数。
 *
 * 本函数把变换作为**浮点快照**吃进来，让叠加层在任何缩放/平移下都落在人物真正所在的位置，
 * 于是「放大就不播」这条闸失去存在理由（已退役）。
 *
 * 坐标系：引擎视口与两条 fx 层都是同一个 `Box(fillMaxSize)` 的兄弟；引擎变换以**视口中心**
 * 为原点（Android View 默认 pivot / `graphicsLayer` 默认 origin，见 `AvatarStageTransform`），
 * 所以
 * ```
 * screen = C + (p - C) * scale + offset
 * ```
 * 偏移用**视口分数**（x 除以视口宽、y 除以视口高）而不是 px：fx 层内部按 Dp 换算，
 * 宿主按 px 测量，两边不必共享单位。
 */
object FxStageTransform {

    /**
     * 舞台变换的不可变快照。`IDENTITY` = 未捏合（正式默认），也是 fx 层拿不到宿主快照时的
     * 退化值——退化成旧口径（不跟随），不会画歪。
     */
    data class Snapshot(
        val scale: Float,
        /** 水平平移，视口宽分数（0 = 不平移）。 */
        val offsetXFraction: Float = 0f,
        /** 垂直平移，视口高分数（0 = 不平移）。 */
        val offsetYFraction: Float = 0f,
    ) {
        companion object {
            val IDENTITY = Snapshot(1f, 0f, 0f)
        }
    }

    /** 叠加层在视口坐标系里的落位盒（与调用方同一单位：px 进 px 出、Dp 进 Dp 出）。 */
    data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
        val centerX: Float get() = left + width / 2f
        val centerY: Float get() = top + height / 2f
    }

    fun isIdentity(s: Snapshot): Boolean =
        s.scale == 1f && s.offsetXFraction == 0f && s.offsetYFraction == 0f

    /**
     * 锚点 → 落位盒。
     *
     * `FULL` 是**视口构图**（雨雪/烟花铺满整屏），不跟随捏合——放大看人物时氛围仍该铺满，
     * 这是既有语义，没改。
     */
    fun layout(
        anchor: StageEffect.Anchor,
        snapshot: Snapshot,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Box {
        if (anchor == StageEffect.Anchor.FULL) {
            return Box(0f, 0f, viewportWidth, viewportHeight)
        }
        val base = FxAnchors.point(anchor)
        val side = viewportWidth * FxAnchors.widthFraction(anchor) * snapshot.scale
        // 仿射：以视口中心为原点缩放，再加平移（分数 × 视口尺寸回到同一单位）。
        val cx = viewportWidth / 2f +
            (base.x * viewportWidth - viewportWidth / 2f) * snapshot.scale +
            snapshot.offsetXFraction * viewportWidth
        val cy = viewportHeight / 2f +
            (base.y * viewportHeight - viewportHeight / 2f) * snapshot.scale +
            snapshot.offsetYFraction * viewportHeight
        return Box(cx - side / 2f, cy - side / 2f, side, side)
    }
}
