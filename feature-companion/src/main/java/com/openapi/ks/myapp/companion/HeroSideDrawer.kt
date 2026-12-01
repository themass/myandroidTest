package com.openapi.ks.myapp.companion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openapi.ks.myapp.dh.DhEngineMenuRow
import com.openapi.ks.myapp.dh.Live2dWardrobeAxis
import com.openapi.ks.myapp.dh.Live2dWardrobeRow
import com.openapi.ks.myapp.dh.menuLabel

/** 工具盒里一行的动作（设计稿 §4.2 三段一行一动作）。 */
internal enum class DrawerAction {
    LISTEN_USER, LISTEN_AI, TOGGLE_CAPTIONS, THEME, VOICE,
    /** Live2D 换装轴（点一下推进到下一套）。 */
    WARDROBE_AXIS,
    /** 在同一引擎内切换已推送的 Live2D 模型目录。 */
    SWITCH_MODEL,
    /**
     * 波形样式（原 WaveStyleMenu 退场后的落点）：点开 = 型 A sheet 分段。
     * 样式选项多（三档），不摊成三行——一行一动作，进 sheet 里选。
     */
    WAVE_STYLE,
    /** 粒子开关（最耗电的一项，低端机可单独关）。 */
    PARTICLES,
    /** 实验室·人脸贴纸小窗（生产口径沿用现逻辑，不碰相机链路）。 */
    FACE_STICKER,
    /** lab 门内「特效测试」——从页面浮字收编进关于调试段（D10）。 */
    LAB_FX,
    /** 当前在岗的 her/模型版本：truth 展示行，不是动作（D10）。 */
    HER_VERSION,
    /** 形象引擎切换（lab 口径；原三点下拉「形象」段收编，全页只有工具盒这一处）。 */
    ENGINE,
}

/** 工具盒三段（§4.2）：关于她 / 关于画面 / 关于调试。 */
internal enum class DrawerSection { HER, PICTURE, DEBUG }

internal data class DrawerRow(
    val action: DrawerAction,
    val label: String,
    val active: Boolean,
    /** 所属段；面板按段插分隔标题。 */
    val section: DrawerSection,
    /** [DrawerAction.WARDROBE_AXIS] 时指向哪根轴。 */
    val wardrobeAxis: Live2dWardrobeAxis? = null,
    /** [DrawerAction.ENGINE] 时指向哪一行引擎选项。 */
    val engineRow: DhEngineMenuRow? = null,
    /**
     * pending / 只读行：点了不响应，但仍要看见原因。
     * 四态纪律（§3.4，FxStickerPanelTest 同款）：`enabled=false` 且非 [informational] 的行，
     * [unavailableReason] 必须非空——HeroSideDrawerTest 钉死。
     */
    val enabled: Boolean = true,
    /** 禁用原因槽（不藏在 label 里，可断言）。 */
    val unavailableReason: String? = null,
    /** 纯信息行（不是按钮）：没有「能不能点」这回事，因此不需要原因槽。 */
    val informational: Boolean = false,
)

/**
 * 弹出内容（工具盒面板 / 型 A sheet）的高度上限：屏高 − 40%（§3.5，替换写死的 248dp）。
 * 行数增长不裁切（换装/换形象/引擎行都进得来）。纯函数便于钉边界（输入 px、输出 px）。
 */
internal fun drawerPanelMaxPx(screenHeightPx: Float): Float =
    if (screenHeightPx <= 0f) 0f else screenHeightPx * 0.6f

/**
 * 同一口径的 Compose 侧形状：`Configuration` 只给 dp（px 字段 API 30 起被限），
 * 所以先折成 px 走纯函数、再折回 dp——判据只有一份（[drawerPanelMaxPx]）。
 */
@Composable
internal fun drawerPanelMaxHeight(): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val screenPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    return with(density) { drawerPanelMaxPx(screenPx).toDp() }
}

/**
 * 工具盒里有哪些行（纯函数，JVM 测试钉住；三段一行一动作、行尾当前值）。
 *
 * - 关于她：换形象（唯一入口，只推了一个形象时=禁用+原因）、换装轴、在岗版本（信息行）、
 *   声音（只读，服务端换音色接口未开 = 禁用+原因）、引擎切换（lab 口径）。
 * - 关于画面：字幕开关、波形样式（原三点下拉两段收编为一行，点开 = 型 A sheet）、粒子、
 *   背景（原 CallThemePickerDialog 降级为 sheet 段）。
 * - 关于调试：试听两行（只进 debug 门）、人脸贴纸（现生产口径）、特效测试（lab 门，D10 收编）。
 */
internal fun heroDrawerRows(
    previewAvailable: Boolean,
    previewSpeaker: String?,
    captionsVisible: Boolean,
    theme: CallTheme,
    voiceLabel: String? = null,
    wardrobeRows: List<Live2dWardrobeRow> = emptyList(),
    modelLabel: String? = null,
    modelSwitchEnabled: Boolean = false,
    modelSwitchHint: String? = null,
    /** 有没有波形通道（onWaveOptionsChange != null）；没有就没有样式/粒子两行。 */
    waveStyleAvailable: Boolean = false,
    bottomStyle: BottomWaveStyle = BottomWaveStyle.Wave,
    particlesOn: Boolean = true,
    faceStickerAvailable: Boolean = false,
    faceStickerOn: Boolean = false,
    labFxAvailable: Boolean = false,
    /** 底排 her 版本 pill 的同一份文案（D10：语义不变、位置保留，这里同语义出现一行）。 */
    herVersionLabel: String? = null,
    /** lab 口径的引擎列表（原三点下拉「形象」段）；生产为 null = 没有这组行。 */
    engineRows: List<DhEngineMenuRow> = emptyList(),
    selectedEngine: com.openapi.ks.myapp.dh.DhEngineId? = null,
): List<DrawerRow> = buildList {
    modelLabel?.let { label ->
        val can = modelSwitchEnabled
        val text = if (can) "换形象 · $label →" else "换形象 · $label · ${modelSwitchHint ?: "只有一个可用"}"
        add(
            DrawerRow(
                DrawerAction.SWITCH_MODEL, text, active = can, section = DrawerSection.HER,
                enabled = can,
                unavailableReason = if (can) null else (modelSwitchHint ?: "只有一个可用"),
            ),
        )
    }
    wardrobeRows.forEach { row ->
        val text = if (row.enabled) "${row.label} · ${row.value}" else "${row.label} · ${row.disabledReason}"
        add(
            DrawerRow(
                DrawerAction.WARDROBE_AXIS, text,
                active = row.enabled,
                section = DrawerSection.HER,
                wardrobeAxis = row.axis,
                enabled = row.enabled,
                unavailableReason = if (row.enabled) null else row.disabledReason,
            ),
        )
    }
    herVersionLabel?.trim()?.takeIf { it.isNotEmpty() }?.let {
        // 信息行：它不是按钮，所以没有「能不能点」；页面底排那枚 pill 原样保留（truth 位）。
        add(
            DrawerRow(
                DrawerAction.HER_VERSION, "在岗版本 · $it",
                active = false, section = DrawerSection.HER,
                enabled = false, informational = true,
            ),
        )
    }
    val voice = voiceLabel?.trim()?.takeIf { it.isNotEmpty() }
    if (voice != null) {
        // active=false：当前是只读展示行（点不响应），将来接口开了再变可点。
        add(
            DrawerRow(
                DrawerAction.VOICE, "声音 · $voice",
                active = false, section = DrawerSection.HER,
                enabled = false, unavailableReason = "换音色接口未开放",
            ),
        )
    }
    add(
        DrawerRow(
            DrawerAction.TOGGLE_CAPTIONS, if (captionsVisible) "字幕 · 开" else "字幕 · 关",
            captionsVisible, section = DrawerSection.PICTURE,
        ),
    )
    if (waveStyleAvailable) {
        add(
            DrawerRow(
                DrawerAction.WAVE_STYLE, "波形样式 · ${bottomWaveStyleLabel(bottomStyle)}",
                active = false, section = DrawerSection.PICTURE,
            ),
        )
        add(
            DrawerRow(
                DrawerAction.PARTICLES, if (particlesOn) "粒子 · 开" else "粒子 · 关",
                particlesOn, section = DrawerSection.PICTURE,
            ),
        )
    }
    val themeLabel = if (theme.id == CallTheme.CUSTOM_ID) {
        val hue = theme.hueDegrees ?: CallTheme.DEFAULT_CUSTOM_HUE
        "背景 · 自定义 ${hue.toInt()}°"
    } else {
        "背景 · ${theme.uiName}"
    }
    add(DrawerRow(DrawerAction.THEME, themeLabel, theme.id == CallTheme.CUSTOM_ID, section = DrawerSection.PICTURE))
    if (previewAvailable) {
        add(
            DrawerRow(
                DrawerAction.LISTEN_USER,
                if (previewSpeaker == "user") "■ 停止用户试听" else "▶ 用户试听",
                previewSpeaker == "user", section = DrawerSection.DEBUG,
            ),
        )
        add(
            DrawerRow(
                DrawerAction.LISTEN_AI,
                if (previewSpeaker == "ai") "■ 停止 AI 试听" else "▶ AI 试听",
                previewSpeaker == "ai", section = DrawerSection.DEBUG,
            ),
        )
    }
    // 形象**引擎**列表（lab 口径；原三点下拉「形象」段的落点）。生产 engineMenu 恒为 null
    // （labEnabled=false），正式包里这里一行都没有——§3.6-4「换形象入口只剩 SWITCH_MODEL 一处」
    // 不被破坏；lab 换引擎是调试能力，排进关于调试段，不新增第二处生产入口。
    engineRows.forEach { row ->
        val can = row.switches
        add(
            DrawerRow(
                DrawerAction.ENGINE,
                row.menuLabel(selected = row.demoModel == null && row.id == selectedEngine),
                active = row.demoModel == null && row.id == selectedEngine,
                section = DrawerSection.DEBUG,
                engineRow = row,
                enabled = can,
                unavailableReason = if (can) null else (row.detail ?: "这个形象现在不能用"),
            ),
        )
    }
    if (faceStickerAvailable) {
        add(
            DrawerRow(
                DrawerAction.FACE_STICKER, if (faceStickerOn) "人脸贴纸 · 开" else "人脸贴纸 · 关",
                faceStickerOn, section = DrawerSection.DEBUG,
            ),
        )
    }
    if (labFxAvailable) {
        add(
            DrawerRow(
                DrawerAction.LAB_FX, "特效测试",
                active = false, section = DrawerSection.DEBUG,
            ),
        )
    }
}

/** 底部波形样式的人话名字（菜单退场后这里是唯一词表）。 */
internal fun bottomWaveStyleLabel(style: BottomWaveStyle): String = when (style) {
    BottomWaveStyle.Wave -> "叠浪"
    BottomWaveStyle.Bars -> "竖条"
    BottomWaveStyle.Ribbon -> "柔和曲线"
}

/** 中央「她的声音」效果的人话名字（同上一条：唯一词表）。 */
internal fun centerEffectLabel(effect: CenterEffect): String = when (effect) {
    CenterEffect.Ring -> "呼吸环"
    CenterEffect.Orbit -> "环形放射"
    CenterEffect.Blob -> "能量团"
    CenterEffect.Blast -> "冲击波"
}

/**
 * 主角模式右侧的「收纳盒」（一档：不是弹窗，是常驻把手+面板，§3.2）：贴在屏幕右缘的一枚
 * 小把手，点开后面板从右缘横向展开（宽度 + 淡入），再点收回。收起时只剩把手，不挡人物。
 *
 * 面板高度 = 屏高 − 40%（§3.5）；段间插分隔标题；禁用行把原因写在行尾（不隐藏）。
 */
@Composable
internal fun HeroSideDrawer(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    rows: List<DrawerRow>,
    onRowClick: (DrawerRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val panelShape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
    // 面板上限跟着屏高走（§3.5：替换写死的 248dp）。上限要落在**外层 Row** 上——
    // 原来 Row 直接 `.height(248.dp)`，内层 Column 再怎么 heightIn 也被父约束压回 248dp，
    // 换装/引擎/版本行进来照样裁尾。Row 用 heightIn(max) 后，高度 = max(把手 72dp, 面板内容)
    // 封顶屏高−40%；这个 Row 也正是触点分区「工具列」矩量的那个节点（§2.2 R3），
    // 矩形随内容长高，带判定读的是实测值，不用改常量。
    val panelMaxHeight = drawerPanelMaxHeight()
    Row(
        modifier = modifier.heightIn(max = panelMaxHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 把手：始终可见。「‹」表示可展开，「›」表示可收起。
        Column(
            modifier = Modifier
                .width(HANDLE_WIDTH_DP.dp)
                .height(HANDLE_HEIGHT_DP.dp)
                .background(HANDLE_BG, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                .clickable(onClick = onToggleExpanded)
                .semantics { contentDescription = if (expanded) "收起工具盒" else "展开工具盒" },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (expanded) "›" else "‹", color = TEXT_PRIMARY, fontSize = 20.sp)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandHorizontally(tween(220), expandFrom = Alignment.End) + fadeIn(tween(220)),
            exit = shrinkHorizontally(tween(180), shrinkTowards = Alignment.End) + fadeOut(tween(180)),
        ) {
            // 面板底与描边必须画在**滚动容器外面**：写在 verticalScroll 之后时，
            // background/边框属于滚动内容，滚动会把面板壳一起卷走，行文字就落在人物身上
            // （2026-12-01 真机走查：抽屉半透明、舞台与字幕从行间透出来）。
            Box(
                modifier = Modifier
                    .heightIn(max = panelMaxHeight)
                    .clip(panelShape)
                    .background(PANEL_BG, panelShape)
                    .border(1.dp, PANEL_BORDER, panelShape),
            ) {
            Column(
                modifier = Modifier
                    .heightIn(max = panelMaxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                var lastSection: DrawerSection? = null
                rows.forEach { row ->
                    if (row.section != lastSection) {
                        lastSection = row.section
                        Text(
                            text = drawerSectionLabel(row.section),
                            color = SECTION_TEXT,
                            fontSize = 11.sp,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(top = 6.dp, bottom = 1.dp),
                        )
                    }
                    Text(
                        text = row.label,
                        color = when {
                            row.informational -> SECTION_TEXT
                            !row.enabled -> TEXT_DISABLED
                            row.active -> TEXT_PRIMARY
                            else -> TEXT_SECONDARY
                        },
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (row.active) ROW_ACTIVE_BG else Color.Transparent,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable(enabled = row.enabled && !row.informational) { onRowClick(row) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            }
        }
    }
}

internal fun drawerSectionLabel(section: DrawerSection): String = when (section) {
    DrawerSection.HER -> "关于她"
    DrawerSection.PICTURE -> "关于画面"
    DrawerSection.DEBUG -> "关于调试"
}

// 把手高度固定；面板改按屏高收口（见 drawerPanelMaxPx）。
// 把手矩形是触点分区的「工具列」判定基准（设计稿 §2.2 R3）——常量导出给
// AvatarStageBandsTest，改这里必须同步带界断言。
internal const val HANDLE_WIDTH_DP = 26f
internal const val HANDLE_HEIGHT_DP = 72f
// 把手与面板升到底排浮片同一枚 Chip 实底（设计稿 §1.3）：把手最常压在人物手臂上，
// 旧 0x99/0xCC 半透明深夜蓝就是「黑白漂移」的另一现场。
private val HANDLE_BG = CallColors.Chip
// 面板底=实色（Chip 的 0xF2 在深色舞台上仍能透出字幕）：抽屉是「读」的面，不是玻璃。
private val PANEL_BG = Color(0xFF101731)
private val PANEL_BORDER = CallColors.ChipBorder
private val ROW_ACTIVE_BG = Color(0x338B7CF6)
private val TEXT_PRIMARY = Color(0xFFF3F5FF)
private val TEXT_SECONDARY = Color(0xFFA3ADCB)
private val TEXT_DISABLED = Color(0xFF6B7591)
private val SECTION_TEXT = Color(0xFF9AA6C4)
