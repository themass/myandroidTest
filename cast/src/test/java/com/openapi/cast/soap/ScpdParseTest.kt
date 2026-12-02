package com.openapi.cast.soap

import org.junit.Assert.*
import org.junit.Test

/**
 * 投屏设备能力取证（SCPD）。
 *
 * 真机根因（2026-12-03 用户点名）：
 * - 「倍速没效果」——海信 VIDAA 的 TransportPlaySpeed 只声明 `1`，电视接受
 *   Play(Speed:2) 但静默忽略；界面必须按声明诚实降级，不能乐观显示「2×」。
 * - 「音量太灵敏、无法静音」——音量范围要从 Volume/allowedValueRange 读（各家
 *   上限不同），静音是独立 SetMute 动作（这台电视确实声明了）。
 *
 * 样本取自真机海信 VIDAA（http://192.168.0.114:38400/MediaServer/rc.xml、avt.xml）
 * 的关键片段，原样保留命名空间与空白形态。
 */
class ScpdParseTest {

    // 真机 rc.xml 关键片段（海信 VIDAA，2026-12-03 抓取）
    private val vidaaRc = """
        <?xml version="1.0" encoding="utf-8"?>
        <scpd xmlns="urn:schemas-upnp-org:service-1-0">
          <specVersion><major>1</major><minor>0</minor></specVersion>
          <actionList>
            <action><name>GetMute</name></action>
            <action><name>SetMute</name><argumentList>
              <argument><name>DesiredMute</name><relatedStateVariable>Mute</relatedStateVariable></argument>
            </argumentList></action>
            <action><name>GetVolume</name></action>
            <action><name>SetVolume</name></action>
          </actionList>
          <serviceStateTable>
            <stateVariable sendEvents="no"><name>Volume</name>
              <dataType>ui2</dataType>
              <allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step></allowedValueRange>
            </stateVariable>
          </serviceStateTable>
        </scpd>
    """.trimIndent()

    // 真机 avt.xml 关键片段：TransportPlaySpeed 只声明 1
    private val vidaaAvt = """
        <?xml version="1.0" encoding="utf-8"?>
        <scpd xmlns="urn:schemas-upnp-org:service-1-0">
          <serviceStateTable>
            <stateVariable sendEvents="no"><name>TransportPlaySpeed</name>
              <dataType>string</dataType>
              <allowedValueList><allowedValue>1</allowedValue></allowedValueList>
            </stateVariable>
          </serviceStateTable>
        </scpd>
    """.trimIndent()

    @Test
    fun `真机海信rc解析出音量范围与静音支持`() {
        val caps = ScpdParse.renderingControl(vidaaRc)
        assertEquals(0, caps.volumeMin)
        assertEquals(100, caps.volumeMax)
        assertEquals(1, caps.volumeStep)
        assertTrue("这台电视声明了 SetMute，静音必须走 SetMute 而不是拖 0", caps.supportsMute)
    }

    @Test
    fun `音量范围歪的设备回默认`() {
        // 脏数据防御：万一设备写的 maximum 比 minimum 还小，回 0..100，
        // 别把滑条画成反向。
        val caps = ScpdParse.renderingControl(
            "<stateVariable><name>Volume</name><allowedValueRange><minimum>10</minimum><maximum>1</maximum></allowedValueRange></stateVariable>"
        )
        assertEquals(0, caps.volumeMin)
        assertEquals(100, caps.volumeMax)
    }

    @Test
    fun `未声明音量范围与静音回保守默认`() {
        val caps = ScpdParse.renderingControl("<scpd/>")
        assertEquals(0, caps.volumeMin)
        assertEquals(100, caps.volumeMax)
        assertEquals(1, caps.volumeStep)
        assertFalse(caps.supportsMute)
    }

    @Test
    fun `真机海信avt只声明1倍速`() {
        assertEquals(listOf(1f), ScpdParse.avTransport(vidaaAvt))
    }

    @Test
    fun `多倍速设备解析全部档位`() {
        val xml = """<stateVariable><name>TransportPlaySpeed</name><allowedValueList>
            <allowedValue>1</allowedValue><allowedValue>1.5</allowedValue><allowedValue>2</allowedValue>
        </allowedValueList></stateVariable>"""
        assertEquals(listOf(1f, 1.5f, 2f), ScpdParse.avTransport(xml))
    }

    @Test
    fun `未声明倍速返回空列表表示不知道`() {
        assertTrue(ScpdParse.avTransport("<scpd/>").isEmpty())
        assertTrue(ScpdParse.avTransport(
            "<stateVariable><name>TransportPlaySpeed</name><dataType>string</dataType></stateVariable>"
        ).isEmpty())
    }
}
