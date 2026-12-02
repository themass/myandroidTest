package com.openapi.cast.soap

import com.openapi.cast.DeviceCaps
import com.openapi.cast.http.LanHttp

/**
 * 服务描述（SCPD）解析：从设备的 rc.xml / avt.xml 里取真正声明的能力。
 *
 * 只做字符串级提取（正则），不引 XML DOM：SCPD 是设备生成的机械文档，
 * 而且各家电视的命名空间乱得很（海信带 s:/u:、小米带 <pfx:stateVariable>），
 * DOM 解析在单测里反而没法覆盖真实脏样本。提取失败一律回保守默认，不抛。
 */
internal object ScpdParse {

    /**
     * RenderingControl 的 SCPD → 音量范围 + 是否支持静音。
     *
     * 音量范围挂在 `name=Volume` 的 stateVariable 的 allowedValueRange 上；
     * 静音支持看有没有 SetMute 动作。样本（海信 VIDAA rc.xml）：
     * `<stateVariable sendEvents="no"><name>Volume</name>...<allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step>...`
     */
    fun renderingControl(xml: String): DeviceCaps {
        val range = Regex(
            """<stateVariable[^>]*>\s*<name>\s*Volume\s*</name>(.*?)</stateVariable>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        ).find(xml)?.groupValues?.get(1)

        var min = 0; var max = 100; var step = 1
        if (range != null) {
            Regex("""<minimum>\s*(-?\d+)\s*</minimum>""", RegexOption.IGNORE_CASE)
                .find(range)?.groupValues?.get(1)?.toIntOrNull()?.let { min = it }
            Regex("""<maximum>\s*(-?\d+)\s*</maximum>""", RegexOption.IGNORE_CASE)
                .find(range)?.groupValues?.get(1)?.toIntOrNull()?.let { max = it }
            Regex("""<step>\s*(\d+)\s*</step>""", RegexOption.IGNORE_CASE)
                .find(range)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it > 0) step = it }
        }
        // 范围解析歪了（min>max）不如回默认：宁可 0..100 也别把滑条画成反向。
        if (max <= min) { min = 0; max = 100; step = 1 }

        val supportsMute = Regex("""<action>\s*<name>\s*SetMute\s*</name>""", RegexOption.IGNORE_CASE)
            .containsMatchIn(xml)
        return DeviceCaps(volumeMin = min, volumeMax = max, volumeStep = step, supportsMute = supportsMute)
    }

    /**
     * AVTransport 的 SCPD → 声明允许的倍速列表（TransportPlaySpeed 的 allowedValueList）。
     *
     * 没有 allowedValueList（只写 dataType=string）视为未声明：不能断定支持，
     * 也**不能**断定不支持——倍速要靠设置后 GetTransportInfo 回读 CurrentSpeed 校验。
     * 样本（海信 avt.xml）：allowedValueList 里只有 `1`。
     */
    fun avTransport(xml: String): List<Float> {
        val sv = Regex(
            """<stateVariable[^>]*>\s*<name>\s*TransportPlaySpeed\s*</name>(.*?)</stateVariable>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        ).find(xml)?.groupValues?.get(1) ?: return emptyList()
        val list = Regex("""<allowedValueList>(.*?)</allowedValueList>""", RegexOption.DOT_MATCHES_ALL)
            .find(sv)?.groupValues?.get(1) ?: return emptyList()
        return Regex("""<allowedValue>\s*([^<]+?)\s*</allowedValue>""")
            .findAll(list)
            .mapNotNull { it.groupValues[1].trim().toFloatOrNull() }
            .filter { it > 0f }
            .toList()
    }

    /** 取一个 SCPD 文档；失败返回 null（调用方按「未声明」处理）。 */
    fun fetch(scpdUrl: String): String? =
        LanHttp.get(scpdUrl)?.takeIf { it.status in 200..299 }?.body
}
