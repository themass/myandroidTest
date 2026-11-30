package com.openapi.ks.myapp.dh

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.content.IntentFilter
import android.opengl.GLSurfaceView
import android.os.Build
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.openapi.ks.myapp.companion.CallColors
import com.openapi.feature.companion.fx.LottieFxLayer
import com.openapi.feature.companion.fx.FxTarget
import com.openapi.feature.companion.fx.FxStageTransform
import com.openapi.feature.companion.fx.StageFxOptions
import com.openapi.feature.companion.fx.particles.FxParticleSim
import com.openapi.feature.companion.fx.particles.ParticleFxLayer
import com.openapi.feature.companion.fx.particles.StageParticleChannel
import com.openapi.ks.myapp.avatar.AvatarSpec
import com.openapi.ks.myapp.avatar.AvatarTouch
import com.openapi.ks.myapp.avatar.AvatarTouchKind
import com.openapi.ks.myapp.avatar.LayeredAvatar
import com.openapi.ks.myapp.avatar.SimpleAvatar
import com.openapi.ks.myapp.avatar.TouchResult
import kotlinx.coroutines.launch
import java.io.File

/**
 * 引擎视口：只画当前引擎的画面。
 *
 * 切换不在这里——chips 叠在通话控件上点不到，也把原来的形象盖没了。
 * 选哪个引擎由通话页右上角下拉决定，调用方传入 [engineId]。
 */
@Composable
fun DigitalHumanLabHost(
    spec: AvatarSpec?,
    mouthLevel: kotlinx.coroutines.flow.StateFlow<Float>?,
    modifier: Modifier = Modifier,
    remotePcm: kotlinx.coroutines.flow.Flow<ByteArray>? = null,
    engineId: DhEngineId = DhEngineId.SIMPLE,
    /**
     * 点了她一下：上报归一化区域（"head"/"body"，与分层立绘同一语义），由 agent 决定
     * 回不回。本地脉冲反馈不等这个回调——点了没反应是体验底线。null = 不监听（聊天页）。
     */
    onTapped: ((String) -> Unit)? = null,
    /**
     * 长按她：呼出动作轮盘。null = 不监听（聊天页与调试舞台）。
     * 长按不做脉冲——长按的即时反馈就是轮盘本身弹出来。
     */
    onLongPressed: (() -> Unit)? = null,
    /**
     * dh-lab 测试语音 rig 的**生产注入路径**：把 PCM 块送进远端音频轨回调共用的
     * 下游入口（[com.openapi.ks.myapp.companion.CompanionTransport.injectLabAudioPcm16k]
     * 的实现方，通话页由 CompanionRoute 接 `chatViewModel::injectLabAudioPcm16k`）。
     * 返回 false = 这条连接没有可注入通路（Fake 替身），rig 降级回 bridge 直喂。
     * null（聊天页/调试舞台）= 直接用 bridge 直喂。
     */
    audioInjector: ((ByteArray) -> Boolean)? = null,
    /**
     * 通话页主题。GL 系引擎（Live2D）把背景色推进 native 当每帧清屏色——页面渐变
     * 画在 Compose 层，GLSurfaceView 把它整个盖住，不透进去就是大黑底。null =
     * 无主题（聊天页/调试舞台），引擎保持各自默认背景。
     */
    theme: com.openapi.ks.myapp.companion.CallTheme? = null,
    /**
     * Live2D 多形象（用户 2026-11-23「demo里有好几个形象，是否可以都集成建立可切换」）：
     * cacheRoot(LIVE2D) 下的模型目录名（白名单见 [Live2dModels]）。变化时**重建** Live2D
     * 引擎实例（release 旧的再 create，并由 `key(e)` 重建 AndroidView/GLSurfaceView 表面；
     * 禁两个 native 叠加，也禁同 View 热切换——真机 2026-12-01 黑屏，见 [Live2dModelSwitchPolicy]）。
     * 非 Live2D 引擎忽略。
     */
    live2dModel: String = "ATRI",
    /**
     * 服务端 her payload 的触摸声明原文（`/v1/hers/{id}` 的 `touch_zones`，§3.1b）。
     * null / 空白 = 服务端没给（旧服务端）→ 触摸声明完全来自本地 wardrobe-spec，
     * 与触摸刀 C6 落地以来逐字节一致。喂进来的解析与校验见 [HerTouchPayload]。
     */
    touchPayloadJson: String? = null,
    /**
     * 当前引擎实例的快照（换形象/换装托盘直接调 wardrobeRows()/advanceWardrobe()/
     * modelLabel()）。引擎销毁时回 null。null 参数 = 调用方不需要（聊天页/调试舞台）。
     */
    onEngineChanged: ((DigitalHumanEngine?) -> Unit)? = null,
    /**
     * Simple 舞台的形象回退（真机投诉 2026-11-23「simple 没有形象，只有一个字」）：
     * 角色没有旧格式形象包（avatarFiles==null）却有分层立绘时，把分层立绘喂进
     * Simple 舞台，而不是退回首字占位圆。分层立绘自绘互动波纹（[LayeredAvatar]），
     * 捏合缩放与长按托盘仍由舞台判定器管（onTap 传 null = 单指事件落给分层立绘）。
     */
    simpleFallback: com.openapi.ks.myapp.avatar.LayeredAvatarPack? = null,
    /**
     * Simple 舞台分层立绘的表情目标（教学演示「老师做表情」用，见 [com.openapi.ks.myapp.avatar.TeacherExpression]）。
     * 默认 [com.openapi.ks.myapp.avatar.TeacherExpression.IDLE] = 零增量，通话页与之前完全一致。
     */
    teacherExpression: com.openapi.ks.myapp.avatar.TeacherExpression =
        com.openapi.ks.myapp.avatar.TeacherExpression.IDLE,
    /**
     * 舞台特效：订阅既有 [CompanionUiState.gesture]/[CompanionUiState.gestureSeq]
     * （cmp.cue → AvatarEventMapper → Gesture 的 UI 镜像），**不另起事件总线**。
     * null / 0 = 不播（聊天页/调试舞台）。
     */
    gestureId: String? = null,
    gestureSeq: Long = 0L,
    /** 通话页飘散粒子开关；关 → 氛围类特效不播（[FxRenderPolicy]）。 */
    particles: Boolean = true,
    /**
     * FX 面板的氛围循环槽（OpenDesign 03；用户 2026-11-29 投诉「再点一次不消失」）。
     * 非 null = 该氛围资产循环播；null = 无循环。槽位在通话页（面板显示与画面播同一份状态）。
     */
    fxLoopAssetId: String? = null,
    /** dh-lab 门内「特效测试」按钮；null = 不显示。Route 接到 emitStageGesture(gestureId). */
    onLabFxTest: ((String) -> Unit)? = null,
    /**
     * dh-lab 面板「我」区：点一下 = 把相机小窗的贴纸换成该资产（贴在本机画面上，
     * 不进舞台、不进发送的视频）。null = 不显示「我」区。
     */
    onLabUserStickerPick: ((String) -> Unit)? = null,
    /** 当前选中的「我」贴纸资产 id；null = 相机模块默认（摸头爱心）。 */
    selectedUserSticker: String? = null,
    /** 通话页右下角小窗：前置相机 + 头顶 Lottie（debug 面板的「我」区据此置灰）。 */
    labFaceCameraPip: Boolean = false,
    /**
     * 人脸贴纸小窗的**生产**渲染开关（FX 面板一键「开启人脸相机」，2026-11-29）。
     * true = 用户已开相机且内容已注入 → 渲染小窗。与 [labFaceCameraPip] 分开：后者只喂
     * debug 面板的置灰判断，这条决定正式包里的像素。两个 P0（小窗黑屏 / 关窗 SIGSEGV）已在
     * 主线修掉（8a87ef2c / 2c2f415d），所以这里不再挂 DhLabGate；权限在渲染处现查。
     */
    faceCameraPipActive: Boolean = false,
    /**
     * 小窗自带「×」的关闭回调（用户 2026-11-30 真机报障：菜单钮被 Lab 浮层压住，
     * 小窗开着没有任何关闸，相机常开关不掉）。null = 不显示 ×（保持现行为）。
     * Route 接到与菜单同一份偏好的关闭链（faceCameraOn=false + faceCamPrefs.enabled=false）。
     */
    onFaceCameraClose: (() -> Unit)? = null,
    /** 小窗手势 → 舞台 cue（"wave"/"pat_head"）；Route 接到 emitStageGesture，不另起总线。 */
    onCameraStageGesture: ((String) -> Unit)? = null,
    /**
     * 小窗内容本体由**组合根注入**：feature 互不依赖（ModuleGraphTest 分层规则，
     * 2026-11-23 正解），:feature-companion 不 import :feature-camera-fx——
     * HomeScreen（:app）传 `CameraFxStickerPip`。null = 不渲染小窗。
     * [stickerAssetId] 透传给相机侧选贴纸（须 ∈ 其 StickerAssetIds 白名单）。
     */
    faceCameraPipContent: (@Composable (Modifier, onGesture: (String) -> Unit, stickerAssetId: String?) -> Unit)? = null,
) {
    val context = LocalContext.current
    DhLabBootstrap.ensureDefaults()

    // 进程级形象熔断：native 引擎崩在 SIGSEGV 里 Java 层拦不住，冷启动发现上次死在
    // 形象页就隔离该引擎，本次直接降级 SIMPLE（最基础的无形象页面），不再尝试加载。
    val watchdog = remember { DhEngineWatchdog(context).also { it.onColdStart() } }
    val effectiveEngineId = if (watchdog.isQuarantined(engineId)) DhEngineId.SIMPLE else engineId

    var swapping by remember { mutableStateOf(false) }

    // 不 key live2dModel：bridge 不 key initial（见下），多造的那个实例没人接管会直接泄漏。
    // 换形象由下面的 LaunchedEffect(live2dModel) 走 replaceWith，与切引擎同一条路径。
    val initial = remember(effectiveEngineId) {
        if (labEngineAvailable(context, effectiveEngineId, live2dModel)) {
            createLabEngine(context, effectiveEngineId, live2dModel)
        } else {
            DhEngineRegistry.create(context, DhEngineId.SIMPLE)
        }
    }
    val bridge = remember { DigitalHumanBridge(initial) }
    var engine by remember { mutableStateOf(bridge.current()) }
    val rigScope = rememberCoroutineScope()

    // 双指缩放/拖动：Live2D 人物太小看不到唇形，所有引擎统一支持 1..4x 捏合放大，
    // 放大后单指拖动，1x 时单指事件原样透传给引擎（点击触发形象动画、Live2D 视线）。
    val stage = rememberAvatarStageTransform()
    // 让位态快照上行（设计稿 §2.3）：通话页 fullBleed 会 provide 一枚 StageMotionFeed，
    // 这里把 stage 的 scale/offset 流写进去（snapshotFlow 天然去重：画面停着就不再发帧）。
    // 没有 provider（聊天页/教学页）= 什么都不写，旧语义逐字节不变。
    val stageMotionFeed = com.openapi.ks.myapp.companion.LocalStageMotionFeed.current
    LaunchedEffect(stage, stageMotionFeed) {
        val feed = stageMotionFeed ?: return@LaunchedEffect
        snapshotFlow { Triple(stage.scale, stage.offsetX, stage.offsetY) }
            .collect { (s, x, y) ->
                feed.publish(
                    com.openapi.ks.myapp.companion.StageFrame(
                        uptimeMs = android.os.SystemClock.uptimeMillis(),
                        scale = s,
                        offsetX = x,
                        offsetY = y,
                    ),
                )
            }
    }
    LaunchedEffect(engine) {
        stage.reset(if (engine.id == DhEngineId.LIVE2D) LIVE2D_HOME_SCALE else 1f)
    }

    // 点她一下的本地脉冲：按下缩 2% 抬手弹回。减弱动态时缩放归零，只剩震动。
    val reducedMotion = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val pulseSpec = remember(reducedMotion) { stageTapPulse(reducedMotion) }
    var tapPressed by remember { mutableStateOf(false) }
    val tapScale by animateFloatAsState(
        targetValue = if (tapPressed) 1f - pulseSpec.scaleDelta else 1f,
        animationSpec = tween(if (tapPressed) pulseSpec.pressDownMs else pulseSpec.returnMs),
        label = "tapPulse",
    )
    LaunchedEffect(tapPressed) {
        if (tapPressed) {
            kotlinx.coroutines.delay(pulseSpec.pressDownMs.toLong())
            tapPressed = false
        }
    }
    val haptics = LocalHapticFeedback.current
    val tappedNow by androidx.compose.runtime.rememberUpdatedState(onTapped)

    // 激活即上膛：正常销毁走 markClean；native crash 让标记残留 → 下次冷启动熔断。
    // release 仍只归 DisposableEffect(Unit)/replaceWith 管——切换时 bridge.current()
    // 已经是新引擎，这里绝不能碰它。
    DisposableEffect(Unit) {
        onDispose { bridge.current().release() }
    }
    DisposableEffect(engine) {
        val live = bridge.current().id
        watchdog.markActive(live)
        onDispose {
            if (bridge.current().id == live) watchdog.markClean()
        }
    }

    // 测试语音 rig（debug/lab 包）：
    //   adb shell am broadcast -a com.openapi.ks.chat.action.DH_TEST_AUDIO --es clip long --ei motion 0
    // 喂 PCM/幅度给**当前**引擎；未推素材或 clip 不存在时回 0，画面不受影响。
    DisposableEffect(context) {
        val debuggable = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!debuggable) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val clip = intent.getStringExtra(DhTestAudio.EXTRA_CLIP) ?: "sentence"
                val motion = intent.getIntExtra(DhTestAudio.EXTRA_MOTION, -1).takeIf { it >= 0 }
                val file = File(DhTestAudio.clipsDir(context.filesDir), "$clip.wav")
                if (!file.isFile) {
                    Log.i("DhTestAudio", "missing clip ${file.name}（先跑 seed-assets.sh audio）")
                    return
                }
                rigScope.launch {
                    // 有 VM 注入通道时优先走它：PCM 从远端音频轨回调共用的下游入口
                    // 进 transport（电平提取 → mouthLevel → bridge → setMouth），
                    // 与真通话同路。返回 false（Fake 替身/无通路）时 rig 内部降级
                    // 回 bridge 直喂——聊天页没有 VM 注入通道也是这条路。
                    val n = DhTestAudio.play(file, bridge, motion, audioInjector)
                    Log.i("DhTestAudio", "played ${clip}: ${n} bytes -> ${bridge.current().id}")
                }
            }
        }
        val filter = IntentFilter(DhTestAudio.ACTION_PLAY)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, android.content.Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // 下拉换了引擎：先 release 再 create，禁止两个 native 引擎叠在一起。
    // 首帧不在这里切（初始引擎已由 effectiveEngineId 决定）——尤其被熔断的持久偏好
    // 绝不能自动重试，否则每次冷启动都崩一次。只有用户随后**主动**选中被熔断的引擎
    // 才解除隔离、再试一次（再崩再熔）。
    // 只跳过「首次组合」；之后用户选回最初那个 id（例如：持久偏好是 Duix 但被熔断降级成
    // SIMPLE，用户先点 Live2D 再点回 Duix）必须照常切换。以前拿 initialEngineId 比较，
    // 选回初始 id 会被当成「没变」吞掉，菜单打勾 Duix、屏幕却还是 Live2D。
    var lastRequestedEngineId by remember { mutableStateOf(engineId) }
    LaunchedEffect(engineId) {
        if (engineId == lastRequestedEngineId) return@LaunchedEffect
        val previous = lastRequestedEngineId
        lastRequestedEngineId = engineId
        watchdog.clear(engineId)
        val target = DhEngineSwapPolicy.target(engineId, previous, watchdog::isQuarantined)
            ?: return@LaunchedEffect
        if (!labEngineAvailable(context, target, live2dModel)) return@LaunchedEffect
        swapping = true
        val next = bridge.replaceWith { createLabEngine(context, target, live2dModel) }
        spec?.let { next.bind(it) }
        engine = next
        swapping = false
    }

    LaunchedEffect(spec) {
        spec?.let { bridge.current().bind(it) }
    }

    // 换形象（工具盒「关于她」/ 通话内形象列表 → 偏好 → 参数）：
    // 2026-12-01 真机黑屏（V2279A）——native 原地热切换（同一 View 上 changeModel）拆旧
    // 模型时断开已挂接的 EGL window 却不重连，ATRI→Amadeus→ATRI 后舞台永久黑屏；
    // logcat：`hotswap model->Amadeus` 后紧跟 SurfaceView `disconnect` /
    // `EGLNativeWindowType disconnect failed`。预编译 .so 不修，所以换形象**一律重建
    // 引擎实例**：先验目标包 availability（不可用就保留旧形象，不黑屏），再
    // bridge.replaceWith（旧实例 release：onPause → nativeOnStop/OnDestroy），
    // engine 引用一变，下面 `key(e)` + `remember(e)` 会重造 AndroidView /
    // GLSurfaceView 新表面并 nativeOnStart 上装目标模型——与下拉切引擎同一条已验证路径。
    // 首跳也要跑：注册表造的实例永远是默认 ATRI，持久偏好存别的形象时要换过去。
    // 拿本 effect 捕获的那个引擎实例去比（切引擎后引擎 effect 与这个 effect 同帧重启、
    // 引擎 effect 先跑；stale 校验兜并发切换）。
    LaunchedEffect(live2dModel, engine) {
        val current = bridge.current()
        val target = Live2dModels.sanitize(live2dModel)
        val currentModel = (current as? Live2dDigitalHumanEngine)?.modelLabel().orEmpty()
        // 只在「确实是 Live2D 且目标不同」时探测；探测本身会临时建实例，必须很克制。
        val needsProbe = current.id == DhEngineId.LIVE2D &&
            target.isNotBlank() &&
            target != currentModel
        val action = Live2dModelSwitchPolicy.decide(
            engineId = current.id,
            currentModel = currentModel,
            targetModel = target,
            targetAvailable = needsProbe && labEngineAvailable(context, DhEngineId.LIVE2D, target),
        )
        if (action != Live2dModelSwitchAction.REBUILD_ENGINE) return@LaunchedEffect
        // stale 校验兜并发切换：effect 重启或下拉切引擎可能已经把 current 换掉。
        if (bridge.current() !== current) return@LaunchedEffect
        swapping = true
        try {
            val next = bridge.replaceWith { createLabEngine(context, DhEngineId.LIVE2D, target) }
            spec?.let { next.bind(it) }
            engine = next
        } finally {
            swapping = false
        }
    }

    // 服务端触摸声明进引擎（§3.5 touch_zones 的最后一公里）。
    // key 带 engine：换引擎/换形象造的是**新实例**，它没有这份声明，必须重推一次。
    // 声明的解析与校验不在这里（贴包一侧才看得见槽位词表与 HitAreas[].Id）。
    LaunchedEffect(touchPayloadJson, engine) {
        (bridge.current() as? Live2dDigitalHumanEngine)?.setTouchPayload(touchPayloadJson)
    }

    // 当前引擎实例发布给调用方（收纳盒换装 / advanceWardrobe）。换形象时 engine 引用
    // 会变，但 dispose 里不能推 null——真机「换装全无」就是这一帧 stageEngine 被清空。
    DisposableEffect(Unit) {
        onDispose { onEngineChanged?.invoke(null) }
    }
    SideEffect {
        onEngineChanged?.invoke(bridge.current())
    }
    LaunchedEffect(mouthLevel, engine) {
        val flow = mouthLevel ?: return@LaunchedEffect
        // 吃 PCM 的引擎（Duix）有真 PCM 流时，不再用音量合成假 PCM。
        flow.collect { if (!(remotePcm != null && bridge.current().pcmDriven)) bridge.onMouthLevel(it) }
    }
    LaunchedEffect(remotePcm, engine) {
        val flow = remotePcm ?: return@LaunchedEffect
        flow.collect { if (bridge.current().pcmDriven) bridge.onRemotePcm(it) }
    }

    // 主题 → 舞台背景：折成一色推给认识的引擎（Live2D 进 native 清屏色，其余 no-op）。
    // 引擎换实例（下拉切引擎）后旧的去重记录作废——新实例还没收到过主题色，必须重推。
    var lastStageArgb by remember { mutableStateOf<Pair<DigitalHumanEngine, Int>?>(null) }
    LaunchedEffect(theme, engine) {
        val argb = theme?.let { stageClearColorArgb(it.topArgb, it.midArgb, it.bottomArgb) }
        val last = lastStageArgb?.takeIf { it.first === engine }?.second
        val push = stageBackgroundPush(argb, last) ?: return@LaunchedEffect
        engine.setBackground(push)
        lastStageArgb = engine to push
    }

    // 视口尺寸：特效叠加层跟随舞台变换要用**分数**平移（引擎的 offset 是 px），
    // 而 fx 层内部按 Dp 换算——两边不共享单位，所以由宿主在同一个 Box 上量一次 px。
    // 引擎视口与两条 fx 层都是这个 Box 的 fillMaxSize 兄弟，量到的就是同一个矩形。
    var stageViewport by remember { mutableStateOf(IntSize.Zero) }
    val fxStageSnapshot = remember(stage.scale, stage.offsetX, stage.offsetY, stageViewport) {
        FxStageTransform.Snapshot(
            scale = stage.scale,
            offsetXFraction = if (stageViewport.width > 0) {
                stage.offsetX / stageViewport.width.toFloat()
            } else {
                0f
            },
            offsetYFraction = if (stageViewport.height > 0) {
                stage.offsetY / stageViewport.height.toFloat()
            } else {
                0f
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { stageViewport = it },
    ) {
        when (val e = engine) {
            is SimpleDigitalHumanEngine -> {
                if (simpleFallback != null && spec == null) {
                    // 真机投诉 2026-11-23「simple 没有形象，只有一个字」：这个角色的
                    // 形象是分层立绘、没有旧格式形象包，Simple 舞台退回首字占位圆。
                    // 回退成分层立绘——它自带部位触点波纹与嘴型驱动，单指事件不被舞台
                    // 截走（onTap=null），捏合/长按仍归舞台判定器。
                    var mouthNow by remember { mutableFloatStateOf(0f) }
                    LaunchedEffect(mouthLevel) { mouthLevel?.collect { mouthNow = it } }
                    LayeredAvatar(
                        pack = simpleFallback,
                        modifier = Modifier
                            .fillMaxSize()
                            .avatarStageTransform(
                                stage,
                                onTap = null,
                                onLongPress = onLongPressed?.let { { it() } },
                                // 换形象/换引擎进行中冻结舞台手势（§2.5-5：换形象瞬间误触会把人晃没）。
                                // 键盘期冻结不在这里——composerOpen 经 LocalStageGestureGuard 在判定器内部合流。
                                enabled = !swapping,
                            )
                            .avatarStageLayer(stage),
                        mouthLevel = { mouthNow },
                        onTapped = { region -> tappedNow?.invoke(region) },
                        expression = teacherExpression,
                    )
                } else {
                    SimpleAvatar(
                        renderer = e.renderer,
                        modifier = Modifier
                            .fillMaxSize()
                            .avatarStageTransform(
                                stage,
                                // Simple 的触点判定在渲染器里（renderer.onTouch 认部位），
                                // 这里只把归一化坐标转成 TAP 喂进去；Handled 才上报 agent。
                                onTap = { off ->
                                    val result = bridge.onAvatarTouch(
                                        AvatarTouch(off.x, off.y, AvatarTouchKind.TAP),
                                    )
                                    if (result is TouchResult.Handled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        tapPressed = true
                                        tappedNow?.invoke(result.region ?: stageTapRegion(off.x, off.y))
                                    }
                                },
                                onLongPress = onLongPressed?.let { { it() } },
                                // 换形象/换引擎进行中冻结（§2.5-5），键盘期冻结在判定器内部经 guard 合流。
                                enabled = !swapping,
                            )
                            .avatarStageLayer(stage)
                            .graphicsLayer { scaleX = tapScale; scaleY = tapScale },
                        mouthLevel = mouthLevel,
                    )
                }
            }
            // Duix / Live2D / Tao：Android View 视口
            // key(e)：AndroidView 的 factory 只在首次组合时执行。Live2D→Duix 这类
            // View 引擎之间切换若不换 key，屏幕上还是上一个（已 release、冻结）的 View，
            // 新引擎在后台收 PCM 却没有画面——表现为「唇形一直闭口」。
            else -> key(e) {
                val view = remember(e) { e.createView(context) }
                if (view != null) {
                    // Compose AndroidView 不会自动调 GLSurfaceView.onResume()——不设则 GL 线程不跑，只有黑底无模型。
                    DisposableEffect(view) {
                        (view as? GLSurfaceView)?.onResume()
                        onDispose { (view as? GLSurfaceView)?.onPause() }
                    }
                    // 变换直接写 View 自身的 scale/translation——Compose 的 graphicsLayer
                    // 到不了 AndroidView 里的 View。update 里读 stage 的快照状态，state
                    // 一变就重执行。手势（捏合/拖图/轻触/长按）全在 avatarStageTransform
                    // 这一个判定器里——以前另有一层 Main pass 的 tap/长按覆盖 Box，与
                    // 托盘薄纱一起把第二根手指吃掉，捏合缩放必死（2026-11-23 投诉）。
                    // VRM 例外：onTap 传 null = 静止轻触原样透传给 WebView（页面做
                    // 分区触点反应）；单指横拖改由这层的 onOrbit 档吃掉（用户 2026-11-23
                    // 要「支持旋转」），页面侧的拖动视线跟随同步退役，不再两边同吃。
                    AndroidView(
                        factory = { view },
                        modifier = Modifier
                            .fillMaxSize()
                            .avatarStageTransform(
                                stage,
                                onTap = if (e.id == DhEngineId.VRM) null else { off ->
                                    val result = bridge.onAvatarTouch(
                                        AvatarTouch(off.x, off.y, AvatarTouchKind.TAP),
                                    )
                                    if (result is TouchResult.Handled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        // Live2D 双击被误认成「缩放脉冲」→ 关 View 引擎点按脉冲
                                        if (e.id != DhEngineId.LIVE2D) tapPressed = true
                                        tappedNow?.invoke(result.region ?: stageTapRegion(off.x, off.y))
                                    }
                                },
                                onLongPress = onLongPressed?.let { { it() } },
                                onOrbit = (e as? VrmDigitalHumanEngine)?.let { vrmEngine ->
                                    { deltaDeg -> vrmEngine.onStageOrbit(deltaDeg) }
                                },
                                // 换形象/换引擎进行中冻结（§2.5-5），键盘期冻结在判定器内部经 guard 合流。
                                enabled = !swapping,
                            ),
                        update = { v ->
                            // 触摸脉冲乘在引擎 View 自身的 scale 上（与双指缩放同源，
                            // Compose 图层到不了这个 View，见 AvatarStageTransform 注释）。
                            val pulse = if (e.id == DhEngineId.LIVE2D) 1f else tapScale
                            v.scaleX = stage.scale * pulse
                            v.scaleY = stage.scale * pulse
                            v.translationX = stage.offsetX
                            v.translationY = stage.offsetY
                            // TextureView / SurfaceView（含 Live2D）均由渲染器清屏，不设置遮挡 GL 的 View 背景。
                            theme?.let {
                                if (canApplyThemeBackgroundToView(v)) {
                                    val argb = stageClearColorArgb(it.topArgb, it.midArgb, it.bottomArgb)
                                    v.setBackgroundColor(argb)
                                }
                            }
                        },
                        onRelease = { /* release 由 bridge.replaceWith / DisposableEffect 负责 */ },
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0B0D14)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when (e.id) {
                                DhEngineId.DUIX -> "Duix 无画面（缺模型或未编入）"
                                DhEngineId.LIVE2D -> "Live2D 无画面（未编入）"
                                DhEngineId.TAO_AVATAR -> "Tao 无画面（机型/未编入）"
                                DhEngineId.VRM -> "VRM 无画面（未下载模型）"
                                else -> "引擎无画面"
                            },
                            color = Color.White.copy(alpha = 0.6f),
                        )
                    }
                }
            }
        }

        // ==== Lottie 特效层（MVP）=============================================
        // 叠在引擎视口之后的 Box 兄弟——与复位胶囊/托盘同一条已验证合成路径：
        // 不 setZOrderOnTop、不进 GL、**不加任何 pointerInput**（手势仲裁只有
        // avatarStageTransform 一处，2026-11-23「捏合必死」教训）。
        // 触发走既有 gestureSeq（cmp.cue → AvatarEventMapper → Gesture），不另起总线。
        LottieFxLayer(
            gestureId = gestureId,
            gestureSeq = gestureSeq,
            reducedMotion = reducedMotion,
            particles = particles,
            // 跟随舞台捏合/平移（真机缺陷 2026-11-30：默认 1.22 下锚点特效被静默挡掉）。
            stage = fxStageSnapshot,
            loopAssetId = fxLoopAssetId,
            modifier = Modifier.fillMaxSize(),
        )
        // ==== 6a CPU 粒子通道（转正门内）======================================
        // 触发流与降级闸与 Lottie 层完全同一条（gestureSeq + FxRenderPolicy）；词表按
        // Spec.particleChannel 分流，两层各画各的。门=p03 真机取数过线前只在 debug 包开
        // （见 StageParticleChannel 的 KDoc）——release 上这个门恒 false，通道一行代码都不跑。
        val particleChannelOn = remember(context) { StageParticleChannel.isEnabled(context) }
        // 规模读一次 pref 进 state，之后面板与渲染层共用这一份：prefs 在组合里读不是可观察源，
        // 面板改完必须有个 state 才能让**已经挂在树上的**粒子层换规模（不靠下一次触发侥幸）。
        var particleScale by remember(context) {
            mutableStateOf(StageParticleChannel.pointOverride(context))
        }
        // **挂载状态必须留痕**（2026-11-30 b 段：三轮读数有效性存疑，而这条层此前一行日志
        // 都没有——「没挂载」与「没触发」在日志里长得一模一样）。门关时也打一条：
        // 否则空日志既可能是门没开，也可能是门开了但没人触发。
        LaunchedEffect(particleChannelOn) {
            Log.i(
                "ParticleFxLayer",
                if (particleChannelOn) "layer mounted (debuggable/pref gate open)"
                else "gate CLOSED — particle layer not mounted",
            )
        }
        if (particleChannelOn) {
            ParticleFxLayer(
                gestureId = gestureId,
                gestureSeq = gestureSeq,
                reducedMotion = reducedMotion,
                particles = particles,
                // 蝴蝶群跟人物一起缩放（默认 1.22 档下以前被 ZOOMED_ANCHOR 整条挡掉）。
                stage = fxStageSnapshot,
                pointOverride = particleScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // dh-lab 调试：面板列出**白名单内**的舞台特效（[StageFxOptions] 单一事实源），
        // 点一下 = 走同一条 Gesture 词表，验证合成/触摸回归。不可播的置灰并显示原因，
        // 不隐藏也不假装可点（用户 2026-11-27「先展示出来，我来点击测试效果」）。
        if (onLabFxTest != null && DhLabGate.isEnabled(context)) {
            var fxPanelOpen by remember { mutableStateOf(false) }
            // D10 收编：通话页 provide 了把手 → 入口进工具盒「关于调试」段一行，页面不悬浮文字；
            // 点击行为不变（开合的还是下面这块面板，走同一条 Gesture 词表）。
            // 没有把手（聊天页/教学页）→ 浮片照旧，逐字节保持旧语义。
            labFxRegisterHandle { fxPanelOpen = !fxPanelOpen }
            val floatedInDrawer = LocalLabFxHandle.current != null
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    // 起点 96→184dp：真机 V2279A（1256×2760px @density 3，≈419dp 宽）上
                    // header 菜单钮占 y≈52-122dp（bounds [1107,148][1256,310]），旧 96dp
                    // 起点整块压住它——adb 连点菜单 4 次不弹的取证。让开菜单触达区
                    // （用户 2026-11-30 报障：右上角菜单找不到 → 小窗没有关闸）。
                    .padding(top = 184.dp, end = 16.dp),
                horizontalAlignment = Alignment.End,
            ) {
                if (!floatedInDrawer) {
                    Text(
                        text = if (fxPanelOpen) "特效测试 ×" else "特效测试",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            // 设计稿 §1.3：lab 片族与通话页浮片同底（Chip），不再用 18% 白——
                            // 白玻璃压在人物画上就是「黑白漂移」现场；状态差异走描边+文字 alpha。
                            .background(CallColors.Chip)
                            .border(1.dp, CallColors.ChipBorder, RoundedCornerShape(percent = 50))
                            .clickable { fxPanelOpen = !fxPanelOpen }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                if (fxPanelOpen) {
                    // 词表扩到 16 条特效 + 7 张贴纸后一屏装不下：整块可滚，
                    // 且**不隐藏**任何不可用项（滚到能看到原因）。
                    Column(
                        modifier = Modifier
                            .heightIn(max = 460.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(
                            text = "她 · 舞台特效",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        // ==== b 段取数：粒子规模臂（只在通道门内出现）================
                        // 判据要 512 点的读数，出厂蝴蝶是 64 点。两个规模都在**同一个包**上测
                        // ——改常量重打包会让基线包与实测包不是同一份，差分就不可信。
                        // particleScale 是与渲染层共用的那份 state：设完再触发蝴蝶即生效。
                        if (particleChannelOn) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                listOf(
                                    "出厂" to 0,
                                    // 减半复测档（破线处置的第一步，真机 2026-11-30：512 的
                                    // ΔCPU 在判据线上边缘）。没有这一档，处置就得改常量重打包
                                    // ——基线包与实测包不是同一份代码，那组差分当场作废。
                                    "256" to FxParticleSim.MAX_COUNT / 2,
                                    "512" to FxParticleSim.MAX_COUNT,
                                ).forEach { (label, points) ->
                                    Text(
                                        text = label,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(percent = 50))
                                            // 选中档 = ChipOn 点亮（与 header 状态芯片同语言），
                                            // 不再用底 alpha 0.42/0.14 区分（设计稿 §1.3）。
                                            .background(
                                                if (particleScale == points) CallColors.ChipOn else CallColors.Chip,
                                            )
                                            .border(
                                                1.dp,
                                                if (particleScale == points) {
                                                    CallColors.Violet.copy(alpha = 0.6f)
                                                } else {
                                                    CallColors.ChipBorder
                                                },
                                                RoundedCornerShape(percent = 50),
                                            )
                                            .clickable {
                                                StageParticleChannel.setPointOverrideForTesting(context, points)
                                                particleScale = points
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                                Text(
                                    text = "规模 " +
                                        if (particleScale == 0) {
                                            "出厂（蝴蝶 ${FxParticleSim.BUTTERFLY_COUNT}）"
                                        } else {
                                            particleScale.toString()
                                        },
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                        StageFxOptions
                            .debugPanelOrder(
                                StageFxOptions.options(
                                    FxTarget.HER,
                                    particles = particles,
                                    reducedMotion = reducedMotion,
                                    // 6a 通道条目只在通道门开时出现在调试面板（与舞台挂载同一个门）。
                                    particleEnabled = particleChannelOn,
                                ),
                            )
                            // 通道条目排最前：V2279A 上这个面板滚到底只有 20 来行，
                            // 「蝴蝶绕身」按注册顺序排在最后就点不到（b 段取数被卡在那儿）。
                            .forEach { option ->
                                Text(
                                    text = option.label +
                                        (option.unavailableReason?.let { "（${labFxReasonText(it)}）" } ?: ""),
                                    color = if (option.enabled) Color.White else Color.White.copy(alpha = 0.4f),
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .clip(RoundedCornerShape(percent = 50))
                                        // 禁用态差异 = 描边+文字 alpha（§1.3），底恒为 Chip。
                                        .background(CallColors.Chip)
                                        .border(
                                            1.dp,
                                            if (option.enabled) CallColors.ChipBorder else CallColors.ChipBorder.copy(alpha = 0.35f),
                                            RoundedCornerShape(percent = 50),
                                        )
                                        .clickable(enabled = option.enabled) {
                                            option.gestureId?.let { onLabFxTest.invoke(it) }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        // 「我」区 = 贴在本机相机画面上的贴纸（不进舞台、不进发送视频）。
                        // 相机小窗未开时整区置灰并给原因——不隐藏，让用户知道差在哪一步。
                        val camOn = labFaceCameraPip &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        onLabUserStickerPick?.let { pick ->
                            Text(
                                text = "我 · 相机贴纸",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            StageFxOptions
                                .options(
                                    FxTarget.USER,
                                    cameraGranted = camOn,
                                    particles = particles,
                                    reducedMotion = reducedMotion,
                                )
                                .forEach { option ->
                                    val chosen = option.assetId == selectedUserSticker
                                    Text(
                                        text = (if (chosen) "✓ " else "　") + option.label +
                                            (option.unavailableReason?.let { "（${labFxReasonText(it)}）" } ?: ""),
                                        color = if (option.enabled) Color.White else Color.White.copy(alpha = 0.4f),
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .clip(RoundedCornerShape(percent = 50))
                                            // 选中=ChipOn 点亮、禁用=描边+文字 alpha（§1.3），底恒 Chip。
                                            .background(
                                                if (chosen) CallColors.ChipOn else CallColors.Chip,
                                            )
                                            .border(
                                                1.dp,
                                                when {
                                                    chosen -> CallColors.Violet.copy(alpha = 0.6f)
                                                    option.enabled -> CallColors.ChipBorder
                                                    else -> CallColors.ChipBorder.copy(alpha = 0.35f)
                                                },
                                                RoundedCornerShape(percent = 50),
                                            )
                                            .clickable(enabled = option.enabled) { pick.invoke(option.assetId) }
                                            .padding(horizontal = 14.dp, vertical = 6.dp),
                                    )
                                }
                        }
                    }
                }
            }
        }
        // 集成竖切二：小窗人脸贴纸（本机处理，不上传）；不抢舞台 pointerInput。
        // 生产口径 2026-11-29（FX 面板一键「开启人脸相机」）：不再挂 DhLabGate——
        // 小窗黑屏与关窗 SIGSEGV 两个 P0 已在主线修掉（8a87ef2c / 2c2f415d），
        // 用户能在正式包里开它。权限仍在这道闸里查（没给权限不渲染）。
        if (faceCameraPipActive) {
            val camOk = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            if (camOk) {
                if (faceCameraPipContent != null) {
                    DraggableCameraPreview(onClose = onFaceCameraClose) { previewModifier ->
                        faceCameraPipContent(previewModifier, onCameraStageGesture ?: {}, selectedUserSticker)
                    }
                }
            }
        }
        // ======================================================================

        // 放大后的「复位」小胶囊：捏合跑偏或想看全貌时一键回 1x 居中。
        // D10：出现条件按**偏离出厂档**判，不按绝对 scale——Live2D 出厂就是 1.22，
        // 用户一次没捏也会常驻一枚无效控件（真机走查 q1-screen.png）。
        val homeScale = if (engine.id == DhEngineId.LIVE2D) LIVE2D_HOME_SCALE else 1f
        if (resetPillVisible(stage.scale, homeScale, offsetX = stage.offsetX, offsetY = stage.offsetY)) {
            Text(
                text = "复位",
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 150.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    // 复位胶囊最常坐在人物胸口/下摆上——18% 白就是黑白漂移的另一现场（§1.3）。
                    .background(CallColors.Chip)
                    .border(1.dp, CallColors.ChipBorder, RoundedCornerShape(percent = 50))
                    .clickable { stage.reset(homeScale) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        if (swapping) {
            // 角标加载：全屏 spinner 会把数字人整块盖住，误认「人不见了」。
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 52.dp)
                    .size(28.dp),
                strokeWidth = 2.5.dp,
            )
        }

        // 请求了 native 引擎却落在基础形象：说明原因，别只剩一个「形象准备中」。
        val notice = DhDegradeNotice.text(
            requested = lastRequestedEngineId,
            actual = engine.id,
            quarantined = watchdog.isQuarantined(lastRequestedEngineId),
        )
        if (notice != null && !swapping) {
            Text(
                text = notice,
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 32.dp, end = 32.dp, bottom = 190.dp),
            )
        }
    }
}

/**
 * 切引擎时的统一构造口：Live2D 走带模型的构造器（注册表工厂永远是默认 ATRI），
 * 其余引擎走注册表。偏好里的形象名先过 [Live2dModels.sanitize] 白名单。
 */
private fun createLabEngine(context: android.content.Context, id: DhEngineId, live2dModel: String): DigitalHumanEngine =
    if (id == DhEngineId.LIVE2D) {
        Live2dDigitalHumanEngine(initialModelDirName = Live2dModels.sanitize(live2dModel))
    } else {
        DhEngineRegistry.create(context, id)
    }

private fun labEngineAvailable(
    context: android.content.Context,
    id: DhEngineId,
    live2dModel: String,
): Boolean {
    if (id != DhEngineId.LIVE2D) {
        return DhEngineRegistry.available(context).firstOrNull { it.id == id }?.available == true
    }
    val candidate = Live2dDigitalHumanEngine(initialModelDirName = Live2dModels.sanitize(live2dModel))
    return try {
        candidate.availability(context).available
    } finally {
        candidate.release()
    }
}

/**
 * dh-lab 调试面板的不可用原因措辞。[StageFxOptions] 回的是**标记串**（生产 FX 面板据此换
 * string 资源，见 companion.FxPanelSheet）；调试面板整块本来就硬编码中文，这里同样把标记翻成人话，
 * 认不出的标记原样显示——调试时要看见的就是原始值。
 */
private fun labFxReasonText(reason: String): String = when (reason) {
    com.openapi.feature.companion.fx.FxReasons.REDUCED_MOTION -> "系统已开启减弱动态效果"
    com.openapi.feature.companion.fx.FxReasons.PARTICLES_OFF -> "已关闭氛围粒子"
    else -> reason
}
