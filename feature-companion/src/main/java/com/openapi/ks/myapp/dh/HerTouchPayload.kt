package com.openapi.ks.myapp.dh

import org.json.JSONArray

/**
 * 服务端 payload 的 `touch_zones`（`GET /v1/hers/{id}`，§3.1b 定稿形状）→ 端侧触摸声明。
 *
 * §3.5 把这一条钉成**新增工作而不是改名工作**：触摸刀 C6 的声明只来自本地 wardrobe-spec，
 * `HerSummary`/`HerDetail` 以前根本没有触摸字段。这个 mapper 只做三件事：
 * 1. 把 detail 里 `touch_zones` 的 JSON **原样**接进来（服务端裁剪后的形状，端上不重排）；
 * 2. 复用 [WardrobeTouchReactions] **同一份** zone/cue 解析与校验（§3.5：「不要在 payload
 *    侧写第二份解析」——两份解析必然漂移，NyaDeskPet 的两套默认值就是前车之鉴）；
 * 3. 补上 payload 独有的 `hit_area_ids` 对包事实的核验（[WardrobeTouchReactions.validateHitAreas]，
 *    只认 model3 `HitAreas[].Id`，缺失报错不静默）。
 *
 * 兼容口径：字段缺失（旧服务端）回 **null**——与「显式空数组」（declaration=null、无错误）
 * 同属「未声明」，由 [TouchDeclarationSourcePolicy] 退到 wardrobe-spec / [TouchZoneRouter.builtIn]。
 * 这里同样**绝不抛**（与 HerRegistry 的解析纪律一致：坏数据不能让详情凭空消失）。
 */
object HerTouchPayload {

    /** 与 [WardrobeTouchReactions.ParseResult] 同形（declaration=null + 非空错误 = 坏声明）。 */
    data class ParseResult(val declaration: TouchReactionDeclaration?, val errors: List<String>)

    /**
     * @param touchZonesJson detail 里 `touch_zones` 的 JSON 数组文本；
     *   null / 空白 / 不是数组 = 服务端没给这个字段（旧服务端）→ 回 null。
     * @param slots 槽位词表（cue 的 slot/token 只能引用它，不发明资产）。词表随包走
     *   （wardrobe-spec 的 `slots`），payload 只声明引用——§3.5「payload 是权威声明源」指
     *   **触摸区的声明**，槽位词表仍是包内事实。
     * @param packHitAreaIds 包事实里的 `HitAreas[].Id` 集合
     *   （[Live2dPackFacts.Facts.hitAreaIds]，三态一致：null = model3 读不到）。
     */
    fun parse(
        touchZonesJson: String?,
        slots: Map<String, WardrobeTouchReactions.SlotInfo>,
        packHitAreaIds: Set<String>?,
    ): ParseResult? {
        val raw = touchZonesJson?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        val errors = mutableListOf<String>()
        val zones = mutableListOf<TouchReactionZone>()
        val seenIds = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val z = arr.optJSONObject(i)
            if (z == null) {
                errors += "touch_zones[$i]: 不是对象"
                continue
            }
            // 与 wardrobe-spec 同一份 zoneFrom：id 词表、rect 半开判据（TouchRect.inAxis）、
            // cue 封闭词表全复用——payload 侧没有第二份解析。
            zones += WardrobeTouchReactions.zoneFrom(i, z, slots, seenIds, errors)
        }
        // hit_area_ids 对包事实的核验（payload 独有的新增字段；spec 侧声明不带这个键，天然跳过）。
        WardrobeTouchReactions.validateHitAreas(zones, packHitAreaIds, errors)
        return if (errors.isEmpty()) {
            ParseResult(if (zones.isEmpty()) null else TouchReactionDeclaration(zones), emptyList())
        } else {
            ParseResult(null, errors)
        }
    }
}
