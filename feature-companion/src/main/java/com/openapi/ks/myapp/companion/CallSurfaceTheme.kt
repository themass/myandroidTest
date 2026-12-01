package com.openapi.ks.myapp.companion

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 通话页里的 Material 表面（ModalBottomSheet / AlertDialog）统一用的深色主题。
 *
 * 为什么要包一层：这些组件从宿主 `MaterialTheme` 取 surface/text 色，而 App 宿主主题是
 * 浅色——特效面板、本机形象列表弹出来就是一张白纸扣在深夜蓝通话页上（2026-12-01 真机
 * 走查）。设计稿 §1 的语言是「深夜蓝底 + 白字 + 紫色主色」，这里只把这几枚色钉住，
 * 不改任何布局；新加的表面对齐同一份常量即可。
 */
@Composable
internal fun CallDarkSurfaceTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = CallColors.Violet,
        onPrimary = Color.White,
        primaryContainer = CallColors.ChipOn,
        onPrimaryContainer = Color.White,
        secondary = CallColors.Violet,
        onSecondary = Color.White,
        secondaryContainer = CallColors.ChipOn,
        onSecondaryContainer = Color.White,
        tertiary = CallColors.Violet,
        onTertiary = Color.White,
        background = SURFACE,
        onBackground = Color.White,
        surface = SURFACE,
        onSurface = Color.White,
        surfaceVariant = SURFACE_HIGH,
        onSurfaceVariant = Color(0xB3FFFFFF),
        surfaceTint = Color.Transparent,
        outline = CallColors.ChipBorder,
        outlineVariant = Color(0x1FFFFFFF),
        error = Color(0xFFFF6B6B),
        onError = Color.White,
    )
    MaterialTheme(colorScheme = colors, content = content)
}

/** 面板底：与 CallColors.Chip 同族，取不透明值——面板是「读」的面，下面不该透字。 */
private val SURFACE = Color(0xFF101731)

/** 分节/选中态用的略亮一档。 */
private val SURFACE_HIGH = Color(0xFF1A2240)
