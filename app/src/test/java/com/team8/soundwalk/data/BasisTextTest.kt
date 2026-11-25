package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.mock.fmtMeasured
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BasisTextTest {
    private val now = CampusMapper.parseTime("Wed Nov 25 11:43:00 2026")!!
    private fun s(id: String, temp: Float, stale: Int, at: String) =
        MockSensor(id, id, id, temp, -1, 0f, stale, 0f, 0f, measuredAtMs = CampusMapper.parseTime(at))

    @Test fun `측정 시각은 오늘이면 시각만, 다른 날이면 날짜도`() {
        assertEquals("11:42", fmtMeasured(CampusMapper.parseTime("Wed Nov 25 11:42:35 2026")!!, now))
        assertEquals("11/24 12:20", fmtMeasured(CampusMapper.parseTime("Tue Nov 24 12:20:33 2026")!!, now))
    }

    @Test fun `기준 문구에 곳 수와 측정 시각 범위가 들어간다`() {
        val c = Campus(listOf(
            s("x06", 14f, 0, "Wed Nov 25 11:41:35 2026"),
            s("x20", 10f, 0, "Wed Nov 25 11:42:35 2026"),
            s("x04", 5f, 4, "Wed Nov 25 07:30:01 2026"),
        ), real = true)
        assertEquals("1시간 안에 갱신된 2곳 기준 · 11:41~11:42 측정", c.basisText(now))
    }

    @Test fun `갱신 중인 센서가 없으면 최근 값 기준이라고 밝힌다`() {
        val c = Campus(listOf(s("x04", 5f, 4, "Wed Nov 25 07:30:01 2026")), real = true)
        assertEquals("지금 갱신 중인 센서가 없어 최근 값 1곳 기준 · 07:30 측정", c.basisText(now))
    }

    @Test fun `목업이면 기준 문구가 없다`() {
        assertNull(Campus(listOf(s("s1", 9f, 0, "Wed Nov 25 11:41:35 2026"))).basisText(now))
    }
}
