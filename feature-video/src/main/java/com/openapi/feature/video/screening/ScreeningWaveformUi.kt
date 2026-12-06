package com.openapi.feature.video.screening

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * 音乐播放条上的真实波形（items 14）。
 *
 * 已播的柱子用薄荷色，未播压到 26% 白；柱子高度来自离线解码的 RMS 包络
 * （[ScreeningWaveform]），不是随机画的。点按/横向拖动即 seek，手势语义与滑条一致：
 * 拖动中只改本地 scrub 值，松手才交给播放器。
 */
@Composable
internal fun SoundWaveform(
    peaks: List<Float>,
    progress: Float,
    modifier: Modifier = Modifier,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
) {
    val playedColor = Mint
    val restColor = Color.White.copy(alpha = .26f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics { contentDescription = "波形进度，可点按或拖动跳转" }
            .pointerInput(peaks) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (size.width <= 0) return@awaitEachGesture
                    onScrub((down.position.x / size.width).coerceIn(0f, 1f))
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        onScrub((change.position.x / size.width).coerceIn(0f, 1f))
                        change.consume()
                    }
                    onScrubEnd()
                }
            },
    ) {
        if (peaks.isEmpty()) return@Canvas
        val gap = 1.dp.toPx()
        val barWidth = ((size.width - gap * (peaks.size - 1)) / peaks.size).coerceAtLeast(1f)
        val played = waveformPlayedBars(progress, peaks.size)
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        peaks.forEachIndexed { index, peak ->
            val amplitude = (0.12f + 0.88f * peak.coerceIn(0f, 1f))
            val height = (size.height * amplitude).coerceAtLeast(barWidth)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = if (index < played) playedColor else restColor,
                topLeft = Offset(left, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = radius,
            )
        }
    }
}
