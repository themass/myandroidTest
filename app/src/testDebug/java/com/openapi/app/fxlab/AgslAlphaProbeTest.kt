package com.openapi.app.fxlab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 探针本身必须先被证明可信：它只在 JVM 上求值 shader 的 alpha 标量表达式，
 * 探针错了，后面每条 shader 的「边缘透明」断言就全是假的。
 */
class AgslAlphaProbeTest {

    private fun shader(body: String) = """
        uniform float t;
        uniform float intensity;
        uniform float centerX;
        uniform float centerY;
        uniform float widthPx;
        uniform float heightPx;

        half4 main(float2 coord) {
            float u = coord.x / max(widthPx, 1.0);
            float v = coord.y / max(heightPx, 1.0);
        $body
            return half4(half3(1.0, 1.0, 1.0) * alpha, alpha);
        }
    """.trimIndent()

    @Test
    fun evaluatesUniformsAndArithmetic() {
        val probe = AgslAlphaProbe(shader("float alpha = intensity * (t + 1.0) - 2.0;"))
        val uniforms = mapOf(
            "t" to 3.0,
            "intensity" to 2.0,
            "centerX" to 0.5,
            "centerY" to 0.45,
            "widthPx" to 1.0,
            "heightPx" to 1.0,
        )
        assertEquals(6.0, probe.alphaAt(0.5, 0.5, uniforms), 1e-9)
    }

    @Test
    fun usesNormalizedCoordDividedBySizeUniforms() {
        val probe = AgslAlphaProbe(shader("float alpha = u + v;"))
        val uniforms = mapOf(
            "t" to 0.0,
            "intensity" to 1.0,
            "centerX" to 0.5,
            "centerY" to 0.5,
            "widthPx" to 1080.0,
            "heightPx" to 2400.0,
        )
        assertEquals(0.5 + 0.5, probe.alphaAt(540.0, 1200.0, uniforms), 1e-9)
    }

    @Test
    fun evaluatesBuiltinFunctionsAndEarlierLocals() {
        val probe = AgslAlphaProbe(
            shader(
                """
            float band = abs(v - 0.5);
            float soft = 1.0 - smoothstep(0.0, 0.25, band);
            float alpha = clamp(intensity, 0.0, 1.0) * soft * (0.5 + 0.5 * sin(t * 2.0));
                """.trimIndent(),
            ),
        )
        val uniforms = mapOf(
            "t" to 0.0,
            "intensity" to 5.0,
            "centerX" to 0.5,
            "centerY" to 0.5,
            "widthPx" to 1.0,
            "heightPx" to 1.0,
        )
        // intensity 被 shader 自己钳到 1；soft=1；sin(0)=0 → 0.5
        assertEquals(0.5, probe.alphaAt(0.5, 0.5, uniforms), 1e-9)
        // 边缘带外 soft=0
        assertEquals(0.0, probe.alphaAt(0.5, 0.99, uniforms), 1e-9)
    }

    @Test
    fun ignoresVectorStatementsAndTintLines() {
        val probe = AgslAlphaProbe(
            shader(
                """
            float2 p = float2(u, v);
            half3 tint = mix(half3(0.2, 0.9, 0.6), half3(0.5, 0.3, 0.9), u);
            float alpha = 1.0 - smoothstep(0.2, 0.4, abs(u - 0.5));
                """.trimIndent(),
            ),
        )
        val uniforms = mapOf(
            "t" to 0.0,
            "intensity" to 1.0,
            "centerX" to 0.5,
            "centerY" to 0.5,
            "widthPx" to 1.0,
            "heightPx" to 1.0,
        )
        assertEquals(1.0, probe.alphaAt(0.5, 0.5, uniforms), 1e-9)
        assertEquals(0.0, probe.alphaAt(1.0, 0.5, uniforms), 1e-9)
    }

    @Test
    fun rejectsShaderWithoutScalarAlphaStatement() {
        // 没有 `float alpha = …;` 就没法验证 —— 必须报错，不能默默返回 0。
        val probe = AgslAlphaProbe(shader("float other = 1.0;"))
        assertThrows(IllegalStateException::class.java) {
            probe.alphaAt(0.5, 0.5, emptyMap())
        }
    }

    @Test
    fun rejectsUnknownIdentifierInsteadOfGuessingZero() {
        val probe = AgslAlphaProbe(shader("float alpha = nope * 1.0;"))
        assertThrows(IllegalStateException::class.java) {
            probe.alphaAt(0.5, 0.5, emptyMap())
        }
    }
}
