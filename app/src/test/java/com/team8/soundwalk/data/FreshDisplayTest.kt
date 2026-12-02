package com.team8.soundwalk.data

import com.team8.soundwalk.mock.BASE_SENSORS
import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.network.MapItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 홈·지도에 오래된 값이나 예시 값을 "지금 온도"처럼 보여 주지 않는지(12/02 팀 회의에서 찾은 문제). */
class FreshDisplayTest {
    private val now = CampusMapper.parseTime("Tue Nov 10 12:00:00 2026")!!
    private fun item(sensor: String, t: Int, time: String, fresh: Boolean) =
        MapItem(sensor, 36.62 + sensor.takeLast(2).toInt() * 0.001, 127.45, t.toDouble(), 600, time, fresh, "direct")

    @Test fun `서버가 fresh 라고 해도 측정이 1시간보다 오래됐으면 오래된 데이터다`() {
        val s = CampusMapper.toSensors(listOf(item("sensor 18", 15, "Tue Nov 10 09:30:00 2026", fresh = true)), now)!!
        assertEquals(2, s[0].staleHours)
        assertFalse(s[0].usable)
    }

    @Test fun `1시간 안의 측정은 지금 값이다`() {
        val s = CampusMapper.toSensors(listOf(item("sensor 18", 15, "Tue Nov 10 11:20:00 2026", fresh = true)), now)!!
        assertEquals(0, s[0].staleHours)
        assertTrue(s[0].usable)
    }

    @Test fun `갱신된 센서가 하나도 없으면 온도를 보여 주지 않는다`() {
        val stale = CampusMapper.toSensors(listOf(
            item("sensor 18", 15, "Tue Nov 10 06:00:00 2026", fresh = false),
            item("sensor 19", 16, "Tue Nov 10 07:00:00 2026", fresh = false),
        ), now)!!
        assertFalse(Campus(stale, real = true).hasFresh)
    }

    @Test fun `서버 값을 받기 전의 예시 센서는 지금 값이 아니다`() {
        assertFalse(Campus(BASE_SENSORS, real = false).hasFresh)
    }
}
