package com.openapi.ks.dh

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import android.view.View
import com.openapi.ks.dh.live2d.JniBridgeJava
import java.io.File

/**
 * Call-page facade over the vendored Live2D runtime ([com.openapi.ks.dh.live2d]).
 *
 * Models are expected under [AssetStore] `cacheRoot(EngineAssets.LIVE2D)` (adb-push for now;
 * the LIVE2D AssetManifest entry is empty until a public ATRI URL exists). The JNI wrapper
 * `libchatwaifu-live2d.so` ships as a stock arm64 prebuilt in the same cache layout as Duix's
 * native pack (`cacheRoot(LIVE2D)/native-libs/<abi>`) and is loaded by absolute path via
 * [Live2dNativeLoader]; a missing wrapper shows up as [availability] = unavailable
 * ([REASON_NATIVE_MISSING]).
 *
 * The stock .so keeps upstream symbols `Java_com_chatwaifu_live2d_JniBridgeJava_*` and
 * FindClass-es `com/chatwaifu/live2d/JniBridgeJava` inside JNI_OnLoad — the vendored mirror
 * class under that FQN carries the native surface, and our
 * [com.openapi.ks.dh.live2d.JniBridgeJava] delegates to it (Task-6 ruling, as for Duix).
 *
 * [createView] takes the host Context (typically the Activity / composition context from
 * `DigitalHumanEngine.createView`) — never the application context — so Activity resolution
 * and GLSurfaceView construction match the pre-facade adapter behaviour.
 */
class Live2dRuntime internal constructor(
    private val env: Env,
    private val modelDirName: String,
    private val modelJsonName: String,
    private val viewBuilder: ViewBuilder? = null,
) : Live2dNativeOwnership.Evictable {

    /** Everything [Live2dRuntime] needs from the outside world; tests inject a fake. */
    internal interface Env {
        fun modelsReady(): Boolean
        fun nativeLoadable(): Boolean
        fun cacheRoot(): File?
        /** 版本闸拒绝原因（[Live2dModelGate]）；null = 放行。 */
        fun modelGateReject(): String? = null
        /** 对**目标**形象目录设闸（changeModel 热切换用）；null = 放行。 */
        fun gateRejectFor(modelDirName: String, modelJsonName: String): String? = null
    }

    /**
     * Builds the GL view from the host passed to [createView]. Production leaves this null and uses
     * the real GLSurfaceView path; JVM tests inject a recorder so they can assert which host
     * Context and resolved Activity the GL path receives, without touching GL or JNI.
     */
    internal fun interface ViewBuilder {
        fun build(host: Context, activity: Activity?): View?
    }

    constructor(context: Context) : this(context, AssetStore(context.applicationContext))

    constructor(
        context: Context,
        assetStore: AssetStore,
        modelDirName: String = DEFAULT_MODEL_DIR,
        // 默认必须跟着 modelDirName 走：probe 只给目录名时（switchToModel 热切换探测），
        // 写死 ATRI 的 json 会让版本闸在 Amadeus/Yuuka 目录里找不到 ATRI.model3.json 而误拒。
        modelJsonName: String = "$modelDirName.model3.json",
    ) : this(AndroidEnv(assetStore, modelDirName, modelJsonName), modelDirName, modelJsonName) {
        appContext = context.applicationContext
    }

    private var appContext: Context? = null
    private var surface: GLSurfaceView? = null
    private var started = false
    private var released = false
    private var gazeCaptured = false
    /** EGL 重建自恢复决策层（buildGlView 期创建；GL 线程读写，主线程只在 changeModel 投递时读）。 */
    private var glSceneRef: Live2dGlSceneRenderer? = null

    /**
     * 改 Cubism 场景的 JNI 调用（expression / mouth / gaze 触点）必须与
     * `nativeOnDrawFrame` **同线程**执行：vendored `libchatwaifu-live2d.so` 无内部锁，
     * 跨线程改场景真机直接 SIGSEGV（2026-11-22 通话页 GLThread drawFrame fault addr 0x14；
     * 2026-11-20 引擎切换 release 崩溃同族——那次只修了拆除路径）。
     *
     * 生产实现 = `GLSurfaceView.queueEvent`（块排队进 GL 线程事件队列，与逐帧绘制天然
     * 串行）；JVM 测试注入 [JniDispatcher] 记录器验证投递语义，不触真 JNI。
     */
    private var dispatcher: JniDispatcher? = null

    /** 投递「改场景的 JNI 调用」到 GL 线程；见 [Live2dRuntime.dispatcher]。 */
    internal fun interface JniDispatcher {
        fun post(block: () -> Unit)
    }

    fun availability(): EngineStatus = when {
        released -> EngineStatus(false, REASON_RELEASED)
        !env.modelsReady() -> EngineStatus(false, REASON_NOT_DOWNLOADED)
        !env.nativeLoadable() -> EngineStatus(false, REASON_NATIVE_MISSING)
        // 版本闸在 native 之前：Core 读不动的 moc3 会让 native 建模型失败**照常进渲染循环**，
        // 逐帧空指针 SIGSEGV（ADY-AL00 2026-11-24 23:44/23:49）。不出画面远好于崩。
        else -> env.modelGateReject()?.let { EngineStatus(false, it) } ?: EngineStatus(true, null)
    }

    /**
     * A GLSurfaceView driving the avatar, or null when [availability] is not available.
     *
     * [host] must be the Activity-bearing context from the call site (the argument of
     * `DigitalHumanEngine.createView`). The application context cannot resolve an Activity, so
     * `JniBridgeJava.SetActivityInstance` would never run.
     */
    fun createView(host: Context): View? {
        if (!availability().available) return null
        val root = env.cacheRoot() ?: return null
        return try {
            val activity = host.findActivity()
            val builder = viewBuilder
            if (builder != null) builder.build(host, activity) else buildGlView(host, activity, root)
        } catch (t: Throwable) {
            Log.e(TAG, "createView failed", t)
            null
        }
    }

    private fun buildGlView(host: Context, activity: Activity?, root: File): View {
        if (activity != null) {
            JniBridgeJava.SetActivityInstance(activity)
        }
        JniBridgeJava.SetContext(appContext ?: host.applicationContext)
        val modelPath = File(root, modelDirName).absolutePath + File.separator
        val json = modelJsonName
        // EGL 重建自恢复（真机潜在白屏，2026-11-28 P0-A 排查取证）：旧版 modelLoadedOnGl
        // 闩锁只上装首次 surface——GLSurfaceView 默认不保留 EGL context，后台回前台 /
        // surface 重建后 Cubism 的纹理/着色器句柄全失效且不重载，舞台永黑不自愈。
        // 现在每次 onSurfaceCreated 都重新上装**当前**模型；决策层纯 JVM 单测钉死
        // （Live2dGlSceneRendererTest）。fork .so 的 OnStart 幂等 + ChangeModelTo
        // 先载后拆，重复 prepare 安全（见 live2d-native-fork.patch）。
        val glScene = Live2dGlSceneRenderer(
            onSurfaceCreatedNative = { JniBridgeJava.nativeOnSurfaceCreated() },
            onSurfaceChangedNative = { w, h -> JniBridgeJava.nativeOnSurfaceChanged(w, h) },
            onDrawFrameNative = { JniBridgeJava.nativeOnDrawFrame() },
            prepareScene = { path, modelJson -> prepareLive2dScene(path, modelJson) },
            ownerQuery = { nativeOwnership.isOwner(this) },
            onSceneReloaded = {
                // GL 重建会清掉 native 触摸捕获：复位闩锁，下一次注视重新 capture。
                gazeCaptured = false
                Log.i(TAG, "GL scene re-prepared after EGL recreation: $json")
            },
            initialModelPath = modelPath,
            initialModelJson = json,
        )
        val view = GLSurfaceView(host).apply {
            setEGLContextClientVersion(2)
            setRenderer(object : GLSurfaceView.Renderer {
                override fun onSurfaceCreated(gl: GL10, config: EGLConfig) = glScene.onSurfaceCreated()

                override fun onSurfaceChanged(gl: GL10, width: Int, height: Int) =
                    glScene.onSurfaceChanged(width, height)

                override fun onDrawFrame(gl: GL10) = glScene.onDrawFrame()
            })
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        // [ownership] 先登记归属再 OnStart：native 场景是进程级单例，归属登记决定
        // 谁有权拆它（见 Live2dNativeOwnership；fork v2 的 OnStart 已改幂等）。
        nativeOwnership.claim(this)
        JniBridgeJava.nativeOnStart()
        // view 还没挂上就允许 setExpression 等调用（先建 view 后触发的顺序在通话页成立），
        // 此刻起所有场景变更走 GL 队列；queueEvent 在 surface 未创建时也会排队给 GL 线程。
        dispatcher = JniDispatcher { block -> view.queueEvent(block) }
        glSceneRef = glScene
        started = true
        surface = view
        return view
    }

    /** Mouth openness 0..1 → Cubism ParamMouthOpenY. */
    fun setMouth(v: Float) {
        if (!started || released) return
        val at = v.coerceIn(0f, 1f)
        val d = dispatcher ?: return
        runCatching {
            d.post { runCatching { JniBridgeJava.nativeProjectMouthOpenY(at) } }
        }
    }

    /**
     * Head/eye/body follow. The Cubism sample treats a touch drag as "look here": it feeds
     * ParamAngleX/Y, ParamEyeBallX/Y and ParamBodyAngleX. We drive that same path with a
     * synthetic move event so the head turns without a finger on the screen.
     * [nx], [ny] are -1..1 (0,0 = looking straight at the camera).
     */
    fun setGaze(nx: Float, ny: Float) {
        if (!started || released) return
        val v = surface ?: return
        val d = dispatcher ?: return
        val w = v.width.toFloat()
        val h = v.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val x = (0.5f + nx.coerceIn(-1f, 1f) * 0.5f) * w
        val y = (0.5f - ny.coerceIn(-1f, 1f) * 0.5f) * h
        // 像素换算留在调用线程（读 view 尺寸是安全的），JNI 进 GL 队列。
        // began 与 moved 在同一个投递块里，保序不依赖两次排队的相对次序。
        val needCapture = !gazeCaptured
        runCatching {
            d.post {
                runCatching {
                    // Cubism only tracks a drag after a press ("captured"); press once and never release
                    // (a release would run the tap hit-test and fire motions).
                    if (needCapture) {
                        gazeCaptured = true
                        JniBridgeJava.nativeOnTouchesBegan(x, y)
                    }
                    JniBridgeJava.nativeOnTouchesMoved(x, y)
                }
            }
        }
    }

    /**
     * 同一块 GLSurfaceView 上换模型目录（**真机已证实不安全，通话页不得调用**）。
     *
     * 2026-12-01 V2279A 黑屏：热切换拆旧模型时断开了已挂接的 EGL window，却没把新
     * window 接回去——logcat 里 `hotswap model->Amadeus` 后紧跟 SurfaceView
     * `disconnect` / `EGLNativeWindowType disconnect failed`，之后每帧画到失效窗口，
     * 切回原形象也不恢复（只有新 Activity/新 GLSurfaceView 才救得回）。预编译 .so
     * 不改，所以通话页换形象走**引擎实例重建**（feature-companion 的
     * Live2dModelSwitchPolicy.REBUILD_ENGINE）。本方法保留为模块内部 API/线程纪律测试用。
     */
    internal fun changeModel(modelDirName: String, modelJsonName: String = "$modelDirName.model3.json") {
        if (!started || released || modelDirName.isEmpty()) return
        val root = env.cacheRoot() ?: return
        // 热切换同样过版本闸：native 换模型失败后旧场景已被拆，逐帧渲染空指针 SIGSEGV。
        if (env.gateRejectFor(modelDirName, modelJsonName) != null) return
        val modelPath = File(root, modelDirName).absolutePath + File.separator
        val d = dispatcher ?: return
        val scene = glSceneRef
        runCatching {
            d.post {
                runCatching {
                    // prepareAndTrack：成功才把「当前模型」指向新目录——EGL 重建后的
                    // 重上装必须装用户切到的那张，而不是回落初始 ATRI（fork 先载后拆，
                    // 失败时屏幕上还是旧模型，跟踪不能跟着脏）。
                    if (scene != null) scene.prepareAndTrack(modelPath, modelJsonName)
                    else prepareLive2dScene(modelPath, modelJsonName)
                }
            }
        }
    }

    /** Applies a named expression (e.g. "Angry", "Smile") if the model defines it. */
    fun setExpression(name: String) {
        if (!started || released || name.isEmpty()) return
        val d = dispatcher ?: return
        runCatching {
            d.post { runCatching { JniBridgeJava.nativeApplyExpression(name) } }
        }
    }

    /**
     * 舞台背景色（0..1 sRGB）→ fork .so 的每帧 `glClearColor`（上游写死黑，主题色
     * 永远透不出来——真机验收 2026-11-22「换背景色没效果」）。
     *
     * 只有 [Live2dNativeLoader] 加载的 fork 构建（scripts/dh-lab/build-live2d-native.sh）
     * 导出该符号；误装回上游库存 .so 时 JNI 是 UnsatisfiedLinkError，runCatching 吞掉
     * 保持黑底，不影响其余渲染。写入与逐帧读取都在 GL 线程（dispatcher 串行），无竞争。
     */
    fun setBackground(r: Float, g: Float, b: Float) {
        if (!started || released) return
        val d = dispatcher ?: return
        runCatching {
            d.post {
                runCatching { JniBridgeJava.nativeSetBackgroundColor(r, g, b) }
                    .onFailure { t ->
                        Log.w(TAG, "nativeSetBackgroundColor failed — 舞台会保持黑底（检查 fork .so）", t)
                    }
            }
        }
    }

    /**
     * 被后来者接管 native 场景时回调（[Live2dNativeOwnership.claim] 内，主线程）。
     *
     * 关键：**当场停掉自己的 GL 线程**。native 场景是进程级单例，旧实例的 GLThread 若继续
     * 逐帧 nativeOnDrawFrame，就是第二个 EGL 上下文在喂同一个 LAppDelegate/LAppLive2DManager
     * ——真机上既可能崩（fork v2 的 C++ 空守卫只是兜底），也让新形象「加载成功但画不出人」。
     * 只把 native 拆除让给新人格是不够的（那是 release 侧的守卫）。
     */
    override fun onEvictedFromNativeScene() {
        if (released) return
        Log.i(TAG, "evicted from native scene — pausing own GL thread")
        runCatching { surface?.onPause() }
        started = false
    }

    fun release() {
        if (released) return
        released = true
        // 切引擎（选 Tao 那一刻，2026-11-20 00:10:31 设备 SIGSEGV）：主线程直接 nativeOnDestroy
        // 拆 native 场景，而 GLThread 还在 guardedRun 里跑 egl createSurface/onSurfaceChanged，
        // libchatwaifu-live2d.so 里 null 解引用。GLSurfaceView.onPause() 会阻塞到 GL 线程退出
        // 渲染循环并释放 EGL surface —— 任何 native 拆除之前必须先执行它。
        runCatching { surface?.onPause() }
        // [ownership] native 场景是进程级单例：只有当前主人能拆它。被后来者逐出的旧实例
        // 在这里照常 nativeOnStop/OnDestroy，会 CubismFramework::Dispose 掉新主人正在显示
        // 的场景（加载成功但画不出人），并与新主人的渲染抢同一单例（真机 2026-11-25）。
        val ownedHere = nativeOwnership.release(this)
        runCatching {
            if (started && ownedHere) {
                JniBridgeJava.nativeOnStop()
                JniBridgeJava.nativeOnDestroy()
            }
        }
        surface = null
        started = false
    }

    private class AndroidEnv(
        private val store: AssetStore,
        private val modelDirName: String,
        private val modelJsonName: String,
    ) : Env {
        // Same ruling as DuixRuntime: the stock .so lives in the AssetStore cache
        // (cacheRoot(LIVE2D)/native-libs/<abi>) and is dlopen'd by absolute path —
        // loadLibrary would only see APK-bundled libs. Its JNI_OnLoad FindClass-es
        // com/chatwaifu/live2d/JniBridgeJava, vendored in this module with that FQN.
        private val nativeOk: Boolean by lazy {
            val root = cacheRoot()
            val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull {
                Live2dNativeLoader.nativeDirFor(root, it).isDirectory
            } ?: android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
            Live2dNativeLoader.tryLoad(Live2dNativeLoader.nativeDirFor(root, abi))
        }

        override fun cacheRoot(): File = store.cacheRoot(EngineAssets.LIVE2D)

        override fun modelsReady(): Boolean {
            // Manifest is empty until a public ATRI URL lands, so isReady stays false.
            // Dev path: adb-push the model directory into cacheRoot(LIVE2D)/<modelDirName>.
            if (store.isReady(EngineAssets.LIVE2D)) return true
            val dir = File(cacheRoot(), modelDirName)
            return dir.isDirectory && dir.list()?.isNotEmpty() == true
        }

        override fun nativeLoadable(): Boolean = nativeOk

        override fun modelGateReject(): String? =
            Live2dModelGate.rejectReason(cacheRoot(), modelDirName, modelJsonName)

        override fun gateRejectFor(modelDirName: String, modelJsonName: String): String? =
            Live2dModelGate.rejectReason(cacheRoot(), modelDirName, modelJsonName)
    }

    companion object {
        /**
         * 进程级 native 场景归属（`libchatwaifu-live2d.so` 的 LAppDelegate /
         * LAppLive2DManager 是进程全局单例，堆上却可以活着多个 Live2dRuntime）。
         * 真机 ADY-AL00 2026-11-25 两类 SIGSEGV 的 Kotlin 侧根因：旧实例 release 时拆掉
         * 新实例正在渲染的共享场景。claim/release 均在主线程（buildGlView / release）。
         */
        private val nativeOwnership = Live2dNativeOwnership()

        const val DEFAULT_MODEL_DIR = "ATRI"
        const val REASON_NOT_DOWNLOADED = "未下载"
        const val REASON_NATIVE_MISSING = "native 库缺失"
        private const val REASON_RELEASED = "已释放"
        private const val TAG = "Live2dRuntime"

        /**
         * JVM-test seam: no native library and no real GL. [viewBuilder] records the host Context
         * and resolved Activity that [createView] hands to the GL path. [started] pre-arms the
         * runtime without buildGlView; [jniDispatcher] captures posted scene-mutation blocks so
         * threading can be asserted without JNI ([Live2dRuntimeThreadingTest]).
         */
        internal fun forTest(
            modelsReady: Boolean,
            nativeLoadable: Boolean = true,
            modelDirName: String = DEFAULT_MODEL_DIR,
            modelJsonName: String = "$DEFAULT_MODEL_DIR.model3.json",
            cacheRoot: File? = null,
            viewBuilder: ViewBuilder? = null,
            started: Boolean = false,
            jniDispatcher: JniDispatcher? = null,
            modelGateReject: String? = null,
        ): Live2dRuntime = Live2dRuntime(
            env = object : Env {
                override fun modelsReady() = modelsReady
                override fun nativeLoadable() = nativeLoadable
                override fun cacheRoot(): File? = cacheRoot
                override fun modelGateReject() = modelGateReject
                override fun gateRejectFor(modelDirName: String, modelJsonName: String) = modelGateReject
            },
            modelDirName = modelDirName,
            modelJsonName = modelJsonName,
            viewBuilder = viewBuilder,
        ).apply {
            this.started = started
            this.dispatcher = jniDispatcher
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
