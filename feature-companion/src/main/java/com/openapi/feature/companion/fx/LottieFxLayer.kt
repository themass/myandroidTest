package com.openapi.feature.companion.fx

import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 特效渲染层：引擎视口之后的 Box 兄弟（合成路径与「复位胶囊盖在 Live2D 画面」
 * 同一条已验证路径——不 setZOrderOnTop、不进 GL）。
 *
 * **不是新事件总线的消费者**——订阅的是既有 CompanionUiState.gesture /
 * CompanionUiState.gestureSeq（cmp.cue → AvatarEventMapper → Gesture 的 UI 镜像）。
 * 每次 gestureSeq 递增，本层用 StageEffectMapper.fromGesture 翻成 StageEffect 再播。
 *
 * 架构红线（验收 grep）：本文件只 import fx 包自己的类型、lottie、Compose。
 * 没有 DhEngineId、没有任何引擎符号；舞台状态以**不可变浮点快照**（[FxStageTransform.Snapshot]）
 * 进来——本层不认识引擎，只按仿射换算跟随捏合/平移。
 *
 * **绝不加 pointerInput/clickable**：手势仲裁只有 AvatarStageTransform 一处
 * （2026-11-23「捏合必死」教训），本层天然触摸穿透。
 *
 * 预缓存：进入组合即在 IO 把白名单 fromAssetSync 一遍（LottieCompositionFactory
 * 进程级缓存），触发时零解析。未命中 → 丢弃 + **带原因**的日志（见 prewarm 那段教训）。
 */
@Composable
fun LottieFxLayer(
    /** 既有 UI state 的 gesture id；null / 空 = 无待播。 */
    gestureId: String?,
    /** 既有 UI state 的 gestureSeq；递增触发一次（同 id 连发也能各播一次）。 */
    gestureSeq: Long,
    reducedMotion: Boolean,
    particles: Boolean,
    /**
     * 舞台捏合/平移快照（宿主从 `AvatarStageTransformState` 换算进来）。
     * 默认 [FxStageTransform.Snapshot.IDENTITY] = 不跟随——Lab 对比页这类没有舞台变换的
     * 调用方不必传。**真机教训（2026-11-30）**：这里曾经只有一个 `stageZoomed: Boolean`，
     * 于是 LIVE2D 默认 1.22 放大态下所有锚点特效被静默 SKIP，用户看不到猫耳/星星眼/脸红。
     */
    stage: FxStageTransform.Snapshot = FxStageTransform.Snapshot.IDENTITY,
    /**
     * 氛围循环槽（OpenDesign 03 FX 面板的「开/关」语义；用户 2026-11-29 投诉
     * 「再点一次不消失」）。非 null = 该氛围资产循环播放；null = 没有循环。
     * 槽位在调用方（`CompanionRoute`），不在这里——面板显示什么与画面播什么必须是同一份状态。
     * 叠帽约束升级：最多「循环 1 条 + 一次性 1 条」，一次性画在循环之上。
     */
    loopAssetId: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preloaded = remember { mutableStateMapOf<String, LottieComposition?>() }
    // 去重闸：按 assetId 记上次放行时刻。不是总线，是既有 gesture 流上的合并窗口。
    val lastSeen = remember { HashMap<String, Long>() }

    val requestedAsset = loopAssetId ?: (StageEffectMapper.fromGesture(gestureId) as? StageEffect.Play)?.assetId
    LaunchedEffect(requestedAsset) {
        // 6a 粒子通道的条目没有 json（由 ParticleFxLayer 画）——不预热它们，
        // 否则日志里永远挂着一条注定失败的 "prewarm failed"。
        val total = FxAssets.all.count { !it.particleChannel }
        val assets = FxAssets.all.filter { !it.particleChannel }.map { it.assetId }
        fxLoadOrder(assets, requestedAsset).forEach { assetId ->
            if (preloaded.containsKey(assetId)) return@forEach
            val spec = FxAssets.lookup(assetId) ?: return@forEach
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    LottieCompositionFactory
                        .fromAssetSync(context, FxAssets.assetPath(spec.assetId))
                }
            }
            val composition = result.getOrNull()?.value
            if (composition == null) {
                // **别只打 "prewarm failed"**：2026-11-30 真机 fx_sakura/fx_sunlight 就是这么
                // 悄悄挂了一整个验收轮——日志没有原因，本地 Gson 校验又是绿的，只能靠装机走查抓。
                // 现在把 parser 的异常打出来（JVM 侧同一份原因钉在 FxLottieParsableTest）。
                val cause = result.exceptionOrNull() ?: result.getOrNull()?.exception
                Log.w(TAG, "prewarm failed: ${spec.assetId} cause=" +
                    "${cause?.javaClass?.simpleName}: ${cause?.message}")
            }
            preloaded[spec.assetId] = composition
        }
        // 汇总一行：走查时「27/28 就绪」这条是判断「这条特效到底有没有素材可用」的起点，
        // 没有它，某条不显示就只能是「素材没加载 vs 策略挡了 vs 画了看不见」三选一猜。
        Log.i(TAG, "prewarm done: ${assets.count { preloaded[it] != null }}/$total ready")
    }

    // 循环槽占用时，一次性点击也要立即加载，不能排在循环素材之后。
    LaunchedEffect(gestureSeq) {
        if (gestureSeq == 0L) return@LaunchedEffect
        val asset = (StageEffectMapper.fromGesture(gestureId) as? StageEffect.Play)?.assetId
            ?: return@LaunchedEffect
        if (!FxAssets.hasLottieAsset(asset) || preloaded.containsKey(asset)) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatching { LottieCompositionFactory.fromAssetSync(context, FxAssets.assetPath(asset)) }
        }
        val composition = result.getOrNull()?.value
        if (composition == null) Log.w(TAG, "requested load failed: $asset", result.exceptionOrNull() ?: result.getOrNull()?.exception)
        preloaded[asset] = composition
    }

    // 氛围循环：先画（垫底），一次性特效画在它上面。槽位清空 = 立刻消失（面板再点就是停）。
    val loop = loopAssetId
    if (loop != null) {
        val loopEffect = remember(loop) {
            FxAssets.lookup(loop)?.let {
                StageEffect.Play(it.assetId, it.anchor, StageEffect.LOOP_UNTIL_CANCELLED)
            }
        }
        if (loopEffect != null) {
            val loopDecision = FxRenderPolicy.decide(loopEffect, reducedMotion, particles)
            val loopComposition = preloaded[loop]
            // 只有 PLAY 才循环：氛围在减弱动态/粒子关时被策略挡掉，这里绝不偷播。
            if (loopDecision.mode == FxRenderPolicy.Mode.PLAY && loopComposition != null) {
                key(loop) {
                    val loopAnim by animateLottieCompositionAsState(
                        composition = loopComposition,
                        iterations = Int.MAX_VALUE,
                    )
                    RenderFx(loopEffect, loopComposition, stage, modifier) { loopAnim }
                }
            }
        }
    }

    // 同一时刻只渲染最近一条**一次性**特效（叠帽约束，方案 §2.4.2）。
    // tick 随 gestureSeq 走：同 assetId 再触发时 key 变 → 动画重开。
    var active by remember { mutableStateOf<Pair<StageEffect.Play, Long>?>(null) }
    LaunchedEffect(gestureSeq) {
        if (gestureSeq == 0L) {
            active = null
            lastSeen.clear()
            return@LaunchedEffect
        }
        val effect = StageEffectMapper.fromGesture(gestureId) as? StageEffect.Play
            ?: return@LaunchedEffect
        // 词表分流：粒子通道的条目归 ParticleFxLayer 画，本层没有它的 json。
        if (FxAssets.lookup(effect.assetId)?.particleChannel == true) return@LaunchedEffect
        val now = System.nanoTime()
        if (dedupe(lastSeen[effect.assetId], now) == DedupeAction.DROP) {
            Log.d(TAG, "dedupe ${effect.assetId} (<${FX_DEDUPE_WINDOW_MS}ms)")
            return@LaunchedEffect
        }
        lastSeen[effect.assetId] = now
        // 触发留痕（与 ParticleFxLayer 同一口径，2026-11-30 协调线走查指出：粒子层有仪器、
        // 这条层没有，于是 10 条非 FULL 特效的可见性只能靠像素差分猜——「素材没加载 vs 策略挡了
        // vs 画了看不见」三选一。成功路径也必须能自证）。
        Log.i(TAG, "trigger $gestureId seq=$gestureSeq → ${effect.assetId}")
        active = effect to gestureSeq
    }

    val current = active ?: return
    val effect = current.first
    val tick = current.second
    val decision = FxRenderPolicy.decide(effect, reducedMotion, particles)
    if (decision.mode == FxRenderPolicy.Mode.SKIP) {
        // 闸必须自报原因（粒子层已补，这条层同样不能静默）。
        Log.w(
            TAG,
            "skip ${effect.assetId} mode=${decision.mode} reason=${decision.reason} " +
                "particles=$particles reducedMotion=$reducedMotion",
        )
        LaunchedEffect(effect, tick) { active = null }
        return
    }
    val composition = preloaded[effect.assetId]
    if (composition == null) {
        if (preloaded.containsKey(effect.assetId)) {
            // 预热跑完但这条素材解析失败：没有可播的帧，自报原因后清场。
            LaunchedEffect(effect, tick) {
                Log.i(TAG, "no cached composition for ${effect.assetId}, drop")
                active = null
            }
        } else {
            // 保留本次请求，直加载完成后重组合；新请求或离开舞台会取消旧请求。
            LaunchedEffect(effect, tick) {
                Log.i(TAG, "waiting for ${effect.assetId}, seq=$tick")
                kotlinx.coroutines.delay(4_000L)
                if (active?.second == tick && preloaded[effect.assetId] == null) {
                    Log.w(TAG, "load timed out for ${effect.assetId}, seq=$tick")
                    active = null
                }
            }
        }
        return
    }

    // key(tick)：同资产再触发时整段重组合，animate 从头播。
    key(tick) {
        if (decision.mode == FxRenderPolicy.Mode.STATIC_FRAME) {
            RenderFx(effect, composition, stage, modifier) { STATIC_FRAME_PROGRESS }
        } else {
            val animation = animateLottieCompositionAsState(
                composition = composition,
                iterations = if (effect.repeat == StageEffect.LOOP_UNTIL_CANCELLED) {
                    Int.MAX_VALUE
                } else {
                    effect.repeat.coerceAtLeast(1)
                },
            )
            // **播完即清场**（投诉 2026-11-29「再点一次不消失」的根因）：以前 active
            // 永不清空，最后一条特效的末帧会一直糊在舞台上——用户以为它「还在开」，
            // 再点一次只是从中间重放。时长=素材 duration × 遍数；循环（LOOP）不走这条
            // 清场——循环的存续由 fxLoopAssetId 槽管（面板再点 = 清槽 = 停）。
            if (effect.repeat != StageEffect.LOOP_UNTIL_CANCELLED) {
                LaunchedEffect(effect, tick) {
                    kotlinx.coroutines.delay((composition.duration * effect.repeat.coerceAtLeast(1)).toLong())
                    if (active?.second == tick) active = null
                }
            }
            RenderFx(effect, composition, stage, modifier) { animation.progress }
        }
    }
}

/**
 * 落位换算走 [FxStageTransform]（纯函数，JVM 钉）：Dp 进 Dp 出，与引擎视口用同一个仿射
 * （以视口中心为原点缩放 + 平移分数）。锚点在捏合/拖图后仍落在人物身上——这正是
 * 旧 `ZOOMED_ANCHOR` 闸想防而防不住的漂移。
 */
@Composable
private fun RenderFx(
    effect: StageEffect.Play,
    composition: LottieComposition,
    stage: FxStageTransform.Snapshot,
    modifier: Modifier,
    progressProvider: () -> Float,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
        val box = FxStageTransform.layout(
            effect.anchor,
            stage,
            maxWidth.value,
            maxHeight.value,
        )
        // **成功路径也要自证**（2026-11-30 协调线走查指出：粒子层有心跳/探针，这条层只有失败
        // 日志——于是「这条特效没显示」只能是「素材没加载 / 策略挡了 / 画了看不见」三选一猜）。
        // 落位按 Dp 报出：跟随变换后它随档位变，走查据此知道该盯屏幕哪一块（cat_ears 这种
        // 贴头部的，浮层遮挡与看错区域会造成假阴性）。
        LaunchedEffect(effect, composition) {
            Log.i(
                TAG,
                "render ${effect.assetId} anchor=${effect.anchor} " +
                    "box=[${box.left.toInt()},${box.top.toInt()} " +
                    "${box.width.toInt()}x${box.height.toInt()}]dp " +
                    "stage=${stage.scale}x/off=${stage.offsetXFraction},${stage.offsetYFraction}",
            )
        }

        LottieAnimation(
            composition = composition,
            progress = progressProvider,
            modifier = Modifier
                .size(width = box.width.dp, height = box.height.dp)
                .offset(x = box.left.dp, y = box.top.dp),
        )
    }
}

private const val STATIC_FRAME_PROGRESS = 0.5f
private const val TAG = "LottieFxLayer"
