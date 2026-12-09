package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.Walk
import com.team8.soundwalk.mock.WalkPass
import com.team8.soundwalk.mock.walkAverage
import com.team8.soundwalk.mock.wrappedStats
import com.team8.soundwalk.network.MapItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 캠퍼스 랩드(FR-REC-04)의 숫자가 걷기 기록과 맞는지. */
class WrappedStatsTest {
    private val now = CampusMapper.parseTime("Tue Dec 08 12:00:00 2026")!!
    private fun item(sensor: String, t: Int) =
        MapItem(sensor, 36.62 + sensor.takeLast(2).toInt() * 0.001, 127.45, t.toDouble(), 600, "Tue Dec 08 11:50:00 2026", true, "direct")
    private val campus = Campus(CampusMapper.toSensors(listOf(item("sensor 18", 20), item("sensor 20", 22)), now)!!, real = true)

    private fun walk(id: String, genre: String, seconds: Int, vararg passes: Pair<String, Float>) = Walk(
        id, "걷기 $id", "2026-12-0${id.last()}", "12:00", genre, seconds,
        passes.map { it.first }, 0f, false,
        passes = passes.map { (s, t) -> WalkPass(s, 0L, t, 600, "CO2") },
    )

    private val walks = listOf(
        walk("w1", "jazz", 600, "x18" to 20f, "x20" to 22f),
        walk("w2", "hiphop", 300, "x18" to 10f),
        walk("w3", "ballad", 120), // 센서를 하나도 못 들은 걷기
    )

    @Test fun `걸은 시간과 횟수는 모든 걷기를 더한다`() {
        val s = campus.wrappedStats(walks, heardCount = 2)
        assertEquals(1020, s.totalSeconds)
        assertEquals(3, s.count)
        assertEquals(2, s.heardCount)
    }

    @Test fun `가장 많이 들은 센서는 그 센서를 들은 걷기 수 순서다`() {
        val top = campus.wrappedStats(walks, 2).top
        assertEquals(listOf("x18" to 2, "x20" to 1), top.map { it.first.id to it.second })
    }

    @Test fun `가장 추웠던 걷기는 센서를 들은 걷기 중에서 고른다`() {
        val s = campus.wrappedStats(walks, 2)
        assertEquals("w2", s.coldest?.id)
        assertTrue(campus.walkAverage(s.coldest!!).isFinite())
    }

    @Test fun `가장 많이 들은 장르는 걷기 시간이 가장 긴 장르다`() {
        val s = campus.wrappedStats(walks, 2)
        assertEquals("jazz", s.favorite)
        assertEquals("jazz" to 600, s.genres.first().let { it.first to it.third })
    }

    @Test fun `걷기 기록이 없어도 계산이 멈추지 않는다`() {
        val s = campus.wrappedStats(emptyList(), 0)
        assertEquals(0, s.totalSeconds)
        assertTrue(s.top.isEmpty())
        assertNull(s.coldest)
    }
}
