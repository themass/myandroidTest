package com.openapi.chatkit.message

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle

/**
 * R2/R3 的渲染层（产品结合报告 §4 W4 的零设备门槛退路）。
 *
 * **本刀没挂进通话页**——每个组件的挂载点写在自己的 KDoc 里，等粒子通道 b 段数字回来再接：
 * 协调线要在通话页取 ΔCPU、ΔPSS 与 SF fps 差分，SF fps 是绝对值判据、SIMPLE 档 P95 26ms 无余量，
 * 通话页多一条每帧动画就会把「6a 通道破没破线」这个问题问歪。所以这一刀交付的是
 * **决策层 + 未挂载组件**，真机观感未验（报告落地记录里同样记着这条）。
 *
 * 与 [FxMotion] 同一套纪律：**数在纯层，渲染只按数画**。时钟是一条 Animatable（0→1），
 * 每帧把 `clock × DurationMs` 喂给 [LineReveal] / [TextShimmer] / [CallClock]——
 * 测的就是画的，不存在「测试里的缓动与屏幕上的缓动是两份」这种漂移。
 */

/**
 * 字幕一行：入场时**从左边揭开**（line-mask wipe），流式期间叠一道扫光。
 *
 * 挂载点（取数后）：`CompanionCallScreen.CaptionLine`——把现在的
 * `animateFloatAsState(alpha, tween(CAPTION_FADE_MS))` 换成本组件的揭罩时钟；
 * 透明度那层保留（旧句压暗是层级信息），换掉的只是「新句怎么出现」。
 */
@Composable
fun RevealCaptionText(
    text: String,
    streaming: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    // 换文案 = 重新揭一次（每个新句一次，不是每次 recomposition）。
    val clock = remember(text) { Animatable(0f) }
    LaunchedEffect(text, reducedMotion) {
        clock.snapTo(0f)
        if (reducedMotion) {
            clock.snapTo(1f)   // 减弱动态：字直接到位，不留半揭（半揭的字最难读）
            return@LaunchedEffect
        }
        clock.animateTo(1f, tween(LineReveal.DurationMs.toInt()))
    }
    val revealed = LineReveal.revealedFraction((clock.value * LineReveal.DurationMs).toLong(), reducedMotion)
    val band = TextShimmer.bandCenterOrNull((clock.value * LineReveal.DurationMs).toLong(), reducedMotion)

    // 扫光只在**她还在说这一句**时跑：说完了字就不再变，叠一道来回扫的亮带等于承诺「还在生成」。
    val shimmerBrush: Brush? = if (streaming && band != null) {
        val half = TextShimmer.BandWidthFraction / 2f
        Brush.linearGradient(
            0f to ShimmerBase,
            (band - half).coerceIn(0f, 1f) to ShimmerBase,
            band.coerceIn(0f, 1f) to ShimmerHighlight,
            (band + half).coerceIn(0f, 1f) to ShimmerBase,
            1f to ShimmerBase,
        )
    } else {
        null
    }

    Box(modifier) {
        Text(
            text = text,
            style = style.copy(brush = shimmerBrush ?: style.brush),
            modifier = Modifier.drawWithContent {
                // 揭罩 = 只画左边 revealed 那一段（clip 在画布上，不改布局，所以不会抖位）。
                clipRect(right = size.width * revealed) { this@drawWithContent.drawContent() }
            },
        )
    }
}

/**
 * 通话计时**平面 odometer**（03 稿头部左卡；透视翻牌是真 3D 手法，v1 用平面变体——
 * 报告 R3 的诚实标注）。
 *
 * 数字由调用方给（[CallClock.digits]，与通话页 `formatDuration` 同口径）——本组件不自己计时，
 * 与通话页现有「时长由调用方计时，本页不自己计时」的分工一致。
 *
 * 挂载点（取数后）：`CallHeader` 里把 `statusText(...)` 的 CONNECTED 分支换成
 * `OdometerClock(previous, CallClock.digits(elapsedSeconds), reducedMotion)`；
 * 其余状态（正在接通/重连/断开）仍是原来的文字——那些不是时长。
 */
@Composable
fun OdometerClock(
    /** 上一次显示的串（决定哪些列要翻）；null = 首次显示，一律不翻。 */
    previousDigits: String?,
    digits: String,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    val from = previousDigits ?: digits
    val clock = remember(digits) { Animatable(0f) }
    LaunchedEffect(digits, reducedMotion) {
        clock.snapTo(0f)
        if (reducedMotion) {
            clock.snapTo(1f)
            return@LaunchedEffect
        }
        clock.animateTo(1f, tween(CallClock.RollDurationMs.toInt()))
    }
    val elapsedMs = (clock.value * CallClock.RollDurationMs).toLong()
    val columns = CallClock.columns(from, digits, elapsedMs, reducedMotion)

    Row(modifier = modifier, horizontalArrangement = Arrangement.Start) {
        columns.forEach { column ->
            // 一位一列。Roboto 的数字本来就是等宽 advance（不需要 FontFeature 或换字体），
            // 所以不翻的列不会因为邻居翻牌而左右跳——这是 odometer 不抖的前提。
            val roll = column.progress
            Text(
                text = column.current.toString(),
                style = style,
                modifier = Modifier.drawWithContent {
                    if (column.from == null || roll >= 1f) {
                        this@drawWithContent.drawContent()
                    } else {
                        // 方向跟数字走向：变大的往上翻进、变小的往下翻进（十位跨 0 也照此）。
                        val increasing = column.current > column.from
                        val travel = size.height * (1f - roll) * (if (increasing) 1f else -1f)
                        clipRect {
                            translate(top = travel) { this@drawWithContent.drawContent() }
                        }
                    }
                },
            )
        }
    }
}

private val ShimmerBase = Color(0xFFE9ECF5)
private val ShimmerHighlight = Color(0xFFFFFFFF)
