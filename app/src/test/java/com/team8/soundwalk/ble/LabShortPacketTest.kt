package com.team8.soundwalk.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 2026-11-25 현장: 연구실 센서(sensor 04, 06 등)가 4바이트 Service Data 로 광고했다. */
class LabShortPacketTest {
    private val parser = AdvParser(SensorRegistry.default())

    private fun le(a: Int, b: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(a.toShort()).putShort(b.toShort()).array()

    @Test fun `4바이트 패킷은 CO2 와 기온을 읽고 시각은 수신 시각을 쓴다`() {
        val r = parser.parse("sensor 04", "AA:BB:CC:DD:EE:01", -65, le(640, 1437), 5_000L)
        val ad = (r as AdvParser.Result.Ok).ad
        assertEquals("sensor 04", ad.sensorId)
        assertEquals(640, ad.reading.eco2Ppm)
        assertEquals(14.37f, ad.reading.tempC!!, 0.001f)
        assertEquals(5_000L, ad.reading.measuredAtMs)
    }

    @Test fun `5~7바이트는 여전히 오류`() {
        for (n in 5..7) assertTrue(parser.parse("sensor 04", "A", -70, ByteArray(n), 0L) is AdvParser.Result.BadLength)
    }

    @Test fun `기온이 먼저인 순서로 광고해도 말이 되면 읽는다`() {
        // 기온 14.37(1437) 이 앞, CO2 640 이 뒤. 기본 순서로 읽으면 CO2=1437, 기온=6.40 으로 둘 다 말이 되므로 기본 순서가 우선이다.
        // 기본 순서가 말이 안 되는 값일 때만 대안을 쓴다: 앞 2바이트 = 기온 -5.00(-500), 뒤 = CO2 800
        val bytes = le(-500, 800)
        val r = parser.parse("sensor 06", "A", -70, bytes, 0L)
        val ad = (r as AdvParser.Result.Ok).ad
        assertEquals(800, ad.reading.eco2Ppm)
        assertEquals(-5.0f, ad.reading.tempC!!, 0.001f)
    }

    @Test fun `어느 순서로도 말이 안 되면 원본을 남긴다`() {
        val r = parser.parse("sensor 06", "A", -70, le(0, 0), 0L)
        assertTrue(r is AdvParser.Result.Implausible)
        assertNull((r as? AdvParser.Result.Ok))
    }
}
