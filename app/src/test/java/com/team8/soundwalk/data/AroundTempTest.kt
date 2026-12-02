package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.LiveValue
import com.team8.soundwalk.mock.MockSensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** 주변 온도 = 기준 기온 + (센서 보정 온도 − 캠퍼스 평균) (방법 A, 2026-12-02) */
class AroundTempTest {
    // 보정표에 없는 센서는 같은 공통 편차를 빼므로, 원시값 차이가 그대로 남는다.
    private fun s(id: String, t: Float) = MockSensor(id, id.removePrefix("x"), id, t, -1, 0f, 0, 0f, 0f)

    @Test fun rejectedTemperatureUsesWeatherAndStaysOutOfRanking() {
        val base = Campus(listOf(s("s4", 20f), s("x90", 21f), s("x91", 19f)), real = true, refTemp = 13.6f)
        val live = LiveValue(73f, null, 1547, "eCO2", null, null, 1L, 0, true)
        val c = base.withLive(mapOf("s4" to live))
        assertFalse(c.sensor("s4").usable)
        assertEquals("x90", c.warmest?.id)
        assertEquals(2, c.usableCount)
        assertNull(c.differenceOf(c.calibratedTemperature("s4")))
        assertEquals(13.6f, c.aroundTemp("s4"), 0.01f)
        assertEquals("온도 측정값 확인 필요", c.place("s4"))
    }

    @Test fun missingLiveTemperatureDoesNotMakeInvalidServerTemperatureFresh() {
        val base = Campus(listOf(s("s4", 73f).copy(bad = true, staleHours = 2, measuredAtMs = 1L)), real = true, refTemp = 13.6f)
        val live = LiveValue(null, null, 1547, "eCO2", null, null, 100L, 0, false)
        val c = base.withLive(mapOf("s4" to live))
        assertFalse(c.hasFresh)
        assertNull(c.warmest)
        assertEquals(2, c.sensor("s4").staleHours)
        assertEquals(1L, c.sensor("s4").measuredAtMs)
        assertEquals(13.6f, c.aroundTemp("s4"), 0.01f)
    }

    @Test fun `공통 발열 편향은 사라지고 센서 사이 차이만 남는다`() {
        val c = Campus(listOf(s("x90", 30f), s("x91", 25f), s("x92", 20f)), real = true, refTemp = 5f)
        assertEquals(5f, c.aroundAverage, 0.01f)
        assertEquals(10f, c.aroundTemp("x90"), 0.01f)  // 평균보다 5℃ 높음
        assertEquals(5f, c.aroundTemp("x91"), 0.01f)
        assertEquals(0f, c.aroundTemp("x92"), 0.01f)
    }

    @Test fun `기준 기온을 모르면 센서 보정값을 쓴다`() {
        val c = Campus(listOf(s("x90", 30f), s("x91", 20f)), real = true, refTemp = null)
        assertEquals(c.sensor("x90").calibratedTemp, c.aroundTemp("x90"), 0.01f)
    }

    @Test fun `Open-Meteo 응답을 읽는다`() {
        val r = WeatherRepository.parse("""{"latitude":36.6,"current":{"time":"2026-12-02T15:15","interval":900,"temperature_2m":14.2}}""")!!
        assertEquals(14.2f, r.tempC, 0.001f)
        assertEquals("2026-12-02T15:15", r.time)
        assertNull(WeatherRepository.parse("""{"error":true}"""))
    }
}
