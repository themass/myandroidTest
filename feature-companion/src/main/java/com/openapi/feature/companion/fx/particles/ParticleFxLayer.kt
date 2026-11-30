package com.openapi.feature.companion.fx.particles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.openapi.feature.companion.fx.FxAnchors
import com.openapi.feature.companion.fx.FxAssets
import com.openapi.feature.companion.fx.FxRenderPolicy
import com.openapi.feature.companion.fx.StageEffect
import com.openapi.feature.companion.fx.StageEffectMapper
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 6a CPU 粒子通道的渲染层：`Canvas.drawPoints` 画 [FxParticleSim] 的帧（API21+，不进 GL）。
 *
 * 与 [com.openapi.feature.companion.fx.LottieFxLayer] 同一条合成路径（引擎视口之后的
 * Box 兄弟）、同一个触发流（gesture + gestureSeq → [StageEffectMapper.fromGesture]）、
 * 同一个降级闸（[FxRenderPolicy]——粒子通道在策略里比 Lottie 事件类更严）。
 * **不另起总线、不加 pointerInput**（架构红线由 `FxEngineAgnosticTest` 扫源码钉）。
 *
 * 帧驱动：`while(isActive){ sim.step(1/60); 提交 }`——固定步长让确定性模拟与 vsync 解耦，
 * 模拟停（寿命尽/stop）即退出循环清场。每 tick（gestureSeq）重建一个 seeded sim：
 * 同一条 cue 重发 = 新种子 = 新随机型但可复现（seed=tick，与 Lab 试验期同口径）。
 *
 * 点数上限 512（[FxParticleSim] 内建）——这是转正判据的取数口径，不是渲染参数。
 */
@Composable
fun ParticleFxLayer(
    gestureId: String?,
    gestureSeq: Long,
    reducedMotion: Boolean,
    particles: Boolean,
    stageZoomed: Boolean,
    /**
     * b 段取数规模（[StageParticleChannel.pointOverride]）：0 = 出厂蝴蝶 64 点。
     * 由调用方（Lab host）读 pref 传进来——本层不自己碰 prefs，保持渲染层无状态副作用。
     * 改这个值只影响**下一次触发**（sim 按 tick 重建），所以取数流程是「设值 → 触发 → 读数」。
     */
    pointOverride: Int = 0,
    modifier: Modifier = Modifier,
) {
    var active by remember { mutableStateOf<Pair<StageEffect.Play, Long>?>(null) }
    LaunchedEffect(gestureSeq) {
        if (gestureSeq == 0L) return@LaunchedEffect
        val effect = StageEffectMapper.fromGesture(gestureId) as? StageEffect.Play
            ?: return@LaunchedEffect
        // 词表分流：非通道条目归 LottieFxLayer 播，这里直接忽略（同一触发流两看各取所需）。
        val spec = FxAssets.lookup(effect.assetId) ?: return@LaunchedEffect
        if (!spec.particleChannel) return@LaunchedEffect
        active = effect to gestureSeq
    }

    val current = active ?: return
    val effect = current.first
    val tick = current.second
    val decision = FxRenderPolicy.decide(effect, reducedMotion, particles, stageZoomed)
    if (decision.mode != FxRenderPolicy.Mode.PLAY) {
        // SKIP/STATIC_FRAME（通道没有静态帧）都不画：立刻清场，不留糊帧。
        LaunchedEffect(effect, tick) { active = null }
        return
    }

    ParticleSwarm(
        effect = effect,
        seed = tick,
        pointOverride = pointOverride,
        // 换 tick 整段重建：同 cue 再触发从头飞。
        key = tick,
        modifier = modifier,
        // 清场按 tick 判：新 cue 已经换过 active 时，旧群的退出回调不能把它抹掉。
        onDone = { if (active?.second == tick) active = null },
    )
}

@Composable
private fun ParticleSwarm(
    effect: StageEffect.Play,
    seed: Long,
    pointOverride: Int,
    key: Long,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val kind = kindFor(effect.assetId)
    androidx.compose.runtime.key(key) {
        var frame by remember { mutableStateOf(ParticleFrame(FloatArray(0), 0)) }
        LaunchedEffect(Unit) {
            val sim = FxParticleSim(kind, seed, pointOverride)
            while (isActive) {
                frame = sim.step(1f / 60f)
                if (!sim.alive()) break
                delay(16)
            }
            onDone()
        }
        BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            // 锚点盒换算直接用 fx 包的 FxAnchors（与 LottieFxLayer 同一组基准点/尺寸——
            // 词表改画位，两条通道一起改，不留第二套事实源）。
            val anchor = effect.anchor
            val width = maxWidth * FxAnchors.widthFraction(anchor)
            val height = if (anchor == StageEffect.Anchor.FULL) maxHeight else width
            val point = FxAnchors.point(anchor)
            val left = (maxWidth * point.x) - width / 2f
            val top = (maxHeight * point.y) - height / 2f
            Canvas(
                modifier = Modifier
                    .size(width = width, height = height)
                    .offset(x = left, y = top),
                onDraw = {
                    // 蝴蝶群 = 实心身 + 一圈翅影：比 drawPoints 单点更像虫群，
                    // 成本仍是每点两次 drawCircle——512 点上限内可测（转正判据盯的就是它）。
                    val positions = frame.positions
                    val dot = minOf(size.width, size.height) * 0.012f
                    for (i in 0 until frame.count) {
                        val px = positions[i * 2] * size.width
                        val py = positions[i * 2 + 1] * size.height
                        drawCircle(BodyColor, radius = dot, center = Offset(px, py))
                        drawCircle(
                            WingColor, radius = dot * 1.9f, center = Offset(px, py),
                            style = Stroke(width = dot * 0.7f),
                        )
                    }
                },
            )
        }
    }
}

private fun kindFor(assetId: String): ParticleKind = when (assetId) {
    FxAssets.BUTTERFLY -> ParticleKind.BUTTERFLY_SWARM
    else -> ParticleKind.AMBIENT_LOOP
}

// 琥珀色蝶群：与她的深色舞台底对比，不与金币雨/红封同色打架。
private val BodyColor = Color(0xFFFFC966)
private val WingColor = Color(0x66FFE3A6)
