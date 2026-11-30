package com.openapi.ks.myapp.companion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openapi.ks.myapp.dh.menuLabel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 关于画面 sheet（型 A，设计稿 2026-11-30 §3.2/§3.5）：波形样式与背景调色**同 sheet 分段**。
 *
 * 它替掉两样东西（弹窗统一语言的收编点）：
 * - `WaveStyleMenu`（M3 `DropdownMenu`）——通话页不再有任何下拉：向下弹的浅色系统弹窗压在
 *   深色页上就是「各弹各的」的一半。样式四选 + 粒子改由工具盒两行进入这里。
 * - `CallThemePickerDialog`（自绘居中 Dialog）——皮本来就是 Chip 族，但遮罩/圆角/按钮排布
 *   与 sheet、tray 各写一份；降级成本 sheet 的「背景」段。
 *
 * 规格照 §3.2：M3 [ModalBottomSheet]（保留系统 scrim 与下滑关闭手势）+ 深色 Chip 皮；
 * 内容皮抄 FxPanelSheet 的模板（标题 + `labelMedium` 分段 + 单一纵向滚动容器 + `heightIn(max)`）；
 * 弹出方向全部向上。危险项（挂断语义）不进这里（§3.5）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CallPictureSheet(
    waveOptions: WaveOptions,
    onWaveOptionsChange: ((WaveOptions) -> Unit)?,
    theme: CallTheme,
    onThemeChange: ((CallTheme) -> Unit)?,
    onDismiss: () -> Unit,
    /**
     * 形象引擎段（lab 口径）。hero 模式走工具盒关于调试段，传空表；非 hero 没有工具盒，
     * 原三点下拉的引擎/贴纸两段落在这里——菜单退场不能把功能一起带走。
     */
    engineRows: List<com.openapi.ks.myapp.dh.DhEngineMenuRow> = emptyList(),
    selectedEngine: com.openapi.ks.myapp.dh.DhEngineId? = null,
    onEngineMenuClick: ((com.openapi.ks.myapp.dh.DhEngineMenuRow) -> Unit)? = null,
    /** 实验室·人脸贴纸（现生产口径不变，相机权限链没碰）；非 hero 的落点。 */
    faceStickerAvailable: Boolean = false,
    faceStickerOn: Boolean = false,
    onFaceCameraChange: ((Boolean) -> Unit)? = null,
) {
    val sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 打开那一刻的主题快照：色环拖动是实时预览，「取消」要还的就是这一份（同原 Dialog 语义）。
    val originalTheme = remember { theme }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 深色 Chip 皮：与通话页所有浮片同底（§1.3），不再是 Material 浅色 sheet。
        containerColor = CallColors.Chip,
        contentColor = CallColors.TextPrimary,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 22.dp)
                // 单一滚动容器（§3.5 禁嵌套滚动）；上限屏高−40% 同口径。
                .heightIn(max = drawerPanelMaxHeight())
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "关于画面",
                color = CallColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )

            if (onWaveOptionsChange != null) {
                SheetSectionTitle("底部 · 你的声音")
                BottomWaveStyle.entries.forEach { style ->
                    val label = bottomWaveStyleLabel(style)
                    ChoiceRow(
                        label = label,
                        selected = waveOptions.bottom == style,
                        onClick = { onWaveOptionsChange(waveOptions.copy(bottom = style)) },
                    )
                }
                ChoiceRow(
                    label = "飘散粒子（关掉更省电）",
                    selected = waveOptions.particles,
                    onClick = { onWaveOptionsChange(waveOptions.copy(particles = !waveOptions.particles)) },
                )
                Spacer(Modifier.size(12.dp))
                // 中央「她的声音」四档也在原三点下拉里；菜单退场后一并收进这一段，
                // 不然功能会随菜单一起消失（样式词表只有一份：CenterEffect）。
                SheetSectionTitle("中央 · 她的声音")
                CenterEffect.entries.forEach { effect ->
                    ChoiceRow(
                        label = centerEffectLabel(effect),
                        selected = waveOptions.center == effect,
                        onClick = { onWaveOptionsChange(waveOptions.copy(center = effect)) },
                    )
                }
                Spacer(Modifier.size(12.dp))
            }

            if (onThemeChange != null) {
                ThemeSection(
                    theme = theme,
                    onThemeChange = onThemeChange,
                )
            }

            // 非 hero 模式的两个落点（引擎/贴纸）——同一张 sheet 的分段，不是新弹出物。
            if (engineRows.isNotEmpty() && onEngineMenuClick != null) {
                Spacer(Modifier.size(12.dp))
                SheetSectionTitle("形象 · 引擎（lab）")
                engineRows.forEach { row ->
                    val selected = row.demoModel == null && row.id == selectedEngine
                    val label = row.menuLabel(selected = selected) +
                        if (!row.switches) "（${row.detail ?: "这个形象现在不能用"}）" else ""
                    ChoiceRow(
                        label = label,
                        selected = selected,
                        enabled = row.switches,
                        onClick = { onEngineMenuClick(row) },
                    )
                }
            }
            if (faceStickerAvailable && onFaceCameraChange != null) {
                Spacer(Modifier.size(12.dp))
                SheetSectionTitle("实验室 · 人脸贴纸")
                ChoiceRow(
                    label = "人脸贴纸小窗",
                    selected = faceStickerOn,
                    onClick = { onFaceCameraChange(!faceStickerOn) },
                )
            }

            Spacer(Modifier.size(14.dp))
            // 完成 / 取消（§3.2 背景段规格，原 Dialog 的两个按钮原样搬过来）。
            // 取消必须把**打开那一刻**的主题原样还回去：色环是实时预览（每改一档就走
            // onThemeChange 并存盘），没有这一发回退，随手拖一下就永久改了背景。
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Spacer(Modifier.weight(1f))
                if (onThemeChange != null) {
                    TextButton(onClick = {
                        onThemeChange(originalTheme)
                        onDismiss()
                    }) {
                        Text("取消", color = CallColors.TextSecondary, fontSize = 14.sp)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("完成", color = CallColors.Violet, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** 分段小标题（`labelMedium` 档，全页 sheet 模板同一语言）。 */
@Composable
private fun SheetSectionTitle(text: String) {
    Text(
        text = text,
        color = CallColors.TextSecondary,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/** 单选行 = 「✓ + 标签」（§3.5 行规格：最小高 44dp、标签 13-15sp）。 */
@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    /** 不可选的行灰而不藏，原因写在 label 里（§3.4 四态纪律）。 */
    enabled: Boolean = true,
) {
    Text(
        text = (if (selected) "✓ " else "　 ") + label,
        color = when {
            !enabled -> CallColors.TextSecondary.copy(alpha = 0.55f)
            selected -> CallColors.TextPrimary
            else -> CallColors.TextSecondary
        },
        fontSize = 14.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0x338B7CF6) else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp, vertical = 12.dp),
    )
}

/**
 * 背景段（原 CallThemePickerDialog 的全部内容降级到这里）：一整个色相环，按住/拖动选色相，
 * 页面背景实时预览；预设排 + 完成/取消。
 *
 * 只暴露「色相」这一个旋钮——暗部三段渐变、光晕强度由 [customCallTheme] 钉死，不让用户去调
 * 调不好的东西。拖动过程每改一档直接走 [onThemeChange]（路由顺手存盘），进程被杀也不丢。
 */
@Composable
private fun ThemeSection(
    theme: CallTheme,
    onThemeChange: (CallTheme) -> Unit,
) {
    SheetSectionTitle("背景")
    var hue by remember { mutableFloatStateOf(theme.hueDegrees ?: CallTheme.DEFAULT_CUSTOM_HUE) }
    fun pick(h: Float) {
        hue = h
        onThemeChange(customCallTheme(h))
    }
    Text(
        "按住色环拖动选色相，背景实时预览",
        color = CallColors.TextSecondary,
        fontSize = 12.sp,
    )
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .size(240.dp)
                    .semantics { contentDescription = "色相色环" }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun applyAt(pos: Offset) {
                                pick(hueFromPoint(pos.x, pos.y, size.width / 2f, size.height / 2f))
                            }
                            applyAt(down.position)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                applyAt(change.position)
                                change.consume()
                            }
                        }
                    },
            ) {
                val stroke = 30.dp.toPx()
                val radius = (size.minDimension - stroke) / 2f
                drawCircle(
                    brush = Brush.sweepGradient(HueRingStops),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                    radius = radius,
                )
                // 游标：白圈 + 当前色心，压在色环上，位置 = 当前色相角。
                val rad = hue * (PI / 180f).toFloat()
                val knob = Offset(
                    center.x + cos(rad) * radius,
                    center.y + sin(rad) * radius,
                )
                drawCircle(color = Color.White, radius = stroke * 0.60f, center = knob)
                drawCircle(color = Color.hsv(hue, 1f, 1f), radius = stroke * 0.45f, center = knob)
                // 内圈一层薄薄的当前主题预览，让「这个色相=什么氛围」在环里就能看见。
                val preview = customCallTheme(hue)
                drawCircle(
                    brush = Brush.verticalGradient(listOf(preview.top, preview.bottom)),
                    radius = radius - stroke * 0.9f,
                )
            }
            Text(
                text = "${hue.toInt()}°",
                color = CallColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallTheme.Presets.forEach { preset ->
            PresetSwatch(
                label = preset.uiName,
                // OLED 主题背景本身是透明的（省电设计），色板强制不透明才看得见。
                swatch = Brush.verticalGradient(
                    listOf(preset.top.copy(alpha = 1f), preset.bottom.copy(alpha = 1f)),
                ),
                selected = theme.id == preset.id,
                onClick = { onThemeChange(preset) },
            )
        }
    }
}

/** 预设主题色板：一枚上亮下暗的渐变小圆 + 名字，当前主题描白圈。 */
@Composable
private fun PresetSwatch(
    label: String,
    swatch: Brush,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "背景主题 $label" }
            .padding(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) Color.White else Color.Transparent, CircleShape)
                .padding(if (selected) 2.dp else 0.dp),
        ) {
            drawCircle(brush = swatch)
        }
        Text(
            text = label,
            color = if (selected) CallColors.TextPrimary else CallColors.TextSecondary,
            fontSize = 11.sp,
        )
    }
}

/** 色环渐变：色相 0°红 → 60°黄 → 120°绿 → 180°青 → 240°蓝 → 300°品红 → 回红。 */
private val HueRingStops = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f)
    .map { Color.hsv(it, 1f, 1f) }
