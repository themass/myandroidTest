package com.openapi.cast.soap

import com.openapi.cast.DlnaDevice
import com.openapi.cast.http.LanHttp

/** RenderingControl 的 Master 声道音量，取值范围为 0..100。调用者负责切换到 IO 线程。 */
class RenderingControl internal constructor(
    private val device: DlnaDevice,
    private val post: (String, String, String) -> LanHttp.Response?,
) {
    constructor(device: DlnaDevice) : this(device, { url, xml, action -> LanHttp.postXml(url, xml, action) })

    fun getVolume(): Result<Int> = call("GetVolume", "").mapCatching { xml ->
        val value = Regex("<(?:[\\w.-]+:)?CurrentVolume\\s*>\\s*(\\d+)\\s*</(?:[\\w.-]+:)?CurrentVolume\\s*>", RegexOption.IGNORE_CASE)
            .find(xml)?.groupValues?.get(1)?.toIntOrNull()
        require(value != null && value in 0..100) { "设备返回的音量无效" }
        value
    }

    fun setVolume(volume: Int): Result<Unit> {
        if (volume !in 0..100) return Result.failure(IllegalArgumentException("音量必须在 0 到 100 之间"))
        return call("SetVolume", "<DesiredVolume>$volume</DesiredVolume>").map { Unit }
    }

    private fun call(action: String, extra: String): Result<String> = runCatching {
        val url = device.renderingControlUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("设备不支持音量控制")
        val type = device.renderingControlServiceType?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("设备不支持音量控制")
        val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
<s:Body><u:$action xmlns:u="$type"><InstanceID>0</InstanceID><Channel>Master</Channel>$extra</u:$action></s:Body></s:Envelope>"""
        val response = post(url, body, "$type#$action")
        check(response != null && response.status in 200..299) { "$action 失败：HTTP ${response?.status ?: "无响应"}" }
        check(!Regex("<(?:[\\w.-]+:)?Fault(?:\\s|>)", RegexOption.IGNORE_CASE).containsMatchIn(response.body)) { "$action 失败：设备返回 SOAP 错误" }
        response.body
    }
}
