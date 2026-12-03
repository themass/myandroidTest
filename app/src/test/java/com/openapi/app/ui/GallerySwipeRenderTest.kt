@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.openapi.app.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.openapi.feature.video.screening.Lightbox
import com.openapi.feature.video.screening.RemoteEntry
import com.openapi.feature.video.screening.ScreeningBackTransition
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class GallerySwipeRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun placeholderPagesSwipeAndEdgeBackReturnsOneLevel() {
        val shots = (1..3).map { RemoteEntry("$it", "图片 $it", "", if (it == 2) "file:///missing-gallery-image.jpg" else null, 1f, "", false, null, isImageCard = false) }
        compose.setContent {
            var level by remember { mutableIntStateOf(2) }
            val render: @Composable (Int, () -> Unit) -> Unit = { page, back ->
                if (page == 2) Lightbox(shots, 0, back) {} else BasicText(if (page == 1) "册内列表" else "图册封面")
            }
            ScreeningBackTransition(level, (level - 1).takeIf { it >= 0 }, { level-- }, render)
        }
        val screen = compose.onRoot()
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        screen.performTouchInput { swipeLeft() }
        compose.onNodeWithText("2 / 3").assertIsDisplayed()
        screen.performTouchInput { swipe(Offset(width * .25f, centerY), Offset(width * .88f, centerY), 350) }
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        screen.performTouchInput { swipe(Offset(2f, centerY), Offset(width * .16f, centerY), 700) }
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        for (expected in listOf("册内列表", "图册封面")) {
            screen.performTouchInput { swipe(Offset(2f, centerY), Offset(width * .75f, centerY), 350) }
            compose.onNodeWithText(expected).assertIsDisplayed()
        }
    }
}
