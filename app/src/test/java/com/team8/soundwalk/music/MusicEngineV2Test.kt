package com.team8.soundwalk.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/** 음악 엔진 v2(샘플·작곡 규칙, docs/음악엔진_설계.md)와 12/01 논리 수정을 확인한다. */
class MusicEngineV2Test {
    private val genres = listOf("ballad", "hiphop", "jazz", "pop", "indie")

    private fun rawDir(): File = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }
    private val bank: SampleBank by lazy { SampleBank.fromDir(rawDir()) }

    private fun render(c: SynthCore, seconds: Float) = FloatArray((c.sampleRate * seconds).toInt()).also { c.render(it, it.size) }
    private fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Float {
        var s = 0.0
        for (i in from until to) s += x[i] * x[i]
        return sqrt(s / (to - from)).toFloat()
    }

    @Test fun `선율 리듬 틀은 2마디 32칸이고 1박 이상 쉰다(M5)`() {
        for ((g, list) in SynthCore.TEMPLATES) for (t in list) {
            assertEquals("$g $t", 32, t.length)
            val wrap = t + t
            var best = 0
            var run = 0
            for (ch in wrap) { run = if (ch == '.') run + 1 else 0; best = maxOf(best, run) }
            assertTrue("$g 쉼 없음: $t", best >= 4)
        }
        for ((g, t) in SynthCore.CADENCE) assertEquals(g, 16, t.length)
    }

    @Test fun `res raw 의 샘플을 모두 읽는다`() {
        val names = SampleManifest.ENTRIES.map { it.instrument }.toSet()
        for (n in names) assertTrue("$n 없음", bank.has(n))
        for (e in SampleManifest.ENTRIES) assertTrue("${e.file}.wav 없음", File(rawDir(), "${e.file}.wav").exists())
        // 가장 가까운 기준음을 고른다
        assertEquals(60.0, bank.zone("piano", 62.0)!!.rootMidi, 0.001)
        assertEquals(66.0, bank.zone("piano", 64.0)!!.rootMidi, 0.001)
        assertEquals(32000, bank.zone("sax", 60.0)!!.rate)
    }

    @Test fun `WAV 를 쓰고 다시 읽으면 같은 값(스테레오는 평균)`() {
        val out = ByteArrayOutputStream()
        Wav.write16(out, floatArrayOf(0.5f, -0.5f, 0.25f, 0.25f), 22050, 2)
        val (pcm, rate) = Wav.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(22050, rate)
        assertEquals(2, pcm.size)
        assertEquals(0f, pcm[0], 0.001f)
        assertEquals(0.25f, pcm[1], 0.001f)
    }

    @Test fun `샘플로 5개 장르 모두 소리가 나고 터지지 않으며 센서가 없으면 무음`() {
        for (g in genres) {
            val loud = render(SynthCore(seed = 3, bank = bank).apply { genre = g; levels = mapOf("s1" to 1f); params = mapOf("rank" to 1f) }, 8f)
            assertTrue("$g 무음", loud.any { abs(it) > 0.05f })
            assertTrue("$g 터짐", loud.all { abs(it) <= 1f && !it.isNaN() })
            val r = rms(loud, loud.size / 4)
            assertTrue("$g 너무 작음 $r", r > 0.03f)
            assertTrue("$g 너무 큼 $r", r < 0.4f)
            val silent = render(SynthCore(seed = 3, bank = bank).apply { genre = g; levels = emptyMap() }, 3f)
            assertTrue("$g 센서 없이 소리", rms(silent) < 0.0005f)
        }
    }

    @Test fun `같은 시드와 샘플이면 같은 연주`() {
        fun take(seed: Int) = render(SynthCore(seed = seed, bank = bank).apply { genre = "jazz"; levels = mapOf("s" to 1f); params = mapOf("rank" to 1f) }, 2f).toList()
        assertEquals(take(11), take(11))
    }

    private fun melody(g: String, p: Map<String, Float>, seed: Int, bars: Int): List<List<Int>> {
        val c = SynthCore(seed = seed).apply { genre = g; params = p }
        val perBar = ArrayList<MutableList<Int>>()
        var curBar = ArrayList<Int>()
        var strongTotal = 0
        var strongChord = 0
        c.melodyTrace = { midi, step, pcs ->
            curBar += midi
            if (step % 8 == 0) { strongTotal++; if (Math.floorMod(midi, 12) in pcs) strongChord++ }
        }
        render(c, 0.01f)
        val barLen = 240.0 / c.bpm() * c.sampleRate
        var done = (0.01f * c.sampleRate).toDouble()
        for (b in 0 until bars) {
            val end = (b + 1) * barLen - 1
            val n = (end - done).toInt()
            if (b > 0) { perBar += curBar; curBar = ArrayList() }
            c.render(FloatArray(n), n)
            done += n
        }
        perBar += curBar
        assertTrue("$g 강박 화음음 비율 $strongChord/$strongTotal", strongTotal == 0 || strongChord >= strongTotal * 0.85)
        return perBar
    }

    @Test fun `선율은 강박에 화음음을 두고 프레이즈 음역이 넓지 않다(M1, M4)`() {
        for (g in genres) for (seed in 1..4) {
            val bars = melody(g, mapOf("rank" to 1f), seed, 16)
            for (k in bars.indices step 2) {
                val two = bars[k] + bars.getOrElse(k + 1) { emptyList() }
                if (two.size >= 2) assertTrue("$g 2마디 음역 ${two.max() - two.min()}", two.max() - two.min() <= 16)
            }
            val notes = bars.flatten()
            val small = notes.zipWithNext().count { (x, y) -> abs(x - y) <= 4 }
            assertTrue("$g 순차 진행 비율", small >= (notes.size - 1) * 0.6)
        }
    }

    @Test fun `온도가 높으면 선율 음역이 올라간다(SG-2)`() {
        for (g in genres) {
            fun mean(t: Float) = (1..3).flatMap { melody(g, mapOf("rank" to 1f, "temp" to t), it, 8).flatten() }.average()
            assertTrue(g, mean(1f) > mean(0f) + 3)
        }
    }

    @Test fun `온도가 오르는 중이면 악절이 올라가고 내리는 중이면 내려간다(SG-4)`() {
        for (g in genres) {
            fun drift(trend: Float): Double = (1..6).sumOf { seed ->
                val bars = melody(g, mapOf("rank" to 1f, "trend" to trend), seed, 8)
                val a = (bars[0] + bars[1]).average()
                val b = (bars[4] + bars[5]).average()
                if (a.isNaN() || b.isNaN()) 0.0 else b - a
            }
            assertTrue("$g 상승 ${drift(1f)}", drift(1f) > 0)
            assertTrue("$g 하강 ${drift(0f)}", drift(0f) < 0)
        }
    }

    @Test fun `알림으로 줄인 소리는 포커스가 돌아오면 원래 크기로 돌아온다`() {
        val a = SynthCore(seed = 8).apply { genre = "pop"; levels = mapOf("s" to 1f); params = mapOf("rank" to 1f) }
        val b = SynthCore(seed = 8).apply { genre = "pop"; levels = mapOf("s" to 1f); params = mapOf("rank" to 1f); duck = 0.35f }
        val a1 = render(a, 3f)
        val b1 = render(b, 3f)
        assertTrue(rms(b1, b1.size / 2) < rms(a1, a1.size / 2) * 0.5f)
        b.duck = 1f
        val a2 = render(a, 3f)
        val b2 = render(b, 3f)
        assertEquals(rms(a2, a2.size / 2), rms(b2, b2.size / 2), rms(a2, a2.size / 2) * 0.02f)
    }

    @Test fun `센서를 놓친 뒤 유지 소리는 30초 뒤 15초 동안 줄어 꺼진다(QR-01)`() {
        assertEquals(0f, HoldPolicy.levelAfter(null))
        assertEquals(0f, HoldPolicy.levelAfter(-5))
        assertEquals(HoldPolicy.HOLD_LEVEL, HoldPolicy.levelAfter(0))
        assertEquals(HoldPolicy.HOLD_LEVEL, HoldPolicy.levelAfter(30_000))
        assertEquals(HoldPolicy.HOLD_LEVEL / 2, HoldPolicy.levelAfter(37_500), 0.001f)
        assertEquals(0f, HoldPolicy.levelAfter(45_000))
        assertEquals(0f, HoldPolicy.levelAfter(3_600_000))
    }

    /**
     * 들어 보기용 샘플 만들기. 환경 변수 SOUNDWALK_RENDER_DIR 이 있을 때만 그 폴더에 장르별 30초 WAV(44.1kHz 스테레오)를 쓴다.
     * 가정한 날씨: 12월 초 맑은 오후 2시, 지금 구역 6.5℃(캠퍼스 평균보다 0.9℃ 높음), 1시간 사이 0.8℃ 오름,
     * eCO2 520ppm(1시간 변화 -10ppm), 34대 중 3위, 일교차 9℃, 걷는 속도 1.3m/s, 센서 바로 옆(level 1).
     */
    @Test fun `장르별 들어 보기 샘플`() {
        val dir = System.getenv("SOUNDWALK_RENDER_DIR") ?: return
        val out = File(dir).apply { mkdirs() }
        val input = MusicInput(
            tempC = 6.5f, co2 = 520, diffC = 0.9f, d1hTemp = 0.8f, d1hCo2 = -10, rank = 3, sensorCount = 34,
            dailyRange = 9f, stale = false, speedMps = 1.3f, hour = 14,
        )
        val p = MusicParams.of(input)
        for (g in genres) {
            val c = SynthCore(seed = 2026, bank = bank).apply { genre = g; levels = mapOf("s" to 1f); params = p; volume = 0.85f }
            val frames = c.sampleRate * 30
            val pcm = FloatArray(frames * 2)
            c.renderStereo(pcm, frames)
            val fade = c.sampleRate * 2
            for (i in 0 until fade) {
                val k = 1f - i.toFloat() / fade
                val f = frames - fade + i
                pcm[2 * f] *= k; pcm[2 * f + 1] *= k
            }
            File(out, "soundwalk_${g}.wav").outputStream().use { Wav.write16(it, pcm, c.sampleRate, 2) }
            println("$g: ${"%.1f".format(c.bpm())} BPM, 레이어 ${c.layers()}, RMS ${"%.3f".format(rms(pcm))}, 최대 ${"%.3f".format(pcm.maxOf { abs(it) })}")
        }
        assertNotNull(out.listFiles())
    }
}
