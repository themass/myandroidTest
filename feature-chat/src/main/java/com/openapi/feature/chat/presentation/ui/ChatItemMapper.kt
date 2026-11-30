package com.openapi.feature.chat.presentation.ui

import com.openapi.feature.chat.domain.model.ChatMessage
import com.openapi.feature.chat.domain.model.ChatRole
import com.openapi.feature.chat.domain.model.DeliveryStatus
import com.openapi.feature.chat.domain.model.Feedback
import com.openapi.chatkit.model.ChatItem
import com.openapi.chatkit.model.MessagePart
import com.openapi.chatkit.model.Reaction
import com.openapi.chatkit.model.SendStatus
import com.openapi.chatkit.model.Sender
import com.openapi.speech.audio.AudioPlayback

/**
 * 领域模型 → 组件库 UI 模型。组件库不认识 [ChatMessage]，所有显示相关的派生状态
 * （播放中、朗读中、赞踩、发送状态）都在这里合入。
 */
internal object ChatItemMapper {

    fun map(
        messages: List<ChatMessage>,
        playback: AudioPlayback,
        speakingId: String?,
        feedback: Map<String, String?>,
    ): List<ChatItem> = messages.map { message ->
        // 反馈的渲染口径只有一条：覆盖层有条目（含值为 null 的「刚点了取消」墓碑）就用它，
        // 没有就退回消息行自带的服务端值。两处状态各自渲染的话，取消与在途写会打架。
        val reactionValue = if (message.id in feedback) feedback[message.id] else message.feedback
        ChatItem(
            id = message.id,
            key = message.key,
            sender = if (message.role == ChatRole.USER) Sender.User else Sender.Assistant,
            parts = parts(message, playback),
            status = when (message.delivery) {
                DeliveryStatus.SENT -> SendStatus.Sent
                DeliveryStatus.SENDING -> SendStatus.Sending
                DeliveryStatus.FAILED -> SendStatus.Failed
            },
            thinking = message.pending && message.text.isEmpty(),
            streaming = message.pending && message.text.isNotEmpty(),
            reaction = when (reactionValue) {
                Feedback.Like -> Reaction.Like
                Feedback.Dislike -> Reaction.Dislike
                else -> Reaction.None
            },
            speaking = message.id == speakingId,
            // A43-#10：排空续发的用户气泡带「排队发送」标记（判定在 ReplyStreamer 排空路径）
            queuedSend = message.fromQueue,
            interrupted = message.interrupted,
        )
        // A43-2/#11 第一层兜底：没有任何内容可画的**助手**行不进列表（空 AI 气泡投诉）。
        // 三类合法的空 parts 放行：thinking / streaming 占位（pending）。用户行永远保留
        //（发送状态、重试入口都挂在用户行上，删除权不归映射层）。
        // kind=TEXT 且 text 空的历史行更早在 ChatLogMapper 已 return null；这里兜住其余 kind
        //（历史图集塌缩到 0、服务端存了无内容回复等）。
    }.filter { it.parts.isNotEmpty() || it.thinking || it.sender == Sender.User }

    private fun parts(message: ChatMessage, playback: AudioPlayback): List<MessagePart> = buildList {
        if (message.images.isNotEmpty()) add(MessagePart.Images(message.images.map { it.path }))
        message.files.forEach { add(MessagePart.File(it.path, it.name, it.sizeBytes)) }
        message.videos.forEach {
            add(
                MessagePart.Video(
                    name = it.name,
                    durationSeconds = it.durationSeconds,
                    thumbnailPath = it.thumbnailPath.orEmpty(),
                    path = it.path,
                    uploadId = it.uploadId,
                ),
            )
        }
        message.location?.let {
            add(MessagePart.Location(it.latitude, it.longitude, it.accuracyMeters))
        }
        val voice = message.voice
        if (voice != null) {
            add(
                MessagePart.Voice(
                    durationSeconds = voice.durationSeconds,
                    // 语音消息的文字就是转写，显示在同一个语音气泡里
                    transcript = message.text.takeIf { it.isNotBlank() },
                    playing = playback.playing && playback.mediaId == message.id,
                    transcribing = message.pending,
                ),
            )
        } else if (showText(message)) {
            add(MessagePart.Text(message.text))
        }
    }

    /**
     * 位置消息的配文要不要单独画一个文字气泡。
     *
     * 服务端在发送方没写文字时会**自动生成**一行 `[位置] 31.23,121.47 (±120m)` 存进 content
     * （给模型看的），历史拉回来就是消息 text。位置气泡本身已经渲染坐标，
     * 再挂一条这种机器文字就是同一件事说两遍——所以本地自己发的（有配文才存）照常显示，
     * 服务端兜底生成的那行不显示。判定规则简单可靠：坐标文本与消息文字里包含
     * 「位置」标记，且本条消息**带坐标**时跳过。
     */
    private fun showText(message: ChatMessage): Boolean {
        if (message.text.isEmpty()) return false
        if (message.location == null) return true
        // 用户写过的配文原样回存（text == caption），只有服务端兜底才会命中这个自生成格式
        return !(message.text.startsWith("[位置]") || message.text.startsWith("[location]", ignoreCase = true))
    }
}
