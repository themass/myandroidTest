package com.openapi.ks.myapp.dh

/**
 * 触摸声明双源的**单一优先级**仲裁（§3.5「改名 + 换源」行；两源并存期的第一纪律）。
 *
 * 两个源：
 * - PAYLOAD：服务端 her detail 的 `touch_zones`（[HerTouchPayload]，权威声明源）；
 * - WARDROBE_SPEC：本地 wardrobe-spec 的 `touchReactions`（[WardrobeTouchReactions]，
 *   换装期兜底源）。
 *
 * 规则（[3.5 第一行]）：**payload 有则 payload 赢，spec 只作兜底**——同一时刻只有一个源
 * 生效，绝不做「两源字段合并」。NyaDeskPet 的 `DEFAULT_PARAM_DURATION` 0-vs-3000 事故
 * （`live2d-manager.ts:368` 对 `protocol-adapter:108`）正是「两个来源同字段不同值都生效」
 * 的下场；本节防止它在这里重演。
 *
 * 「有」的判据要说清楚（这是这条规则最容易悄悄漏水的缝）：
 * - payload **缺字段**（旧服务端，[HerTouchPayload.parse] 回 null）→ 未声明 → 退 spec；
 * - payload **显式空数组**（declaration=null 且无错误）→ 同样是「没有内容」→ 退 spec。
 *   服务端很可能对没手工编触摸区的 her 就发 `[]`；把 `[]` 读成「payload 说了算、这里没有区」
 *   会让本地包里的 authored 声明凭空失效——那是同一种漂移，只是反方向。
 * - payload **坏声明**（errors 非空）→ 它「有内容」，只是坏——**不静默回退到 spec**：
 *   回退意味着生效源取决于 payload 是否合法，等于两源都在参与决定。报错 + 声明为空，
 *   由引擎退 [TouchZoneRouter.builtIn]（「退回现状」而不是「按坏数据乱播」，与
 *   [WardrobeTouchReactions] 的纪律同一口径）。
 */
enum class TouchDeclarationSource { PAYLOAD, WARDROBE_SPEC, NONE }

/** 仲裁结果：生效源 + 该源的声明（null = 没有可用声明）+ 错误（不静默）。 */
data class TouchDeclarationResolution(
    val source: TouchDeclarationSource,
    val declaration: TouchReactionDeclaration?,
    val errors: List<String>,
)

object TouchDeclarationSourcePolicy {

    /**
     * @param payload 服务端源的解析结果；null = detail 根本没有这个字段（旧服务端）。
     * @param spec    本地 wardrobe-spec 源的解析结果；null = 没有这个块（合法缺省）。
     */
    fun resolve(
        payload: HerTouchPayload.ParseResult?,
        spec: WardrobeTouchReactions.ParseResult?,
    ): TouchDeclarationResolution {
        // 一个源算不算「有」= 它有声明 **或** 有错误。present-but-empty（payload 显式 `[]`、
        // spec 没有 touchReactions 块）不算有——那是「这里没写」，不是「我说了算，内容为空」。
        // 两个都不有 = NONE，由调用方退 TouchZoneRouter.builtIn。
        val payloadHasContent = payload != null && (payload.declaration != null || payload.errors.isNotEmpty())
        if (payloadHasContent) {
            return TouchDeclarationResolution(
                source = TouchDeclarationSource.PAYLOAD,
                declaration = payload!!.declaration,
                errors = payload.errors,
            )
        }
        val specHasContent = spec != null && (spec.declaration != null || spec.errors.isNotEmpty())
        if (specHasContent) {
            return TouchDeclarationResolution(
                source = TouchDeclarationSource.WARDROBE_SPEC,
                declaration = spec!!.declaration,
                errors = spec.errors,
            )
        }
        return TouchDeclarationResolution(TouchDeclarationSource.NONE, null, emptyList())
    }
}
