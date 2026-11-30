package com.openapi.chatkit.message

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.math.hypot

/**
 * W2（产品结合报告 §4 C1）：聊天动作动效令牌——单一事实源。
 *
 * ui-moments 报告的 spring 曲线 cubic-bezier(.3,1.45,.5,1) 带 1.45 的过冲驼峰，
 * 翻到 Compose 就是欠阻尼 spring（dampingRatio≈0.32、stiffness≈380）。
 * 数值钉在 FxMotionTest：改这里必须同时改测试——被顺手抹成临界阻尼，驼峰就没了，手感也没了。
 */
object MotionSpec {
    /** 过冲弹（刚点中的图标）：0.32 ≈ cubic-bezier(.3,1.45,.5,1)。 */
    const val BounceDampingRatio = 0.32f
    const val BounceStiffness = 380f

    /** 按下反馈 45ms：比水波默认短，快动作要「跟手」而不是等水波铺开。 */
    const val PressDurationMs = 45
}

/**
 * Like Burst（ui-moments #26 的安卓化）：点赞生效那一瞬，图标弹一下 + 8 颗火星沿极角炸开。
 *
 * 几何全是纯函数（这颗测试钉死极角、单位向量、错开时序），Compose 侧只按这里的数画，
 * 不在 UI 里算三角函数。半径是相对芯片半边的归一分数，芯片多大都成立——所以火星**画在芯片内**：
 * 消息卡片有裁剪，往外抛会被切掉，还会牵动布局。
 */
object LikeBurst {

    data class Spark(
        /** 极角（弧度）：i/SparkCount · 2π + 旋转偏移。 */
        val angleRad: Double,
        /** 单位方向分量——消费方直接乘半径，不做三角函数。 */
        val dx: Double,
        val dy: Double,
        /** 错开出场的延迟（相对 burst 起点）。 */
        val delayMs: Long,
        /** 飞行时长：所有火星一致，错开只发生在出场（不一致就变成「陆续漏出」）。 */
        val flightMs: Long,
    )

    const val SparkCount = 8
    /** 整体旋转偏移：不让第一颗正对右方（刻度盘既视感）。 */
    const val RotationOffsetRad = 0.2
    const val InnerRadiusFraction = 0.15f
    const val OutnerRadiusFraction = 0.85f
    const val StaggerMs = 18L
    const val FlightMs = 260L

    /** 整条 burst 的寿命：超过它就不再画叠加层（也是「最后一次点击离现在多久」的判据）。 */
    const val totalDurationMs = (SparkCount - 1) * StaggerMs + FlightMs

    /**
     * 一颗火星在飞行进度 [progress]（0..1）时的半径，单位是**芯片半边**的分数。
     *
     * 放在纯层而不是渲染层：渲染只负责 `半径 = 芯片半边 × 这个数`，
     * 「从内圈外扩到外圈」这条设计不变量由测试钉在这里，不靠肉眼在真机上比。
     */
    fun radiusFractionAt(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        return InnerRadiusFraction + (OutnerRadiusFraction - InnerRadiusFraction) * t
    }

    fun sparks(count: Int = SparkCount): List<Spark> = (0 until count).map { i ->
        val angle = i.toDouble() / count * 2.0 * Math.PI + RotationOffsetRad
        Spark(
            angleRad = angle,
            dx = Math.cos(angle),
            dy = Math.sin(angle),
            delayMs = i * StaggerMs,
            flightMs = FlightMs,
        )
    }
}

/**
 * Copy morph（ui-moments #25 的安卓化）：复制成功后对勾沿笔画**划出来**，停留展示，然后换回复制图标。
 *
 * 时间线与笔画几何都是纯的：渲染层只提供一个「离触发多少毫秒」的时钟，相位与进度都由这里判。
 */
object CopyMorph {

    enum class Phase { Idle, Drawing, Holding }

    /** 对勾的三个顶点（单位坐标，渲染时按芯片短边等比缩放）。 */
    data class Vertex(val x: Float, val y: Float)

    val Vertices = listOf(Vertex(0.24f, 0.53f), Vertex(0.42f, 0.71f), Vertex(0.76f, 0.31f))

    /**
     * 第一段笔画占整条对勾的长度比——两段按**长度**占比顺序画，不是按点数对半分
     * （对半分会让短的那段先画完、视觉上停顿一下再画长段）。由顶点坐标算出，测试钉住。
     */
    val FirstSegmentFraction: Float = run {
        val a = hypot((Vertices[1].x - Vertices[0].x).toDouble(), (Vertices[1].y - Vertices[0].y).toDouble())
        val b = hypot((Vertices[2].x - Vertices[1].x).toDouble(), (Vertices[2].y - Vertices[1].y).toDouble())
        (a / (a + b)).toFloat()
    }

    const val DrawDurationMs = 260L
    const val HoldMs = 700L

    /** 整条生命周期：到点回 Idle（消费方据此把图标换回复制）。 */
    const val totalDurationMs = DrawDurationMs + HoldMs

    /** [elapsedMs] 是离触发的毫秒数；范围外一律 Idle（渲染层不需要自己判过没过点）。 */
    fun phaseAt(elapsedMs: Long): Phase = when {
        elapsedMs < 0L || elapsedMs >= totalDurationMs -> Phase.Idle
        elapsedMs < DrawDurationMs -> Phase.Drawing
        else -> Phase.Holding
    }

    /** 划线进度 0..1（钳位）：Drawing 段线性推进，Holding 段保持画满。 */
    fun progressAt(elapsedMs: Long): Float =
        (elapsedMs.toFloat() / DrawDurationMs).coerceIn(0f, 1f)
}

/**
 * 系统「移除动画」（`ANIMATOR_DURATION_SCALE == 0`）：与舞台特效层同一个判据源
 * （feature-companion 的 FxRenderPolicy 用它做氛围降级）。读一次 remember 住——
 * 这个值只有系统设置会改，聊天列表每帧去查 setting 是白送的开销。
 */
@Composable
internal fun rememberMotionReduced(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
