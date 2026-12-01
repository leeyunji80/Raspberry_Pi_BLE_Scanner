package com.team8.soundwalk.music

import com.team8.soundwalk.data.Fix
import com.team8.soundwalk.data.GenreSegment
import com.team8.soundwalk.data.SpeedEstimator
import com.team8.soundwalk.data.WalkRepository
import com.team8.soundwalk.preprocess.InputSmoother
import com.team8.soundwalk.ui.withRo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** 설계 문서 v2 의 음악·전처리 규칙(5.5절, SG, DP)을 확인한다. */
class DesignRulesTest {
    private fun render(c: SynthCore, seconds: Float): FloatArray = FloatArray((c.sampleRate * seconds).toInt()).also { c.render(it, it.size) }
    private fun rms(x: FloatArray, from: Int = x.size / 2) = sqrt(x.drop(from).map { it * it }.average().toFloat())

    @Test fun `5개 장르 모두 소리가 나고 터지지 않는다(SG-1)`() {
        for (g in listOf("ballad", "hiphop", "jazz", "pop", "indie")) {
            val out = render(SynthCore(seed = 3).apply { genre = g; levels = mapOf("s1" to 1f); params = mapOf("rank" to 1f) }, 5f)
            assertTrue("$g 무음", out.any { abs(it) > 0.02f })
            assertTrue("$g 터짐", out.all { abs(it) <= 1f && !it.isNaN() })
        }
    }

    @Test fun `빠르기는 장르 범위 안에서 걷는 속도를 따른다(SG-9)`() {
        // 2026-12-01 v2: 장르 연주 관행과 걷기 동기화 구간(106~130BPM)에 맞춰 조정(docs/음악엔진_설계.md 4절)
        val expected = mapOf("ballad" to (62 to 76), "hiphop" to (84 to 96), "jazz" to (100 to 126), "pop" to (100 to 128), "indie" to (92 to 116))
        for ((g, range) in expected) {
            fun bpmAt(tempo: Float) = SynthCore().apply { genre = g; params = mapOf("tempo" to tempo) }.also { render(it, 0.1f) }.bpm()
            assertEquals(range.first.toDouble(), bpmAt(0f), 0.01)
            assertEquals(range.second.toDouble(), bpmAt(1f), 0.01)
            assertEquals((range.first + range.second) / 2.0, bpmAt(0.5f), 0.01) // 위치를 못 얻으면 중간 BPM
        }
    }

    @Test fun `순위 상중하에 따라 레이어가 3·2·1개(SG-6)`() {
        for ((rank, layers) in listOf(1f to 3, 0.5f to 2, 0f to 1)) {
            val c = SynthCore().apply { params = mapOf("rank" to rank) }
            render(c, 0.1f)
            assertEquals(layers, c.layers())
        }
    }

    @Test fun `연속 변수는 마디마다 최대 0_2 씩만 움직인다(SG-12)`() {
        val c = SynthCore().apply { genre = "pop"; params = mapOf("temp" to 0f) }
        render(c, 0.1f) // 첫 마디: 바로 적용
        assertEquals(0f, c.applied("temp"), 0.001f)
        c.params = mapOf("temp" to 1f)
        val barSec = 240f / c.bpm().toFloat() // 4박(16분음표 16칸)
        render(c, barSec * 1.05f)
        assertEquals(0.2f, c.applied("temp"), 0.001f)
    }

    @Test fun `CO2 가 높으면 반주가 어두워진다(SG-5)`() {
        fun level(co2: Float) = rms(render(SynthCore(seed = 4).apply { genre = "ballad"; levels = mapOf("s1" to 1f); params = mapOf("rank" to 1f, "co2" to co2) }, 8f))
        assertTrue(level(1f) < level(0f))
    }

    @Test fun `한 번 들은 구역은 센서가 끊겨도 유지되고 처음에는 무음이다(QR-01)`() {
        val silent = rms(render(SynthCore(seed = 5).apply { levels = emptyMap(); hold = 0f }, 4f))
        val held = rms(render(SynthCore(seed = 5).apply { levels = emptyMap(); hold = 0.3f }, 4f))
        assertTrue(silent < 0.001f)
        assertTrue(held > 0.003f)
    }

    @Test fun `측정값을 음악 변수로 바꾼다(DP-5)`() {
        val p = MusicParams.of(MusicInput(15f, 1200, 0.6f, -0.7f, 30, 1, 9, 7.5f, false, null, 13))
        assertEquals(0.5f, p["temp"]!!, 0.001f)     // 0~30℃
        assertEquals(0.5f, p["co2"]!!, 0.001f)      // 400~2000ppm
        assertEquals(1f, p["diff"]!!)               // +0.5℃ 넘음 → 밝음
        assertEquals(0f, p["trend"]!!)              // -0.5℃ 이하 → 하행
        assertEquals(1f, p["co2trend"]!!)           // 증가
        assertEquals(1f, p["rank"]!!)               // 1위 → 상
        assertEquals(0.5f, p["range"]!!, 0.001f)    // 0~15℃
        assertEquals(0.5f, p["tempo"]!!)            // 속도 모름 → 중간
        assertEquals(1f / 3, p["tod"]!!, 0.001f)    // 13시 → 낮
        assertEquals(0.5f, MusicParams.threeLevel(0.4f))
        assertEquals(0f, MusicParams.rankTier(9, 9))
    }

    @Test fun `장르 이름 받침에 맞춰 로 으로를 붙인다`() {
        assertEquals("힙합으로", withRo("힙합"))
        assertEquals("재즈로", withRo("재즈"))
        assertEquals("발라드로", withRo("발라드"))
        assertEquals("팝으로", withRo("팝"))
        assertEquals("인디로", withRo("인디"))
    }

    @Test fun `음악 입력은 최근 5개 유효값의 이동평균이다(DP-3)`() {
        val s = InputSmoother()
        (1..7).forEach { s.add("s1", it * 1000L, it.toFloat() + 10, 500 + it) }
        s.add("s1", 7000L, 99f, 9999) // 같은 시각은 한 번만
        assertEquals(15f, s.temp("s1")!!, 0.001f) // 13..17 평균
        assertEquals(505, s.co2("s1"))
        s.add("s2", 1L, 200f, 100) // 범위 밖은 제외(DP-1)
        assertNull(s.temp("s2"))
    }

    @Test fun `걷는 속도는 최근 5개 이동평균이고 오래되면 모른다(SG-9)`() {
        val e = SpeedEstimator()
        listOf(1f, 1f, 1f, 1f, 1f, 2f).forEachIndexed { i, v -> e.add(Fix(36.6, 127.4, 5f, i * 2000L), v) }
        assertEquals(1.2f, e.speed(10_000L)!!, 0.001f)
        assertNull(e.speed(30_000L))
    }

    @Test fun `대표 장르는 가장 오래 들은 장르, 동률이면 마지막 구간(6_6절)`() {
        assertEquals("jazz", WalkRepository.mainGenre(listOf(GenreSegment("hiphop", 0), GenreSegment("jazz", 1000)), 5000))
        assertEquals("jazz", WalkRepository.mainGenre(listOf(GenreSegment("hiphop", 0), GenreSegment("jazz", 1000)), 2000))
        val segs = listOf(GenreSegment("pop", 10), GenreSegment("indie", 20))
        assertEquals(segs, WalkRepository.decode(WalkRepository.encode(segs)))
    }
}
