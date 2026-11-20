package com.team8.soundwalk.music

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 기본 신시사이저(박종은 님의 변환 모듈이 들어오기 전까지 쓰는 구현). 안드로이드 API 를 쓰지 않는 순수 코드라 단위 테스트가 된다.
 *
 * 소리 규칙(앱의 "소리의 뜻"과 같은 방향):
 *  - 센서에 가까울수록 전체 소리가 커진다(가장 가까운 센서의 level). 아무 센서도 없어도 작은 배경음은 계속 난다(FR-MUS-05).
 *  - 센서마다 다른 높이의 낮은 울림(드론)이 level 만큼 들린다.
 *  - 온도(temp)→멜로디/베이스 음높이, 캠퍼스 평균과의 차이(diff)→장조·단조/킥 세기/즉흥 음 수,
 *    최근 변화(trend)→선율 방향, 순위(rank)→악기 수, 습도(hum)→울림, 오래된 데이터(stale)→먹먹함, 걷는 속도(tempo)→빠르기.
 */
class SynthCore(val sampleRate: Int = 22050, seed: Int = 7) {
    @Volatile var genre: String = "hiphop"
    @Volatile var levels: Map<String, Float> = emptyMap()
    /** 이름 → 0..1. 값이 없으면 0.5(가운데)로 본다. */
    @Volatile var params: Map<String, Float> = emptyMap()
    @Volatile var volume: Float = 0.7f
    @Volatile var muted: Boolean = false

    private val rnd = Random(seed)
    private val voices = ArrayList<Voice>()
    private var stepCount = 0
    private var samplesToNextStep = 0.0
    private var melodyIdx = 3
    private var bassIdx = 0

    private val droneIds = ArrayList<String>()
    private val dronePhase = DoubleArray(8)
    private val droneAmp = FloatArray(8)
    private var master = 0.22f
    private var lp = 0f

    private class Voice(
        val kind: Int, val freq: Double, val amp: Float, val life: Float,
        var phase: Double = 0.0, var t: Float = 0f,
    )

    private fun p(name: String) = (params[name] ?: 0.5f).coerceIn(0f, 1f)

    private fun bpm(): Double {
        val base = when (genre) { "ballad" -> 70.0; "jazz" -> 118.0; else -> 90.0 }
        return base * (0.88 + 0.24 * p("tempo"))
    }

    private fun hz(midi: Double) = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
    private fun add(kind: Int, midi: Double, amp: Float, life: Float) {
        if (voices.size < MAX_VOICES) voices += Voice(kind, hz(midi), amp, life)
    }
    private fun addHz(kind: Int, f: Double, amp: Float, life: Float) {
        if (voices.size < MAX_VOICES) voices += Voice(kind, f, amp, life)
    }

    /** 8분음표 한 칸마다 불린다. */
    private fun onStep(i: Int) {
        val temp = p("temp"); val diff = p("diff"); val trend = p("trend"); val rank = p("rank"); val hum = p("hum")
        val scale = if (diff >= 0.5f) MAJOR else MINOR
        when (genre) {
            "ballad" -> {
                if (i % 2 == 0) {
                    melodyIdx += when { trend > 0.58f -> 1; trend < 0.42f -> -1; else -> rnd.nextInt(-1, 2) }
                    melodyIdx = melodyIdx.coerceIn(-2, 9)
                    val note = 55 + (temp * 12).toInt() + degree(scale, melodyIdx)
                    add(PLUCK, note.toDouble(), 0.34f, 1.6f)
                    if (rank > 0.5f && i % 8 == 4) add(PLUCK, note + 12.0, 0.14f, 1.2f)
                }
                if (i % 16 == 0) {
                    val root = 43 + (temp * 8).toInt()
                    val third = if (diff >= 0.5f) 4 else 3
                    val amp = 0.07f + 0.09f * hum
                    for (n in intArrayOf(0, third, 7)) add(PAD, (root + n).toDouble(), amp, 4.2f)
                }
            }
            "jazz" -> {
                if (i % 2 == 0) {
                    bassIdx += if (rnd.nextFloat() < 0.5f + 0.3f * (trend - 0.5f)) 1 else -1
                    bassIdx = bassIdx.coerceIn(-3, 7)
                    add(BASS, 36.0 + (temp * 5).toInt() + degree(MAJOR, bassIdx), 0.36f, 0.5f)
                }
                if (i % 4 == 0 || i % 4 == 3) addHz(HAT, 0.0, 0.05f, 0.12f)
                if (i % 2 == 0 && rnd.nextFloat() < 0.3f + 0.5f * diff) {
                    val note = 60 + (temp * 10).toInt() + degree(scale, rnd.nextInt(0, 7))
                    add(SAX, note.toDouble(), 0.26f, 1.1f)
                }
            }
            else -> { // hiphop
                val s = i % 8
                val kickAt = if (rank > 0.5f) intArrayOf(0, 3, 6) else intArrayOf(0, 3)
                if (s in kickAt) {
                    addHz(KICK, 0.0, 0.5f + 0.25f * diff, 0.35f)
                    bassIdx = rnd.nextInt(0, 5)
                    add(BASS, 31.0 + (temp * 7).toInt() + degree(MINOR, bassIdx), 0.38f, 0.45f)
                }
                if (s == 4) addHz(SNARE, 0.0, 0.3f, 0.25f)
                addHz(HAT, 0.0, if (s % 2 == 0) 0.06f else 0.035f, 0.08f)
                if (trend > 0.6f && s % 2 == 1) addHz(HAT, 0.0, 0.03f, 0.06f) // 오르는 중이면 하이햇이 잘게 쪼개진다
            }
        }
    }

    private fun degree(scale: IntArray, idx: Int): Int {
        val octave = Math.floorDiv(idx, scale.size)
        return scale[Math.floorMod(idx, scale.size)] + 12 * octave
    }

    /** [n] 개의 샘플(-1..1)을 만든다. */
    fun render(out: FloatArray, n: Int) {
        val lv = levels
        val ids = lv.keys.sorted()
        if (ids != droneIds) { droneIds.clear(); droneIds.addAll(ids.take(droneAmp.size)) }
        val maxLevel = lv.values.maxOrNull()?.coerceIn(0f, 1f) ?: 0f
        val masterTarget = if (muted) 0f else (0.22f + 0.78f * maxLevel) * volume
        val stale = p("stale").let { if (params["stale"] == null) 0f else it }
        val lpA = 1f - 0.85f * stale
        val swing = if (genre == "jazz") 0.28 else 0.0
        val stepLen = sampleRate * 60.0 / bpm() / 2.0

        for (k in 0 until n) {
            if (samplesToNextStep <= 0) {
                onStep(stepCount)
                samplesToNextStep += stepLen * (if (stepCount % 2 == 0) 1 + swing else 1 - swing)
                stepCount++
            }
            samplesToNextStep -= 1.0

            var mix = 0f
            val it = voices.iterator()
            while (it.hasNext()) {
                val v = it.next()
                if (v.t > v.life) { it.remove(); continue }
                mix += v.amp * voiceSample(v)
                v.t += 1f / sampleRate
            }
            for (d in droneIds.indices) {
                val target = (lv[droneIds[d]] ?: 0f).coerceIn(0f, 1f) * 0.06f
                droneAmp[d] += (target - droneAmp[d]) * 0.0006f
                val f = hz(43.0 + MAJOR[d % 5] + 12 * (d / 5))
                dronePhase[d] += 2 * PI * f / sampleRate
                mix += droneAmp[d] * sin(dronePhase[d]).toFloat()
            }
            master += (masterTarget - master) * 0.0008f
            lp += lpA * (mix - lp)
            val y = lp * master * 1.4f
            out[k] = y / (1f + abs(y))
        }
    }

    private fun voiceSample(v: Voice): Float {
        val dt = 1.0 / sampleRate
        val t = v.t
        return when (v.kind) {
            PLUCK -> {
                v.phase += 2 * PI * v.freq * dt
                val ph = v.phase
                val env = min(1f, t / 0.004f) * exp(-t * 2.6f)
                env * (sin(ph) + 0.35 * sin(2 * ph) + 0.1 * sin(3 * ph)).toFloat()
            }
            PAD -> {
                v.phase += 2 * PI * v.freq * dt
                val env = min(1f, t / 0.9f) * max(0f, 1f - t / v.life)
                env * (sin(v.phase) + 0.3 * sin(v.phase * 1.004)).toFloat()
            }
            BASS -> {
                v.phase += 2 * PI * v.freq * dt
                val env = min(1f, t / 0.005f) * exp(-t * 4.5f)
                env * (sin(v.phase) + 0.4 * sin(2 * v.phase)).toFloat()
            }
            KICK -> {
                val f = 45.0 + 95.0 * exp(-t * 28.0)
                v.phase += 2 * PI * f * dt
                exp(-t * 9f) * sin(v.phase).toFloat()
            }
            HAT -> (rnd.nextFloat() * 2 - 1) * exp(-t * 55f)
            SNARE -> {
                v.phase += 2 * PI * 190.0 * dt
                (rnd.nextFloat() * 2 - 1) * exp(-t * 16f) * 0.8f + sin(v.phase).toFloat() * exp(-t * 20f) * 0.5f
            }
            else -> { // SAX
                val vib = 1.0 + 0.004 * sin(2 * PI * 5.5 * t)
                v.phase += 2 * PI * v.freq * vib * dt
                val ph = v.phase
                val env = min(1f, t / 0.05f) * exp(-t * 1.9f)
                env * (sin(ph) + 0.5 * sin(2 * ph) + 0.33 * sin(3 * ph) + 0.2 * sin(4 * ph)).toFloat() * 0.6f
            }
        }
    }

    companion object {
        private const val PLUCK = 0
        private const val PAD = 1
        private const val BASS = 2
        private const val KICK = 3
        private const val HAT = 4
        private const val SNARE = 5
        private const val SAX = 6
        private const val MAX_VOICES = 28
        private val MAJOR = intArrayOf(0, 2, 4, 7, 9)
        private val MINOR = intArrayOf(0, 3, 5, 7, 10)
    }
}
