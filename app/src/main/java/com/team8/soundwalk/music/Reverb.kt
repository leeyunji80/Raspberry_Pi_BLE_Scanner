package com.team8.soundwalk.music

/**
 * 가벼운 스테레오 잔향(Freeverb 구조: 병렬 빗형 필터 + 직렬 전역통과 필터).
 * 지연 길이는 Freeverb 원본(44.1kHz 기준) 값을 표본화율에 맞춰 줄인다. 오른쪽은 [SPREAD] 만큼 길게 해 좌우를 넓힌다.
 */
class Reverb(sampleRate: Int, roomSize: Float = 0.78f, damp: Float = 0.45f) {
    private val scale = sampleRate / 44100.0
    private fun len(n: Int) = maxOf(8, (n * scale).toInt())

    private class Comb(size: Int, val feedback: Float, val damp: Float) {
        val buf = FloatArray(size); var idx = 0; var store = 0f
        fun process(x: Float): Float {
            val y = buf[idx]
            store = y * (1 - damp) + store * damp
            buf[idx] = x + store * feedback
            if (++idx >= buf.size) idx = 0
            return y
        }
    }

    private class Allpass(size: Int) {
        val buf = FloatArray(size); var idx = 0
        fun process(x: Float): Float {
            val b = buf[idx]
            val y = -x + b
            buf[idx] = x + b * 0.5f
            if (++idx >= buf.size) idx = 0
            return y
        }
    }

    private val fb = 0.7f + 0.28f * roomSize
    private val combL = COMBS.map { Comb(len(it), fb, damp) }
    private val combR = COMBS.map { Comb(len(it + SPREAD), fb, damp) }
    private val apL = ALLPASS.map { Allpass(len(it)) }
    private val apR = ALLPASS.map { Allpass(len(it + SPREAD)) }

    /** 입력(모노 합)을 넣으면 젖은 신호를 [outLR] (0: 왼쪽, 1: 오른쪽)에 쓴다. */
    fun process(input: Float, outLR: FloatArray) {
        val x = input * 0.015f * 8 / COMBS.size
        var l = 0f; var r = 0f
        for (c in combL) l += c.process(x)
        for (c in combR) r += c.process(x)
        for (a in apL) l = a.process(l)
        for (a in apR) r = a.process(r)
        outLR[0] = l; outLR[1] = r
    }

    private companion object {
        val COMBS = intArrayOf(1116, 1277, 1422, 1557, 1188, 1356)
        val ALLPASS = intArrayOf(556, 441, 341, 225)
        const val SPREAD = 23
    }
}
