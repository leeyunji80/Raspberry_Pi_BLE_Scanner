package com.team8.soundwalk.ble

import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityTrackerTest {
    private val ids = listOf("a", "b")

    private fun reading(id: String, at: Long = 0, temp: Float = 20f) =
        SensorReading(id, temp, 50f, null, null, null, at, Source.BLE)

    /** EMA 영향 없이 level 을 보려고 alpha=1 */
    private fun tracker() = ProximityTracker(ids, filter = RssiFilter(alpha = 1f))

    @Test
    fun levelMapsRssiLinearly() {
        val t = tracker()
        t.onAdvertisement("a", -55, reading("a"), nowMs = 0)  // 강함 → 1.0
        t.onAdvertisement("b", -90, reading("b"), nowMs = 0)  // 약함 → 0.0
        assertEquals(1f, t.levelFor("a", 0), 0.001f)
        assertEquals(0f, t.levelFor("b", 0), 0.001f)
        t.onAdvertisement("b", -72, reading("b"), nowMs = 0)  // 중간
        assertEquals((-72f + 90f) / 35f, t.levelFor("b", 0), 0.01f)
    }

    @Test
    fun levelFadesOutAfterSignalLost() {
        val t = tracker()
        t.onAdvertisement("a", -55, reading("a"), nowMs = 0)
        assertEquals(1f, t.levelFor("a", 6_000), 0.001f)    // 아직 유지(광고 주기 약 2초)
        assertEquals(0.5f, t.levelFor("a", 8_000), 0.001f)  // 페이드 중
        assertEquals(0f, t.levelFor("a", 10_000), 0.001f)   // 사라짐
    }

    @Test
    fun unseenSensorHasZeroLevel() {
        assertEquals(0f, tracker().levelFor("a", 0), 0f)
    }

    @Test
    fun nearestSwitchesOnlyWithHysteresis() {
        val t = tracker()
        t.onAdvertisement("a", -60, reading("a"), 0)
        t.onAdvertisement("b", -80, reading("b"), 0)
        assertEquals("a", t.snapshot(0).user.nearestSensorId)

        // b 가 a 보다 5dB 강해짐(마진 6dB 미만) → 유지
        t.onAdvertisement("a", -70, reading("a"), 100)
        t.onAdvertisement("b", -65, reading("b"), 100)
        assertEquals("a", t.snapshot(100).user.nearestSensorId)

        // b 가 a 보다 10dB 강해짐 → 전환
        t.onAdvertisement("b", -60, reading("b"), 200)
        assertEquals("b", t.snapshot(200).user.nearestSensorId)
    }

    @Test
    fun noNearestWhenNothingAudible() {
        assertNull(tracker().snapshot(0).user.nearestSensorId)
    }

    @Test
    fun keepsOnlyNewerReadings() {
        val t = tracker()
        t.onAdvertisement("a", -60, reading("a", at = 2_000, temp = 21f), 0)
        t.onReading(reading("a", at = 1_000, temp = 10f)) // 더 오래된 서버값 → 무시
        assertEquals(21f, t.snapshot(0).sensors.first { it.sensorId == "a" }.reading!!.tempC)
        t.onReading(reading("a", at = 3_000, temp = 22f)) // 더 최신 → 반영
        assertEquals(22f, t.snapshot(0).sensors.first { it.sensorId == "a" }.reading!!.tempC)
    }

    @Test
    fun staleMinutesComesFromMeasurementTime() {
        val t = tracker()
        t.onAdvertisement("a", -60, reading("a", at = 0), 0)
        val s = t.snapshot(nowMs = 5 * 60_000L).sensors.first { it.sensorId == "a" }
        assertEquals(5, s.staleMinutes)
        assertTrue(t.snapshot(0).sensors.first { it.sensorId == "b" }.staleMinutes == null)
    }
}
