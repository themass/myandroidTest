package com.openapi.feature.companion.fx.particles

import android.util.Log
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
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicReference
import com.openapi.feature.companion.fx.FxAnchors
import com.openapi.feature.companion.fx.FxAssets
import com.openapi.feature.companion.fx.FxRenderPolicy
import com.openapi.feature.companion.fx.FxStageTransform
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
    /** 舞台捏合/平移快照（与 [com.openapi.feature.companion.fx.LottieFxLayer] 同一类型）：
     *  蝴蝶群跟随人物缩放与平移，锚点在任何档位都对得上。默认 IDENTITY = 不跟随。 */
    stage: FxStageTransform.Snapshot = FxStageTransform.Snapshot.IDENTITY,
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
        if (gestureSeq == 0L) {
            active = null
            return@LaunchedEffect
        }
        val effect = StageEffectMapper.fromGesture(gestureId) as? StageEffect.Play
            ?: return@LaunchedEffect
        // 词表分流：非通道条目归 LottieFxLayer 播，这里直接忽略（同一触发流两看各取所需）。
        val spec = FxAssets.lookup(effect.assetId) ?: return@LaunchedEffect
        if (!spec.particleChannel) return@LaunchedEffect
        // **触发必须留痕**（2026-11-30 b 段取数：三轮数字有效性存疑，而日志零 ParticleFx 痕迹
        // ——「没画」与「仪器不在」当时无法区分。这条层此前一行日志都没有）。
        Log.i(TAG, "trigger $gestureId seq=$gestureSeq → ${effect.assetId} (channel)")
        active = effect to gestureSeq
    }

    val current = active ?: return
    val effect = current.first
    val tick = current.second
    val decision = FxRenderPolicy.decide(effect, reducedMotion, particles)
    if (decision.mode != FxRenderPolicy.Mode.PLAY) {
        // SKIP/STATIC_FRAME（通道没有静态帧）都不画：立刻清场，不留糊帧。
        // **闸必须自报原因**：particles/reducedMotion/zoomed 三条都可能把蝴蝶静默挡掉，
        // 挡了不说就等于「触发成功但画面没东西」，取数会拿空转读数去判线。
        Log.w(
            TAG,
            "skip ${effect.assetId} mode=${decision.mode} reason=${decision.reason} " +
                "particles=$particles reducedMotion=$reducedMotion",
        )
        LaunchedEffect(effect, tick) { active = null }
        return
    }

    ParticleSwarm(
        effect = effect,
        seed = tick,
        pointOverride = pointOverride,
        // 换 tick 整段重建：同 cue 再触发从头飞。
        key = tick,
        stage = stage,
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
    stage: FxStageTransform.Snapshot,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val kind = kindFor(effect.assetId)
    // 渲染探针：Canvas **真被画过一次**才写，且只写第一帧的几何。
    // 为什么要有它（2026-11-30 b 段三轮读数有效性存疑）：日志能证明 sim 产点、
    // 证明层挂在树上，但不能证明「这一帧真画到屏幕上」。探针 null → Canvas 没进绘制；
    // 非 null → 顺带把锚盒与点径（px）报出来，一次答完「没画」还是「画了但看不见」。
    val probe = remember { AtomicReference<String>() }
    androidx.compose.runtime.key(key) {
        var frame by remember { mutableStateOf(ParticleFrame(FloatArray(0), 0)) }
        LaunchedEffect(Unit) {
            val sim = FxParticleSim(kind, seed, pointOverride)
            Log.i(TAG, "swarm start ${effect.assetId} seq=$seed kind=$kind scale=${sim.pointOverride}")
            var elapsedMs = 0L
            var lastBeatMs = -HEARTBEAT_INTERVAL_MS
            var firstFrameLogged = false
            while (isActive) {
                frame = sim.step(1f / 60f)
                // **首帧样本坐标**：只打一次，用来判「sim 在设备上产没产点、点落在哪」。
                // 全零 → 播种/积分在设备上有差异；正常但画不出来 → 问题在 Canvas/布局侧。
                if (!firstFrameLogged && frame.count > 0) {
                    firstFrameLogged = true
                    val s = frame.count.coerceAtMost(3) - 1
                    val samples = (0..s).joinToString(" ") {
                        "(${frame.positions[it * 2]},${frame.positions[it * 2 + 1]})"
                    }
                    Log.i(TAG, "first frame ${effect.assetId} live=${frame.count} $samples")
                }
                if (!sim.alive()) break
                delay(FRAME_DELAY_MS)
                elapsedMs += FRAME_DELAY_MS
                if (heartbeatDue(elapsedMs, lastBeatMs)) {
                    lastBeatMs = elapsedMs
                    Log.i(
                        TAG,
                        "heartbeat ${effect.assetId} seq=$seed t=${elapsedMs}ms live=${frame.count} " +
                            "canvas=${probe.get() ?: "never-drawn"}",
                    )
                }
            }
            Log.i(TAG, "swarm end ${effect.assetId} seq=$seed t=${elapsedMs}ms lastLive=${frame.count}")
            onDone()
        }
        BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            // 落位走 FxStageTransform（与 LottieFxLayer 同一个纯函数、同一组基准点/尺寸）：
            // 蝴蝶群跟人物一起缩放平移，捏合后锚点仍对得上——旧口径在这里只用 FxAnchors
            // 直算，放大态必然飘，于是整条通道被 ZOOMED_ANCHOR 挡掉（真机 2026-11-30）。
            val box = FxStageTransform.layout(
                effect.anchor,
                stage,
                maxWidth.value,
                maxHeight.value,
            )
            Canvas(
                modifier = Modifier
                    .size(width = box.width.dp, height = box.height.dp)
                    .offset(x = box.left.dp, y = box.top.dp),
                onDraw = {
                    if (probe.get() == null) {
                        val dot = minOf(size.width, size.height) * DOT_FRACTION
                        probe.set(
                            "box=${size.width.toInt()}x${size.height.toInt()}px dotR=${dot.toInt()}px",
                        )
                    }
                    // 蝴蝶群 = 实心身 + 一圈翅影：比 drawPoints 单点更像虫群，
                    // 成本仍是每点两次 drawCircle——512 点上限内可测（转正判据盯的就是它）。
                    val positions = frame.positions
                    val dot = minOf(size.width, size.height) * DOT_FRACTION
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

/**
 * 心跳节流（纯函数，JVM 钉）：`ParticleChannelInstrumentationTest` 钉间隔与不漂移。
 * 取数时它是「真在画」的时间轴——每 2s 一条，30s 窗口应看到 15 条左右。
 */
internal fun heartbeatDue(elapsedMs: Long, lastBeatMs: Long): Boolean =
    elapsedMs - lastBeatMs >= HEARTBEAT_INTERVAL_MS

private const val TAG = "ParticleFxLayer"
private const val HEARTBEAT_INTERVAL_MS = 2_000L
private const val FRAME_DELAY_MS = 16L
private const val DOT_FRACTION = 0.012f

private fun kindFor(assetId: String): ParticleKind = when (assetId) {
    FxAssets.BUTTERFLY -> ParticleKind.BUTTERFLY_SWARM
    else -> ParticleKind.AMBIENT_LOOP
}

// 琥珀色蝶群：与她的深色舞台底对比，不与金币雨/红封同色打架。
private val BodyColor = Color(0xFFFFC966)
private val WingColor = Color(0x66FFE3A6)
