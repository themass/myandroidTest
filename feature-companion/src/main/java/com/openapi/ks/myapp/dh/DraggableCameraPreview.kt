package com.openapi.ks.myapp.dh

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Local camera preview; offsets are relative to the bottom-left starting position.
 *
 * [onClose]：小窗右上角「×」的关闭回调；null = 不渲染关闭钮（保持旧行为）。
 * 缺陷背景（用户 2026-11-30 真机报障）：小窗唯一关闸在 CallHeader 右上角菜单，
 * debug 包 Lab「特效测试」浮层把菜单钮整块压住（真机 bounds [1107,148][1256,310]），
 * 用户看不见也点不到，相机随小窗常开无法关。× 在内层 Box，点击（未过外层
 * detectDragGestures 的拖拽 slop）优先到子节点——回归见 CameraPipCloseTest。
 *
 * 可见性 internal → public：库模块跑不了 Compose 渲染回归（库清单不合并、
 * 不能开 includeAndroidResources，见 gradle/android-library.gradle 注释与
 * :feature-chat 渲染测试同款说明），测试落在 :app。纯渲染暴露，不与
 * ModuleGraphTest 的 feature 分层规则冲突（:app 本来就依赖 :feature-companion）。
 */
@Composable
fun DraggableCameraPreview(
    onClose: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val width = with(density) { 108.dp.toPx() }
        val height = with(density) { 144.dp.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val bottom = with(density) { 120.dp.toPx() }
        val availableX = (constraints.maxWidth - width - 2 * margin).coerceAtLeast(0f)
        val availableY = (constraints.maxHeight - height - 2 * margin).coerceAtLeast(0f)
        val initialY = (constraints.maxHeight - height - bottom).coerceIn(margin, margin + availableY)
        var dx by remember { mutableFloatStateOf(0f) }
        var dy by remember { mutableFloatStateOf(0f) }
        val x = (margin + dx).coerceIn(margin, margin + availableX)
        val y = (initialY + dy).coerceIn(margin, margin + availableY)
        Box(
            Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(108.dp, 144.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(availableX, availableY, initialY) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        dx = (dx + drag.x).coerceIn(0f, availableX)
                        dy = (dy + drag.y).coerceIn(margin - initialY, margin + availableY - initialY)
                    }
                },
            contentAlignment = Alignment.TopStart,
        ) {
            content(Modifier.fillMaxSize())
            if (onClose != null) {
                // 关闭钮：约 24dp 半透明圆底，压在预览右上角（小窗 clip 已裁圆角，
                // 这里 padding 留 4dp 别贴边）。clickable 在子节点，点击先于外层拖拽。
                Text(
                    text = "×",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .semantics { contentDescription = "关闭人脸相机" }
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onClose)
                        .padding(2.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
