package com.openapi.ks.myapp.dh

import androidx.compose.runtime.compositionLocalOf
import com.openapi.ks.myapp.companion.HERO_BOTTOM_SCRIM_DP
import com.openapi.ks.myapp.companion.HERO_CONTROL_BAR_DP
import com.openapi.ks.myapp.companion.HERO_TOP_SCRIM_DP

/**
 * 通话页触点分区（设计稿 2026-11-30-callpage-interaction-design.md §2.2）：
 * 引擎视口 fillMaxSize 时代「除顶栏/底排外全是舞台」的隐含定义逼出「翻字幕误触她」
 * （2.1-2），裁决是把三条水平带画成**命中界**——唯一判定器（[avatarStageTransform]）
 * 的内部仲裁一字不改（§5：2026-11-23「捏合必死」战果不可回退），只在它的入口加闸门。
 */
enum class StageBand {
    /** 带 1 信息带（顶栏+顶 scrim）：只有卡片自己的 clickable，舞台不接收（R1）。 */
    INFO,

    /** 带 2 舞台带：既有唯一判定器语义一字不改。 */
    STAGE,

    /** 带 3 阅读带（字幕+波形，底排之上）：落指即「阅读」，永不触发 pan/tap（R1），纵滑落给字幕 LazyColumn。 */
    READING,

    /** 工具列（R3）：收纳盒把手/面板矩形自成一档，其矩形内全部 clickable，舞台不接收。 */
    TOOL,
}

/**
 * 落指在视口内的带归属（R1「落带即定身份」）。
 *
 * 带界只用既有 dp 常量表达（§2.5-1，不新增魔法数）：
 * - 带 1 下沿 = [HERO_TOP_SCRIM_DP]（顶 scrim 高，CompanionCallScreen 顶栏渐变画的就是它）；
 * - 带 3 上沿 = [HERO_BOTTOM_SCRIM_DP] + [HERO_CONTROL_BAR_DP]（VoiceStage 底部渐变遮罩
 *   本身的高度，画在底排之上——R3「带界即命中界」：读的东西坐在哪块遮罩上，界就划在那）。
 *
 * [density]：dp 常量 × density = px。视口是 px，带界是 dp，必须换算——不同 dpi 带界
 * 在 px 里会漂，所以判定器里传 PointerInputScope 的真实 density。
 */
fun bandOf(y: Float, viewportH: Float, density: Float = 1f): StageBand {
    val top = HERO_TOP_SCRIM_DP * density
    val readingTop = viewportH - (HERO_BOTTOM_SCRIM_DP + HERO_CONTROL_BAR_DP) * density
    return when {
        y < top -> StageBand.INFO
        y >= readingTop -> StageBand.READING
        else -> StageBand.STAGE
    }
}

/**
 * 工具列优先的带归属（R3）：收纳盒把手贴右缘、垂直居中（HeroSideDrawer align CenterEnd），
 * 垂直跨过三条带——它的矩形内舞台不接收。矩形外回落 [bandOf]。
 * [toolWidthDp]/[toolHeightDp] 是工具盒在通话页实际量到的矩形（收起=把手，展开=把手+面板）。
 */
fun toolColumnBandOf(
    x: Float,
    y: Float,
    viewportW: Float,
    viewportH: Float,
    density: Float,
    toolWidthDp: Float = 0f,
    toolHeightDp: Float = 0f,
): StageBand {
    val w = toolWidthDp * density
    val h = toolHeightDp * density
    val top = (viewportH - h) / 2f
    val bottom = (viewportH + h) / 2f
    if (x >= viewportW - w && y >= top && y <= bottom) return StageBand.TOOL
    return bandOf(y, viewportH, density)
}

/**
 * §2.4「键盘升起 = 舞台手势冻结」+ §2.5-5「换形象进行中同样冻结」：
 * composer 打开或引擎/形象交换（DigitalHumanLabHost swapping）期间，判定器整体不响应
 * 捏合/pan/tap/长按。冻结是**非破坏**的——闸门只挡手势，scale/offset 原样保留，
 * 关闭浮层后继续（复位胶囊是控件不是手势，照常可点）。
 */
fun stageGesturesFrozen(composerOpen: Boolean, swapping: Boolean): Boolean =
    composerOpen || swapping

/** 判定器入口闸门：带 2 且未冻结才放行；其余一律不进入仲裁（也不消费事件，原样落给该带的控件/列表）。 */
fun stageGestureGate(band: StageBand, enabled: Boolean): Boolean = band == StageBand.STAGE && enabled

/**
 * 通话页 → 舞台手势的外围开关（判定器只加外围入参，不动仲裁内部，§5）。
 * 通话页 [CompanionCallScreen] fullBleed 分支里包一层 provide；composerOpen 是页面内部
 * 状态（:458），形象插槽（Route 造的 DigitalHumanLabHost）够不着它——插槽在通话页的
 * CompositionLocal 里被调用，所以开关从这条线传下去，跨层不加签名。
 * - [banded]：只有 fullBleed（主角舞台）画三条带；Stacked/Classic 的视口不是全屏，带界不成立。
 * - [toolColumnDp]：工具盒实测矩形（dp），null = 没有工具列（聊天页/教学页）。
 */
data class StageGestureGuard(
    val composerOpen: Boolean = false,
    val banded: Boolean = false,
    val toolColumnDp: Pair<Float, Float>? = null,
)

val LocalStageGestureGuard = compositionLocalOf { StageGestureGuard() }
