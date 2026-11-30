package com.openapi.feature.chat.data.remote

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W2 反馈持久化契约钉桩——**字段形状以 agent-docs main 的服务端代码为唯一事实源**
 * （`myproject/companion-agent/server/src/companion/api/http/routers/chat.py` 的
 * `put_feedback` + `_message_json`，2026-11-30 一手核对），不是端侧自造：
 *
 * - 请求体必带 `feedback` 键，值 `"like"` / `"dislike"` / 显式 `null`（取消）；
 *   org.json 的 `put(key, null)` 会**把键删掉**——取消会变成缺键 422，必须显式 `JSONObject.NULL`；
 * - 响应与历史行同形：`feedback` **只在有值时带**（服务端 `_message_json` 第 85-88 行原话
 *   「没有反馈的消息不占字节，客户端按缺省=无反馈渲染」），缺键 / 显式 null / 值不认识
 *   一律归一成 null，不能把脏值画成选中态。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AgentFeedbackContractTest {

    // ---- 请求体：PUT /sessions/{sid}/messages/{mid}/feedback ----

    @Test
    fun likeAndDislikeBodiesCarryTheFeedbackKey() {
        for (value in listOf("like", "dislike")) {
            val body = buildFeedbackBody(value)
            assertTrue("$value 必须带 feedback 键", body.has("feedback"))
            assertEquals(value, body.getString("feedback"))
        }
    }

    @Test
    fun cancelBodyCarriesTheKeyWithExplicitNullNotADroppedKey() {
        // 这是本契约最容易写错的一处：put("feedback", null) 在 org.json 里等于删键。
        val body = buildFeedbackBody(null)
        assertTrue("取消也必须带 feedback 键（缺键会被服务端 422）", body.has("feedback"))
        assertTrue("取消的值是显式 null", body.isNull("feedback"))
    }

    // ---- 历史行解析：GET /sessions/{sid}/messages ----

    @Test
    fun historyRowWithFeedbackParsesIntoTheVo() {
        val row = JSONObject("""{"id": 42, "role": "assistant", "kind": "chat", "content": "你好",""" +
            """ "created_at": "2026-11-30T08:00:00Z", "interrupted": false, "feedback": "dislike"}""")
        assertEquals("dislike", row.toAgentMessageVo().feedback)
    }

    @Test
    fun historyRowWithoutTheFeedbackKeyMeansNone() {
        // 服务端只在有值时带这个键——缺键不是坏数据，是「没有反馈」。
        val row = JSONObject("""{"id": 43, "role": "assistant", "kind": "chat", "content": "你好",""" +
            """ "created_at": "2026-11-30T08:00:00Z", "interrupted": false}""")
        assertNull(row.toAgentMessageVo().feedback)
    }

    @Test
    fun unrecognizedFeedbackValuesCollapseToNoneNotTheRawString() {
        // 契约只有 like|dislike。别的值（脏数据/未来扩展）不能让界面画出一个不认识的选中态。
        for (raw in listOf("null", "LIKE", "thumbs_up", "")) {
            val row = JSONObject("""{"id": 44, "role": "assistant", "kind": "chat", "content": "x",""" +
                """ "created_at": "2026-11-30T08:00:00Z", "interrupted": false, "feedback": "$raw"}""")
            assertNull("脏值 $raw 必须归一为 null", row.toAgentMessageVo().feedback)
        }
    }

    @Test
    fun explicitNullFeedbackInHistoryParsesAsNone() {
        val row = JSONObject("""{"id": 45, "role": "assistant", "kind": "chat", "content": "x",""" +
            """ "created_at": "2026-11-30T08:00:00Z", "interrupted": false, "feedback": null}""")
        assertNull(row.toAgentMessageVo().feedback)
    }

    // ---- VO → 领域模型：feedback 不能像当年的 interrupted 一样在映射处被丢掉 ----

    @Test
    fun domainModelCarriesTheFeedbackFromTheVo() {
        val vo = AgentMessageVo(
            id = 46, role = "assistant", content = "好", kind = "chat",
            createdAt = "2026-11-30T08:00:00Z", interrupted = false, feedback = "like",
        )
        assertEquals("like", vo.toChatMessage().feedback)
    }
}
