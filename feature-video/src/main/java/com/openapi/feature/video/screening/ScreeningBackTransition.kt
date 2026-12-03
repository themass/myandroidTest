package com.openapi.feature.video.screening

import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.input.pointer.util.VelocityTracker
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class BackChildren { var count by mutableIntStateOf(0) }
private val LocalBackChildren = staticCompositionLocalOf<BackChildren?> { null }

@Composable
internal fun BlockAncestorBackOverlay(active: Boolean) {
    val parent = LocalBackChildren.current
    DisposableEffect(parent, active) {
        if (active && parent != null) parent.count++
        onDispose { if (active && parent != null) parent.count-- }
    }
}

/** Keeps the current and previous pages alive while the system back gesture is in progress. */
@Composable
internal fun <T> ScreeningBackTransition(
    current: T,
    previous: T?,
    onBack: () -> Unit,
    content: @Composable (T, () -> Unit) -> Unit,
) {
    val motion = LocalScreeningMotion.current
    val parent = LocalBackChildren.current
    val children = remember { BackChildren() }
    DisposableEffect(parent, previous != null) {
        if (previous != null) parent?.count = (parent?.count ?: 0) + 1
        onDispose { if (previous != null && parent != null) parent.count-- }
    }
    val state = remember { SeekableTransitionState(current) }
    val transition = rememberTransition(state, label = "screeningBack")
    val scope = rememberCoroutineScope()
    var navigating by remember { mutableStateOf(false) }
    var backwards by remember { mutableStateOf(false) }

    LaunchedEffect(current) {
        if (state.currentState != current || state.targetState != current) {
            backwards = false
            state.animateTo(current)
        }
    }

    val goBack: () -> Unit = {
        val destination = previous
        if (destination != null && !navigating) {
            navigating = true
            backwards = true
            scope.launch {
                try {
                    state.animateTo(destination)
                    onBack()
                } finally {
                    navigating = false
                }
            }
        }
    }

    PredictiveBackHandler(enabled = previous != null && children.count == 0) { events ->
        val destination = previous ?: return@PredictiveBackHandler
        if (navigating) return@PredictiveBackHandler
        navigating = true
        backwards = true
        try {
            events.collect { event -> state.seekTo(event.progress.coerceIn(0f, 1f), destination) }
            state.animateTo(destination)
            onBack()
        } catch (_: CancellationException) {
            withContext(NonCancellable) { state.animateTo(current) }
        } finally {
            navigating = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
    transition.AnimatedContent(transitionSpec = {
        val duration = if (motion.reduceMotion) 120 else 260
        if (motion.reduceMotion) {
            fadeIn(tween(duration)) togetherWith fadeOut(tween(duration))
        } else if (backwards) {
            // 卡片揭层（用户 2026-12-03「右滑退出一点不丝滑」）：下层页**钉死不动**且画在
            // 当前页之下（默认 target 内容画在上层——同 zIndex 时后画的盖前画的，这里用
            // targetContentZIndex=-1f 翻过来），当前页作为一张卡随手指右移、露出下层。
            // 只有一层在动、下层零重绘，比旧「双层全页互滑」省一半手势帧的绘制成本；
            // 跟手路径（seekTo）和确认路径（animateTo）共用这一份 spec。
            // 零位移 slideIn = 恒等进入（animation 1.9.3 没有 EmptyEnterTransition，
            // 用它最接近：offset 恒 0，下层全程不动）。
            ContentTransform(
                targetContentEnter = slideInHorizontally(tween(duration)) { 0 },
                initialContentExit = slideOutHorizontally(tween(duration, easing = LinearEasing)) { it },
                targetContentZIndex = -1f,
            )
        } else {
            slideInHorizontally(tween(duration)) { it } togetherWith
                slideOutHorizontally(tween(duration)) { -it / 5 }
        }
    }) { page ->
        CompositionLocalProvider(LocalBackChildren provides if (page == current) children else null) {
            Box(Modifier.fillMaxSize().background(Ink)) { content(page, goBack) }
        }
    }
    if (Build.VERSION.SDK_INT < 34 && previous != null && children.count == 0) {
        Box(Modifier.fillMaxHeight().width(24.dp).systemGestureExclusion().pointerInput(current, previous, widthPx) {
            val velocity = VelocityTracker()
            var distance = 0f
            var update: kotlinx.coroutines.Job? = null
            detectHorizontalDragGestures(
                onDragStart = { velocity.resetTracking(); distance = 0f; navigating = true; backwards = true },
                onHorizontalDrag = { change, delta ->
                    velocity.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    distance = (distance + delta).coerceIn(0f, widthPx)
                    val progress = if (widthPx > 0f) distance / widthPx else 0f
                    update?.cancel()
                    update = scope.launch { state.seekTo(progress, previous) }
                },
                onDragCancel = {
                    update?.cancel()
                    scope.launch { try { state.animateTo(current) } finally { navigating = false } }
                },
                onDragEnd = {
                    update?.cancel()
                    val vx = velocity.calculateVelocity().x
                    val fling = 400.dp.toPx()
                    val complete = vx >= fling || (vx > -fling && distance >= widthPx * .30f)
                    scope.launch {
                        try {
                            if (complete) { state.animateTo(previous); onBack() }
                            else state.animateTo(current)
                        } finally { navigating = false }
                    }
                },
            )
        })
    }
    }
}
