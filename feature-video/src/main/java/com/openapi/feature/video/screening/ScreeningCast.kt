package com.openapi.feature.video.screening

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
 * 搜索协程挂在 [DlnaDiscoveryCallback] 里，离页 close；**投屏会话不随页面销毁**（见 held），
 * 电视继续播、回来继续控制——用户 2026-12-02 点名的「手机离线投屏要继续播放」。
 */
internal class ScreeningCastState {
    /** null = 未搜索；空列表 = 搜过没有；否则待选设备。 */
    var devices by mutableStateOf<List<DlnaDevice>?>(null)
    var searching by mutableStateOf(false)
    var searchGeneration = 0
    var recentNames by mutableStateOf<List<String>>(emptyList())

    fun dismissSearch() {
        searchGeneration++
        searching = false
        devices = null
    }

    /** 投出成功后记住的会话；再点投屏键 = 收回。close 只停电视，销毁时不投。 */
    var active: JavaCaster? = null
    var activeDevice by mutableStateOf<DlnaDevice?>(null)
    /** 电视当前音量 0..100；-1 = 未知（设备不支持 RenderingControl，或还没读到）。 */
    var volume by mutableIntStateOf(-1)

    /**
     * 设备声明的音量范围与粒度（SCPD 取证，见 cast/DeviceCaps）。
     * 滑条按真实范围画、发送值吸附到 step——真机教训（2026-12-03「声音太灵敏，
     * 很难控制大小」）：有的电视只声明 10 档，拿 0..100 硬映射必歪。
     */
    var volumeMin by mutableIntStateOf(0)
    var volumeMax by mutableIntStateOf(100)
    var volumeStep by mutableIntStateOf(1)
    /** 设备是否声明 SetMute——静音是 UPnP 独立开关，不是把音量拖到 0。 */
    var supportsMute by mutableStateOf(false)
    var muted by mutableStateOf(false)
    /** 设备声明允许的倍速；空 = 未声明（发请求后靠 CurrentSpeed 回读校验）。 */
    var castSpeeds by mutableStateOf<List<Float>>(emptyList())

    /** ± 按钮一格：设备 step 的 5 倍（再小就「点一下没变化」），并夹进范围。 */
    val volumeNudge: Int get() = (volumeStep * 5).coerceAtLeast(volumeStep)

    /**
     * 滑条一档的增量。连续 0..100 在窄屏上「一丢就炸」（2026-12-03 用户：
     * 「太灵敏，很难控制大小」），所以按 ± 一格的大小离散化，拖动只会按档跳。
     */
    val sliderNotch: Int get() = volumeNudge.coerceAtMost(((volumeMax - volumeMin) / 10).coerceAtLeast(1))

    /** 把任意请求值夹进范围并吸附到设备声明的粒度。 */
    fun snappedVolume(value: Int): Int =
        value.coerceIn(volumeMin, volumeMax)
            .let { v -> if (volumeStep > 1) volumeMin + ((v - volumeMin + volumeStep / 2) / volumeStep) * volumeStep else v }
            .coerceIn(volumeMin, volumeMax)

    /** 页内复用的发现器（rememberScreeningCast 注入；离页 close）。 */
    var discovery: DlnaDiscoveryCallback? = null
}

/**
 * 这条片子能不能投：只有 http/https 地址可以交给电视拉流。
 * `content://`（手机上选的文件）与随包样片投不了——返回空串，投屏键就不画，
 * 不拿一个点了必失败的按钮糊弄人（同分享入口 A40 的口径）。
 */
internal fun screeningCastUrl(uriText: String?): String =
    uriText?.takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()

/**
 * 投屏会话挂在进程级状态上（用户 2026-12-02：「手机离线投屏要继续播，恢复后继续能控制」）。
 *
 * 电视拿到地址后是自己拉流，手机离页、切后台、回主页都不影响它。所以会话句柄留在 [held]：
 * 再进放映场就接回同一台电视，进度、暂停、倍速、音量、收回全部继续可用；
 * 只有按「收回投屏」才真的发 Stop。离页时收掉的只有搜索协程。
 */
private var held: ScreeningCastState? = null

@Composable
internal fun rememberScreeningCast(context: Context): ScreeningCastState {
    val app = context.applicationContext
    val state = remember {
        held ?: ScreeningCastState().apply {
            val raw = app.getSharedPreferences("screening_cast", Context.MODE_PRIVATE)
                .getString("recent_names", "[]") ?: "[]"
            recentNames = runCatching {
                val items = org.json.JSONArray(raw)
                (0 until items.length()).mapNotNull { items.optString(it).takeIf(String::isNotBlank) }
            }.getOrDefault(emptyList())
        }.also { held = it }
    }
    val discovery = remember { DlnaDiscoveryCallback(app) }
    DisposableEffect(discovery) {
        state.discovery = discovery
        onDispose {
            discovery.close()
            if (state.discovery === discovery) state.discovery = null
            // 只清搜索框：投屏会话（active/activeDevice/volume）故意留着，回来接着控制
            state.dismissSearch()
        }
    }
    return state
}

/** 发起一次设备搜索；结果落进 [ScreeningCastState.devices]。 */
internal fun screeningCastSearch(context: Context, state: ScreeningCastState) {
    val discovery = state.discovery ?: DlnaDiscoveryCallback(context).also { state.discovery = it }
    if (state.searching) return
    val generation = ++state.searchGeneration
    state.searching = true
    state.devices = emptyList()
    discovery.discover({ devices ->
        if (state.searchGeneration == generation) {
            state.searching = false
            state.devices = devices
        }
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
            // 投成功马上读一次电视音量，给手机上的音量条一个真实起点；读不到就不画条
            caster.getVolume { v, _ -> if (state.active === caster) state.volume = v ?: -1 }
            // 能力取证（SCPD）：音量范围/静音/倍速按这台电视声明的来。
            // 取证是异步的；取到前滑条按保守默认 0..100 走，不会画错也不会卡住。
            caster.fetchCaps { caps ->
                if (state.active === caster) {
                    state.volumeMin = caps.volumeMin; state.volumeMax = caps.volumeMax
                    state.volumeStep = caps.volumeStep; state.supportsMute = caps.supportsMute
                    state.castSpeeds = caps.speeds
                }
            }
            caster.getMute { m, _ -> if (state.active === caster && m != null) state.muted = m }
            state.recentNames = (listOf(device.friendlyName) + state.recentNames.filterNot { it == device.friendlyName }).take(5)
            context.getSharedPreferences("screening_cast", Context.MODE_PRIVATE).edit()
                .putString("recent_names", org.json.JSONArray(state.recentNames).toString()).apply()
            Toast.makeText(context, "已向 ${device.friendlyName} 发送播放请求", Toast.LENGTH_SHORT).show()
            onCast(device)
        }
    }
}

/** 收回投屏：停电视，会话清空（本机播放器是否恢复由调用方决定）。 */
internal fun screeningCastStop(state: ScreeningCastState) {
    state.active?.stop()
    state.active = null
    state.activeDevice = null
    // 能力取证属于这台电视：收回就清掉，下次投另一台要重新取证。
    state.volumeMin = 0; state.volumeMax = 100; state.volumeStep = 1
    state.supportsMute = false; state.muted = false; state.castSpeeds = emptyList()
}

@Composable
internal fun ScreeningCastDialog(
    state: ScreeningCastState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onPick: (DlnaDevice) -> Unit,
) {
    val devices = state.devices ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("投屏到", color = White, fontWeight = FontWeight.Bold) },
        text = {
            if (state.searching) {
                Column {
                    CircularProgressIndicator(color = Mint)
                    Text("正在搜索同一网络的电视…", Modifier.padding(top = 16.dp), color = White)
                    if (state.recentNames.isNotEmpty()) {
                        Text("最近使用：${state.recentNames.joinToString("、")}", Modifier.padding(top = 12.dp), color = Muted, fontSize = 13.sp)
                    }
                }
            } else if (devices.isEmpty()) {
                Column {
                    Text(
                        "没有找到同网络的电视。请确认电视与本机连的是同一个 Wi-Fi，" +
                            "且电视的「多屏互动 / DLNA」已开启。",
                        color = Muted,
                        fontSize = 13.sp,
                    )
                    if (state.recentNames.isNotEmpty()) {
                        Text("最近使用（当前未发现）：${state.recentNames.joinToString("、")}", Modifier.padding(top = 12.dp), color = Muted, fontSize = 13.sp)
                    }
                }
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
            if (!state.searching && devices.isEmpty()) {
                TextButton(onClick = onRetry) { Text("重新搜索") }
            } else {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
        dismissButton = if (!state.searching && devices.isEmpty()) {
            { TextButton(onClick = onDismiss) { Text("关闭") } }
        } else null,
        containerColor = Ink,
    )
}
