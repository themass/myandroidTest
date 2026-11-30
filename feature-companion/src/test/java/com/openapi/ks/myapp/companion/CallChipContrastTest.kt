package com.openapi.ks.myapp.companion

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通话页「实底 Chip」浮片的文字对比度不变量（设计稿 2026-11-30 §1.5-1）。
 *
 * 病根：浮片底以前是 12% 透明白（`Glass`），压在 Live2D 画面上时片底 = f(画面)，
 * 拖动人物时同一个控件的底色随画面黑白漂移。方案 B 把片底收成近实底
 * `Chip = 0xF2101731`，对比度从此是**可静态验证的常量**——这条测试就是那份静态验证：
 * 任何浮片只要落在 Chip 上，TextPrimary / TextSecondary 都必须 ≥ 4.5:1（WCAG AA）。
 *
 * 同 CompanionCallStageLayoutTest 的纪律：判定口径写成生产侧纯函数
 * [contrastRatio]（WCAG 2.1 相对亮度比），测试只钉数字。
 */
class CallChipContrastTest {

    @Test
    fun chip_token_is_the_near_opaque_deep_navy_from_the_design_doc() {
        // 钉死令牌值本身：稿 §1.3 的 Surface.Chip / Surface.ChipBorder（沿用现 GlassBorder 值）。
        // 谁改令牌，这里先红——浮片族的对比度账要重算才能改值。
        assertEquals(Color(0xF2101731), CallColors.Chip)
        assertEquals(Color(0x33FFFFFF), CallColors.ChipBorder)
    }

    @Test
    fun text_primary_on_chip_meets_wcag_aa() {
        val ratio = contrastRatio(CallColors.TextPrimary, CallColors.Chip)
        assertTrue(
            "TextPrimary #F3F5FF 在 Chip 上对比度 $ratio < 4.5",
            ratio >= 4.5,
        )
    }

    @Test
    fun text_secondary_on_chip_meets_wcag_aa() {
        val ratio = contrastRatio(CallColors.TextSecondary, CallColors.Chip)
        assertTrue(
            "TextSecondary #A3ADCB 在 Chip 上对比度 $ratio < 4.5",
            ratio >= 4.5,
        )
    }

    @Test
    fun contrast_ratio_math_matches_wcag_reference_pairs() {
        // 自检 WCAG 公式本身（参考对：黑/白 = 21:1，同一颜色 = 1:1），
        // 防止「测试绿但公式错」——公式错上面的断言就全是空断言。
        assertEquals(21.0, contrastRatio(Color.White, Color.Black), 0.01)
        assertEquals(1.0, contrastRatio(Color.Red, Color.Red), 0.01)
        // WCAG 官方例：#777777 上白 = 4.48（AA 不过）——卡在半分处，钉公式舍入口径。
        assertTrue(contrastRatio(Color.White, Color(0xFF777777)) < 4.5)
        // Chip 是 95% alpha：半透明底按「压在纯黑上」合成后计亮度（本页最暗的背景也就近纯黑，
        // 合成后亮度只会更低 → 比值更高 → 4.5 线在真实页面上只松不紧）。
        // 与同色实底相比差值必须很小（alpha 0xF2 已经基本实底）。
        val onOpaque = contrastRatio(Color(0xFFF3F5FF), Color(0xFF101731))
        val onChip = contrastRatio(CallColors.TextPrimary, CallColors.Chip)
        assertEquals(onOpaque, onChip, 0.5)
    }
}
