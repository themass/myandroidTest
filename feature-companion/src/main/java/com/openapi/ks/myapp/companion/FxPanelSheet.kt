package com.openapi.ks.myapp.companion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openapi.feature.companion.R
import com.openapi.feature.companion.fx.CameraStickers
import com.openapi.feature.companion.fx.FxAssets
import com.openapi.feature.companion.fx.FxCategory
import com.openapi.feature.companion.fx.FxOption
import com.openapi.feature.companion.fx.FxReasons
import com.openapi.feature.companion.fx.FxStickerSection
import com.openapi.feature.companion.fx.FxTarget
import com.openapi.feature.companion.fx.HerStickerEntry
import com.openapi.feature.companion.fx.StageFxOptions
import com.openapi.feature.companion.fx.UNSUPPORTED_STICKER_REASON
import com.openapi.feature.companion.fx.fxPanelSections
import com.openapi.feature.companion.fx.fxStickerSection
import com.openapi.feature.companion.fx.fxUserStickerOptions

/**
 * FX 面板（OpenDesign 稿 03 的 #overlay sheet）：**正式入口，不挂 DhLabGate**。
 * 点通话页右下「FX 面板」弹出；debug 的「特效测试」仍留在 dh-lab 里，两者互不相干。
 *
 * 两节按稿（分区与行态全部来自 [fxPanelSections]，措辞全部走 string 资源）：
 * - 「HER 舞台特效」：氛围类显示 ✓ 且**再点会停**（用户 2026-11-29 投诉「再点一次不消失」）；
 *   事件类一次性重播、不显示选中态；不可播的行置灰带原因，不隐藏（投诉「很多没反应」）；
 * - 「用户贴纸」：数据源 = 当前 her 详情的 stickers（生产口径），加载/失败/空/列表四态齐，
 *   **空不隐藏整节**；相机预览没开时给一键「开启人脸相机」动作，而不是只置灰（投诉
 *   「sticker 找不到」）。
 *
 * 状态不在这份文件里：循环槽 [activeAmbience]、贴纸选择 [selectedSticker] 都由调用方持有
 * （通话页 state），面板只回调用户意图（[onHerRow] / [onPickSticker]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FxPanelSheet(
    particles: Boolean,
    reducedMotion: Boolean,
    activeAmbience: String?,
    stickers: List<HerAssetItem>,
    stickersLoading: Boolean,
    stickersFailed: Boolean,
    /** 贴纸能不能兑现：本机人脸相机此刻在渲染（权限已给 + 预览在跑）。 */
    cameraOn: Boolean,
    /** 能不能申请开相机（有相机能力 + 有 her 舞台可挂预览）。false 时只说原因，不给按钮。 */
    cameraEnableAvailable: Boolean,
    selectedSticker: String?,
    onHerRow: (FxOption) -> Unit,
    onPickSticker: (String) -> Unit,
    onRetryStickers: () -> Unit,
    onEnableCamera: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val herOptions = StageFxOptions.options(
        FxTarget.HER,
        particles = particles,
        reducedMotion = reducedMotion,
    )
    val userOptions = fxUserStickerOptions(
        stickers = stickers.map {
            HerStickerEntry(
                assetId = it.id.trim(),
                label = it.name.trim().takeIf { n -> n.isNotEmpty() } ?: it.id.trim(),
            )
        },
        supportedIds = CameraStickers.ALL.toSet(),
        cameraAvailable = cameraOn,
        cameraReason = null,   // 相机没开不写死文案在行上——给下面的开启动作/原因块
    )
    val sections = fxPanelSections(
        herOptions = herOptions,
        userOptions = userOptions,
        activeAmbience = activeAmbience,
        selectedSticker = selectedSticker,
        herSectionTitle = context.getString(R.string.companion_fx_section_her),
        userSectionTitle = context.getString(R.string.companion_fx_section_user),
    )
    val stickerSection = fxStickerSection(
        loading = stickersLoading,
        failed = stickersFailed,
        stickerCount = stickers.size,
    )

    // 深色表面：宿主 App 主题是浅色，直接弹就是白纸扣在深夜蓝通话页上（2026-12-01 真机）。
    CallDarkSurfaceTheme {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrimColor = androidx.compose.ui.graphics.Color.Transparent,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp)
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(R.string.companion_fx_panel_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            // 第一节：HER 舞台特效。氛围类用真正的开关（✓ 选中 + 再点会停，投诉
            // 「再点一次不消失」要的就是这个可再点的控件）；事件类是「播一遍」的按钮，
            // 不显示选中态（它不留在屏幕上，画个勾等于承诺一件不会发生的事）。
            SectionTitle(sections[0].title)
            sections[0].rows.forEachIndexed { index, row ->
                val option = herOptions[index]
                val isSwitch = option.category == FxCategory.AMBIENCE
                FxRow(
                    label = fxAssetLabel(row.assetId, row.label),
                    on = row.on,
                    enabled = row.enabled,
                    reason = fxReasonText(row.reason),
                    switch = isSwitch,
                    onClick = { onHerRow(option) },
                )
            }

            // 第二节：用户贴纸（单选；生产数据源 = 当前 her 的 stickers，四态齐）。
            Spacer(Modifier.size(12.dp))
            SectionTitle(sections[1].title)
            when (stickerSection) {
                FxStickerSection.LOADING -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.companion_fx_loading), style = MaterialTheme.typography.bodySmall)
                }

                FxStickerSection.FAILED -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp),
                ) {
                    Text(
                        stringResource(R.string.companion_fx_load_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onRetryStickers) { Text(stringResource(R.string.companion_retry)) }
                }

                FxStickerSection.EMPTY -> Text(
                    text = stringResource(R.string.companion_fx_stickers_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )

                FxStickerSection.LIST -> {
                    sections[1].rows.forEach { row ->
                        FxRow(
                            label = row.label,
                            on = row.on,
                            enabled = row.enabled,
                            reason = fxReasonText(row.reason),
                            onClick = { onPickSticker(row.assetId) },
                        )
                    }
                }
            }

            // 相机没开但能开：给一键动作（权限流由调用方接），而不是只把行置灰。
            if (!cameraOn && cameraEnableAvailable && stickerSection == FxStickerSection.LIST) {
                OutlinedButton(
                    onClick = onEnableCamera,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                ) {
                    Text(stringResource(R.string.companion_fx_enable_camera))
                }
            } else if (!cameraOn && stickerSection == FxStickerSection.LIST) {
                Text(
                    text = stringResource(R.string.companion_fx_sticker_camera_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }

            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Text(stringResource(R.string.companion_fx_done))
            }
        }
    }
    }
}

/**
 * 一行：标签 + 选中态 + 不可用原因（灰而不藏）。
 * [switch]=true（氛围类）用真开关——✓ 与「再点会停」都要看得见；
 * 否则是一次性动作行（事件特效/贴纸 radio），不显示开关。
 */
@Composable
private fun FxRow(
    label: String,
    on: Boolean,
    enabled: Boolean,
    reason: String?,
    onClick: () -> Unit,
    switch: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { if (!switch) onClick() }
            .padding(vertical = if (switch) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = (if (!switch && on) "✓ " else "") + label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            modifier = Modifier.weight(1f),
        )
        if (reason != null) {
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (switch) {
            Switch(
                checked = on,
                onCheckedChange = { onClick() },
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/**
 * 特效资产的人话名字走 string 资源（生产纪律 2026-11-29：面板不硬编码中文）。
 * 词表新增资产忘了登记资源时退回决策层 label（[StageFxOptions] 的表）——不崩，
 * 但漏登记由 [FxLabelResourcesTest] 钉红。
 */
@Composable
internal fun fxAssetLabel(assetId: String, fallback: String): String =
    FxLabelResources[assetId]?.let { stringResource(it) } ?: fallback

internal val FxLabelResources: Map<String, Int> = mapOf(
    FxAssets.PAT_HEAD to R.string.fx_label_pat_head,
    FxAssets.WAVE to R.string.fx_label_wave,
    FxAssets.CONNECTED to R.string.fx_label_connected,
    FxAssets.SWIPE to R.string.fx_label_swipe,
    FxAssets.CAT_EARS to R.string.fx_label_cat_ears,
    FxAssets.STAR_EYES to R.string.fx_label_star_eyes,
    FxAssets.BLUSH to R.string.fx_label_blush,
    FxAssets.BUBBLES to R.string.fx_label_bubbles,
    FxAssets.HALO to R.string.fx_label_halo,
    FxAssets.SPARKLE to R.string.fx_label_sparkle,
    FxAssets.FIREWORKS to R.string.fx_label_fireworks,
    FxAssets.COINS to R.string.fx_label_coins,
    FxAssets.LIGHTNING to R.string.fx_label_lightning,
    FxAssets.GIVE_FLOWERS to R.string.fx_label_give_flowers,
    FxAssets.HEART_RAIN to R.string.fx_label_heart_rain,
    FxAssets.SNOW to R.string.fx_label_snow,
    FxAssets.RAIN to R.string.fx_label_rain,
    FxAssets.SPOTLIGHT to R.string.fx_label_spotlight,
    FxAssets.THUNDER to R.string.fx_label_thunder,
    FxAssets.WIND to R.string.fx_label_wind,
    FxAssets.SUNLIGHT to R.string.fx_label_sunlight,
    FxAssets.RAINBOW to R.string.fx_label_rainbow,
    FxAssets.SHOOTING_STARS to R.string.fx_label_shooting_stars,
    FxAssets.FIREFLIES to R.string.fx_label_fireflies,
    FxAssets.SAKURA to R.string.fx_label_sakura,
    FxAssets.STARRY_SKY to R.string.fx_label_starry_sky,
    FxAssets.RED_ENVELOPE to R.string.fx_label_red_envelope,
    FxAssets.MUSIC_NOTES to R.string.fx_label_music_notes,
    FxAssets.BUTTERFLY to R.string.fx_label_butterfly,
)

/**
 * 决策层的不可用标记 → string 资源（生产纪律：面板不硬编码中文）。
 * 认不出的标记原样显示（不吞信息）。
 */
@Composable
private fun fxReasonText(reason: String?): String? = when (reason) {
    null -> null
    FxReasons.REDUCED_MOTION -> stringResource(R.string.companion_fx_reason_reduced_motion)
    FxReasons.PARTICLES_OFF -> stringResource(R.string.companion_fx_reason_particles_off)
    UNSUPPORTED_STICKER_REASON -> stringResource(R.string.companion_fx_sticker_unsupported)
    else -> reason
}
