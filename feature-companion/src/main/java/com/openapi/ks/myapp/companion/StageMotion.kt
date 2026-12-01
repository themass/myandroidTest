package com.openapi.ks.myapp.companion

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach

/**
 * stage 快照的**上行槽**（设计稿 §2.3 让位态的驱动源落地形状）。
 *
 * 「画面在不在变」这个事实只有引擎宿主（[com.openapi.ks.myapp.dh.DigitalHumanLabHost] 里的
 * [com.openapi.ks.myapp.dh.AvatarStageTransformState]）知道；字幕画在通话页。跨层不加签名
 * ——§2.2 的 [com.openapi.ks.myapp.dh.LocalStageGestureGuard] 已经立了这条思路（方向相反）：
 * 通话页造一枚 feed 并 `provides` 下去，宿主往它写，通话页读它算 [StageYield]。
 * 非通话页（聊天页/教学页）没有 provider → 宿主一行都不写，字幕逐字节保持旧语义。
 */
class StageMotionFeed internal constructor() {
    /** 最近若干帧（有界窗口：让位只需要「最后一次变化」，不需要全历史）。 */
    var frames by mutableStateOf(emptyList<StageFrame>())
        private set

    /** 宿主侧发布一帧。[StageFrame.uptimeMs] 与 [stageYieldFromSnapshots] 的 nowMs 同一时基。 */
    fun publish(frame: StageFrame) {
        frames = (frames + frame).takeLast(MOTION_WINDOW)
    }

    private companion object {
        const val MOTION_WINDOW = 16
    }
}

@Composable
fun rememberStageMotionFeed(): StageMotionFeed = remember { StageMotionFeed() }

/** 通话页 → 引擎宿主的快照写入槽（null = 这一页不管让位）。 */
val LocalStageMotionFeed = compositionLocalOf<StageMotionFeed?> { null }

/**
 * 快照流 → 让位态（Compose 侧胶水；判据本体是纯函数 [stageYieldFromSnapshots]，
 * CaptionStageYieldTest 钉死）。
 *
 * 两件事必须在这层补上：
 * 1. **时间在走**：画面静止后快照流不再发帧（snapshotFlow 天然去重），「停手 160ms」不能靠
 *    新帧触发——必须在最后一次变化后自己补一次重新计算，让位才会真的回常态。
 * 2. **重组只在翻转时发生**：[feed.frames] 在拖动中每帧都变，若在组合期读它，整条字幕子树
 *    会逐帧重组（拖她的时候正是最不能加成本的时候）。所以 frames 只在 [LaunchedEffect] 里读
 *    （协程读状态不订阅），对外只发布 [StageYield] 这枚枚举——每段让位最多两次重组。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun rememberStageYield(feed: StageMotionFeed?): StageYield {
    var yield by remember { mutableStateOf(StageYield.NORMAL) }
    LaunchedEffect(feed) {
        if (feed == null) return@LaunchedEffect
        snapshotFlow { feed.frames }
            // 只关心「带变化」的帧：连续相同帧（画面停着但快照仍来）不翻转状态、不重排计时。
            .mapNotNull { lastStageChangeMs(it) }
            .onEach { yield = StageYield.YIELD }
            // 每一次变化都把「回常态」的计时重新排一遍（flatMapLatest 会取消上一发）；
            // 160ms 内没有新变化 → 到点回常态（§2.3-3「停手判据」）。
            .flatMapLatest { changed ->
                flow {
                    val wait = changed + STAGE_QUIET_MS - SystemClock.uptimeMillis()
                    if (wait > 0) delay(wait)
                    emit(StageYield.NORMAL)
                }
            }
            .collect { yield = it }
    }
    return yield
}
