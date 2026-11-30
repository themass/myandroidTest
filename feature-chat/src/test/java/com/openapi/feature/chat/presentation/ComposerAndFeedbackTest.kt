package com.openapi.feature.chat.presentation

import com.openapi.feature.chat.domain.model.ChatMessage
import com.openapi.feature.chat.domain.model.ChatRole
import com.openapi.feature.chat.domain.model.DeliveryStatus
import com.openapi.feature.chat.domain.model.Feedback
import com.openapi.feature.chat.domain.model.FileAttachment
import com.openapi.feature.chat.domain.model.MessageKind
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerAndFeedbackTest {

    private fun msg(id: String, role: ChatRole, text: String, files: List<FileAttachment> = emptyList()) =
        ChatMessage(id = id, role = role, text = text, createdAtMillis = 1L, files = files, delivery = DeliveryStatus.SENT)

    @Test
    fun inputChangeIsKept() {
        val state = MutableStateFlow(ChatUiState())
        ComposerActions(state).setInput("你好")
        assertEquals("你好", state.value.input)
    }

    @Test
    fun editStartsOnlyForPlainUserText() {
        val state = MutableStateFlow(
            ChatUiState(
                messages = listOf(
                    msg("u1", ChatRole.USER, "原文"),
                    msg("a1", ChatRole.ASSISTANT, "回复"),
                    msg("u2", ChatRole.USER, "带文件", files = listOf(FileAttachment(path = "/tmp/a.txt", name = "a.txt", sizeBytes = 1L))),
                ),
            ),
        )
        val composer = ComposerActions(state)
        composer.startEdit("a1") // 助手消息不能编辑
        assertNull(state.value.editingMessageId)
        composer.startEdit("u2") // 带文件的不能编辑
        assertNull(state.value.editingMessageId)
        composer.startEdit("u1")
        assertEquals("u1", state.value.editingMessageId)
        assertEquals("原文", state.value.input)
        composer.cancelEdit()
        assertNull(state.value.editingMessageId)
        assertEquals("", state.value.input)
    }

    @Test
    fun dismissErrorClearsIt() {
        val state = MutableStateFlow(ChatUiState(error = "出错了"))
        ComposerActions(state).dismissError()
        assertNull(state.value.error)
    }

    @Test
    fun draftsCanBeAddedAndRemoved() {
        val state = MutableStateFlow(ChatUiState())
        val composer = ComposerActions(state)
        composer.addDraft(MessageKind.IMAGE, StagedAttachment(file = java.io.File("/tmp/a.jpg"), displayName = "a.jpg", sizeBytes = 1L))
        composer.addDraft(MessageKind.IMAGE, StagedAttachment(file = java.io.File("/tmp/b.jpg"), displayName = "b.jpg", sizeBytes = 1L))
        assertEquals(2, state.value.drafts.size)
        val firstId = state.value.drafts.first().id
        composer.removeDraft(firstId)
        assertEquals(1, state.value.drafts.size)
        assertFalse(state.value.drafts.any { it.id == firstId })
    }

    /**
     * 终评 I-1：图片草稿的数量闸。
     *
     * 钉三件事：
     * 1. 到产品上限（[com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK]，4）为止都能进
     *    （上限本身没被抄成一个别的数字；它是产品上限，不是服务端那条 9——4 ≤ 9，
     *    客户端永远够不到服务端的 422）；
     * 2. 超限的那一张**进不去**，而且 `addDraft` 把「因为到顶所以没进」这个事实**回出来**——
     *    回不出来的话调用方就没法报错，用户只会看到图被吞了；
     * 3. 闸只管 **attachments**（图片+视频，wire 上同一条 list）：文件与位置不受牵连——
     *    文件走 legacy 逐条接口，位置是独立字段（把额度算在文件上是另一种错）。
     *
     * 为什么必须在**这里**拦而不是只靠选择器的 `maxItems`：那是建议值，厂商 ROM 的
     * 选择器会不认；只靠它的话，超出的图要先把上传流量花完，再被服务端的 422 打回来。
     */
    @Test
    fun imageDraftsStopAtTheCapAndSaySo() {
        val cap = com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK
        val state = MutableStateFlow(ChatUiState())
        val composer = ComposerActions(state)
        fun add(i: Int, kind: MessageKind = MessageKind.IMAGE) =
            composer.addDraft(kind, StagedAttachment(file = java.io.File("/tmp/$i"), displayName = "$i", sizeBytes = 1L))

        for (i in 1..cap) {
            assertTrue("第 $i 张应该能进", add(i))
        }
        assertEquals(cap, state.value.drafts.size)

        assertFalse("超限的第 ${cap + 1} 张必须被拦下", add(cap + 1))
        assertEquals("拦下就是没进", cap, state.value.drafts.size)

        // 删掉一张之后又能进：闸数的是**当前**张数，不是一次会话的累计
        composer.removeDraft(state.value.drafts.first().id)
        assertTrue("腾出位置后要能再进", add(cap + 2))
    }

    /**
     * 闸数的是 **IMAGE + VIDEO 合计**，不是图片一种（cleanup P0）。
     *
     * 原来这条钉的是「图片满格时视频照样能进」——那是钉住了 bug 的语义：wire 上图与视频
     * 是**同一条** `SendBody.attachments`（`AttachmentSender` 把 prepared + preparedVideos
     * 拼成一个 list 交出去）。真语义是：图片+视频共用同一个额度——**产品上限 4**
     * （[com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK]，不是服务端那条 9：4 ≤ 9
     * 客户端永远够不到 422）。**文件**仍然不受这条闸牵连：
     * 它走的是 legacy 的逐条 multipart 接口，压根不进 attachments。
     */
    @Test
    fun theAttachmentCapCountsImagesAndVideosTogether() {
        val cap = com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK
        val state = MutableStateFlow(
            ChatUiState(
                drafts = (1..cap).map {
                    DraftAttachment(
                        id = "d$it",
                        kind = MessageKind.IMAGE,
                        staged = StagedAttachment(file = java.io.File("/tmp/i$it.jpg"), displayName = "i$it.jpg", sizeBytes = 1L),
                    )
                },
            ),
        )
        val composer = ComposerActions(state)
        assertTrue("图片满格时文件照样能进（文件走 legacy 逐条接口，不占 attachments 额度）", composer.addDraft(MessageKind.FILE, StagedAttachment(file = java.io.File("/tmp/a.txt"), displayName = "a.txt", sizeBytes = 1L)))
        assertFalse(
            "满额的图片已把 attachments 额度用满，下一个附件（视频）必须当场拦下",
            composer.addDraft(MessageKind.VIDEO, StagedAttachment(file = java.io.File("/tmp/a.mp4"), displayName = "a.mp4", sizeBytes = 1L)),
        )
        assertEquals("拦下就是没进： tray 里只有那 $cap 图 + 1 文件", cap + 1, state.value.drafts.size)
        assertFalse(
            "视频进不去，也就不会被拼进 SendBody.attachments（wire 上永远凑不出超限的那一个）",
            state.value.drafts.any { it.kind == MessageKind.VIDEO },
        )
    }

    /** 额度是合计的，与**谁先来**无关：视频先占一格，限额里最后一张图就是产品上限减一。 */
    @Test
    fun theSharedCapDoesNotCareWhichKindCameFirst() {
        val cap = com.openapi.common.media.MAX_IMAGES_PER_MESSAGE_PICK
        val state = MutableStateFlow(ChatUiState())
        val composer = ComposerActions(state)
        fun add(i: Int, kind: MessageKind) =
            composer.addDraft(kind, StagedAttachment(file = java.io.File("/tmp/$i"), displayName = "$i", sizeBytes = 1L))

        assertTrue("视频先占一格", add(1, MessageKind.VIDEO))
        for (i in 2..cap) {
            assertTrue("合计第 $i 个附件应该能进", add(i, MessageKind.IMAGE))
        }
        assertEquals(cap, state.value.drafts.size)
        assertFalse("合计到顶后，图和视频一样进不去", add(cap + 1, MessageKind.IMAGE))
        assertFalse("合计到顶后，图和视频一样进不去", add(cap + 2, MessageKind.VIDEO))
        assertEquals(cap, state.value.drafts.size)
    }

    /** A36①：徽标撤回排队文字——回到输入框；输入框有内容时按行拼接不覆盖。 */
    @Test
    fun withdrawQueuedReturnsTextToInput() {
        val state = MutableStateFlow(ChatUiState(queued = listOf(QueuedText("q-0", "第一条"), QueuedText("q-1", "第二条"))))
        ComposerActions(state).withdrawQueued(0)
        assertEquals(listOf("第二条"), state.value.queued.map { it.text })
        assertEquals("第一条", state.value.input)
    }

    @Test
    fun withdrawQueuedAppendsWhenInputNotEmpty() {
        val state = MutableStateFlow(
            ChatUiState(input = "刚敲的", queued = listOf(QueuedText("q-0", "排队甲"), QueuedText("q-1", "排队乙"))),
        )
        ComposerActions(state).withdrawQueued(1)
        assertEquals(listOf("排队甲"), state.value.queued.map { it.text })
        assertEquals("刚敲的\n排队乙", state.value.input)
    }

    @Test
    fun withdrawQueuedIgnoresOutOfRangeIndex() {
        val state = MutableStateFlow(ChatUiState(input = "保持", queued = listOf(QueuedText("q-0", "只有这一条"))))
        ComposerActions(state).withdrawQueued(7)
        assertEquals(listOf("只有这一条"), state.value.queued.map { it.text })
        assertEquals("保持", state.value.input)
    }

    // ---- W2：三态反馈（无/like/dislike）+ 乐观覆盖层 + 失败回滚 ----
    //
    // 生效值口径只有一条：覆盖层有条目（含值为 null 的「刚点了取消」墓碑）就用它，
    // 没有就退回消息行自带的服务端值。下面的钉子钉的就是这三态与墓碑，
    // 换掉旧的 likedIds/dislikedIds 两个集合（那两个集合表达不了取消）。

    private fun feedbackState(vararg rows: ChatMessage) =
        MutableStateFlow(ChatUiState(messages = rows.toList()))

    @Test
    fun likeThenDislikeOverridesAndLikeCancelsDislike() {
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答"))
        val actions = FeedbackActions(state)

        assertEquals(Feedback.Like, actions.toggleLike("a1").next)
        assertEquals(Feedback.Dislike, actions.toggleDislike("a1").next)
        assertEquals("切换即覆盖：赞被踩盖掉", Feedback.Dislike, state.value.feedback["a1"])
    }

    @Test
    fun tappingTheSelectedOneAgainCancelsIt() {
        // 服务端这行本来没有评价（feedback=null）。本机点赞再取消：最终生效值与行值相同，
        // 覆盖层**不需要条目**——渲染退回行值就是「无反馈」。
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答"))
        val actions = FeedbackActions(state)
        actions.toggleLike("a1")
        val cancel = actions.toggleLike("a1")
        assertNull("再点已赞 = 取消", cancel.next)
        assertEquals(Feedback.Like, cancel.previous)
        assertTrue("行值本来就没有，取消后也不必留副本", !state.value.feedback.containsKey("a1"))
    }

    @Test
    fun cancellingAFeedbackTheServerAlreadyStoresLeavesANullTombstone() {
        // 这才是墓碑存在的理由：服务端那行挂着 like，用户点了取消。
        // 若覆盖层没有条目，渲染会退回行值 → 刚取消的赞被再画回来（用户视角是「点不动」）。
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答").copy(feedback = Feedback.Like))
        FeedbackActions(state).toggleLike("a1")
        assertTrue("取消要留墓碑条目", state.value.feedback.containsKey("a1"))
        assertTrue("墓碑的值是 null", state.value.feedback["a1"] == null)
    }

    @Test
    fun rollbackAfterWriteFailureRestoresTheServerRowValue() {
        // 服务端这条已经是 like（消息行自带），用户点了取消 → PUT 失败 → 回滚。
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答").copy(feedback = Feedback.Like))
        val actions = FeedbackActions(state)
        val change = actions.toggleLike("a1")
        assertNull("乐观取消", state.value.feedback["a1"])
        actions.rollback(change)
        // 回滚到行值本身 → 覆盖层条目撤掉，界面落回服务端真相（不留可漂移的副本）。
        assertTrue("回滚后不留条目", !state.value.feedback.containsKey("a1"))
    }

    @Test
    fun aToggleMatchingTheServerRowValueLeavesNoOverrideEntry() {
        // 服务端是 like，用户切到踩再切回赞：最终值与行值相同，这时不该留覆盖层条目。
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答").copy(feedback = Feedback.Like))
        val actions = FeedbackActions(state)
        actions.toggleDislike("a1")
        actions.toggleLike("a1")
        assertTrue("与行值相同的最终态不留副本", !state.value.feedback.containsKey("a1"))
    }

    @Test
    fun previousIsTheEffectiveValueNotTheOverrideEntry() {
        // 生效值来自消息行（覆盖层空），previous 必须是 like——回滚要用它，
        // 拿「覆盖层里有没有条目」当 previous 会把回滚做成 no-op。
        val state = feedbackState(msg("a1", ChatRole.ASSISTANT, "回答").copy(feedback = Feedback.Dislike))
        val change = FeedbackActions(state).toggleDislike("a1")
        assertEquals(Feedback.Dislike, change.previous)
        assertNull(change.next)
    }

    @Test
    fun userRowsAreNotFeedbackTargetsButToggleStillReports() {
        // 服务端对助手消息外的行给 404（契约里 set_feedback 的 WHERE 带 role）。
        // 端侧不拦（少一处与服务端不一致的判定），写失败自动回滚——钉子钉的是回滚后没残留。
        val state = feedbackState(msg("u1", ChatRole.USER, "我问的"))
        val actions = FeedbackActions(state)
        val change = actions.toggleLike("u1")
        assertEquals(Feedback.Like, change.next)
        actions.rollback(change)
        assertTrue("回滚后没有残留条目", state.value.feedback.isEmpty())
    }
}
