package com.openapi.feature.companion.fx.particles

import android.content.Context

/**
 * 6a CPU 粒子通道的**转正门**（协调线 2026-11-30 W3 排期修正的执法点）。
 *
 * 通道实现已在主线（[FxParticleSim] + [ParticleFxLayer]），但转正判据——p03 独占窗口
 * LIVE2D 档 + 512 点 ΔCPU ≤ +8pts、ΔPSS ≤ +10MB、SF fps ≥ 55，SIMPLE 档另测——要真机取数。
 * 取数过线之前：
 * - 正式 FX 面板**不列**通道特效（[StageFxOptions] 的 `particleEnabled` 默认 false）；
 * - 通话舞台**不挂**粒子层（`DigitalHumanLabHost` 用本门判定）。
 *
 * 门 = debuggable 包默认开（取数就跑 debug 包），或 pref 手动开（release 复测用）。
 * 数字过线后摘门的动作在 [StageFxOptions] 与 host 的调用点各改一处参数——门本身就是
 * 为「摘掉它」设计的，不藏逻辑。
 */
object StageParticleChannel {

    /** 纯判定（JVM 钉子钉这里）：debuggable 默认开，pref 显式开。默认全关。 */
    fun decision(debuggable: Boolean, prefOn: Boolean): Boolean = debuggable || prefOn

    fun isEnabled(context: Context): Boolean = decision(
        debuggable = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0,
        prefOn = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false),
    )

    /** 取数时 `adb shell` 写这个 pref 可以在非 debuggable 包上复测通道。 */
    fun setEnabledForTesting(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    // ---- b 段取数旋钮：规模（协调线 2026-11-30 补充 1）-------------------------
    //
    // 判据要 512 点的读数，出厂蝴蝶是 64 点——那是真正要给用户的那个数。两个规模都测，
    // 就必须**同一个包**能跑两个规模：改代码常量再打包，差分的基线包与实测包就不是同一份了。
    // 0 = 出厂规模（正式行为）；>0 = 取数抬规模（钳到 [FxParticleSim.MAX_COUNT] 在 sim 里做）。
    // 这也是将来「低端机点数上限档」的落点：数字出来后，这个值从手填 pref 变成按机型档位算。

    /** 当前取数规模；0 = 出厂。纯读取，不做判定（判定钳位在 sim 内）。 */
    fun pointOverride(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_POINT_OVERRIDE, 0)

    /** 只在 debug 门内提供写入口——正式包没有 UI 能改它，pref 默认 0。 */
    fun setPointOverrideForTesting(context: Context, points: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_POINT_OVERRIDE, points.coerceAtLeast(0)).apply()
    }

    /** 独立 prefs 文件：通道开关不是 dh-lab 的子状态（fx 包不 import ks.myapp.dh——架构红线）。 */
    private const val PREFS = "companion_fx"
    private const val KEY_ENABLED = "particle_channel"
    private const val KEY_POINT_OVERRIDE = "particle_points"
}
