package com.openapi.feature.video.screening

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openapi.cast.DlnaDevice
import com.openapi.cast.DlnaDiscoveryCallback
import com.openapi.cast.JavaCaster

/**
 * 放映场（在线播放页）的投屏状态与对话框。
 *
 * 用户 2026-12-02 点名：在线电影页**没有投屏入口**——投屏以前只挂在旧播放器
 * `NewVideoShowActivity` 上，放映场这条线从来没接。这里补上：发现设备 → 选一台 →
 * 把**当前播放地址**交给电视拉流（在线片直接给 URL，不占手机带宽）。
 *
 * 发现走 [:cast] 的 DLNA（组播锁 + 局域网明文已由该模块处理，见 SsdpClient / LanHttp）。
 * 搜索协程挂在 [DlnaDiscoveryCallback] 里，离页必须 close——用 DisposableEffect 兜住。
 */
internal class ScreeningCastState {
    /** null = 未搜索；空列表 = 搜过没有；否则待选设备。 */
    var devices by mutableStateOf<List<DlnaDevice>?>(null)
    var searching by mutableStateOf(false)

    /** 投出成功后记住的会话；再点投屏键 = 收回。close 只停电视，销毁时不投。 */
    var active: JavaCaster? = null
    var activeDevice by mutableStateOf<DlnaDevice?>(null)

    /** 页内复用的发现器（rememberScreeningCast 注入；离页 close）。 */
    var discovery: DlnaDiscoveryCallback? = null

    fun close() {
        active?.stop()
        active = null
        activeDevice = null
    }
}

/**
 * 这条片子能不能投：只有 http/https 地址可以交给电视拉流。
 * `content://`（手机上选的文件）与随包样片投不了——返回空串，投屏键就不画，
 * 不拿一个点了必失败的按钮糊弄人（同分享入口 A40 的口径）。
 */
internal fun screeningCastUrl(uriText: String?): String =
    uriText?.takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()

@Composable
internal fun rememberScreeningCast(context: Context): ScreeningCastState {
    val state = remember { ScreeningCastState() }
    val discovery = remember { DlnaDiscoveryCallback(context) }
    DisposableEffect(discovery, state) { onDispose { discovery.close(); state.close() } }
    // 搜索键要用的发现器挂在状态上复用：每次搜索新建一个协程域会一直挂着不释放。
    state.discovery = discovery
    return state
}

/** 发起一次设备搜索；结果落进 [ScreeningCastState.devices]。 */
internal fun screeningCastSearch(context: Context, state: ScreeningCastState) {
    val discovery = state.discovery ?: DlnaDiscoveryCallback(context).also { state.discovery = it }
    state.searching = true
    state.devices = null
    Toast.makeText(context, "正在搜索电视…", Toast.LENGTH_SHORT).show()
    // 6 秒：MX=3 秒，4 秒窗口在真机上偶尔收不齐慢应答的电视。
    discovery.discover({ devices ->
        state.searching = false
        state.devices = devices
    }, 6000)
}

/**
 * 选定设备：把 [url] 直接交给电视拉流。在线片不经过手机；投成功后 [onCast] 用来
 * 停掉本机播放器，免得电视和手机同时出声。
 */
internal fun screeningCastPick(
    context: Context,
    state: ScreeningCastState,
    device: DlnaDevice,
    url: String,
    title: String,
    onCast: (DlnaDevice) -> Unit,
) {
    val caster = JavaCaster(context)
    state.active = caster
    state.devices = null
    caster.castRemote(device, url, title) { error ->
        if (error != null) {
            state.active = null
            Toast.makeText(context, "投屏失败：$error", Toast.LENGTH_SHORT).show()
        } else {
            state.activeDevice = device
            Toast.makeText(context, "已投屏到 ${device.friendlyName}", Toast.LENGTH_SHORT).show()
            onCast(device)
        }
    }
}

/** 收回投屏：停电视，会话清空（本机播放器是否恢复由调用方决定）。 */
internal fun screeningCastStop(state: ScreeningCastState) {
    state.active?.stop()
    state.active = null
    state.activeDevice = null
}

@Composable
internal fun ScreeningCastDialog(
    state: ScreeningCastState,
    onDismiss: () -> Unit,
    onPick: (DlnaDevice) -> Unit,
) {
    val devices = state.devices ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("投屏到", color = White, fontWeight = FontWeight.Bold) },
        text = {
            if (devices.isEmpty()) {
                Text(
                    "没有找到同网络的电视。请确认电视与本机连的是同一个 Wi-Fi，" +
                        "且电视的「多屏互动 / DLNA」已开启。",
                    color = Muted,
                    fontSize = 13.sp,
                )
            } else {
                Column {
                    devices.forEach { device ->
                        Text(
                            device.friendlyName,
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(device) }
                                .padding(vertical = 10.dp),
                            color = White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (devices.isEmpty()) "知道了" else "取消") }
        },
        containerColor = Ink,
    )
}
