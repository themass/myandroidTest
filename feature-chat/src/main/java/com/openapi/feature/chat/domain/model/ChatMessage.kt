package com.openapi.feature.chat.domain.model

/** 消息方向。 */
enum class ChatRole {
    USER,
    ASSISTANT,
}

/** 消息内容类型，对应历史数据里的 [com.openapi.core.model.MessageType]。 */
enum class MessageKind {
    TEXT,
    VOICE,
    IMAGE,
    FILE,
    /** 视频：走附件通道（服务端 scene `chat-video`），端上只认 MP4、25 MiB 以内。 */
    VIDEO,

    /** 位置：不是附件，是消息上的顶层字段；只有粗定位，无地图 SDK、无逆地理编码。 */
    LOCATION,
}

/** 语音附件：本地文件或远端 URL。TTS 产物以 `file://` 形式给出。 */
data class VoiceAttachment(
    val uri: String,
    val durationSeconds: Int,
)

/**
 * 图片附件：已压缩并落在应用私有目录下的本地文件路径。
 *
 * 历史消息里的图片有两种来源：本机文件（发出前压缩的那份），或服务端签名 URL
 * （本机文件已被清理、或换设备登录——历史接口只带 `upload_id`，客户端拿它换 URL）。
 * [uploadId] 只有「这条消息确实上传过」才有。重发时的用法有边界：服务端只接受
 * 10 分钟内签发、且没被别的消息绑定过的直传 id（ADR-011），所以本机文件还在就重新上传，
 * 只有文件已丢、无字节可传时才拿它碰运气复用一次。
 */
data class ImageAttachment(
    val path: String,
    val source: ImageSource = ImageSource.FILE,
    val uploadId: String? = null,
)

enum class ImageSource { FILE, REMOTE }

/** 用户消息的投递状态。 */
enum class DeliveryStatus { SENT, SENDING, FAILED }

/** 文件附件：应用私有目录下的本地路径，连同原始文件名与大小。 */
data class FileAttachment(
    val path: String,
    val name: String,
    val sizeBytes: Long,
)

/**
 * 视频附件：发送侧是应用私有目录下的本地 MP4（[path]），历史侧多半只有服务端对象（[uploadId]）。
 *
 * 与 [ImageAttachment] 同构：本机文件在就直接显示/重传，文件没了才拿 uploadId 换签名 URL。
 * 视频只有直传、没有中转降级（中转通道会把字节强转成 JPEG，视频必坏），
 * 所以 [uploadId] 缺失时这一条只能重发本地文件，没有兜底。
 * [durationSeconds] 是发送时从本地文件读出的时长（秒），只用于显示；
 * [thumbnailPath] 是发送侧的本地首帧缩略图路径，历史侧没有（服务端不产缩略图），为 null。
 */
data class VideoAttachment(
    val path: String,
    val name: String,
    val sizeBytes: Long = 0L,
    val durationSeconds: Int = 0,
    val uploadId: String? = null,
    val thumbnailPath: String? = null,
)

/**
 * 位置消息的坐标（WGS-84）。只有经纬度和可选精度——没有地图 SDK、没有逆地理编码，
 * 界面只渲染坐标本身，「在地图打开」交给系统 `geo:` intent。
 * [accuracyMeters] 来自粗定位结果（只有 ACCESS_COARSE_LOCATION 一条路），发送时没有就不带。
 */
data class GeoLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int? = null,
)

/**
 * 已经上传到对象存储、要随本条消息一起发出的附件引用。
 *
 * 只带 `upload_id`，不重复传正文——图片在发送前已经由 [uploadImage] 传完。
 * 一条用户消息的文字和它的所有附件在**同一个回合**里交给模型，
 * 模型因此只回一次话；分成两个回合会让同一句话得到两条回复。
 * [durationSeconds] 只有视频附件用（服务端契约里的 `duration_s`，可选、0..86400）；
 * 图片/文件不带。
 */
data class OutgoingAttachment(
    val uploadId: String,
    val kind: MessageKind = MessageKind.IMAGE,
    val name: String = "",
    val durationSeconds: Int? = null,
)

/**
 * 对话中的一条消息。纯 Kotlin，不依赖 Android 与任何 UI 框架。
 *
 * [id] 是服务端给的消息 id（对应老数据 ChatLog.chatId）；本地占位消息在拿到回复前
 * 使用临时 id，回复到达后整体替换。[pending] 表示「等待大模型返回」的占位气泡。
 */
data class ChatMessage(
    val id: String,
    /**
     * 列表里这条气泡的稳定标识。创建时确定，之后不再变化。
     * [id] 会在回复完成时从本地临时 id 换成服务端 id，如果列表用 [id] 当 key，
     * 完成的一瞬间整条气泡会被当成另一条消息删除再重建（表现为跳变、闪烁、流式效果丢失）。
     */
    val key: String = id,
    val role: ChatRole,
    val text: String,
    val createdAtMillis: Long,
    val kind: MessageKind = MessageKind.TEXT,
    val voice: VoiceAttachment? = null,
    /** 一条消息可以带多张图片（多选或「图片 + 文字」组合）。 */
    val images: List<ImageAttachment> = emptyList(),
    /** 一条消息可以带多个文件。 */
    val files: List<FileAttachment> = emptyList(),
    /** 一条消息可以带多个视频（服务端走附件通道，与图片同一份 upload_id 语义）。 */
    val videos: List<VideoAttachment> = emptyList(),
    /** 位置消息的坐标；kind 为 [MessageKind.LOCATION] 时非空。不是附件，是消息自带字段。 */
    val location: GeoLocation? = null,
    val pending: Boolean = false,
    val delivery: DeliveryStatus = DeliveryStatus.SENT,
    /**
     * 发送这条消息时客户端自带的本地 id（服务端原样存下、历史原样带回）。
     * 历史刷新用它把服务端行和本地富内容行（语音/图片）对成同一条；只存在于运行时，不落库。
     */
    val clientMessageId: String? = null,
    /**
     * 服务端把这条回复标记为**被中断**（历史 JSON 的 `interrupted`）。
     *
     * 与端上的 [pending] 不是一回事：pending 是「本机正在等这一轮」，
     * interrupted 是「这一轮在服务端被打断过、内容是不完整的」（可能是别的设备、
     * 也可能是一次网络中断后服务端自己收的尾）。以前这个布尔在 VO 里解析了、
     * 映射时被丢掉，于是历史里一条半截回复和一条完整回复在端上完全无法区分。
     */
    val interrupted: Boolean = false,
    /**
     * A43-#10（QUEUE 模式）：这条用户消息来自本地排队队列的**排空续发**——
     * 气泡是在回合结束后才冒出来的，不带标记用户会以为它丢了（或自己没按过发送）。
     * 只存在于运行时：历史里的消息没有「刚排空」这回事。渲染见 chatkit `queuedSend`。
     */
    val fromQueue: Boolean = false,
    /**
     * 「喜欢/不喜欢」（W2 反馈持久化）。取值只有 [Feedback.Like] / [Feedback.Dislike]，null = 无反馈。
     *
     * 权威是服务端 `ca_chat_message.feedback` 一列（切换覆盖、null 取消；契约一手核对自
     * agent-docs main 的 `chat.py::put_feedback`）；历史 JSON **只在有值时带**这个键，
     * 端上缺键按无反馈解析。只存在于运行时：本地 Room 缓存行不存它
     * （服务端每次拉历史带回，缓存里再存一份反而会漂）。
     */
    val feedback: String? = null,
    /** 服务端确认的回合标识；未知时为 null。 */
    val turnId: String? = null,
)

/**
 * 反馈取值的单一来源（服务端 `Literal["like","dislike"] | None` 的端侧镜像）。
 * 字面量只在这里出现一次：解析、乐观更新、映射三处共用，改协议只改这一处。
 */
object Feedback {
    const val Like = "like"
    const val Dislike = "dislike"

    /** 服务端/脏值归一：认不出的值一律按无反馈，绝不让界面画出一个协议外的选中态。 */
    fun normalize(raw: String?): String? = when (raw) {
        Like -> Like
        Dislike -> Dislike
        else -> null
    }
}

/**
 * 可选人设（服务端 setting_character 表，`/user/setting/character.json`）。
 *
 * [id] 就是新对话契约里的 characterId；[preview] 是人设正文的前几十字，用于选择界面展示，
 * 不是完整 prompt——完整内容只有服务端需要，端上选完只传 id。
 */
data class ChatCharacterOption(
    val id: Int,
    val title: String,
    val avatarUrl: String?,
    /** 人设正文的前几十字，仅用于选择列表展示。 */
    val preview: String,
    /** 是不是当前用户自己上传的角色；官方角色为 false。决定要不要显示编辑/删除入口。 */
    val mine: Boolean = false,
    /**
     * 完整人设正文。
     *
     * 编辑角色时必须用这个而不是 [preview]——preview 是截断过的，拿它回填编辑框
     * 再把用户点保存，会把人设静默截短到几十个字。
     */
    val content: String = "",
)

/** 附件上传后的一次性回复（非流式接口返回整段文字）。 */
data class ChatReply(
    val id: String,
    val text: String,
)

/**
 * 一页历史消息（按时间正序）。[hasMore] 为 true 表示还有更早的消息，
 * 用 [messages] 里最早一条的服务端 id 作为 beforeId 继续拉。
 */
data class HistoryPage(
    val messages: List<ChatMessage>,
    val hasMore: Boolean,
)
