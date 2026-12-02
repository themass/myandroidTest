package com.openapi.cast.soap

import com.openapi.cast.DlnaDevice
import com.openapi.cast.http.LanHttp
import org.junit.Assert.*
import org.junit.Test

class AvTransportTest {
    private val device = DlnaDevice("TV", "http://tv", "http://tv/control", null, null)

    @Test fun speedUsesPlayActionAndRequestedSpeed() {
        var action = ""
        var body = ""
        val transport = AvTransport(device) { _, xml, soapAction ->
            action = soapAction
            body = xml
            LanHttp.Response(200, "<response/>")
        }
        assertTrue(transport.play(1.5f).isSuccess)
        assertTrue(action.endsWith("#Play"))
        assertTrue(body.contains("<Speed>1.5</Speed>"))
    }

    @Test fun rejectsInvalidSpeedWithoutSendingRequest() {
        var sent = false
        val transport = AvTransport(device) { _, _, _ -> sent = true; LanHttp.Response(200, "") }
        assertTrue(transport.play(Float.NaN).isFailure)
        assertTrue(transport.play(0f).isFailure)
        assertFalse(sent)
    }

    @Test fun soapFaultIsFailureEvenWithSuccessfulHttpStatus() {
        val transport = AvTransport(device) { _, _, _ ->
            LanHttp.Response(200, "<s:Envelope><s:Body><s:Fault><faultcode>error</faultcode></s:Fault></s:Body></s:Envelope>")
        }
        assertTrue(transport.seekTo(12).isFailure)
    }

    @Test fun httpFailureDoesNotReportSeekOrSpeedSuccess() {
        val transport = AvTransport(device) { _, _, _ -> LanHttp.Response(500, "error") }
        assertTrue(transport.seekTo(12).isFailure)
        assertTrue(transport.play(1.5f).isFailure)
        assertTrue(transport.pause().isFailure)
        assertTrue(transport.play().isFailure)
        assertNull(transport.position())
    }

    @Test fun progressParsesPositionAndDuration() {
        val transport = AvTransport(device) { _, _, _ ->
            LanHttp.Response(200, "<RelTime>00:01:02</RelTime><TrackDuration>01:02:03</TrackDuration>")
        }
        assertEquals(62 to 3723, transport.position())
    }
}
