package com.openapi.feature.video.screening.kernel

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IVLCVout
import java.io.File

/**
 * 第四内核：libVLC（VideoLAN，LGPL-2.1）。
 *
 * 为什么要它：IJK 上游 2024-08 起停更（构建脚本还钉在 NDK r10e/FFmpeg n3.4），
 * 「冷门格式也能播」这条兜底其实停在了两年前。libVLC 是现在还在活跃维护的
 * 全量 FFmpeg 栈，codec/协议覆盖最全。
 *
 * 历史提醒：本仓库 2026-08 删过一版 libVLC（`9e032752`），旧实现是塞在 GSY 里的
 * 634 行假 IMediaPlayer 垫片——不是 VLC 不行，是那种接法不行。这里按 [KernelPlayer]
 * 契约干净重写，与 [KernelHost] 的双画面槽无缝交接兼容。
 *
 * POC 边界：[Kernel.VLC] 的 pref = -1，**不写进 PlaybackEnginePrefs**、设置页不出现；
 * 它只经自动回退链进场（Exo → IJK → VLC → 系统，见 [nextFallback]）。
 *
 * 交接语义对齐（按 libVLC 3.7 实际 API，不是旧 0.x 绑定的记忆）：
 * - 画面走 `vlcVout.setVideoSurface(surface, null) + attachViews()`——MediaPlayer
 *   没有 setVideoSurface(Surface)，且 attachViews 必须在 play 之前，否则 vout 挂不上；
 *   比例从 `OnNewVideoLayoutListener` 拿（TrackDescription 里根本没有宽高）；
 * - onReady 由 LengthChanged（点播片长已知）或 Vout（直播流没有片长，输出链路建起来
 *   就是「可以起播」）任一触发；
 * - 第一帧没有现成事件：Vout 之后轮询「isPlaying 且时间真的在走」——这正是用户肉眼
 *   看到的「出画面」；
 * - 失败取 EncounteredError，带事件类型码（同 IJK 保留 what/extra 的口径）；
 *   [release] 之后到的事件全部咽掉，不然拆机那一枪会把已接上的画面打回失败。
 *
 * LibVLC 进程级共享引用计数：装载解码插件要几百 ms，绝不每个 slot new 一个。
 */
internal class VLCKernel(
    private val context: Context,
    private val callbacks: KernelCallbacks,
) : KernelPlayer {

    private companion object {
        const val TAG = "VLCKernel"
        const val PROBE_MS = 250L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var media: Media? = null
    /** 画面槽先于 open 到达（KernelHost 的 attach→open 顺序），存下来 open 时挂上。 */
    private var surface: Surface? = null
    private var prepared = false
    private var released = false
    private var isBuffering = false
    private var aspect = 0f
    /** Vout 事件（vout>0）：解码输出链路已建立，第一帧只等时间走动。 */
    private var voutSeen = false
    private var firstFrameSent = false
    private var openAt = 0L

    /** 轮询「时间在走」= 第一帧已上屏。 */
    private val probe = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!firstFrameSent && p.isPlaying && voutSeen &&
                (if (openAt > 0) p.time >= openAt - 1000 else p.time > 0)
            ) {
                firstFrameSent = true
                callbacks.onFirstFrame(this@VLCKernel)
            }
            if (!firstFrameSent) handler.postDelayed(this, PROBE_MS)
        }
    }

    private val layoutListener = IVLCVout.OnNewVideoLayoutListener { _, videoWidth, videoHeight, _, _, sarNum, sarDen ->
        if (videoWidth > 0 && videoHeight > 0) {
            val sar = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen else 1f
            aspect = videoWidth * sar / videoHeight
        }
    }

    private val listener = MediaPlayer.EventListener { event ->
        if (released) return@EventListener
        when (event.type) {
            MediaPlayer.Event.LengthChanged ->
                if ((player?.length ?: 0L) > 0) markReady()
            MediaPlayer.Event.Vout ->
                if (event.voutCount > 0) {
                    voutSeen = true
                    // 直播/无片长流：LengthChanged 永远不来，Vout 就是「能起播」
                    markReady()
                }
            MediaPlayer.Event.Buffering -> isBuffering = event.buffering < 100f
            MediaPlayer.Event.EndReached -> callbacks.onEnded(this@VLCKernel)
            MediaPlayer.Event.EncounteredError ->
                callbacks.onFailure(this@VLCKernel, "VLC 播放失败 (event=${event.type})")
        }
    }

    private fun markReady() {
        if (prepared) return
        prepared = true
        callbacks.onReady(this@VLCKernel)
    }

    override fun attach(surface: Surface) {
        this.surface = surface
        runCatching {
            player?.getVLCVout()?.setVideoSurface(surface, null)
            player?.updateVideoSurfaces()
        }.onFailure { Log.w(TAG, "setVideoSurface 失败", it) }
    }

    override fun open(uri: Uri, file: File?, startMs: Long, headers: PlayHeaders) {
        val app = context.applicationContext
        val lib = SharedVlc.acquire(app)
        if (lib == null) {
            callbacks.onFailure(this, "libVLC 初始化失败（native 库加载失败）")
            return
        }
        openAt = startMs
        prepared = false
        voutSeen = false
        firstFrameSent = false
        runCatching {
            val m = if (file != null) Media(lib, Uri.fromFile(file)) else Media(lib, uri)
            // 网络流的起播缓冲给 1.5s：VLC 默认值在弱网 HLS 上太抠，首帧比 Exo 还慢会被当卡死
            m.addOption(":network-caching=1500")
            // Referer/UA 对齐旧页面口径（VLC http 模块认 http-referrer / http-user-agent）。
            // TLS 信任另有 gnutls-dir-trust（VLC 3.0 gnutls 模块没有单文件 ca-file），暂不动：
            // 取证里 VLC 挂的片子（1080pzy）是 200+空 body，四个内核全挂，不是证书问题。
            headers.referer?.let { m.addOption(":http-referrer=$it") }
            m.addOption(":http-user-agent=${headers.userAgent}")
            media = m
            val p = MediaPlayer(lib)
            player = p
            p.setEventListener(listener)
            // vout 三步要在 play 之前：挂 surface → attachViews → 才可能有画面
            surface?.let { p.getVLCVout().setVideoSurface(it, null) }
            p.getVLCVout().attachViews(layoutListener)
            p.media = m
            p.play()
            handler.postDelayed(probe, PROBE_MS)
        }.onFailure {
            Log.w(TAG, "VLC open 失败", it)
            callbacks.onFailure(this, it.message ?: "VLC 打不开这个片源")
        }
    }

    override fun play() {
        if (!prepared) return
        runCatching { player?.play() }
    }

    override fun pause() {
        runCatching { player?.pause() }
    }

    override fun seekTo(ms: Long) {
        runCatching { player?.setTime(ms.coerceAtLeast(0)) }
    }

    override fun setSpeed(speed: Float) {
        runCatching { player?.setRate(speed) }
    }

    override fun setVolume(volume: Float) {
        val v = (volume.coerceIn(0f, 1f) * 100).toInt()
        runCatching { player?.setVolume(v) }
    }

    override fun release() {
        released = true
        handler.removeCallbacks(probe)
        runCatching {
            player?.stop()
            player?.setEventListener(null)
            // detachViews 与 attachViews 成对：不拆的话 vout 回调会往已死的 listener 里投
            player?.getVLCVout()?.detachViews()
            player?.release()
            media?.release()
        }
        player = null
        media = null
        surface = null
        SharedVlc.release()
    }

    override val position: Long get() = player?.time?.takeIf { it >= 0 } ?: 0L
    override val duration: Long get() = player?.length?.takeIf { it >= 0 } ?: 0L
    override val playing: Boolean get() = player?.isPlaying == true
    override val buffering: Boolean get() = isBuffering
    override val ready: Boolean get() = prepared
    override val ratio: Float get() = aspect

    /** LibVLC 初始化要装载全部解码插件（几百 ms）——进程级共享、引用计数。 */
    private object SharedVlc {
        private var lib: LibVLC? = null
        private var refs = 0

        @Synchronized
        fun acquire(app: Context): LibVLC? = runCatching {
            if (lib == null) lib = LibVLC(app)
            refs++
            lib
        }.getOrElse {
            Log.e(TAG, "LibVLC 加载失败", it)
            null
        }

        @Synchronized
        fun release() {
            refs--
            if (refs <= 0) {
                runCatching { lib?.release() }
                lib = null
                refs = 0
            }
        }
    }
}
