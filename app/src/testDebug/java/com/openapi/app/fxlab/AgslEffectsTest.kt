package com.openapi.app.fxlab

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 新增 AGSL 子特效的验收（全在 JVM 上跑，本机没有 API 33+ 设备）。
 *
 * 关键口径由 [AgslAlphaProbe] 支撑：把 shader 里的 alpha 表达式在真实像素坐标上求值，
 * 证明「四角/边缘收敛到 0、锚点附近有画面」，而不是 grep 一个 `0.0` 就当证据。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AgslEffectsTest {

    private val widthPx = 1080.0
    private val heightPx = 2400.0

    private fun sourceOf(effect: AgslEffectId): String {
        val res = agslRawResFor(effect)
        assertTrue("effect $effect has no raw shader resource", res != 0)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return context.resources.openRawResource(res).use { it.reader().readText() }
    }

    private fun uniforms(effect: AgslEffectId, t: Float): Map<String, Double> =
        agslUniformsFor(effect, t, 1f, widthPx.toFloat(), heightPx.toFloat())
            .mapValues { it.value.toDouble() }

    private fun alphaAt(effect: AgslEffectId, t: Float, px: Double, py: Double): Double =
        AgslAlphaProbe(sourceOf(effect)).alphaAt(px, py, uniforms(effect, t))

    /** 四角 + 四条边的中点：一条都不能有画面，否则就是盖住相机的一张板。 */
    private fun borderPoints(): List<Pair<Double, Double>> = listOf(
        0.0 to 0.0,
        widthPx - 1.0 to 0.0,
        0.0 to heightPx - 1.0,
        widthPx - 1.0 to heightPx - 1.0,
        widthPx / 2.0 to 0.0,
        widthPx / 2.0 to heightPx - 1.0,
        0.0 to heightPx / 2.0,
        widthPx - 1.0 to heightPx / 2.0,
    )

    private val sampledTimes = listOf(0f, 0.7f, 1.3f, 2.1f, 4.6f)

    /** 每条特效该出画的地方（归一化坐标）：环带/色带/描边带/波前——不是随手一点。 */
    private fun paintedProbes(effect: AgslEffectId): List<Pair<Double, Double>> = when (effect) {
        // 光环是环：锚点本身留空，画在半径 ~0.34×短边处。
        AgslEffectId.HALO -> listOf(0.50 to 0.30, 0.50 to 0.60)
        AgslEffectId.AURORA -> listOf(0.50 to 0.45, 0.42 to 0.38)
        // 描边贴在画布内缘（距边约 50–110px），中心完全留空。
        AgslEffectId.INNER_RIM -> listOf(0.50 to 0.045, 0.955 to 0.45, 0.50 to 0.955)
        // 涟漪是移动波前：取某采样时刻波前扫过的位置（dn≈0.65 ≈ t=1.3 时 wf=0.646）。
        AgslEffectId.RIPPLE -> listOf(0.50 to 0.741, 0.71 to 0.45)
    }.map { (u, v) -> u * widthPx to v * heightPx }

    /** 边缘/四角任何时刻都必须为 0；锚点带至少在某个采样时刻有画面（不是一张板也不是一团雾）。 */
    private fun assertTransparentBorderAndPaintedAnchor(effect: AgslEffectId, label: String) {
        for (t in sampledTimes) {
            for ((px, py) in borderPoints()) {
                val a = alphaAt(effect, t, px, py)
                assertTrue(
                    "$label: alpha at border ($px,$py) t=$t must be 0, was $a",
                    a <= 1e-6,
                )
            }
        }
        for ((px, py) in paintedProbes(effect)) {
            val peak = sampledTimes.maxOf { alphaAt(effect, it, px, py) }
            assertTrue("$label: probe ($px,$py) never painted, peak=$peak", peak > 0.02)
        }
    }

    @Test
    fun catalogListsHaloPlusThreeExpressiveEffects() {
        assertEquals(
            listOf(
                AgslEffectId.HALO,
                AgslEffectId.AURORA,
                AgslEffectId.INNER_RIM,
                AgslEffectId.RIPPLE,
            ),
            AgslEffectCatalog.all,
        )
        AgslEffectCatalog.all.forEach {
            assertEquals(it, AgslEffectCatalog.meta.getValue(it).id)
        }
    }

    @Test
    fun everyEffectResolvesToItsOwnRawShader() {
        val resIds = AgslEffectCatalog.all.map { agslRawResFor(it) }
        assertTrue("every effect needs a shader", resIds.all { it != 0 })
        assertEquals("shaders must be distinct", resIds.size, resIds.toSet().size)
    }

    /** Kotlin 侧设的每个 uniform，该特效的 shader 里必须真的声明（漂移 = 静默空白）。 */
    @Test
    fun everyEffectSourceDeclaresEveryUniformItsKotlinSideSets() {
        for (effect in AgslEffectCatalog.all) {
            val src = sourceOf(effect)
            agslUniformsFor(effect, 0f, 1f, 1080f, 2400f).keys.forEach { name ->
                assertTrue("$effect shader missing uniform $name", src.contains("uniform float $name"))
            }
        }
    }

    /** NaN / 负数 / 超大值都不能把 uniform 漏进 GPU：一律钳成有限值。 */
    @Test
    fun everyEffectClampsBadUniformsToFiniteValues() {
        for (effect in AgslEffectCatalog.all) {
            for (t in listOf(Float.NaN, -12f, 1e30f)) {
                for (intensity in listOf(Float.NaN, -3f, 99f)) {
                    val u = agslUniformsFor(effect, t, intensity, Float.NaN, 0f)
                    assertTrue("$effect leaked non-finite uniform: $u", u.values.all { it.isFinite() })
                    assertTrue("$effect intensity out of range: $u", u.getValue("intensity") in 0f..1f)
                    assertTrue("$effect t went negative: $u", u.getValue("t") >= 0f)
                    assertTrue("$effect size uniform unusable: $u", u.getValue("widthPx") >= 1f)
                    assertTrue("$effect size uniform unusable: $u", u.getValue("heightPx") >= 1f)
                }
            }
        }
    }

    @Test
    fun haloAnchorsAtTheVisualCenterNotTheTopLeftCorner() {
        // 回归：旧 halo 把 0..1 的 centerX 和像素坐标直接相减，光环其实缩在左上角。
        assertTransparentBorderAndPaintedAnchor(AgslEffectId.HALO, "halo")
    }

    @Test
    fun auroraRibbonsFadeToZeroAtEdgesAndPaintTheMiddle() {
        assertTransparentBorderAndPaintedAnchor(AgslEffectId.AURORA, "aurora")
    }

    @Test
    fun innerRimGlowsInsideTheFrameAndLeavesTheBorderClean() {
        assertTransparentBorderAndPaintedAnchor(AgslEffectId.INNER_RIM, "inner rim")
    }

    @Test
    fun rippleSpreadsFromTheAnchorAndNeverSheetsTheFrame() {
        assertTransparentBorderAndPaintedAnchor(AgslEffectId.RIPPLE, "ripple")
    }

    /** 涟漪要随 cue 时间扩出去：同一像素在 t 变大后画得不一样。 */
    @Test
    fun rippleGrowsWithCueTime() {
        val early = alphaAt(AgslEffectId.RIPPLE, 0.1f, widthPx * 0.18, heightPx * 0.20)
        val late = alphaAt(AgslEffectId.RIPPLE, 1.4f, widthPx * 0.18, heightPx * 0.20)
        assertTrue("ripple must change over cue time: early=$early late=$late", early != late)
    }

    @Test
    fun everyEffectIsGatedBelowApi33WithReasonNamingApi33() {
        for (effect in AgslEffectCatalog.all) {
            val outcome = agslEffectGate(effect, 32)
            assertTrue("$effect must be unavailable on API 32", outcome is GateOutcome.Unavailable)
            val reason = (outcome as GateOutcome.Unavailable).reason
            assertTrue("reason must name API 33: $reason", reason.contains("API 33"))
            assertEquals(GateOutcome.Enabled, agslEffectGate(effect, 33))
        }
    }
}
