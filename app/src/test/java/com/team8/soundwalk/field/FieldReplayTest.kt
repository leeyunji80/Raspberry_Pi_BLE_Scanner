package com.team8.soundwalk.field

import com.team8.soundwalk.ble.AdvParser
import com.team8.soundwalk.ble.ProximityTracker
import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.data.CampusMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-11-25 11:19 현장에서 실제로 받은 패킷으로 수신 → 소리 크기까지 재현한다. */
class FieldReplayTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private val opensrc1 = hex("A4 04 86 0E 01 00 00 90 01 CD 45 06 6B")

    @Test fun `현장 opensrc1 패킷이 소리 크기로 이어진다`() {
        val registry = SensorRegistry.default()
        val parser = AdvParser(registry)
        val tracker = ProximityTracker(registry.all.map { it.id })
        val r = parser.parse("opensrc1", "88:A2:9E:9B:5F:09", -70, opensrc1, 1_000L)
        val ad = (r as AdvParser.Result.Ok).ad
        assertEquals(11.88f, ad.reading.tempC!!, 0.001f)
        tracker.onAdvertisement(ad.sensorId, ad.rssi, ad.reading, 1_000L)
        val snap = tracker.snapshot(1_500L)
        val st = snap.sensors.first { it.sensorId == "opensrc1" }
        assertEquals("s1", CampusMapper.campusIdOfBle(st.sensorId))
        assertTrue("level=${st.level}", st.level > 0.5f)
        assertEquals("opensrc1", snap.user.nearestSensorId)
    }
}

class FieldAllZeroTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @org.junit.Test fun `opensrc3 의 전부 0 인 패킷은 값 없음으로 본다`() {
        val parser = com.team8.soundwalk.ble.AdvParser(com.team8.soundwalk.ble.SensorRegistry.default())
        val r = parser.parse("opensrc3", "B8:27:EB:D3:40:06", -84, hex("00 00 00 00 00 00 00 00 00 D7 45 06 6B"), 0L)
        val reading = (r as com.team8.soundwalk.ble.AdvParser.Result.Ok).ad.reading
        org.junit.Assert.assertNull(reading.tempC)
        org.junit.Assert.assertNull(reading.humidity)
        org.junit.Assert.assertNull(reading.aqi)
        org.junit.Assert.assertNull(reading.tvocPpb)
        org.junit.Assert.assertNull(reading.eco2Ppm)
    }
}
