package com.openapi.ks.myapp.dh

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 长按她之后弹出的动作托盘（型 B · 上下文卡，设计稿 2026-11-30 §3.2/§4.3）：
 * 盖在舞台上的一层薄纱 + 底部一张小卡。
 *
 * **内容 = 聊天类动作专属**（§4.3）：换装行/换形象行已收编进工具盒「关于她」段——
 * 「长按她」的发现成本应该只用来解锁「对她说话」这一件事，同一功能不在两处出现（§4.5）。
 * 组件签名里的 wardrobe/model 参数随之删除（旧「托盘仅保留聊天类动作」只写在调用点注释里，
 * 组件本身还留着那些行——这正是本刀收编的对象）。
 *
 * - 可点动作：发一条聊天通道消息，发完收起。
 * - 薄纱任意处点击 = 收起。
 * - 卡片 `padding(bottom = TRAY_BOTTOM_CLEAR_DP)` 让开底排：挂断永远最先可达（§3.3），
 *   这个让位量是所有型 B 的统一常量。
 */
@Composable
fun AvatarActionTray(
    actions: List<AvatarAction>,
    onActionClick: (AvatarAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SCREAM)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = TRAY_BOTTOM_CLEAR_DP.dp) // 让开底部通话控件条
                .background(CARD_BG, shape)
                .border(1.dp, CARD_BORDER, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("想对她做点什么？", color = TEXT_PRIMARY, fontSize = 13.sp)
            actions.forEach { action ->
                val label = if (action.enabled) action.label else "${action.label} · ${action.disabledReason}"
                Text(
                    text = label,
                    color = if (action.enabled) TEXT_PRIMARY else TEXT_DISABLED,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .semantics { contentDescription = label }
                        .clickable(enabled = action.enabled) { onActionClick(action) }
                        .fillMaxWidth()
                        .padding(vertical = 7.dp, horizontal = 6.dp),
                )
            }
        }
    }
}

/** 所有型 B（上下文卡）的统一让位量：底排永远可达（设计稿 §3.3）。 */
const val TRAY_BOTTOM_CLEAR_DP = 132

private val SCREAM = Color(0x66000000)
// 卡片底就是设计稿 §1 的 Surface.Chip 同值（令牌单一事实源在 CallColors.Chip，
// 这里按红线不动令牌、也不跨包引 internal 值——两处值由 CallChipContrastTest 一族钉）。
private val CARD_BG = Color(0xF2101731)
private val CARD_BORDER = Color(0x33FFFFFF)
private val TEXT_PRIMARY = Color(0xFFF3F5FF)
private val TEXT_DISABLED = Color(0xFF6B7591)
