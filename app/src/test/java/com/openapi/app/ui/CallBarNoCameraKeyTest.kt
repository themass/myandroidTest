package com.openapi.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import com.openapi.ks.myapp.companion.CallControlBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 底栏相机使用人脸小窗回调，五个操作均可见。 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = android.app.Application::class,
    qualifiers = "zh-rCN-w320dp-h640dp",
)
class CallBarNoCameraKeyTest {

    @get:Rule
    val compose = createComposeRule()

    private var cameraClicked = false

    private fun render() {
        compose.setContent {
            Box(Modifier.width(280.dp)) {
            CallControlBar(
                isMuted = false,
                composerOpen = false,
                agentSpeaking = false,
                onToggleMute = {},
                onOpenComposer = {},
                onRaiseHand = {},
                onHangUp = {},
                onToggleCamera = { cameraClicked = true },
            )
            }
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
    fun `all five keys stay on the bar and camera responds`() {
        render()
        compose.onNodeWithText("静音").assertIsDisplayed().assertWidthIsAtLeast(48.dp)
        compose.onNodeWithText("叫她说话").assertIsDisplayed().assertWidthIsAtLeast(48.dp)
        compose.onNodeWithText("文字").assertIsDisplayed().assertWidthIsAtLeast(48.dp)
        compose.onNodeWithText("相机").assertIsDisplayed().assertWidthIsAtLeast(48.dp).performClick()
        assertTrue(cameraClicked)
        // 挂断是二次确认按钮，初始态文案是「挂断」。
        compose.onNodeWithText("挂断").assertIsDisplayed().assertWidthIsAtLeast(48.dp)
    }
}
