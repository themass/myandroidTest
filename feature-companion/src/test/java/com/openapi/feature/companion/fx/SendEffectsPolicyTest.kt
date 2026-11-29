package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「特效画面到底发不发给对方」的决策层验收（纯 JVM，无 Android）。
 *
 * 钉死的语义来自 her-pack 设计（2026-11-27）：「预览与发送视频是不同能力，发送前须另行接入并说明」，
 * 和开源特效方案（2026-11-28）§M3 的「本地预览 ≠ 发送」验收项。三态都必须带可展示的原因——
 * 静默回退是这个决策层最贵的错（与 [StageFxOptions]/[StickerAvailability] 同一口径）。
 */
class SendEffectsPolicyTest {

    // ---- 默认值 --------------------------------------------------------------

    @Test
    fun default_consent_is_not_given() {
        // 默认必须是不发送：没表达过同意就是没同意，不猜。
        assertEquals(SendConsent.NotGiven, SendEffectsConsent().current)
    }

    @Test
    fun default_input_does_not_send() {
        val decision = SendEffectsPolicy.decide(SendEffectsInput())
        assertNotEquals(SendEffectsMode.ALLOWED, decision.mode)
        assertTrue(decision.reasonText.isNotBlank())
    }

    // ---- 同意闸门 ------------------------------------------------------------

    @Test
    fun consent_not_given_stays_local_only() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.NotGiven))
        assertEquals(SendEffectsMode.LOCAL_ONLY, decision.mode)
        assertEquals(SendEffectsReason.CONSENT_NOT_GIVEN, decision.reason)
    }

    @Test
    fun consent_granted_allows_sending() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L)))
        assertEquals(SendEffectsMode.ALLOWED, decision.mode)
    }

    @Test
    fun revoke_returns_to_local_only_at_once() {
        val consent = SendEffectsConsent()
        consent.grant(1_000L)
        assertEquals(SendEffectsMode.ALLOWED, SendEffectsPolicy.decide(input(consent = consent.current)).mode)

        consent.revoke()
        val after = SendEffectsPolicy.decide(input(consent = consent.current))
        assertEquals(SendEffectsMode.LOCAL_ONLY, after.mode)
        assertEquals(SendEffectsReason.CONSENT_NOT_GIVEN, after.reason)
    }

    @Test
    fun revoke_clears_the_grant_so_regrant_needs_a_new_confirmation() {
        // 撤销不是「暂停」：时间戳一起清掉，重新发送必须再点一次同意。
        val consent = SendEffectsConsent()
        consent.grant(1_000L)
        consent.revoke()
        assertEquals(SendConsent.NotGiven, consent.current)
    }

    @Test
    fun grant_is_one_time_second_grant_keeps_the_first_stamp() {
        val consent = SendEffectsConsent()
        consent.grant(1_000L)
        consent.grant(9_000L)
        assertEquals(SendConsent.Granted(1_000L), consent.current)
    }

    @Test
    fun lab_never_bypasses_consent() {
        // Lab 打开的是技术入口，不是用户授权。这一条是隐私不变量。
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.NotGiven, labEnabled = true))
        assertEquals(SendEffectsMode.LOCAL_ONLY, decision.mode)
    }

    // ---- 能力闸门 ------------------------------------------------------------

    @Test
    fun camera_off_is_unavailable_not_local_only() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L), cameraOn = false))
        assertEquals(SendEffectsMode.UNAVAILABLE, decision.mode)
        assertEquals(SendEffectsReason.CAMERA_OFF, decision.reason)
    }

    @Test
    fun api_below_floor_is_unavailable_and_names_the_api() {
        val decision = SendEffectsPolicy.decide(
            input(consent = SendConsent.Granted(1L), apiLevel = SendEffectsPolicy.MIN_API_FOR_SEND - 1),
        )
        assertEquals(SendEffectsMode.UNAVAILABLE, decision.mode)
        assertEquals(SendEffectsReason.API_TOO_LOW, decision.reason)
        // 原因文案必须带具体 API 数字——「设备不支持」这种话用户没法自查。
        assertTrue(decision.reasonText.contains("${SendEffectsPolicy.MIN_API_FOR_SEND - 1}"))
        assertTrue(decision.reasonText.contains("${SendEffectsPolicy.MIN_API_FOR_SEND}"))
    }

    @Test
    fun feature_not_shipped_is_unavailable_in_release_builds() {
        // M3 推流未接线前，release 包里不许出现「已发送」的假承诺（lab 除外）。
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L), labEnabled = false))
        assertEquals(SendEffectsMode.UNAVAILABLE, decision.mode)
        assertEquals(SendEffectsReason.NOT_SHIPPED, decision.reason)
        assertFalse(decision.reasonText.isBlank())
    }

    // ---- particles 只筛特效，不否掉整条决定 ------------------------------------

    @Test
    fun particles_off_excludes_ambience_from_sending() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L), particles = false))
        assertEquals(SendEffectsMode.ALLOWED, decision.mode)
        assertFalse(SendEffectsPolicy.participates(decision, FxAssets.SNOW))
        assertTrue(SendEffectsPolicy.participates(decision, FxAssets.PAT_HEAD))
    }

    @Test
    fun particles_on_sends_ambience_too() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L), particles = true))
        assertTrue(SendEffectsPolicy.participates(decision, FxAssets.SNOW))
    }

    @Test
    fun nothing_participates_when_mode_is_not_allowed() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.NotGiven, particles = true))
        assertFalse(SendEffectsPolicy.participates(decision, FxAssets.PAT_HEAD))
    }

    // ---- 未知输入 ------------------------------------------------------------

    @Test
    fun unknown_asset_does_not_participate_and_does_not_throw() {
        val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L)))
        assertFalse(SendEffectsPolicy.participates(decision, "fx_does_not_exist"))
    }

    @Test
    fun absurd_api_levels_decide_without_throwing() {
        for (api in listOf(Int.MIN_VALUE, 0, SendEffectsPolicy.MIN_API_FOR_SEND, Int.MAX_VALUE)) {
            val decision = SendEffectsPolicy.decide(input(consent = SendConsent.Granted(1L), apiLevel = api))
            assertTrue("api=$api 文案为空", decision.reasonText.isNotBlank())
        }
    }

    // ---- 三态都必须给可展示的原因 ------------------------------------------------

    @Test
    fun every_state_carries_a_displayable_reason() {
        val cases = listOf(
            input(consent = SendConsent.NotGiven),
            input(consent = SendConsent.Granted(1L)),
            input(consent = SendConsent.Granted(1L), cameraOn = false),
            input(consent = SendConsent.Granted(1L), apiLevel = 1),
            input(consent = SendConsent.Granted(1L), labEnabled = false),
        )
        val modes = cases.map { SendEffectsPolicy.decide(it).mode }.toSet()
        assertTrue(modes.contains(SendEffectsMode.LOCAL_ONLY))
        assertTrue(modes.contains(SendEffectsMode.ALLOWED))
        assertTrue(modes.contains(SendEffectsMode.UNAVAILABLE))
        for (case in cases) {
            val decision = SendEffectsPolicy.decide(case)
            assertTrue("mode=${decision.mode} 没有原因文案", decision.reasonText.isNotBlank())
        }
    }

    /** 一台「能力够、相机已开、Lab 里跑」的机器——决策层只关心这些布尔值。 */
    private fun input(
        consent: SendConsent,
        cameraOn: Boolean = true,
        apiLevel: Int = SendEffectsPolicy.MIN_API_FOR_SEND,
        labEnabled: Boolean = true,
        particles: Boolean = true,
    ) = SendEffectsInput(
        cameraOn = cameraOn,
        consent = consent,
        apiLevel = apiLevel,
        labEnabled = labEnabled,
        particles = particles,
    )
}
