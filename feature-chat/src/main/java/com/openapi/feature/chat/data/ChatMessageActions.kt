package com.openapi.feature.chat.data

import android.content.Context
import com.openapi.common.net.http.BaseService
import com.openapi.feature.chat.data.remote.FeedbackContentForm
import com.openapi.core.model.NullReturnVo
import com.openapi.core.config.Constants

/**
 * 对话消息的**文字评论**，与旧版 FeedbackDialog 保持一致。
 *
 * 「点赞/点踩」以前也在这里（点赞写本地收藏 CHAT_OK、点踩写这个表单）。W2 起评价本身改走
 * `/v1` 的 `PUT .../feedback`（服务端 `ca_chat_message.feedback` 一列，见 ChatRepository.setFeedback）：
 * 评价是要落库、要能在历史里回显的，收藏做不到这件事。这条对象里的
 * [toggleLike] 已删除——遗留的 CHAT_OK 收藏行没有任何界面读取
 * （FavoriteScreen 的类型映射只认 TEXT/SOUND/IMG/VIDEO），所以删掉写入不会留下看得见的鬼条目。
 */
object ChatMessageActions {

    private const val TAG = "chat_message_action"

    /**
     * 文字评论：提交到服务端 CHAT_FEEDBACK_URL，字段与旧版相同（content 为反馈文字，id 为消息 id）。
     *
     * 为什么评论不走 `/v1`：那份契约的 feedback 只有 `like|dislike|null`，**没有评论字段**，
     * 端侧不能自己臆造一个。要落 v1 得先扩服务端，属另一条任务线。
     */
    fun sendFeedback(context: Context, messageId: String, feedback: String) {
        val form = FeedbackContentForm()
        form.setId(messageId)
        form.setContent(feedback)
        form.setTag("[]")
        val service = BaseService()
        service.setup(context)
        service.postData(
            Constants.getUrl(Constants.CHAT_FEEDBACK_URL),
            form,
            null,
            null,
            TAG,
            NullReturnVo::class.java,
        )
    }
}
