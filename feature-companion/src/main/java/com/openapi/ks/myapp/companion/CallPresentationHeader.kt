package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.companion.protocol.PresentationCue
import com.openapi.ks.myapp.dh.StageChoice

/**
 * 通话页（OpenDesign 稿 03「COMPANION 通话页」）头部与底排的纯决策——UI 只画这里
 * 给出的结果，不自己判断状态与选中。
 */

/**
 * 状态芯片组的四枚词（稿 03 头部右卡：idle / listening / thinking / speaking）。
 *
 * 词表不另起一份：四枚全是 [PresentationCue.STATES] 的子集。协议里第五个词
 * `interrupted` 不在稿上——它是插话的瞬态，芯片上不为它加位（不认识 → 谁都不亮）。
 */
val CALL_STATE_CHIPS: List<String> = listOf("idle", "listening", "thinking", "speaking")

/** 当前状态点亮哪一枚；不认识的值（含 interrupted / 空串）谁都不亮，不谎报她在做什么。 */
fun callStateChipActive(chip: String, state: String?): Boolean =
    state?.trim()?.lowercase() == chip

/**
 * 底排 her 版本 pill（稿 03 左下 `simple-linche-v1` 那枚）现在该显示哪个 her id。
 *
 * 高亮真源仍是 [StageChoice]（与 her 列表页同一份，见 [herListSelection]）：Unset 显示
 * 服务端默认那张，显式选择显示第一张能兑现该舞台的卡。解不出回 null——由调用方决定兜底
 * （比如本机 Live2D 模型名），本函数绝不编一个 her id。
 */
fun callHerVersionPill(choice: StageChoice, roleId: String?, hers: List<HerSummary>): String? =
    herListSelection(choice = choice, roleId = roleId, hers = hers).selectedHerId
