package com.openapi.ks.myapp.companion

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.openapi.feature.companion.R

/**
 * 「她长什么样」列表里**非服务端**形象卡的文案（与 FX 面板 [FxLabelResources] 同一条
 * 生产纪律：决策层只给稳定标识，人话走 `values/` + `values-zh/` 的 string 资源）。
 *
 * 加了新状态标识 / 分节键忘了登记资源 → [HerListStringsTest] 钉红（不靠运行时兜底）。
 */
object HerCardLabels {

    @StringRes
    fun status(key: String): Int? = when (key) {
        HerStatusKeys.LOCAL -> R.string.her_status_local
        HerStatusKeys.TRIAL_READY -> R.string.her_status_trial_ready
        HerStatusKeys.TRIAL_NOT_INSTALLED -> R.string.her_status_trial
        HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS -> R.string.her_status_trial_needs_engine_assets
        else -> null
    }

    /** 分节标题（「本机形象」/「试验形象 · Live2D」/「试验形象 · VRM」）。 */
    @StringRes
    fun section(which: String): Int? = when (which) {
        HerSectionKeys.LOCAL -> R.string.her_list_section_local
        HerSectionKeys.TRIAL_LIVE2D -> R.string.her_list_section_trial_live2d
        HerSectionKeys.TRIAL_VRM -> R.string.her_list_section_trial_vrm
        else -> null
    }

    @StringRes
    val hintLocal: Int = R.string.her_local_hint

    @StringRes
    val hintTrial: Int = R.string.her_trial_hint

    @StringRes
    val trialInstalling: Int = R.string.her_trial_installing

    @StringRes
    val trialNotice: Int = R.string.her_trial_notice
}

/** 状态角标文案：认得出的走资源，认不出原样显示（与 [herStatusLabel] 同一口径）。 */
@Composable
internal fun herStatusLabelFor(key: String): String =
    HerCardLabels.status(key)?.let { stringResource(it) } ?: key
