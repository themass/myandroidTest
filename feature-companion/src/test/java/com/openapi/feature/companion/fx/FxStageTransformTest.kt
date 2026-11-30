package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val EPS = 0.01f

/**
 * 特效叠加层**跟随舞台变换**的换算（真机缺陷 2026-11-30，协调线拍板方案 a）。
 *
 * 缺陷形状：LabHost 对 LIVE2D 无条件 `stage.scale = 1.22f`（默认略放大看清唇形）→
 * `isZoomed` 恒真 → FxRenderPolicy 用 ZOOMED_ANCHOR 把 10 条非 FULL 锚点特效**静默**挡掉
 * （猫耳/星星眼/脸红/蝴蝶在默认态下用户根本看不到）。当时的闸是为了防「锚点漂移」，
 * 但漂移的根源是 fx 层只拿到一个布尔、拿不到变换本身。本函数把变换作为浮点快照吃进来，
 * 让锚点在任意缩放/平移下都落在人物真正所在的位置——闸也就从根上失去存在理由。
 *
 * 坐标系：引擎 View 的变换以**视口中心**为原点（Android View 默认 pivot / graphicsLayer
 * 默认 origin，见 AvatarStageTransform 的注释），所以
 * `screen = C + (p - C) * scale + offset`。fx 层与引擎视口同为 fillMaxSize 的 Box 兄弟，
 * 故两边用同一个视口尺寸换算。
 */
class FxStageTransformTest {

    private val vw = 1000f
    private val vh = 2000f

    private fun box(anchor: StageEffect.Anchor, scale: Float, ox: Float = 0f, oy: Float = 0f) =
        FxStageTransform.layout(
            anchor,
            // 快照口径是**视口分数**（引擎的 px 偏移由宿主换算），测试按 px 写、这里换算回来。
            FxStageTransform.Snapshot(scale, ox / vw, oy / vh),
            vw,
            vh,
        )

    // ---- 1x：必须与旧口径**逐位相同**（不放大时行为不许变） ---------------------

    @Test
    fun `at identity the box matches the pre-follow geometry exactly`() {
        val b = box(StageEffect.Anchor.BODY, 1f)
        // 旧口径：width = maxWidth * 0.72；center = (0.5, 0.52) 视口归一化。
        assertEquals(720f, b.width, EPS)
        assertEquals(1000f * 0.72f, b.height, EPS)
        assertEquals(500f - 360f, b.left, EPS)
        assertEquals(1040f - 360f, b.top, EPS)
    }

    // ---- 1.22：Live2D 默认态（这次缺陷的正现场） --------------------------------

    @Test
    fun `at the live2d default 1_22 the body anchor follows outward from center`() {
        val b = box(StageEffect.Anchor.BODY, 1.22f)
        // 盒随人物一起放大。
        assertEquals(1000f * 0.72f * 1.22f, b.width, EPS)
        // BODY 在中心下方 0.02 视口高 → 放大后被推远：0.52 → 0.5244。
        val cy = 1000f + (0.52f - 0.5f) * vh * 1.22f
        assertEquals(cy, b.top + b.height / 2f, EPS)
        // 正中间那条轴不动（x=0.5 在缩放下仍是 0.5）。
        assertEquals(500f, b.left + b.width / 2f, EPS)
    }

    // ---- 2x：锚点仍对得上人物（这正是旧闸想防的漂移） ---------------------------

    @Test
    fun `at 2x a head anchor stays on the head instead of drifting`() {
        val b = box(StageEffect.Anchor.HEAD, 2f)
        assertEquals(1000f * 0.62f * 2f, b.width, EPS)
        // HEAD 归一化 0.28 → 0.5 + (0.28-0.5)*2 = 0.06（与引擎 View 把人物头推到的位置一致）。
        val cy = 1000f + (0.28f - 0.5f) * vh * 2f
        assertEquals(cy, b.top + b.height / 2f, EPS)
    }

    @Test
    fun `a hand anchor at 2x tracks the same affine map`() {
        val b = box(StageEffect.Anchor.HAND, 2f)
        val cy = 1000f + (0.55f - 0.5f) * vh * 2f
        assertEquals(cy, b.top + b.height / 2f, EPS)
        assertEquals(500f, b.left + b.width / 2f, EPS)
    }

    // ---- 平移：拖过图以后特效跟着人物走 -----------------------------------------

    @Test
    fun `stage offsets move the effect box by the same amount as the character`() {
        val still = box(StageEffect.Anchor.BODY, 1.22f)
        val dragged = box(StageEffect.Anchor.BODY, 1.22f, ox = 120f, oy = -80f)
        assertEquals(120f, dragged.left - still.left, EPS)
        assertEquals(-80f, dragged.top - still.top, EPS)
        assertEquals("平移不许改变尺寸", still.width, dragged.width, EPS)
    }

    @Test
    fun `offsets apply unchanged at identity too`() {
        val moved = box(StageEffect.Anchor.HEAD, 1f, ox = 40f)
        assertEquals(40f, moved.left - box(StageEffect.Anchor.HEAD, 1f).left, EPS)
    }

    // ---- FULL 不跟随：全屏氛围是视口构图，放大看人时雨雪仍该铺满 ------------------

    @Test
    fun `full-screen effects never follow the pinch`() {
        for (scale in floatArrayOf(1f, 1.22f, 4f)) {
            val b = box(StageEffect.Anchor.FULL, scale, ox = 300f, oy = 200f)
            assertEquals("FULL 必须始终铺满视口（scale=$scale）", vw, b.width, EPS)
            assertEquals("FULL 必须始终铺满视口（scale=$scale）", vh, b.height, EPS)
            assertEquals(0f, b.left, EPS)
            assertEquals(0f, b.top, EPS)
        }
    }

    // ---- 快照口径 -------------------------------------------------------------

    @Test
    fun `identity snapshot is what production ships and is recognised as such`() {
        val s = FxStageTransform.Snapshot.IDENTITY
        assertEquals(1f, s.scale, EPS)
        assertEquals(0f, s.offsetXFraction, EPS)
        assertTrue(FxStageTransform.isIdentity(s))
        assertFalse(FxStageTransform.isIdentity(FxStageTransform.Snapshot(1.22f, 0f, 0f)))
    }
}
