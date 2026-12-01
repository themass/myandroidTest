package com.openapi.feature.chat.presentation

import com.openapi.feature.chat.domain.model.ChatCharacterOption
import com.openapi.feature.chat.domain.model.ChatMessage
import com.openapi.feature.chat.domain.model.ChatSession
import com.openapi.feature.chat.roles.domain.SelectedRole

/** 对话界面状态。 */
data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    /** 正在编辑的用户消息 id；发送时替换它并删掉它之后的所有消息。 */
    val editingMessageId: String? = null,
    val sending: Boolean = false,
    /** 助手回复正在流式输出（可以点停止）。 */
    val streaming: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    /**
     * 历史加载失败的原因。和 [error] 分开：这条守着「消息区为空」时的显示，
     * 不会被一次成功的发送清掉，也不能退化成空会话。
     */
    val loadError: String? = null,
    val sessionId: Long = 0L,
    val characters: List<ChatCharacterOption> = emptyList(),
    val selectedCharacterId: Int? = null,
    /** 角色目录里选中的角色；和 [selectedCharacterId] 互斥，同一时间只有一个生效。 */
    val selectedRole: SelectedRole? = null,
    val rolePickerVisible: Boolean = false,
    val recording: Boolean = false,
    /** 录音中实时识别出的文字（仅语音样式 B 使用）。 */
    val partialText: String = "",
    /** 语音已录完、正在等 ASR 结果。 */
    val transcribing: Boolean = false,
    /** 微信式「转文字」松手后的编辑态：语音文件和识别文字，等用户选择发送原语音 / 发送文字 / 取消。 */
    val voiceDraft: VoiceDraft? = null,
    /** 正在播放朗读的那条助手消息 id。 */
    val speakingMessageId: String? = null,
    /**
     * 「喜欢/不喜欢」的**乐观覆盖层**：只装「点击已生效、PUT 还在飞」的那几百毫秒。
     *
     * 权威是消息行自带的 [com.openapi.feature.chat.domain.model.ChatMessage.feedback]
     * （服务端 `ca_chat_message.feedback` 列的本机镜像，历史只在有值时带这个键）。渲染口径只有一条
     * （见 [ui.ChatItemMapper]）：**有覆盖层条目就用它，没有就退回消息行自己的值**。
     * 条目值可为 null——那是「用户刚点了取消」的墓碑；缺条目才是「跟随服务端」，
     * 两者必须分开：取消后若直接退回旧行值，会把刚取消掉的赞又画回来。
     * PUT 失败时 [FeedbackActions.rollback] 撤掉条目，界面自动落回服务端真相。
     *
     * 取代旧的 likedIds/dislikedIds 两个集合：两个集合表达不了「取消」这第三态，
     * 切会话/刷历史时还各自漂移。
     */
    val feedback: Map<String, String?> = emptyMap(),
    /** 待发送的附件草稿（图片或文件），显示在输入栏上方，发送时和文字一起发出。 */
    val drafts: List<DraftAttachment> = emptyList(),
    /**
     * 待发送的位置（P2-13）。刻意不塞进 [drafts]：草稿是「一个文件」的形状
     * （StagedAttachment 里有 File），位置没有字节可暂存，硬造一个假文件只会让
     * 上传、恢复草稿那几条路径到处特判。输入栏把它画成一个独立 chip。
     */
    val locationDraft: com.openapi.feature.chat.domain.model.GeoLocation? = null,
    /** 会话列表，默认会话在前。 */
    val sessions: List<ChatSession> = emptyList(),
    val sessionsVisible: Boolean = false,
    /** 服务端还有更早的历史可以加载。 */
    val hasMoreHistory: Boolean = false,
    /** 正在加载更早的一页历史。 */
    val loadingOlder: Boolean = false,
    /**
     * 生成中按发送排队的纯文字（FIFO，按 Enter 顺序）。语义照搬
     * `app/.../agent/AgentChatState.kt` 的 `QueuedInput`：回合自然结束后由
     * [ReplyStreamer] 取队首续发；用户点停止时保留，等用户继续操作。
     * 只有纯文字走这里——附件/编辑/位置在生成中仍被现有的闸挡住。
     *
     * A40：每条带一个本机等 id。「插话」要把这条立刻提交给服务端，并让本机
     * 新插入的用户气泡用它当 clientMessageId（服务端按它去重、Done 里带回正式
     * id 后气泡直接换 id）——按 index 定位会在异步回来时错位（队列可能已经变了），
     * 所以定位必须靠 id。
     */
    val queued: List<QueuedText> = emptyList(),
    /**
     * 「生成中发消息」的模式。默认 [SendMode.Queue]：纯文字先进入本地 FIFO，
     * 自然结束后续发。[SendMode.Immediate] 可由用户显式选择，由服务端裁决。A36/A40 的
     * 本地 FIFO + 徽标。值由 ChatRoute 从 prefs 载入并推进；判定一律走 [ChatTurnGate]。
     *
     * 放在状态里而不是让各 Action 自己读 prefs：模式必须在纯 JVM 单测里可钉，
     * 而且要能保证「同一击发送」里各处读到的是同一个值。
     */
    val sendMode: SendMode = SendMode.Queue,
) {
    /**
     * 文字/附件有内容就能按：生成中不再禁发送键——纯文字走 [queued] 排队，
     * 附件与位置由各自路径上的 `sending` 闸挡住（不会在生成中直接发）。
     */
    val canSend: Boolean get() = input.isNotBlank() || drafts.isNotEmpty() || locationDraft != null

    val selectedCharacter: ChatCharacterOption?
        get() = characters.firstOrNull { it.id == selectedCharacterId }
}

/**
 * followup 队列里的一条文字。id 是本机生成的稳定标识（A40：插话/打断要按它定位，
 * index 在异步操作回来时可能已经错位）。
 */
data class QueuedText(val id: String, val text: String)

/** 输入栏里待发送的一个附件。 */
data class DraftAttachment(
    val id: String,
    val kind: com.openapi.feature.chat.domain.model.MessageKind,
    val staged: StagedAttachment,
)


/** 转文字编辑态里的一段语音：文件仍在本地，文字是识别结果（可编辑）。 */
data class VoiceDraft(val filePath: String, val durationSeconds: Int, val text: String)
