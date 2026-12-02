package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.MockSensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 주변 온도 = 기준 기온 + (센서 보정 온도 − 캠퍼스 평균) (방법 A, 2026-12-02) */
class AroundTempTest {
    // 보정표에 없는 센서는 같은 공통 편차를 빼므로, 원시값 차이가 그대로 남는다.
    private fun s(id: String, t: Float) = MockSensor(id, id.removePrefix("x"), id, t, -1, 0f, 0, 0f, 0f)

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
