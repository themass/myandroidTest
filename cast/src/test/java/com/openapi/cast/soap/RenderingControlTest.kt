package com.openapi.cast.soap

import com.openapi.cast.DlnaDevice
import com.openapi.cast.http.LanHttp
import org.junit.Assert.*
import org.junit.Test

class RenderingControlTest {
    private val device = DlnaDevice("TV", "http://tv", "http://tv/av", null, null, "http://tv/volume", "urn:schemas-upnp-org:service:RenderingControl:2")

    @Test fun getVolumeUsesDeviceServiceAndParsesResponse() {
        val control = RenderingControl(device) { url, body, action ->
            assertEquals("http://tv/volume", url)
            assertEquals("urn:schemas-upnp-org:service:RenderingControl:2#GetVolume", action)
            assertTrue(body.contains("<Channel>Master</Channel>"))
            assertTrue(body.contains("xmlns:u=\"urn:schemas-upnp-org:service:RenderingControl:2\""))
            LanHttp.Response(200, "<u:GetVolumeResponse xmlns:u=\"urn:test\"><CurrentVolume>37</CurrentVolume></u:GetVolumeResponse>")
        }
        assertEquals(37, control.getVolume().getOrThrow())
    }

    @Test fun setVolumeSendsRequestedValueAndRejectsOutOfRange() {
        var requests = 0
        val control = RenderingControl(device) { _, body, action ->
            requests++
            assertTrue(action.endsWith("#SetVolume"))
            assertTrue(body.contains("<DesiredVolume>73</DesiredVolume>"))
            LanHttp.Response(200, "<response/>")
        }
        assertTrue(control.setVolume(73).isSuccess)
        assertTrue(control.setVolume(-1).isFailure)
        assertTrue(control.setVolume(101).isFailure)
        assertEquals(1, requests)
    }

    @Test fun errorsAreReportedForMissingServiceFaultAndMalformedResponse() {
        assertTrue(RenderingControl(DlnaDevice("TV", "http://tv", "http://tv/av", null, null)) { _, _, _ -> error("unexpected") }.getVolume().isFailure)
        assertTrue(RenderingControl(device) { _, _, _ -> LanHttp.Response(500, "error") }.setVolume(1).isFailure)
        assertTrue(RenderingControl(device) { _, _, _ -> LanHttp.Response(200, "<s:Fault>error</s:Fault>") }.setVolume(1).isFailure)
        assertTrue(RenderingControl(device) { _, _, _ -> LanHttp.Response(200, "<CurrentVolume>bad</CurrentVolume>") }.getVolume().isFailure)
    }
}
