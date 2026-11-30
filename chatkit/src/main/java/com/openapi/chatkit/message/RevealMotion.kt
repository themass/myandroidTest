package com.openapi.chatkit.message

/**
 * R2a：字幕**逐行揭罩**（line-mask reveal）的决策层（产品结合报告 §4 W4 的零设备门槛退路）。
 *
 * 技法参照 ui-moments 的 line-mask（MIT 系）——**只取手法与参数类别，不取码**
 * （§7.2 许可口径）。数值是本地定的，钉在 `RevealAndOdometerTest`。
 *
 * 为什么是「分数」而不是像素：字幕一行多高由字体决定，渲染层只写
 * `偏移 = 行高 × (1 - 这个分数)`，不在此处碰任何 dp/sp。
 *
 * **本刀没挂进通话页**：协调线正要在通话页取粒子通道的 ΔCPU/ΔPSS/SF fps 差分，
 * SF fps 是绝对值判据，通话页多一条每帧动画就会污染那条读数。挂载留到数字回来后一行接上
 * （`CaptionLine` 里换 alpha 的动画规格即可）。
 */
object LineReveal {

    /** 一行从遮住到揭开的时长。短于 caption 淡入的观感阈值，长到看得出「被揭开」。 */
    const val DurationMs = 260L

    /**
     * [elapsedMs] 时刻已揭开的分数（0=全遮、1=全显）。
     * ease-out：起步快、收尾慢——文字「窜出来再稳住」，线性会显得机械。
     * 减弱动态下恒 1：字直接到位，不留半揭状态（半揭的字最难读）。
     */
    fun revealedFraction(elapsedMs: Long, reducedMotion: Boolean): Float {
        if (reducedMotion) return 1f
        if (elapsedMs <= 0L) return 0f
        if (elapsedMs >= DurationMs) return 1f
        val t = elapsedMs.toFloat() / DurationMs
        return 1f - (1f - t) * (1f - t)   // easeOutQuad
    }

    /** 该行是否还在揭罩过程中（渲染层据此决定要不要继续跑帧，结束就彻底静止）。 */
    fun isRevealing(elapsedMs: Long, reducedMotion: Boolean): Boolean =
        !reducedMotion && elapsedMs in 1 until DurationMs
}

/**
 * R2b：流式文字的**扫光**（shimmer）决策层。
 *
 * 只算「亮带中心在文本宽度里的位置」，渐变怎么画归渲染层。位置用**归一化分数**，
 * 因此字幕长短、字号大小都不影响观感一致。
 */
object TextShimmer {

    /** 一趟扫光从头到尾的周期。太短像闪烁（读不出方向），太长像卡住。 */
    const val PeriodMs = 1600L

    /** 亮带宽度占文本宽度的比例（含羽化边缘）。 */
    const val BandWidthFraction = 0.34f

    /**
     * [elapsedMs] 时亮带中心的位置分数。起点在左边缘外、终点在右边缘外——
     * 带子**完整进出**，循环处不会出现「亮带被切一半」的接缝。
     */
    fun bandCenterFraction(elapsedMs: Long): Float {
        val t = (elapsedMs.mod(PeriodMs)).toFloat() / PeriodMs
        // 行程从 -half 到 1+half，端点各多走半个带宽。
        val half = BandWidthFraction / 2f
        return -half + t * (1f + BandWidthFraction)
    }

    /** 减弱动态下整条 shimmer 关掉（返回 null = 渲染层不该画叠加层）。 */
    fun bandCenterOrNull(elapsedMs: Long, reducedMotion: Boolean): Float? =
        if (reducedMotion) null else bandCenterFraction(elapsedMs)

    fun shimmerActive(reducedMotion: Boolean): Boolean = !reducedMotion
}

/**
 * R3：通话计时**翻牌**（odometer）的决策层（报告 §4 W4；03 稿头部左卡）。
 *
 * 许可：技法参照 react-bits 的 Odometer——**只取参数类别，不取码**（Commons Clause，
 * 调研文 §7.2）。透视翻牌是真 3D 手法，v1 用平面 odometer 变体（报告 R3 的诚实标注）。
 *
 * **格式必须与通话页现有文字口径同一份**：`CompanionCallScreen.formatDuration` 是
 * `%02d:%02d`、分钟可滚过 59、不做小时拆分。这里钉同一组数——挂载后若一个显示 `5:00`
 * 另一个 `05:00`，是最难查的那类分叉（两处各自格式化）。
 */
object CallClock {

    /** 一位数字从上一个值翻到新值的时长。 */
    const val RollDurationMs = 320L

    data class Column(
        /** 这一列最终显示的字。 */
        val current: Char,
        /** 从哪个字翻来；null = 不翻（值没变、分隔符、或长度变化时整串落定）。 */
        val from: Char?,
        /** 翻牌进度：1 = 已落定（不翻的列一律 1）。 */
        val progress: Float,
    )

    /** 与通话页 formatDuration 同口径（含分钟滚过 59、负值钳零）。 */
    fun digits(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        return "%02d:%02d".format(safe / 60, safe % 60)
    }

    /**
     * 逐列翻牌状态。按位对齐 [previous] 与 [current]：
     * - 同位置字符相同 → 不翻（progress=1）；
     * - 分隔符（':'）→ 永不翻；
     * - **长度变化**（99:59→100:00）→ 整串落定不翻：按位对齐会把冒号翻成数字，错位一列就是花屏；
     * - 减弱动态 → 一律不翻（progress=1），数字直接变。
     */
    fun columns(
        previous: String,
        current: String,
        elapsedMs: Long,
        reducedMotion: Boolean,
    ): List<Column> {
        if (previous.length != current.length) {
            return current.map { Column(it, from = null, progress = 1f) }
        }
        val progress = if (reducedMotion) 1f else rollProgress(elapsedMs)
        return previous.zip(current).map { (oldChar, newChar) ->
            val rolls = oldChar != newChar && oldChar != ':' && newChar != ':' && !reducedMotion
            Column(newChar, from = if (rolls) oldChar else null, progress = if (rolls) progress else 1f)
        }
    }

    /** 新值出现后经过 [elapsedMs] 的翻牌进度（与翻牌方向无关，单向到位）。 */
    fun rollProgress(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        if (elapsedMs >= RollDurationMs) return 1f
        return elapsedMs.toFloat() / RollDurationMs
    }
}
