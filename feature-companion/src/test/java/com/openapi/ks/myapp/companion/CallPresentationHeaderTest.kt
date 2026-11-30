package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.StageChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通话页状态文案及形象版本的纯决策。 */
class CallPresentationHeaderTest {

    @Test
    fun `known states produce one concise Chinese label`() {
        val labels = mapOf("idle" to "待机", "listening" to "倾听中", "thinking" to "思考中",
            "speaking" to "说话中", "interrupted" to "已打断")
        labels.forEach { (state, label) -> assertEquals(label, callPresentationLabel(state)) }
        assertEquals("思考中", callPresentationLabel(" THINKING "))
    }

    @Test
    fun `unknown state produces no empty status card`() {
        for (state in listOf(null, "", "  ", "dancing")) assertNull(callPresentationLabel(state))
    }

    @Test
    fun `mute remains visible ahead of long voice metadata`() {
        assertEquals("已静音 · 声音 · 很长的声音名称", heroHeaderMeta("很长的声音名称", true))
        assertEquals("已静音", heroHeaderMeta(null, true))
        assertNull(heroHeaderMeta(null, false))
    }

    // ---- 底排版本 pill ----

    private fun her(id: String, renderer: String, status: String = "published", roleId: String? = null) =
        HerSummary(id = id, name = "", tagline = "", renderer = renderer, status = status, roleId = roleId)

    @Test
    fun `unset pill shows the server default her id`() {
        val hers = listOf(
            her("her-pack-11", "simple", roleId = "linche"),
            her("her-pack-12", "simple", roleId = "sudai"),
        )
        assertEquals("her-pack-11", callHerVersionPill(StageChoice.Unset, "linche", hers))
    }

    @Test
    fun `explicit engine choice pills the server card that can deliver it`() {
        val hers = listOf(
            her("her-pack-11", "simple", roleId = "linche"),
            her("her-pack-14", "live2d", roleId = "linche"),
        )
        assertEquals("her-pack-14", callHerVersionPill(StageChoice.Engine(DhEngineId.LIVE2D), "linche", hers))
    }

    @Test
    fun `no server card means no pill - the caller decides the fallback`() {
        assertNull(callHerVersionPill(StageChoice.Unset, "linche", emptyList()))
        assertNull(callHerVersionPill(StageChoice.Engine(DhEngineId.LIVE2D), "linche", emptyList()))
        // 选了「原来的形象」而没有任何 simple 卡：同样回 null。
        assertNull(callHerVersionPill(StageChoice.Original, "linche", listOf(her("her-pack-14", "live2d", roleId = "linche"))))
    }
}
