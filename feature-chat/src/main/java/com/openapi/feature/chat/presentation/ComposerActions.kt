package com.openapi.feature.chat.presentation

import com.openapi.feature.chat.domain.model.DeliveryStatus
import com.openapi.feature.chat.domain.model.Feedback
import com.openapi.feature.chat.domain.model.MessageKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * 输入框、编辑状态、草稿托盘、错误提示。从 ChatViewModel 拆出来：纯状态操作，不依赖仓库。
 */
internal class ComposerActions(private val state: MutableStateFlow<ChatUiState>) {

    fun setInput(text: String) {
        state.update { it.copy(input = text) }
    }

    /** 进入编辑：只允许编辑纯文字的用户消息（带图片或文件的不能改）。 */
    fun startEdit(messageId: String) {
        val message = state.value.messages.firstOrNull { it.id == messageId } ?: return
        if (message.role != com.openapi.feature.chat.domain.model.ChatRole.USER || message.images.isNotEmpty() || message.files.isNotEmpty()) return
        // 草稿托盘一起清掉：编辑提交不带附件（onSend 只在 drafts 为空时走 submitEdit），
        // 留着旧草稿会让用户以为图文一起编辑，实际发出的是新消息。
        state.update { it.copy(input = message.text, editingMessageId = messageId, drafts = emptyList()) }
    }

    /** 取消编辑：清空输入框并退出编辑状态。 */
    fun cancelEdit() {
        state.update { it.copy(input = "", editingMessageId = null) }
    }

    fun dismissError() {
        state.update { it.copy(error = null) }
    }

    /**
     * 放进草稿托盘。
     *
     * 图片与视频在这里有第二道数量闸，闸的是**附件合计**：选择器的 `maxItems` 只是**建议**
     * （厂商 ROM 的选择器会不认），而这条路上没有别的地方挡得住——服务端按 9 裁
     * （`SendBody.attachments`，[com.openapi.common.media.MAX_MESSAGE_IMAGES]），但那发生在附件
     * **已经传完**之后，用户先把流量花完再吃一个 422。
     *
     * **这道闸用的是产品上限 4**（[com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK]）：
     * 一条消息最多 4 张图片是产品定死的体验上限，4 ≤ 9 所以永远够不到服务端那条 422；
     * 服务端硬值保持原样，改服务端要两端同步，改产品上限只动这里。
     *
     * **为什么必须合计而不是只数图片**：wire 上图与视频是同一条 attachments
     * （[AttachmentSender] 把图片与视频的 upload_id 拼成一个 list 交给 `SendBody.attachments`），
     * 服务端的 `max_length` 也按这一条 list 裁；而视频选择器是单选、恒可用。只数图片的话
     * 上限再小也能被视频凑超。
     *
     * 文件不受这条闸牵连：它走 legacy 的逐条 multipart 接口，压根不进 attachments。
     *
     * 返回 false 表示「因为到顶了所以没放进去」：这里不写 [ChatUiState.error]，
     * 因为文案归 [ChatStrings] 端口，而端口在调用方（[SendActions]）手里——
     * 与 `attachmentPicked` 把 `StageOutcome.Rejected` 翻成错误提示是同一个分工。
     */
    fun addDraft(kind: MessageKind, staged: StagedAttachment): Boolean {
        if (kind == MessageKind.IMAGE || kind == MessageKind.VIDEO) {
            // 图与视频合用同一个额度：它们在 wire 上是同一条 list
            val inTray = state.value.drafts.count { it.kind == MessageKind.IMAGE || it.kind == MessageKind.VIDEO }
            if (inTray >= com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK) return false
        }
        val draft = DraftAttachment(id = "draft-${System.nanoTime()}", kind = kind, staged = staged)
        state.update { it.copy(drafts = it.drafts + draft) }
        return true
    }

    fun removeDraft(id: String) {
        state.update { it.copy(drafts = it.drafts.filterNot { d -> d.id == id }) }
    }

    /**
     * A36①：从 followup 队列里撤回第 [index] 条，文字回到输入框（可改可删可再发）。
     * 输入框已有内容时按行拼接，不覆盖用户刚敲的东西。越界索引静默忽略
     * （徽标和队列之间的帧间竞态不该让点击崩）。
     */
    fun withdrawQueued(index: Int) {
        state.update { s ->
            val entry = s.queued.getOrNull(index) ?: return@update s
            s.copy(
                queued = s.queued.filterIndexed { i, _ -> i != index },
                input = if (s.input.isBlank()) entry.text else s.input + "\n" + entry.text,
            )
        }
    }

    /**
     * 放进待发送位置（P2-13）。单值而不是列表：一条消息只带一个坐标，
     * 再点一次「位置」就是换掉上一个（微信同款行为），不堆积。
     */
    fun setLocationDraft(location: com.openapi.feature.chat.domain.model.GeoLocation) {
        state.update { it.copy(locationDraft = location) }
    }

    fun removeLocationDraft() {
        state.update { it.copy(locationDraft = null) }
    }
}

/**
 * 一次反馈切换的结果：调用方拿 [next] 去 PUT，失败用 [previous]（点击前的生效值）回滚。
 */
internal data class FeedbackChange(val messageId: String, val previous: String?, val next: String?)

/**
 * 点赞、点踩：三态互斥（无 / like / dislike），切换即覆盖，再点已选中的那个是取消。
 *
 * W2 起这份状态是**服务端反馈（`ca_chat_message.feedback`）的乐观覆盖层**：
 * 生效值 = 覆盖层有条目就用它，没有就退回消息行自带的 `feedback`（渲染口径见 ChatItemMapper）。
 * 调用方（ChatViewModel）先 toggle 再写服务端——`PUT /v1/sessions/{sid}/messages/{mid}/feedback`，
 * 契约一手核对自 agent-docs main 的 `chat.py::put_feedback`（body 必带 feedback 键，
 * 值 like|dislike|null；404=不可评价；幂等），失败 [rollback]。
 * 历史刷新不需要重建这份镜像：覆盖层只压「在途」那几百毫秒，写成功后两边同值。
 *
 * 旧版「点赞进本地收藏 FavoriteUtil(CHAT_OK)」已退役——点赞不是收藏，是两个独立意图
 * （遗留的 CHAT_OK 行没有任何界面读取：FavoriteScreen 的类型映射不认它）。
 */
internal class FeedbackActions(private val state: MutableStateFlow<ChatUiState>) {

    /** 点赞切换：已赞→取消（null），其他→赞（覆盖踩）。 */
    fun toggleLike(messageId: String): FeedbackChange =
        toggle(messageId, if (effective(messageId) == Feedback.Like) null else Feedback.Like)

    /** 点踩切换：已踩→取消（null），其他→踩（覆盖赞）。 */
    fun toggleDislike(messageId: String): FeedbackChange =
        toggle(messageId, if (effective(messageId) == Feedback.Dislike) null else Feedback.Dislike)

    /** 写失败回滚：把生效值恢复成点击前的那个，撤掉与消息行相同的覆盖（不留可漂移的副本）。 */
    fun rollback(change: FeedbackChange) {
        applyOverride(change.messageId, rowValue(change.messageId), change.previous)
    }

    private fun effective(messageId: String): String? {
        val s = state.value
        return if (messageId in s.feedback) s.feedback[messageId]
        else s.messages.firstOrNull { it.id == messageId }?.feedback
    }

    private fun rowValue(messageId: String): String? =
        state.value.messages.firstOrNull { it.id == messageId }?.feedback

    private fun toggle(messageId: String, next: String?): FeedbackChange {
        val previous = effective(messageId)
        applyOverride(messageId, rowValue(messageId), next)
        return FeedbackChange(messageId, previous, next)
    }

    /**
     * 覆盖层的唯一写入规则：**目标生效值与消息行的服务端值相同就删条目，不同就写条目**
     * （值可以是 null——那是「用户刚点了取消、服务端那行还挂着旧评价」的墓碑）。
     *
     * 为什么必须能删：留着与行值相同的副本，等于让界面依赖一份会漂的镜像（刷历史后行值变了、
     * 副本没变，选中态就说不清是谁的）。为什么必须留 null 墓碑：缺条目 = 跟随行值，
     * 那样「取消一条服务端已有的赞」会把刚取消的赞再画回来。
     */
    private fun applyOverride(messageId: String, row: String?, desired: String?) {
        state.update {
            val next = HashMap(it.feedback)
            if (desired == row) next.remove(messageId) else next[messageId] = desired
            it.copy(feedback = next)
        }
    }
}
