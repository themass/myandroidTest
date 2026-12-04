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
 *    这一轮时消失。服务端同一时间窗内已有助手回复时取较长的正文（服务端可能只存了部分），
 *    并接过服务端 id；之后再合并不会出现两条。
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

    /**
     * 合并本地助手草稿。返回 [servers] 是替换过正文的服务端行，[drafts] 是服务端这一页还没收录、
     * 但必须留在屏上的本地助手行。规则见类注释第 4 条；比本地草稿更晚 2 分钟以上的服务端助手回复
     * 出现时，说明这一轮已经被后续回合取代（或已被删除），不再把它带回来。
     */
    fun keepReplyDrafts(
        server: List<ChatMessage>,
        drafts: List<ChatMessage>,
    ): ReplyMerge {
        val usable = drafts.filter { it.text.isNotBlank() && it.id !in server.map { s -> s.id }.toSet() }
        val matchedIds = mutableSetOf<String>()
        val servers = server.map { s ->
            if (s.role != ChatRole.ASSISTANT) return@map s
            val hit = usable.firstOrNull { d ->
                d.id !in matchedIds && kotlin.math.abs(d.createdAtMillis - s.createdAtMillis) <= MATCH_WINDOW_MS
            } ?: return@map s
            matchedIds += hit.id
            if (hit.text.length > s.text.length || hit.interrupted && !s.interrupted) {
                s.copy(text = hit.text.takeIf { it.length > s.text.length } ?: s.text, interrupted = s.interrupted || hit.interrupted)
            } else s
        }
        val unmatched = usable.filter { d ->
            d.id !in matchedIds && server.none { s ->
                s.role == ChatRole.ASSISTANT && s.createdAtMillis > d.createdAtMillis + MATCH_WINDOW_MS
            }
        }
        return ReplyMerge(servers, unmatched)
    }

    data class ReplyMerge(val servers: List<ChatMessage>, val drafts: List<ChatMessage>)

    private fun matches(local: ChatMessage, server: ChatMessage): Boolean =
        local.text == server.text && kotlin.math.abs(local.createdAtMillis - server.createdAtMillis) <= MATCH_WINDOW_MS
}
