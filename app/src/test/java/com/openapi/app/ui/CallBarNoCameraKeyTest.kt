package com.openapi.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.openapi.ks.myapp.companion.CallControlBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 通话页底栏**不再有**灰掉的「即将支持」摄像头钮（用户裁决：整钮删除）。
 *
 * 摄像头开关（LiveKit 视频流）能力还没上，之前渲染成一个 disabled 的 Videocam 键
 * 占位。用户裁决整个去掉——底排只留静音 / 举手 / 文字 / 挂断四键。
 * 渲染方式与 [CompanionHandKeyRenderTest] 相同：只组合 [CallControlBar] 本身
 * （整页有常开动画，Robolectric 等不到 idle），按**新签名**（无 cameraActive /
 * cameraAvailable / onToggleCamera 三参）调用。
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = android.app.Application::class,
    qualifiers = "zh-rCN-w411dp-h891dp",
)
class CallBarNoCameraKeyTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render() {
        compose.setContent {
            CallControlBar(
                isMuted = false,
                composerOpen = false,
                agentSpeaking = false,
                onToggleMute = {},
                onOpenComposer = {},
                onRaiseHand = {},
                onHangUp = {},
            )
        }
    }

    @Test
    fun `the coming-soon camera key is gone`() {
        render()
        compose.onNodeWithText("即将支持").assertDoesNotExist()
        // disabled 的 ControlButton 会暴露 "$label，暂不可用" 语义，也要一起消失。
        compose.onNodeWithContentDescription("即将支持，暂不可用").assertDoesNotExist()
    }

    @Test
    fun `the four remaining keys stay on the bar`() {
        render()
        compose.onNodeWithText("静音").assertIsDisplayed()
        compose.onNodeWithText("叫她说话").assertIsDisplayed()
        compose.onNodeWithText("文字").assertIsDisplayed()
        // 挂断是二次确认按钮，初始态文案是「挂断」。
        compose.onNodeWithText("挂断").assertIsDisplayed()
    }
}
