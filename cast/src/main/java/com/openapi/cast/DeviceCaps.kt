package com.openapi.cast

/**
 * 投屏设备声明的能力（从 UPnP SCPD 文档解析，见 ScpdParse）。
 *
 * 为什么要取证而不是拿默认值硬调：真机海信 VIDAA 的 `TransportPlaySpeed` 只声明 `1`
 * （2026-12-03 用户：「倍速没效果」就是栽在这——电视接受 Play(Speed:2) 但静默忽略，
 * 我们之前还乐观地显示「2×」）；音量有的电视只声明到 10 档，0..100 硬映射必歪。
 * 拿不到 SCPD 时各字段留保守默认，界面按默认走，不装知道。
 */
data class DeviceCaps(
    /** RenderingControl 音量取值下界（Volume allowedValueRange/minimum）。 */
    val volumeMin: Int = 0,
    val volumeMax: Int = 100,
    /** 音量粒度；解析不到按 1。 */
    val volumeStep: Int = 1,
    /** SCPD 里有没有 SetMute 动作——静音是 UPnP 独立开关，不是把音量拖到 0。 */
    val supportsMute: Boolean = false,
    /** AVTransport 声明允许的倍速；空列表=没声明，不知道支不支持。 */
    val speeds: List<Float> = emptyList(),
)
