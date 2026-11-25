package com.team8.soundwalk.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SynthCoreTest {
    private fun rms(core: SynthCore, seconds: Float = 3f): Float {
        val n = (core.sampleRate * seconds).toInt()
        val out = FloatArray(n)
        core.render(out, n)
        val tail = out.takeLast(n / 2) // 앞쪽은 부드럽게 커지는 구간이라 뒤쪽만 잰다
        return sqrt(tail.map { it * it }.average().toFloat())
    }

    @Test fun `장르마다 소리가 나고 터지지 않는다`() {
        for (g in listOf("ballad", "hiphop", "jazz")) {
            val c = SynthCore(seed = 1).apply { genre = g; levels = mapOf("s1" to 1f) }
            val out = FloatArray(c.sampleRate * 4)
            c.render(out, out.size)
            assertTrue("$g 가 무음", out.any { abs(it) > 0.02f })
            assertTrue("$g 가 터짐", out.all { abs(it) <= 1f && !it.isNaN() })
        }
    }

    @Test fun `센서가 하나도 안 들리면 무음이다`() {
        for (g in listOf("ballad", "hiphop", "jazz")) {
            val c = SynthCore(seed = 2).apply { genre = g; levels = emptyMap() }
            assertTrue("$g 에서 소리가 남", rms(c, 4f) < 0.001f)
        }
        val zero = SynthCore(seed = 2).apply { genre = "hiphop"; levels = mapOf("s1" to 0f) }
        assertTrue(rms(zero, 4f) < 0.001f)
    }

    @Test fun `가까워질수록 점점 커진다`() {
        fun loud(level: Float) = rms(SynthCore(seed = 6).apply { genre = "hiphop"; levels = mapOf("s1" to level) }, 4f)
        assertTrue(loud(0.3f) > 0.001f)
        assertTrue(loud(0.3f) < loud(1f))
    }

    @Test fun `센서에 가까울수록 소리가 커진다`() {
        fun loud(level: Float) = rms(SynthCore(seed = 3).apply { genre = "hiphop"; levels = mapOf("s1" to level) }, 4f)
        assertTrue(loud(1f) > loud(0f) * 1.5f)
    }

    @Test fun `오래된 데이터는 먹먹해져 소리가 줄어든다`() {
        val fresh = rms(SynthCore(seed = 4).apply { genre = "hiphop"; levels = mapOf("s1" to 1f) })
        val stale = rms(SynthCore(seed = 4).apply { genre = "hiphop"; levels = mapOf("s1" to 1f); params = mapOf("stale" to 1f) })
        assertTrue(stale < fresh)
    }

    @Test fun `음소거하면 조용하다`() {
        val c = SynthCore(seed = 5).apply { levels = mapOf("s1" to 1f); muted = true }
        assertTrue(rms(c, 6f) < 0.01f)
    }

    @Test fun `같은 시드는 같은 소리`() {
        fun first(seed: Int) = FloatArray(4000).also { SynthCore(seed = seed).apply { genre = "jazz" }.render(it, it.size) }
        assertEquals(first(9).toList(), first(9).toList())
    }
}
