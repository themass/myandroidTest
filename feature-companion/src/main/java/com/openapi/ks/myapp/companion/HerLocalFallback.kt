package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.Live2dModels
import com.openapi.ks.myapp.dh.OriginalAvatarDemo
import com.openapi.ks.myapp.dh.StageChoice

/**
 * 「她长什么样」列表（OpenDesign 稿 02）的**本机形象回落**（用户 2026-11-29：服务端只
 * 上架 1 条 pack，列表显得空——把设备上已装的第三方 Live2D 模型也列出来，标「本机」）。
 *
 * 单一事实源纪律：模型白名单仍是 [Live2dModels.ALLOWED]、可用性仍是
 * `live2dPresentModels()`（目录存在 + 版本闸）——本层只做展示投影，不新造第二份名单。
 * 选择也仍是那一份：[StageChoice] + [com.openapi.ks.myapp.dh.DhLabPreferences.live2dModel]，
 * 这里不存「选中的本机卡」。
 */
data class LocalHerCard(
    /** cacheRoot(LIVE2D) 下的模型目录名（白名单内的原始标识，不编名字）。 */
    val modelDir: String,
    val label: String,
    /** 与 her 卡的「已发布」并列的状态角标：这不是服务端上架的，是本机自装的。 */
    val statusLabel: String,
)

/** 设备真实存在的白名单模型 → 卡片（白名单顺序稳定；debug 样例 OriginalDemo 不进用户列表）。 */
fun localHerCards(present: List<String>): List<LocalHerCard> =
    Live2dModels.ALLOWED
        .filter { it in present }
        .filter { it != OriginalAvatarDemo.MODEL_DIR }
        .map { LocalHerCard(modelDir = it, label = it, statusLabel = "本机") }

/**
 * 本机卡此刻是不是「使用中」。真源仍是 [StageChoice] + live2d 模型偏好那一份：
 * - 只有**显式**选了 Live2D 引擎、且模型对得上，才亮这张本机卡；
 * - Unset（服务端决定舞台）时本机卡不亮——亮的是服务端默认那张；
 * - 服务端卡能兑现同一个选择时高亮归服务端卡，本机卡不抢（一页只描一张边）。
 */
fun localCardSelected(
    choice: StageChoice,
    cardModelDir: String,
    currentModel: String,
    serverCardCoversChoice: Boolean,
): Boolean {
    if (choice != StageChoice.Engine(DhEngineId.LIVE2D)) return false
    if (serverCardCoversChoice) return false
    return cardModelDir == currentModel
}
