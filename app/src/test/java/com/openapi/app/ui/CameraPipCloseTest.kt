package com.openapi.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.openapi.ks.myapp.dh.DraggableCameraPreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 人脸贴纸小窗的**关闭入口**回归（用户 2026-11-30 真机报障）。
 *
 * 缺陷：小窗开着时唯一关闸在 CallHeader 右上角菜单，而 debug 包 Lab「特效测试」
 * 浮层把菜单按钮整个压住（真机 V2279A 菜单钮 bounds [1107,148][1256,310]），
 * 用户看不见也点不到 → 相机（CameraX）随小窗常开，无法关闭。
 * 修复：小窗自带「×」（contentDescription=关闭人脸相机），点击回调 = 与菜单同一份
 * 偏好（faceCameraOn=false + faceCamPrefs.enabled=false）的关闭链（CompanionRoute 接线）。
 *
 * 为什么放在 :app 而不是 :feature-companion：库模块的清单不合并、不能开
 * includeAndroidResources（见 gradle/android-library.gradle 注释），composeRule 起
 * ComponentActivity 时清单里没有 activity → Robolectric「Unable to resolve activity」
 * （实测）；与 ChatScreenLoadingRenderTest / CompanionMessageAreaRenderTest 同款先例。
 * DraggableCameraPreview 为此 internal→public（纯渲染暴露，不违分层：:app 依赖 :feature-companion）。
 *
 * 外层 Box 有 detectDragGestures：×的 clickable 在内层，点击（未过拖拽 slop）
 * 优先到子节点 —— 用例 1 就是验证「点得到」，不只是「渲染得出」。
 */
@RunWith(RobolectricTestRunner::class)
// 必须声明真实窗口尺寸：默认小窗口会让 Robolectric 量出 0 高度直接崩
//（见同目录 ChatScreenLoadingRenderTest 的实测注释）。
@Config(
    sdk = [34],
    application = android.app.Application::class,
    qualifiers = "zh-rCN-w411dp-h891dp",
)
class CameraPipCloseTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun closeXClicksInvokeOnCloseExactlyOnce() {
        var clicks = 0
        compose.setContent {
            DraggableCameraPreview(onClose = { clicks++ }) { modifier -> Box(modifier) }
        }
        compose.onNodeWithContentDescription("关闭人脸相机").performClick()
        assertEquals("× 必须可点且只回调一次", 1, clicks)
    }

    @Test
    fun noCloseXWhenOnCloseIsDefaultNull() {
        compose.setContent {
            DraggableCameraPreview { modifier -> Box(modifier) }
        }
        compose.onNodeWithContentDescription("关闭人脸相机").assertDoesNotExist()
    }
}
