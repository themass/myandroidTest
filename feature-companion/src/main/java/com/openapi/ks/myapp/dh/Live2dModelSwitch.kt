package com.openapi.ks.myapp.dh

/**
 * 通话中换 Live2D 形象的安全切换策略（纯 JVM 决策，[DigitalHumanLabHost] 只负责执行）。
 *
 * **真机缺陷 2026-12-01（V2279A）：原地热切换会把舞台永久切黑。**
 * 现象：通话内通过「形象」列表 ATRI→Amadeus 再切回 ATRI，舞台黑屏不再恢复；
 * logcat 里 `Live2dTouch: hotswap model->Amadeus` 之后紧跟该 Activity SurfaceView 的
 * `disconnect` 与 `EGLNativeWindowType disconnect failed`。挂断重进（新 Activity +
 * 新 GLSurfaceView）后 ATRI 正常——说明 Surface 本身还能重建，坏的是**同一个 View 上**
 * 的 native 热切换：`changeModel` 拆旧模型时断开了已挂接的 EGL window，却没有把新
 * window 接回去，GLSurfaceView 的 Surface 还在但 native 侧每帧画到失效窗口。
 * 预编译 `libchatwaifu-live2d.so` 不改，所以端上**禁止**原地热切换。
 *
 * 规则（与下拉切引擎同一条已验证路径）：
 * 1. 换形象 = 换引擎实例：`bridge.replaceWith` 先 `release()` 旧实例（`onPause` →
 *    `nativeOnStop/OnDestroy`，不泄漏、不让两个 native 实例叠加），再创建新实例；
 * 2. Composable 侧 `key(engine)` + `remember(engine)` 强制重建 AndroidView /
 *    GLSurfaceView **新表面**，`nativeOnStart` 重新上装目标模型；
 * 3. 目标形象包先验 availability（未下载 / 版本闸拒）——宁可保留旧形象也不黑屏；
 * 4. 连续切换多次都必须走 1-3，不允许任何「同 View changeModel」的快路径。
 *
 * 决策保持纯函数：真机路径与单测共用同一份规则，避免策略再被写回热切换。
 */
internal enum class Live2dModelSwitchAction {
    /** 不切：当前不是 Live2D、目标为空、或本来就是这个形象。 */
    NONE,

    /** 目标形象包不可用（未下载 / 版本闸拒 / native 缺失）：保留当前画面，不黑屏。 */
    KEEP_CURRENT,

    /** 重建引擎实例与渲染表面——唯一允许的切换方式。 */
    REBUILD_ENGINE,
}

internal object Live2dModelSwitchPolicy {
    /**
     * @param engineId 当前引擎；非 [DhEngineId.LIVE2D] 时形象参数无意义
     * @param currentModel 当前实例烧入的模型目录（[Live2dDigitalHumanEngine.modelLabel]）
     * @param targetModel 目标模型目录（调用方已过 [Live2dModels.sanitize]）
     * @param targetAvailable 目标包可用性（未下载 / 版本闸拒 / native 缺失 = false）
     *
     * 返回 [Live2dModelSwitchAction.REBUILD_ENGINE] 时宿主必须**新建实例 + 新表面**；
     * 本策略没有、也不接受任何原地热切换分支。
     */
    fun decide(
        engineId: DhEngineId,
        currentModel: String,
        targetModel: String,
        targetAvailable: Boolean,
    ): Live2dModelSwitchAction {
        if (engineId != DhEngineId.LIVE2D) return Live2dModelSwitchAction.NONE
        if (targetModel.isBlank()) return Live2dModelSwitchAction.NONE
        if (targetModel == currentModel) return Live2dModelSwitchAction.NONE
        if (!targetAvailable) return Live2dModelSwitchAction.KEEP_CURRENT
        return Live2dModelSwitchAction.REBUILD_ENGINE
    }
}
