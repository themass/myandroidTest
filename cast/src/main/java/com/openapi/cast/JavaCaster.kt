package com.openapi.cast

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * [DlnaCaster] 的 Java 入口。
 *
 * 现有视频页是 View/Java 体系，Kotlin 的 suspend 函数在 Java 里要手写 Continuation，
 * 调用点会变得没法读。这里把协程与线程切换收在内部，对外只是普通方法 + 回调，
 * 结果统一在��线程回调。
 *
 * 页面销毁时调用 [close] 释放协程与本地 HTTP 服务。
 */
class JavaCaster(context: android.content.Context) {

    private val caster = DlnaCaster(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    val state: CastState get() = caster.state.value

    fun castRemote(device: DlnaDevice, url: String, title: String?, callback: CastCallback?) {
        scope.launch {
            caster.castRemote(device, url, title)
            notify(callback)
        }
    }

    fun castLocal(device: DlnaDevice, path: String, title: String?, callback: CastCallback?) {
        scope.launch {
            caster.castLocal(device, java.io.File(path), title)
            notify(callback)
        }
    }

    fun pause() = scope.launch { caster.pause() }

    fun resume() = scope.launch { caster.resume() }

    fun pause(callback: CastCallback?) = scope.launch {
        notifyResult(callback, runCatching { caster.pauseResult().getOrThrow() })
    }

    fun resume(callback: CastCallback?) = scope.launch {
        notifyResult(callback, runCatching { caster.resumeResult().getOrThrow() })
    }

    fun seekTo(seconds: Int) = scope.launch { caster.seekTo(seconds) }

    fun seekTo(seconds: Int, callback: CastCallback?) = scope.launch {
        val result = runCatching { caster.seekToResult(seconds).getOrThrow() }
        notifyResult(callback, result)
    }

    fun setSpeed(speed: Float, callback: CastCallback?) = scope.launch {
        val result = runCatching { caster.setSpeed(speed).getOrThrow() }
        notifyResult(callback, result)
    }

    fun getVolume(callback: VolumeCallback) = scope.launch {
        val result = runCatching { caster.getVolume().getOrThrow() }
        mainHandler.post { callback.onDone(result.getOrNull(), result.exceptionOrNull()?.message ?: if (result.isFailure) "获取音量失败" else null) }
    }

    fun setVolume(volume: Int, callback: CastCallback?) = scope.launch {
        notifyResult(callback, runCatching { caster.setVolume(volume).getOrThrow() })
    }

    /** 退出本端控制，保留电视上的播放；本地文件服务不适用于此模式。 */
    fun detach() { scope.cancel() }

    fun progress(callback: (Pair<Int, Int>?) -> Unit) = scope.launch {
        val progress = runCatching { caster.pollProgress() }.getOrNull()
        mainHandler.post { callback(progress) }
    }

    private fun notifyResult(callback: CastCallback?, result: Result<Unit>) {
        if (callback == null) return
        val error = result.exceptionOrNull()?.let { it.message ?: "投屏操作失败" }
        mainHandler.post { callback.onDone(error) }
    }

    fun stop() { scope.launch { caster.stop() } }

    fun close() {
        scope.launch {
            try { caster.stop() } finally { scope.cancel() }
        }
    }

    private fun notify(callback: CastCallback?) {
        if (callback == null) return
        val error = (caster.state.value as? CastState.Error)?.message
        mainHandler.post { callback.onDone(error) }
    }
}
