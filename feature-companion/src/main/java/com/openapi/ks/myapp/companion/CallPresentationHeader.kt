package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.StageChoice

/**
 * 通话页（OpenDesign 稿 03「COMPANION 通话页」）头部与底排的纯决策——UI 只画这里
 * 给出的结果，不自己判断状态与选中。
 */

/** 只显示当前已知状态；未知值不推测。 */
internal fun callPresentationLabel(state: String?): String? = when (state?.trim()?.lowercase()) {
    "idle" -> "待机"
    "listening" -> "倾听中"
    "thinking" -> "思考中"
    "speaking" -> "说话中"
    "interrupted" -> "已打断"
    else -> null
}

/**
 * 底排 her 版本 pill（稿 03 左下 `simple-linche-v1` 那枚）现在该显示哪个 her id。
 *
 * 高亮真源仍是 [StageChoice]（与 her 列表页同一份，见 [herListSelection]）：Unset 显示
 * 服务端默认那张，显式选择显示第一张能兑现该舞台的卡。解不出回 null——由调用方决定兜底
 * （比如本机 Live2D 模型名），本函数绝不编一个 her id。
 */
fun callHerVersionPill(choice: StageChoice, roleId: String?, hers: List<HerSummary>): String? =
    herListSelection(choice = choice, roleId = roleId, hers = hers).selectedHerId
