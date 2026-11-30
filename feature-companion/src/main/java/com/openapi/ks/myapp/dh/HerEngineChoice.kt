package com.openapi.ks.myapp.dh

import com.openapi.ks.myapp.companion.HerRoleBinding
import com.openapi.ks.myapp.companion.HerSummary

/**
 * 引擎自动选择（客户端第二刀；persona/her 分层架构 §4「进房」her 半、§5 引擎注册表按
 * renderer 分发）。纯函数，JVM 钉死——UI 只消费结果，不改 UI 结构。
 *
 * renderer 长在 her 实体上而不是角色上（法务前提见 §6.4）；端上映射到 [DhEngineId]。
 * `simple` 就是**现状默认路径**（分层立绘 / 圆头像，`callStage == null` 那条），所以
 * 回 null 不是「降级」而是「就用原来的」——生产两行 her 都是 simple，第二刀落地后
 * 线上行为逐字节不变，管道为未来 live2d her 就绪。
 */
fun engineIdForRenderer(renderer: String?): DhEngineId? = when (renderer?.trim()?.lowercase()) {
    null, "" -> null
    "simple" -> null
    "live2d" -> DhEngineId.LIVE2D
    "vrm" -> DhEngineId.VRM
    "spine" -> DhEngineId.SPINE
    // 认不出的 renderer 一律回 null（= 现默认路径），不猜引擎——白屏比换错形象贵。
    else -> null
}

/**
 * her_id → 它绑定的角色（role_id）。播种规则（服务端第一刀）：`<renderer>-<role>-v<N>`。
 * 不合约定回 null：端上**不维护**角色↔her 对照表，绑定真源在服务端 `ca_character_her`，
 * 等它出 API 之前只按命名约定做可证的解析。
 */
fun roleKeyFromHerId(herId: String, renderer: String): String? {
    val prefix = renderer.trim().lowercase() + "-"
    if (!herId.startsWith(prefix)) return null
    val rest = herId.removePrefix(prefix)
    val match = VERSIONED_ROLE.matchEntire(rest) ?: return null
    return match.groupValues[1].takeIf { it.isNotBlank() }
}

private val VERSIONED_ROLE = Regex("""(.+)-v\d+""")

/**
 * 这个 her 绑到哪个角色（role_id）——**配对只走这一条**（§3.1a / §3.5）。
 *
 * 三态口径（判据是 `has("role")`，不是「值是不是空」）：
 * - [HerRoleBinding.BOUND] → 用服务端绑定值，**id 长什么样都不再看**（绑定表是权威，
 *   id 是不透明串：§3.1a 钉死不得从中解析任何东西）；
 * - [HerRoleBinding.UNBOUND]（键在、值 null）→ **权威「没绑」**，回 null，**绝不走桥**：
 *   否则只要 her_id 恰好按 `<renderer>-<role>-vN` 命名就会被救回来，绑定表永远解释不了任何一行；
 * - [HerRoleBinding.MISSING]（旧服务端 / **104 未部署**）→ 才允许 [roleKeyFromHerId] 兜底，
 *   线上行为与绑定字段上线前逐字节相同。
 *
 * 桥的删除触发器 = 104 部署完成（届时连带 `HerEngineChoiceTest` 的三条护栏与服务端播种的
 * `_bridged()` 过渡警告一起清）。本轮不删、也不扩展它。
 */
fun herRoleKey(her: HerSummary): String? = when (her.roleBinding) {
    HerRoleBinding.BOUND -> her.roleId
    HerRoleBinding.UNBOUND -> null
    HerRoleBinding.MISSING -> roleKeyFromHerId(her.id, her.renderer)
}

/** 只有发布态的包能驱动舞台；draft/retired 视同无 her。 */
private const val STATUS_PUBLISHED = "published"

/**
 * 通话舞台用哪个引擎——单一选择点（`CompanionRoute` 的 `avatarStage` 接它）：
 * 1. 用户显式选过（[StageChoice.Original] / [StageChoice.Engine]）：听用户的，服务端不覆盖；
 * 2. 没选过（[StageChoice.Unset]）：按该角色默认 her 的 renderer；
 * 3. 无 her / 未发布 / 未知 renderer：null = 现在的默认路径（分层立绘 / 圆头像）。
 */
fun resolveCallStage(
    choice: StageChoice,
    roleId: String?,
    hers: List<HerSummary>,
): DhEngineId? {
    return when (choice) {
        is StageChoice.Engine -> choice.id
        StageChoice.Original -> null
        StageChoice.Unset -> publishedHerForRole(roleId, hers)?.let { engineIdForRenderer(it.renderer) }
    }
}

/**
 * 该角色**已发布**的 her。谓词与 `resolveCallStage` 原本内联的那一条**逐字相同**——
 * 只是收成一份，让「用哪个引擎」与「用谁的触摸声明」指向同一个 her（两处各写一遍就是
 * 「两个来源同字段不同值」的温床）。
 *
 * 配对判据是 [herRoleKey]（服务端 `role` 绑定字段优先，桥只在缺键时兜底）——
 * 三处消费点（这里、`HerListChoice.hersForRole`、`HerListChoice.herListSelection`）
 * 必须用同一条，否则列表页高亮的那张和通话页生效的那张会分裂。
 */
internal fun publishedHerForRole(roleId: String?, hers: List<HerSummary>): HerSummary? {
    if (roleId.isNullOrBlank()) return null
    return hers.firstOrNull {
        it.status == STATUS_PUBLISHED && herRoleKey(it) == roleId
    }
}

/**
 * 喂给舞台引擎的服务端触摸声明原文（§3.5「`touch_zones` 进 detail」的消费侧一站）。
 *
 * 取该角色已发布 her 的 [HerSummary.touchZonesJson]；没有 her / 未发布 / 服务端没给这个
 * 字段 → null = 引擎只用本地 wardrobe-spec（现状逐字节不变）。解析与校验在贴包一侧做
 * （[HerTouchPayload]：槽位词表与 `HitAreas[].Id` 都在包里），这里只搬运原文。
 */
fun herTouchPayloadForRole(roleId: String?, hers: List<HerSummary>): String? =
    publishedHerForRole(roleId, hers)?.touchZonesJson?.trim()?.takeIf { it.isNotEmpty() }
