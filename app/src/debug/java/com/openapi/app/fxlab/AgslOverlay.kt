package com.openapi.app.fxlab

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import com.openapi.app.R
import kotlinx.coroutines.isActive

/** AGSL RuntimeShader needs API 33; below that the gate reports it, never renders blank. */
fun agslSupported(sdkInt: Int): Boolean = sdkInt >= 33

/**
 * AGSL 后端内部的**子特效**标识。引擎维度仍是 `FxEngineId.AGSL_SHADER`（对比页那一排
 * 引擎 chip 不变），这里只回答「AGSL 里画哪一条程序化特效」。默认 [AgslEffectId.HALO]，
 * 保持既有验收口径不变。
 */
enum class AgslEffectId {
    /** 青色呼吸光环（基线，2026-11-24 设计）。 */
    HALO,

    /** 斜向流动的极光色带，靠锚点附近才亮。 */
    AURORA,

    /** 画布内缘的呼吸描边 + 中心留空的暗角。 */
    INNER_RIM,

    /** cue 触发后从锚点向外扩散的双环涟漪，波前出画即淡出。 */
    RIPPLE,
}

data class AgslEffectMeta(
    val id: AgslEffectId,
    val label: String,
    val visualNote: String,
)

/** AGSL 子特效目录；[all] 的顺序就是页面那一排 chip 的顺序。 */
object AgslEffectCatalog {

    val meta: Map<AgslEffectId, AgslEffectMeta> = mapOf(
        AgslEffectId.HALO to AgslEffectMeta(
            id = AgslEffectId.HALO,
            label = "光环",
            visualNote = "青色呼吸光环，环带外 alpha 归零",
        ),
        AgslEffectId.AURORA to AgslEffectMeta(
            id = AgslEffectId.AURORA,
            label = "极光",
            visualNote = "冷→暖流动色带，只在锚点附近显影",
        ),
        AgslEffectId.INNER_RIM to AgslEffectMeta(
            id = AgslEffectId.INNER_RIM,
            label = "描边",
            visualNote = "画布内缘呼吸描边，中心完全留空",
        ),
        AgslEffectId.RIPPLE to AgslEffectMeta(
            id = AgslEffectId.RIPPLE,
            label = "涟漪",
            visualNote = "从锚点向外扩的双环，出画后淡出",
        ),
    )

    val all: List<AgslEffectId> = meta.keys.toList()
}

/** 不选就是原来那条光环：默认值即既有验收口径。 */
fun defaultAgslEffectId(): AgslEffectId = AgslEffectId.HALO

/** 每条子特效一份 .agsl 资产；返回 0 表示缺资产（gate 会显示原因，不画空白）。 */
fun agslRawResFor(effect: AgslEffectId): Int = when (effect) {
    AgslEffectId.HALO -> R.raw.fxlab_agsl
    AgslEffectId.AURORA -> R.raw.fxlab_agsl_aurora
    AgslEffectId.INNER_RIM -> R.raw.fxlab_agsl_inner_rim
    AgslEffectId.RIPPLE -> R.raw.fxlab_agsl_ripple
}

/**
 * 所有子特效共用同一套 uniform：时间、强度、锚点（归一化），外加画布像素尺寸。
 *
 * 尺寸是必需的，不是装饰：AGSL `main(float2 coord)` 收到的是**像素坐标**，锚点若不乘
 * 宽高就会和 coord 量纲不符（旧 halo 正是这样，光环缩在左上角）。
 *
 * 钳位在这一层做完：NaN / 负数 / 超大值都不许漏进 GPU。
 */
fun agslUniformsFor(
    effect: AgslEffectId,
    tSeconds: Float,
    intensity: Float,
    widthPx: Float,
    heightPx: Float,
): Map<String, Float> = mapOf(
    "t" to (tSeconds.takeIf { it.isFinite() } ?: 0f).coerceAtLeast(0f),
    // 钳在 0..1，坏调用点不会把叠加层吹成一张白板。
    "intensity" to (intensity.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f),
    "centerX" to agslAnchor(effect).first,
    "centerY" to agslAnchor(effect).second,
    // 0/NaN 的尺寸会让 shader 里的除法变成 inf → 至少留 1px。
    "widthPx" to (widthPx.takeIf { it.isFinite() } ?: 1f).coerceAtLeast(1f),
    "heightPx" to (heightPx.takeIf { it.isFinite() } ?: 1f).coerceAtLeast(1f),
)

/** 兼容既有调用点：光环那套 uniform。 */
fun agslUniforms(tSeconds: Float, intensity: Float): Map<String, Float> =
    agslUniformsFor(AgslEffectId.HALO, tSeconds, intensity, 1080f, 2400f)

/** 特效锚点（归一化）——和立绘/贴纸的视觉中心对齐，不再是画面左上角。 */
private fun agslAnchor(effect: AgslEffectId): Pair<Float, Float> = when (effect) {
    AgslEffectId.HALO, AgslEffectId.RIPPLE, AgslEffectId.AURORA -> 0.5f to 0.45f
    AgslEffectId.INNER_RIM -> 0.5f to 0.5f
}

/** 子特效层面的可用性：AGSL 全部需要 API 33+，低版本给原因，不假回退。 */
fun agslEffectGate(effect: AgslEffectId, sdkInt: Int): GateOutcome =
    if (!agslSupported(sdkInt)) {
        GateOutcome.Unavailable("AGSL 需要 API 33+（本机 API $sdkInt）")
    } else if (agslRawResFor(effect) == 0) {
        GateOutcome.Unavailable("缺 ${effect.name} 的 AGSL shader 资产")
    } else {
        GateOutcome.Enabled
    }

/**
 * 叠加层用 ShaderBrush 画。构造包在 runCatching 里：GPU 驱动有差异，解析失败必须在
 * Lab 里显示出来（specs 的 no-silent-blank 口径）。
 *
 * [tick] 是渲染层的重播印章：「停」之后同一 cue 再触发，tick 变化 → remember 重置 →
 * 时间轴从零开始。
 */
@Composable
fun AgslGlowOverlay(
    active: Boolean,
    modifier: Modifier,
    effect: AgslEffectId = defaultAgslEffectId(),
    tick: Long = 0L,
) {
    val context = LocalContext.current
    var failure by remember { mutableStateOf<String?>(null) }
    val source = remember(effect) {
        runCatching { context.resources.openRawResource(agslRawResFor(effect)).reader().readText() }
            .onFailure { failure = it.message ?: it.javaClass.simpleName }
            .getOrNull()
    }
    var tSeconds by remember(effect, tick) { mutableFloatStateOf(0f) }
    LaunchedEffect(active, effect, tick) {
        if (!active || source == null) return@LaunchedEffect
        val start = System.nanoTime()
        while (isActive) {
            tSeconds = (System.nanoTime() - start) / 1_000_000_000f
            delay(16)
        }
    }
    when {
        failure != null -> Text("AGSL 不可用：$failure", modifier, color = Color.Red)
        !agslSupported(Build.VERSION.SDK_INT) ->
            Text("AGSL 需要 API 33+（本机 ${Build.VERSION.SDK_INT}）", modifier, color = Color.Yellow)
        source != null -> {
            val shader = remember(effect, source) {
                runCatching { RuntimeShader(source) }
                    .onFailure { failure = it.message ?: it.javaClass.simpleName }
                    .getOrNull()
            }
            if (shader != null) Canvas(modifier) {
                agslUniformsFor(effect, tSeconds, 1f, size.width, size.height)
                    .forEach { (name, value) -> shader.setFloatUniform(name, value) }
                drawRect(ShaderBrush(shader))
            }
        }
    }
}

private suspend fun delay(ms: Long) = kotlinx.coroutines.delay(ms)
