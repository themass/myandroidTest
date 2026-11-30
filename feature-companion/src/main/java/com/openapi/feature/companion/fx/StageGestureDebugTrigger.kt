package com.openapi.feature.companion.fx

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * debug 专用：adb 可触发的舞台手势入口（b 段取数的可达路径）。
 *
 * 为什么需要它（协调线 2026-11-30 装机走查）：Lab 面板的特效行要滚到才点得到，V2279A 上
 * 「蝴蝶绕身」滚不出来（面板嵌在通话页一角，多轮 swipe 到不了底）；发文字消息也不触发——
 * 用户输入不走 `cmp.cue → AvatarEventMapper → Gesture` 那条流，日志里零 `ParticleFx` 痕迹。
 * 于是**取数被卡住**：粒子通道的转正判据需要独占窗口里稳定的触发，手动点屏不可靠也不可复现。
 *
 * 用法（触发同一条 Gesture 词表，与面板/托盘/cue 完全同路，不另起总线）：
 * ```
 * adb shell am broadcast -a com.openapi.app.action.DEBUG_STAGE_GESTURE \
 *      --es gesture butterfly
 * # 持续负载（perf 取数要稳定 30s，蝴蝶群寿命只有 ~4s）：每 2s 重发一次，共 30s
 * adb shell am broadcast -a com.openapi.app.action.DEBUG_STAGE_GESTURE \
 *      --es gesture butterfly --ei duration_s 30
 * ```
 * 规模不在这里设：Lab 面板的规模臂（出厂64 / 512）已经在真机上验过在位，走它——
 * 一处设规模、一处设触发，两份事实源就没了。
 *
 * 安全边界：**只注册在 debuggable 包**（不是 `DhLabGate`——那个还能被 pref 在 release 上强开）。
 * 它能做的事和 Lab 面板上的按钮完全一样（发一个特效词），不碰会话、不碰网络、不读数据。
 */
object StageGestureDebugTrigger {

    const val ACTION = "com.openapi.app.action.DEBUG_STAGE_GESTURE"
    const val EXTRA_GESTURE = "gesture"

    /** 持续重发窗口的上限：取数按 30s 一组，给到 120s 足够，再多就是在设备上挂长跑。 */
    private const val MAX_DURATION_S = 120

    /**
     * 蝴蝶群的寿命只有 ~4s（`FxParticleSim` 里 life 2.2–3.8s），所以取一条「30s 稳定负载」
     * 必须周期性重发，否则第 4 秒以后画面是空的，PSS/CPU 数会虚低。
     *
     * 排程做成**纯函数**（不碰 Handler），这样它能被 JVM 单测钉住：取数窗口不对，
     * 整批数字全废，而这种废法在设备上看不出来。
     */
    internal fun repeatDelaysMs(
        durationS: Int,
        intervalMs: Long = 2_000L,
        maxDurationS: Int = MAX_DURATION_S,
    ): List<Long> {
        val capped = durationS.coerceIn(0, maxDurationS)
        if (capped <= 0 || intervalMs <= 0) return emptyList()
        val untilMs = capped * 1000L
        val out = mutableListOf<Long>()
        var firedMs = 0L
        while (firedMs < untilMs) {
            firedMs += intervalMs
            out += firedMs
        }
        return out
    }

    /** debuggable 才注册（见类 KDoc 的安全边界）。 */
    fun isAvailable(context: Context): Boolean =
        context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    /**
     * 注册入口。返回注销函数——路由侧放在 `DisposableEffect` 里，离开通话页就撤，
     * 不留跨页面的隐藏触发器（那会让下一次取数读到上一次的尾巴）。
     */
    fun register(context: Context, emit: (String) -> Unit): () -> Unit {
        val handler = Handler(Looper.getMainLooper())
        val pending = mutableListOf<Runnable>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val gesture = intent.getStringExtra(EXTRA_GESTURE)?.trim()?.lowercase().orEmpty()
                if (gesture.isEmpty()) return
                val durationS = intent.getIntExtra("duration_s", 0)
                emit(gesture)
                repeatDelaysMs(durationS).forEach { delayMs ->
                    val runnable = Runnable { emit(gesture) }
                    pending += runnable
                    handler.postDelayed(runnable, delayMs)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION),
            // adb shell 是另一个 uid，NOT_EXPORTED 收不到；能收到也只因为包是 debuggable。
            ContextCompat.RECEIVER_EXPORTED,
        )
        return {
            pending.forEach(handler::removeCallbacks)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}
