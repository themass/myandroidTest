package com.openapi.feature.companion.fx.particles

import java.util.Random

/** 舞台粒子图的形状族——每种一个 seeded 发射器（与 Lab 试验期同一套行为）。 */
enum class ParticleKind { PAT_HEAD_BURST, WAVE_ARC, AMBIENT_LOOP, BUTTERFLY_SWARM }

/** Interleaved x,y pairs in normalized view space (0..1); only the first [count] are live. */
data class ParticleFrame(val positions: FloatArray, val count: Int)

/**
 * 6a CPU 粒子通道的模拟内核（纯 JVM、确定性；渲染层只画它返回的东西）。
 *
 * 来历：这条内核原本活在 `app/src/debug/fxlab` 的性能试验里（Lab 用它对比
 * GL/AGSL/Lottie 后选定「Compose Canvas + 固定步长」为转正候选，见
 * docs/design/20261130-effects-product-integration-report.md §4 W3）。
 * 2026-11-30 挪进主线 fx/particles——**通道实现在主线，面板入口仍挂 debug 门**
 * （见 [StageParticleChannel]）：p03 真机取数过线前，正式用户看不到任何通道特效。
 *
 * 参数表来自 particles.js / tsParticles（MIT 许可口径：只借参数区间，不引依赖）。
 * [seed] 让两次运行逐帧一致——性能取数的截图与差分因此可复现。
 */
class FxParticleSim(
    val kind: ParticleKind,
    val seed: Long,
    /**
     * b 段取数旋钮（协调线 2026-11-30）：>0 = 用这个点数取代该型的出厂规模，
     * 超过 [MAX_COUNT] 钳到 512。0（默认）= 出厂规模。同 seed + 同 override 仍逐帧确定，
     * 所以 512 与 64 两组差分都各自可复跑。**出厂代码永远传 0**——这个参数只为
     * debug 取数存在（调用点在 ParticleFxLayer/StageParticleChannel 的门内），
     * 也是将来「低端机点数上限档」长出来的地方（数字出来才有资格拍档位）。
     */
    val pointOverride: Int = 0,
) {

    private val random = Random(seed)
    private val seedCount: Int =
        if (pointOverride <= 0) defaultCount(kind) else pointOverride.coerceAtMost(MAX_COUNT)
    private val x = FloatArray(MAX_COUNT)
    private val y = FloatArray(MAX_COUNT)
    private val vx = FloatArray(MAX_COUNT)
    private val vy = FloatArray(MAX_COUNT)
    private val life = FloatArray(MAX_COUNT)
    private var count = 0
    private var stopped = false
    private var ageSeconds = 0f

    fun stop() {
        stopped = true
        count = 0
    }

    fun alive(): Boolean = !stopped && (kind == ParticleKind.AMBIENT_LOOP || count > 0)

    fun step(dtSeconds: Float): ParticleFrame {
        if (stopped) return ParticleFrame(FloatArray(0), 0)
        val dt = dtSeconds.coerceIn(0f, MAX_DT)
        ageSeconds += dt
        // Seeding happens exactly once, on the first step after construction.
        if (ageSeconds <= dt + 1e-6f) seedParticles()
        integrate(dt)
        if (kind == ParticleKind.AMBIENT_LOOP) refillAmbient()
        val out = FloatArray(count * 2)
        for (i in 0 until count) {
            out[i * 2] = x[i]
            out[i * 2 + 1] = y[i]
        }
        return ParticleFrame(out, count)
    }

    /**
     * 每种形状的**出厂规模**（取数就按这些数字读，别在测试里改它们冒充别的规模——
     * 要测别的规模用构造参数 pointOverride）。
     */
    private fun defaultCount(kind: ParticleKind): Int = when (kind) {
        ParticleKind.PAT_HEAD_BURST -> BURST_COUNT
        ParticleKind.WAVE_ARC -> ARC_COUNT
        ParticleKind.AMBIENT_LOOP -> AMBIENT_COUNT
        ParticleKind.BUTTERFLY_SWARM -> BUTTERFLY_COUNT
    }

    private fun seedParticles() {
        // seedCount = 出厂规模，或 b 段取数的 pointOverride（钳到 MAX_COUNT）。
        val n = seedCount
        when (kind) {
            ParticleKind.PAT_HEAD_BURST -> {
                // Radial puff centred on the head slot (mirrors the Lottie head anchor).
                val originX = 0.5f
                val originY = 0.28f
                for (i in 0 until n) {
                    val angle = random.nextFloat() * TAU
                    val speed = 0.15f + random.nextFloat() * 0.35f
                    x[i] = originX
                    y[i] = originY
                    vx[i] = kotlin.math.cos(angle) * speed
                    vy[i] = kotlin.math.sin(angle) * speed
                    life[i] = 1.0f + random.nextFloat()
                }
                count = n
            }
            ParticleKind.WAVE_ARC -> {
                // Outward arc across the hand side, then fade with life.
                val cx = 0.5f
                val cy = 0.45f
                val span = (n - 1).coerceAtLeast(1)
                for (i in 0 until n) {
                    val t = i.toFloat() / span
                    val angle = ARC_START + (ARC_SWEEP * t)
                    val radius = 0.22f + random.nextFloat() * 0.06f
                    x[i] = cx + kotlin.math.cos(angle) * radius
                    y[i] = cy + kotlin.math.sin(angle) * radius
                    vx[i] = kotlin.math.cos(angle) * 0.12f
                    vy[i] = kotlin.math.sin(angle) * 0.12f
                    life[i] = 0.9f + random.nextFloat() * 0.6f
                }
                count = n
            }
            ParticleKind.AMBIENT_LOOP -> {
                for (i in 0 until n) spawnAmbient(i)
                count = n
            }
            ParticleKind.BUTTERFLY_SWARM -> {
                // 锚点压测件（S5 fx_butterfly）：一群绕 BODY 基准点乱走的点。
                // 「绕着身体飞」而不是「停在肩上」——SCREEN 锚点不跟随部件（词表里
                // 全部 29 条同一诚实口径），文案与测试都不许承诺跟随。
                val cx = 0.5f
                val cy = 0.52f
                for (i in 0 until n) {
                    val angle = random.nextFloat() * TAU
                    val radius = 0.10f + random.nextFloat() * 0.16f
                    x[i] = cx + kotlin.math.cos(angle) * radius
                    y[i] = cy + kotlin.math.sin(angle) * radius * 1.3f
                    // 蝴蝶是慢速乱飞：速度比头部爆发小一个量级，方向每帧在 integrate 里抖。
                    val speed = 0.03f + random.nextFloat() * 0.05f
                    vx[i] = kotlin.math.cos(angle + 1.9f) * speed
                    vy[i] = kotlin.math.sin(angle + 1.9f) * speed
                    life[i] = 2.2f + random.nextFloat() * 1.6f
                }
                count = n
            }
        }
    }

    private fun spawnAmbient(i: Int) {
        x[i] = random.nextFloat()
        y[i] = random.nextFloat()
        vx[i] = (random.nextFloat() - 0.5f) * 0.04f
        vy[i] = -0.02f - random.nextFloat() * 0.03f
        life[i] = 1.5f + random.nextFloat() * 1.5f
    }

    private fun integrate(dt: Float) {
        var write = 0
        for (read in 0 until count) {
            if (life[read] <= 0f) continue
            when (kind) {
                ParticleKind.PAT_HEAD_BURST -> vy[read] += GRAVITY * dt
                ParticleKind.BUTTERFLY_SWARM -> {
                    // 每帧有界抖动（乱飞的来源）：幅度恒定，不随时间放大，
                    // 否则一群点会随机游走成一片均匀糊。
                    vx[read] += (random.nextFloat() - 0.5f) * BUTTERFLY_WANDER * dt
                    vy[read] += (random.nextFloat() - 0.5f) * BUTTERFLY_WANDER * dt
                }
                else -> Unit
            }
            x[read] = (x[read] + vx[read] * dt).coerceIn(0f, 1f)
            y[read] = (y[read] + vy[read] * dt).coerceIn(0f, 1f)
            life[read] -= dt
            if (write != read) {
                x[write] = x[read]; y[write] = y[read]
                vx[write] = vx[read]; vy[write] = vy[read]
                life[write] = life[read]
            }
            write++
        }
        count = write
    }

    private fun refillAmbient() {
        // Respawn-on-expire: live count stays constant until stop().
        // 常数是 seedCount 而不是 AMBIENT_COUNT——取数把规模改成 512 时，循环组必须
        // 稳定在 512 点，否则「512 点的读数」其实只有 96 点活着的点（读数作废）。
        while (count < seedCount) {
            spawnAmbient(count)
            count++
        }
    }

    companion object {
        /** 通道硬上限（转正判据的能力边界规模）。pointOverride 钳到这里。 */
        const val MAX_COUNT = 512

        /** 出厂规模——b 段取数要报的「给用户的那个数」就是按这些读的。 */
        const val BURST_COUNT = 180
        const val ARC_COUNT = 140
        const val AMBIENT_COUNT = 96
        const val BUTTERFLY_COUNT = 64

        private const val BUTTERFLY_WANDER = 0.35f
        private const val GRAVITY = 0.9f
        private const val MAX_DT = 0.05f
        private const val TAU = 6.2831855f
        private const val ARC_START = -2.1f
        private const val ARC_SWEEP = 1.2f
    }
}
