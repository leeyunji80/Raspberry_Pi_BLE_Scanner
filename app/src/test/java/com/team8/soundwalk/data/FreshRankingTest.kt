package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.MockSensor
import org.junit.Assert.assertEquals
import org.junit.Test

/** 2026-11-25 서버 지도: 지금 갱신 중인 센서(10~14℃)와 아침에 멈춘 센서(5℃)가 섞여 있었다. */
class FreshRankingTest {
    private fun s(id: String, temp: Float, stale: Int, bad: Boolean = false) =
        MockSensor(id, id, id, temp, -1, 0f, stale, 0f, 0f, bad = bad)

    @Test fun `순위와 가장 따뜻한·추운 곳은 지금 갱신 중인 센서로만 정한다`() {
        val c = Campus(listOf(s("x06", 14f, 0), s("x20", 10f, 0), s("x04", 5f, 4), s("x05", 5f, 23), s("x32", 73f, 2000, bad = true)), real = true)
        assertEquals("x06", c.warmest?.id)
        assertEquals("x20", c.coldest?.id)
        assertEquals(4.35f, c.average, 0.001f)
        assertEquals(2, c.usableCount)
    }

    @Test fun `지금 갱신 중인 센서가 없으면 온도 순위를 표시하지 않는다`() {
        val c = Campus(listOf(s("x04", 5f, 4), s("x05", 7f, 23), s("x09", -50f, 2000, bad = true)), real = true)
        assertEquals(null, c.warmest)
        assertEquals(null, c.coldest)
        assertEquals(0, c.usableCount)
    }
}
