package com.openapi.feature.chat.presentation

import com.openapi.feature.chat.domain.model.ChatMessage
import com.openapi.feature.chat.domain.model.ChatRole
import com.openapi.feature.chat.domain.model.DeliveryStatus

/**
 * 重新加载服务端历史时，和当前列表合并。从 ChatViewModel.fallbackReloadMessages 拆出来，便于测试。
 *
 * 规则：
 * 1. 服务端历史里没有「失败」状态：本地标成失败的用户消息，如果服务端有文字相同、时间相差不超过 2 分钟的
 *    同一条，就把它标为失败（不能只保留最后一条）。
 * 2. 本地还没拿到服务端 id 的用户消息（id 以 local- 开头）保留下来，不被历史覆盖掉；已经和服务端对上的不重复保留。
 * 3. 合并后的列表按创建时间排序，本地消息插入正确位置，不追加在末尾。
 * 4. 本地助手回复（id 以 local- 开头，停止/报错后定格在屏上的半截）不能在服务端历史还没收录
 *    这一轮时消失。缺少可信回合标识时保守保留，绝不能根据时间推测属于同一轮。
 */
internal object HistoryMerge {

    private const val MATCH_WINDOW_MS = 120_000L

    fun merge(current: List<ChatMessage>, server: List<ChatMessage>): List<ChatMessage> {
        val failedLocal = current.filter { it.role == ChatRole.USER && it.delivery == DeliveryStatus.FAILED }
        val merged = server.map { m ->
            val hit = m.role == ChatRole.USER && failedLocal.any { f -> matches(f, m) }
            if (hit) m.copy(delivery = DeliveryStatus.FAILED) else m
        }
        val serverIds = server.map { it.id }.toSet()
        val matchedLocalIds = server.filter { it.role == ChatRole.USER }.flatMap { m ->
            failedLocal.filter { f -> matches(f, m) }.map { it.id }
        }.toSet()
        val localOnly = current.filter {
            it.role == ChatRole.USER && it.id.startsWith("local-") && it.id !in serverIds && it.id !in matchedLocalIds
        }
        val replyKeep = keepReplyDrafts(merged, current.filter { it.role == ChatRole.ASSISTANT && it.id.startsWith("local-") })
        return (replyKeep.servers + replyKeep.drafts + localOnly).sortedBy { it.createdAtMillis }
    }

    /** 没有可信回合关联时保留草稿；相邻回合的时间和正文长度不能证明消息身份。 */
    fun keepReplyDrafts(
        server: List<ChatMessage>,
        drafts: List<ChatMessage>,
    ): ReplyMerge {
        val serverIds = server.map { it.id }.toSet()
        val usable = drafts.filter { it.text.isNotBlank() && it.id !in serverIds }
        return ReplyMerge(server, usable)
    }

    /** 仅识别候选；清理持久化草稿需要原子比较删除，调用方不能据此直接丢弃。两份列表须来自同一会话。 */
    fun replyDraftCandidates(server: List<ChatMessage>, drafts: List<ChatMessage>): Set<String> {
        val serverTurns = server.filter { it.role == ChatRole.ASSISTANT && !it.turnId.isNullOrBlank() }
            .groupBy { it.turnId }
        val draftTurns = drafts.filter { it.role == ChatRole.ASSISTANT && !it.turnId.isNullOrBlank() }
            .groupBy { it.turnId }
        return draftTurns.values.mapNotNull { group ->
            val draft = group.singleOrNull() ?: return@mapNotNull null
            val remote = serverTurns[draft.turnId]?.singleOrNull() ?: return@mapNotNull null
            draft.id.takeIf { draft.text.isNotBlank() && remote.text.startsWith(draft.text) }
        }.toSet()
    }

    data class ReplyMerge(val servers: List<ChatMessage>, val drafts: List<ChatMessage>)

    private fun matches(local: ChatMessage, server: ChatMessage): Boolean =
        local.text == server.text && kotlin.math.abs(local.createdAtMillis - server.createdAtMillis) <= MATCH_WINDOW_MS
}
