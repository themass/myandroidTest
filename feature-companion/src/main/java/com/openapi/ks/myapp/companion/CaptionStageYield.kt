package com.openapi.ks.myapp.companion

/**
 * 字幕/波形的「让位态」（设计稿 2026-11-30-callpage-interaction-design.md §2.3）。
 *
 * 症状（§2.1-2）：字幕浮在形象身上，拖她时人物从字幕底下滑过，正文级文字的可读性随人物
 * 明暗滑动——和 §1 的浮片黑白漂移同根（对比度靠底层画面而不是靠常驻衬底）。
 *
 * 裁决（§2.3）三条，全部可实现成纯函数：
 * 1. **字幕钉死在阅读带内，位置永远不动**——让位对外只产出 alpha 系数（[YieldVisuals]），
 *    没有任何位移/滚动字段，这条通道物理上不可能把字幕拖晃（§2.3-1「拖她时字幕跟着晃」封死）；
 * 2. stage 变换进行中（scale/offset 任一在变）→ 带底阅读衬底加深一档（带内 ~60% 黑衬底），
 *    最新句以外旧句 alpha 再乘 0.6（在既有 0.82/0.68 梯度上整体退让），最新句保持全亮；
 * 3. **停手判据**：stage 快照连续 [STAGE_QUIET_MS] 无变化 → 回常态；让位不改 followTail/滚动状态。
 *
 * 驱动源是 stage 快照流（scale/offset + 时间戳），不是手势事件：捏合、pan、换形象/引擎复位
 * 造成的变换都会进这条流，而「手按住了但没动」不会——让位态描述的是**画面在不在变**。
 */

/** stage 的一帧快照（[com.openapi.ks.myapp.dh.AvatarStageTransformState] 的对外形状 + 时间戳）。 */
data class StageFrame(
    /** [android.os.SystemClock.uptimeMillis]，与 [stageYieldFromSnapshots] 的 nowMs 同一时基。 */
    val uptimeMs: Long,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
)

/** 阅读带（字幕+波形）此刻处于常态还是让位态。 */
enum class StageYield {
    /** 舞台静止：不加衬底、不改任何 alpha。 */
    NORMAL,

    /** stage 正在变换：字幕带与波形让位（只动 alpha/衬底）。 */
    YIELD,
}

/** 停手判据（§2.3-3「stage 快照连续 ~160ms 无变化」）。 */
const val STAGE_QUIET_MS = 160L

/** 让位态带底衬底的不透明度（§2.3-2「带内加 60% 黑衬底」）。 */
const val YIELD_BAND_SCRIM_ALPHA = 0.60f

/** 让位态旧句的退让系数（§2.3-2「旧句 alpha 再乘 0.6」）。 */
const val YIELD_CAPTION_FACTOR = 0.6f

/** 让位态波形的退让系数（§2.3-4「波形条 alpha 0.78 再乘 0.5」）。 */
const val YIELD_WAVE_FACTOR = 0.5f

/** 衬底加深的动画时长（§2.3-2 的 240ms——与 [CAPTION_FADE_MS] 同族，衬底和句子同一拍读完）。 */
const val YIELD_SCRIM_MS = 240

/**
 * 让位对外视图模型：只有三个 alpha 系数。
 *
 * 类型形状本身就是验收（CaptionStageYieldTest 钉）：这里没有任何 offset / x / y / scroll /
 * position 字段——字幕位置不可能从让位通道变化（§2.3-1/§2.3-3）。
 */
data class YieldVisuals(
    /** 带底阅读衬底的不透明度（0 = 常态不加，[YIELD_BAND_SCRIM_ALPHA] = 让位）。 */
    val bandScrimAlpha: Float,
    /** 旧句梯度的乘数（最新句不参与）。 */
    val captionFactor: Float,
    /** 波形既有 0.78 之上再乘的系数。 */
    val waveFactor: Float,
)

fun yieldVisuals(yield: StageYield): YieldVisuals = when (yield) {
    StageYield.NORMAL -> YieldVisuals(bandScrimAlpha = 0f, captionFactor = 1f, waveFactor = 1f)
    StageYield.YIELD -> YieldVisuals(
        bandScrimAlpha = YIELD_BAND_SCRIM_ALPHA,
        captionFactor = YIELD_CAPTION_FACTOR,
        waveFactor = YIELD_WAVE_FACTOR,
    )
}

/**
 * 快照序列里「最后一次画面变化」的时间戳；没有任何变化（空/单帧/全部相同）回 null。
 *
 * [stageYieldFromSnapshots] 的判据本体，单独导出给 Compose 侧（[StageMotion.kt] 的
 * `rememberStageYield` 要用它起 160ms 恢复计时器）。
 */
fun lastStageChangeMs(frames: List<StageFrame>): Long? {
    for (i in frames.lastIndex downTo 1) {
        val prev = frames[i - 1]
        val cur = frames[i]
        if (prev.scale != cur.scale || prev.offsetX != cur.offsetX || prev.offsetY != cur.offsetY) {
            return cur.uptimeMs
        }
    }
    return null
}

/**
 * 快照序列 → 让位态（§2.3 的判据本体）。
 *
 * 定义：从后往前找到**最后一次与前一帧不同**的帧，它的时间戳就是「最后一次画面变化」；
 * 距今不足 [STAGE_QUIET_MS] = 还在变换（[StageYield.YIELD]），满 160ms = 已停手（[StageYield.NORMAL]）。
 *
 * - 空序列 / 只有一帧 = NORMAL：没有上一帧就没有变化（刚进页面、Live2D 默认 1.22 那一跳
 *   都不能凭空让位一次）。
 * - 连续相同帧（快照按节拍来但画面停着）不重置计时——判据是「最后一次**变化**」，
 *   不是「最后一次上报」，否则一个持续的快照流永远不会恢复常态。
 *
 * [nowMs] 由调用方给（与帧同一时基），这样整条判据可 JVM 测试钉死、不依赖墙上时钟。
 */
fun stageYieldFromSnapshots(frames: List<StageFrame>, nowMs: Long): StageYield {
    val changed = lastStageChangeMs(frames) ?: return StageYield.NORMAL
    return if (nowMs - changed < STAGE_QUIET_MS) StageYield.YIELD else StageYield.NORMAL
}

/**
 * 字幕句子的目标 alpha（从 [CaptionStack] 提出，同一份梯度、两种状态）。
 *
 * [fromNewest] = 该句距最新一句的位差（0 = 最新）。常态保持原梯度 1 / 0.82 / 0.68；
 * 让位态下最新句仍全亮（§2.3-2「最新句保持全亮」），其余整梯度乘 [YIELD_CAPTION_FACTOR]。
 * 返回的只有透明度，没有位移——「文字不位移、不改内容」。
 */
fun captionTargetAlpha(fromNewest: Int, yield: StageYield): Float {
    if (fromNewest <= 0) return 1f
    val base = if (fromNewest == 1) 0.82f else 0.68f
    return base * yieldVisuals(yield).captionFactor
}
