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
 * 규칙 기반 합성 음악(설계 문서 5.5절, SG-1~SG-14). 안드로이드 API 를 쓰지 않는 순수 코드라 단위 테스트가 된다.
 *
 * 입력 변수([params], 모두 0..1, 이름은 [MusicParams] 와 같다)
 *  - temp: 온도(0~30℃) → 주선율 음역 5단계(SG-2)
 *  - diff: 캠퍼스 평균과의 차이 0=어두움/0.5=중립/1=밝음 → 화음 밝기(SG-3)
 *  - trend: 최근 1시간 온도 변화 0=하행/0.5=유지/1=상행 → 선율 방향(SG-4)
 *  - co2: CO2/eCO2(400~2,000ppm) → 반주 음색, 높을수록 어둡고 부드럽게(SG-5, 반주에만)
 *  - co2trend: 최근 1시간 CO2 변화 0=감소/0.5=유지/1=증가 → 반주 음색 한 단계 보조(SG-7)
 *  - rank: 온도 순위 0=하/0.5=중/1=상 → 레이어 1·2·3개(SG-6)
 *  - range: 오늘 일교차(0~15℃) → 강약 폭(SG-8)
 *  - tempo: 걷는 속도(0~2m/s) → 장르 BPM 범위 안의 빠르기(SG-9), 모르면 0.5 = 중간 BPM
 *  - tod: 시간대 0=아침/⅓=낮/⅔=저녁/1=밤 → 배경(PAD·드론) 밝기와 밀도(SG-13)
 *  - stale: 1 이면 오래된 데이터 → 전체 출력 먹먹하게(SG-14, 반주 필터와 별개)
 *
 * 변수는 마디 경계에서만 반영하고, 연속 값(temp, co2, range, tempo)은 한 마디에 최대 0.2만 움직인다(SG-11, SG-12).
 * 소리 크기는 센서별 level(SG-10)을 따르며, [hold] 로 센서가 끊겨도 마지막 구역 소리를 작게 유지할 수 있다(QR-01).
 */
class SynthCore(val sampleRate: Int = 22050, seed: Int = 7) {
    @Volatile var genre: String = "hiphop"
    @Volatile var levels: Map<String, Float> = emptyMap()
    @Volatile var params: Map<String, Float> = emptyMap()
    @Volatile var volume: Float = 0.7f
    @Volatile var muted: Boolean = false
    /** 센서가 하나도 안 들려도 유지할 최소 크기(0..1). 0 이면 무음이다. */
    @Volatile var hold: Float = 0f

    private val rnd = Random(seed)
    private val voices = ArrayList<Voice>()
    private val applied = HashMap<String, Float>()
    private var first = true
    private var stepCount = 0
    private var samplesToNextStep = 0.0
    private var melodyIdx = 0
    private var melodyDir = 1
    private var bassIdx = 0
    private var chordRoot = 0

    private val droneIds = ArrayList<String>()
    private val dronePhase = DoubleArray(8)
    private val droneAmp = FloatArray(8)
    private var master = 0f
    private var lp = 0f
    private var accLp = 0f

    private class Voice(
        val kind: Int, val freq: Double, val amp: Float, val life: Float, val acc: Boolean,
        var t: Float, val ks: FloatArray? = null,
    ) {
        var phase = 0.0
        var ksIdx = 0
    }

    /** 반영된(마디 경계에서 적용된) 변수 값 */
    fun applied(name: String): Float = applied[name] ?: 0.5f
    private fun a(name: String) = applied(name)

    /** 지금 빠르기. 장르 BPM 범위 안에서 걷는 속도(tempo)에 비례한다(SG-9). */
    fun bpm(): Double {
        val (lo, hi) = BPM[genre] ?: (85 to 95)
        return lo + (hi - lo) * a("tempo").toDouble()
    }

    /** 순위에 따른 레이어 수(SG-6): 상 3, 중 2, 하 1 */
    fun layers(): Int = when {
        a("rank") >= 0.75f -> 3
        a("rank") >= 0.25f -> 2
        else -> 1
    }

    private fun applyParams() {
        val target = params
        for (k in KEYS) {
            val t = (target[k] ?: 0.5f).coerceIn(0f, 1f)
            val cur = applied[k]
            applied[k] = when {
                first || cur == null || k !in CONTINUOUS -> t
                else -> cur + (t - cur).coerceIn(-MAX_STEP, MAX_STEP)
            }
        }
        first = false
    }

    private fun hz(midi: Double) = 440.0 * 2.0.pow((midi - 69.0) / 12.0)

    private fun add(kind: Int, midi: Double, amp: Float, life: Float, acc: Boolean = false, delaySec: Float = 0f) {
        if (voices.size >= MAX_VOICES) return
        val f = hz(midi)
        val ks = if (kind == GUITAR) FloatArray(max(2, (sampleRate / f).toInt())) { rnd.nextFloat() * 2 - 1 }.also { b ->
            for (i in 1 until b.size) b[i] = (b[i] + b[i - 1]) * 0.5f // 처음 소리를 조금 부드럽게
        } else null
        voices += Voice(kind, f, amp, life, acc, -delaySec, ks)
    }

    private fun drum(kind: Int, amp: Float, life: Float, delaySec: Float = 0f) {
        if (voices.size < MAX_VOICES) voices += Voice(kind, 0.0, amp, life, false, -delaySec)
    }

    private fun degree(scale: IntArray, idx: Int): Int = scale[Math.floorMod(idx, scale.size)] + 12 * Math.floorDiv(idx, scale.size)

    /** 화음 밝기(SG-3): 밝음 장3화음, 중립 sus2, 어두움 단3화음. 재즈는 7음을 더한다. */
    private fun chordTones(): IntArray {
        val d = a("diff")
        val base = when {
            d > 0.75f -> intArrayOf(0, 4, 7)
            d < 0.25f -> intArrayOf(0, 3, 7)
            else -> intArrayOf(0, 2, 7)
        }
        return if (genre == "jazz") base + (if (d < 0.25f) 10 else 11) else base
    }

    /** 선율 방향(SG-4): 상승·하강이면 그 방향, 유지면 지금 방향을 이어 간다. 음역 끝에서는 되돌아온다. */
    private fun nextMelody(): Int {
        val tr = a("trend")
        if (tr > 0.75f) melodyDir = 1 else if (tr < 0.25f) melodyDir = -1
        if (rnd.nextFloat() < 0.75f) melodyIdx += melodyDir
        if (melodyIdx > 6) { melodyIdx = 6; melodyDir = -1 }
        if (melodyIdx < -3) { melodyIdx = -3; melodyDir = 1 }
        return melodyIdx
    }

    /** 온도 5단계(SG-2): 음계 두 칸씩 음역을 옮긴다. */
    private fun register(): Int = (min(4, (a("temp") * 5).toInt()) - 2) * 2

    /** 강약 폭(SG-8): 일교차가 크면 센박과 여린박 차이가 커진다. */
    private fun accent(s: Int): Float {
        val strong = s == 0 || s == 4
        val r = a("range")
        return if (strong) 1f else 1f - 0.6f * r + (rnd.nextFloat() - 0.5f) * 0.2f * r
    }

    private fun todIndex() = (a("tod") * 3 + 0.5f).toInt().coerceIn(0, 3)
    private fun padAmp() = floatArrayOf(1f, 1.15f, 0.9f, 0.65f)[todIndex()]
    private fun padEvery() = intArrayOf(1, 1, 1, 2)[todIndex()]

    /** 8분음표 한 칸마다 불린다. 한 마디는 8칸(4/4). */
    private fun onStep(i: Int) {
        val s = i % 8
        val bar = i / 8
        if (s == 0) {
            applyParams()
            chordRoot = PROGRESSION[genre]?.let { it[bar % it.size] } ?: 0
        }
        val layers = layers()
        val scale = if (genre == "hiphop" || a("diff") < 0.25f) MINOR else MAJOR
        val chord = chordTones()
        val acc = accent(s)
        val padOn = s == 0 && bar % padEvery() == 0

        when (genre) {
            "ballad" -> {
                if (s % 2 == 0) add(PLUCK, 64.0 + chordRoot % 12 + degree(scale, nextMelody() + register()), 0.32f * acc, 1.6f)
                if (layers >= 2 && padOn) chord.forEach { add(PAD, 48.0 + chordRoot + it, 0.09f * padAmp(), 4f * 60f / bpm().toFloat() * padEvery(), acc = true) }
                if (layers >= 3 && s % 2 == 1) {
                    add(PLUCK, 60.0 + chordRoot + chord[(s / 2) % chord.size], 0.12f * acc, 1f, acc = true)
                    drum(HAT, 0.02f, 0.06f)
                }
            }
            "jazz" -> {
                if (s % 2 == 0 && rnd.nextFloat() < 0.6f) add(SAX, 62.0 + chordRoot % 12 + degree(scale, nextMelody() + register()), 0.24f * acc, 1.1f)
                if (layers >= 2) {
                    if (s % 2 == 0) {
                        bassIdx += if (rnd.nextFloat() < 0.6f) 1 else -1
                        bassIdx = bassIdx.coerceIn(-2, 6)
                        add(BASS, 36.0 + chordRoot + degree(MAJOR, bassIdx), 0.3f * acc, 0.5f)
                    }
                    if (s == 3 || s == 7) chord.forEach { add(PLUCK, 55.0 + chordRoot + it, 0.07f, 0.6f, acc = true) }
                }
                if (layers >= 3) {
                    if (s != 1 && s != 5) drum(HAT, 0.035f * acc, 0.15f)
                    if (s == 2 || s == 6) drum(BRUSH, 0.12f, 0.2f)
                }
                if (padOn && layers >= 2) add(PAD, 43.0 + chordRoot, 0.04f * padAmp(), 4f, acc = true)
            }
            "pop" -> {
                if (s % 2 == 0 || (s == 3 && rnd.nextFloat() < 0.5f)) add(LEAD, 67.0 + chordRoot % 12 + degree(MAJOR, nextMelody() + register()), 0.2f * acc, 0.6f)
                if (s % 2 == 0) drum(KICK, 0.55f, 0.3f) // 4/4 포온더플로어
                if (layers >= 2) {
                    if (padOn) chord.forEach { add(PAD, 52.0 + chordRoot + it, 0.07f * padAmp(), 4f * 60f / bpm().toFloat() * padEvery(), acc = true) }
                    add(BASS, 36.0 + chordRoot + if (s % 2 == 1) 12 else 0, 0.22f * acc, 0.25f)
                }
                if (layers >= 3) {
                    if (s == 2 || s == 6) drum(SNARE, 0.28f, 0.22f)
                    if (s % 2 == 1) drum(HAT, 0.05f, 0.07f)
                }
            }
            "indie" -> {
                if (s == 0 || s == 3 || s == 4 || s == 6) add(GUITAR, 60.0 + chordRoot % 12 + degree(scale, nextMelody() + register()), 0.42f * acc, 1.4f)
                if (layers >= 2) {
                    if (s == 0 || s == 4) {
                        chord.forEachIndexed { k, n -> add(GUITAR, 48.0 + chordRoot + n + 12, 0.18f * acc, 1.2f, acc = true, delaySec = k * 0.018f) }
                        add(BASS, 36.0 + chordRoot, 0.22f * acc, 0.5f)
                    }
                    if (padOn) add(PAD, 48.0 + chordRoot, 0.04f * padAmp(), 4f, acc = true)
                }
                if (layers >= 3 && s % 2 == 1) drum(HAT, 0.03f, 0.05f)
            }
            else -> { // hiphop
                val kick = s == 0 || s == 3
                if (kick) {
                    drum(KICK, 0.5f + 0.25f * a("diff"), 0.35f)
                    add(BASS, 36.0 + chordRoot % 12 + degree(MINOR, nextMelody() / 2 + register() / 2), 0.38f * acc, 0.45f)
                }
                if (layers >= 2) {
                    if (s == 2 || s == 6) drum(SNARE, 0.3f, 0.25f) // 백비트
                    drum(HAT, if (s % 2 == 0) 0.055f else 0.035f, 0.07f)
                    if (a("trend") > 0.75f) drum(HAT, 0.03f, 0.05f, delaySec = (30f / bpm().toFloat()) / 2) // 16분 하이햇
                }
                if (layers >= 3 && padOn) chord.forEach { add(PAD, 48.0 + chordRoot + it, 0.07f * padAmp(), 4f * 60f / bpm().toFloat() * padEvery(), acc = true) }
            }
        }
    }

    /** [n] 개의 샘플(-1..1)을 만든다. */
    fun render(out: FloatArray, n: Int) {
        val lv = levels
        val ids = lv.keys.sorted()
        if (ids != droneIds) { droneIds.clear(); droneIds.addAll(ids.take(droneAmp.size)) }
        val maxLevel = lv.values.maxOrNull()?.coerceIn(0f, 1f) ?: 0f
        // 센서가 안 들리면 무음, 가까워질수록 커진다. hold 가 있으면 그 크기만큼은 유지한다(QR-01).
        val masterTarget = if (muted) 0f else max(maxLevel, hold.coerceIn(0f, 1f)) * volume
        val swing = when (genre) { "jazz" -> 0.28; "indie" -> 0.08; else -> 0.0 }
        val stepLen = sampleRate * 60.0 / bpm() / 2.0
        val dt = 1f / sampleRate

        for (k in 0 until n) {
            if (samplesToNextStep <= 0) {
                onStep(stepCount)
                samplesToNextStep += stepLen * (if (stepCount % 2 == 0) 1 + swing else 1 - swing)
                stepCount++
            }
            samplesToNextStep -= 1.0

            // 반주 음색(SG-5, SG-7): CO2 가 높을수록, 1시간 사이 늘었으면 한 단계 더 어둡게. 반주 악기에만 건다.
            val accDark = (a("co2") + (a("co2trend") - 0.5f) * 0.3f).coerceIn(0f, 1f)
            val accA = 1f - 0.8f * accDark
            val padHarm = floatArrayOf(0.35f, 0.4f, 0.2f, 0.08f)[todIndex()]

            var main = 0f
            var accMix = 0f
            val it = voices.iterator()
            while (it.hasNext()) {
                val v = it.next()
                if (v.t > v.life) { it.remove(); continue }
                if (v.t >= 0f) {
                    val x = v.amp * voiceSample(v, padHarm)
                    if (v.acc) accMix += x else main += x
                }
                v.t += dt
            }
            accLp += accA * (accMix - accLp)
            for (d in droneIds.indices) {
                val target = (lv[droneIds[d]] ?: 0f).coerceIn(0f, 1f) * 0.05f
                droneAmp[d] += (target - droneAmp[d]) * 0.0006f
                dronePhase[d] += 2 * PI * hz(43.0 + MAJOR[d % 5] + 12 * (d / 5)) / sampleRate
                main += droneAmp[d] * (sin(dronePhase[d]) + padHarm * sin(2 * dronePhase[d])).toFloat()
            }
            // 오래된 데이터(SG-14): 전체 출력에 신선도용 저역통과
            val lpA = 1f - 0.85f * a("stale")
            lp += lpA * (main + accLp - lp)
            master += (masterTarget - master) * 0.0005f
            val y = lp * master * 1.4f
            out[k] = y / (1f + abs(y))
        }
    }

    private fun voiceSample(v: Voice, padHarm: Float): Float {
        val dt = 1.0 / sampleRate
        val t = v.t
        return when (v.kind) {
            PLUCK -> {
                v.phase += 2 * PI * v.freq * dt
                val ph = v.phase
                min(1f, t / 0.004f) * exp(-t * 2.6f) * (sin(ph) + 0.35 * sin(2 * ph) + 0.1 * sin(3 * ph)).toFloat()
            }
            LEAD -> {
                v.phase += 2 * PI * v.freq * dt
                val ph = v.phase
                var x = 0.0
                for (h in 1..5) x += sin(h * ph) / h
                min(1f, t / 0.006f) * exp(-t * 2.2f) * x.toFloat() * 0.6f
            }
            GUITAR -> {
                val b = v.ks!!
                val i = v.ksIdx
                val nxt = (i + 1) % b.size
                val o = b[i]
                b[i] = (b[i] + b[nxt]) * 0.5f * 0.996f
                v.ksIdx = nxt
                o * min(1f, t / 0.002f)
            }
            PAD -> {
                v.phase += 2 * PI * v.freq * dt
                val env = min(1f, t / 0.9f) * max(0f, 1f - t / v.life)
                env * (sin(v.phase) + padHarm * sin(2 * v.phase) + 0.3 * sin(v.phase * 1.004)).toFloat()
            }
            BASS -> {
                v.phase += 2 * PI * v.freq * dt
                min(1f, t / 0.005f) * exp(-t * 4.5f) * (sin(v.phase) + 0.4 * sin(2 * v.phase)).toFloat()
            }
            KICK -> {
                v.phase += 2 * PI * (45.0 + 95.0 * exp(-t * 28.0)) * dt
                exp(-t * 9f) * sin(v.phase).toFloat()
            }
            HAT -> (rnd.nextFloat() * 2 - 1) * exp(-t * 55f)
            SNARE -> {
                v.phase += 2 * PI * 190.0 * dt
                (rnd.nextFloat() * 2 - 1) * exp(-t * 16f) * 0.8f + sin(v.phase).toFloat() * exp(-t * 20f) * 0.5f
            }
            BRUSH -> (rnd.nextFloat() * 2 - 1) * exp(-t * 9f) * 0.5f
            else -> { // SAX
                val vib = 1.0 + 0.004 * sin(2 * PI * 5.5 * t)
                v.phase += 2 * PI * v.freq * vib * dt
                val ph = v.phase
                min(1f, t / 0.05f) * exp(-t * 1.9f) * (sin(ph) + 0.5 * sin(2 * ph) + 0.33 * sin(3 * ph) + 0.2 * sin(4 * ph)).toFloat() * 0.6f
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
        private const val LEAD = 7
        private const val GUITAR = 8
        private const val BRUSH = 9
        private const val MAX_VOICES = 40
        private const val MAX_STEP = 0.2f
        private val MAJOR = intArrayOf(0, 2, 4, 7, 9)
        private val MINOR = intArrayOf(0, 3, 5, 7, 10)

        val KEYS = listOf("temp", "diff", "trend", "co2", "co2trend", "rank", "range", "tempo", "tod", "stale")
        /** 한 마디에 0.2 씩만 움직이는 연속 값(SG-12). 나머지는 단계 값이라 마디 경계에서 바로 바뀐다. */
        private val CONTINUOUS = setOf("temp", "co2", "range", "tempo")

        /** 장르별 빠르기 범위(GE-1, SG-9). 재즈·인디는 초기 설계값. */
        val BPM = mapOf("ballad" to (60 to 80), "hiphop" to (85 to 95), "jazz" to (90 to 120), "pop" to (100 to 130), "indie" to (75 to 105))

        /** 장르별 화음 진행(5.5절): 근음의 반음 간격, 4마디 반복 */
        private val PROGRESSION = mapOf(
            "ballad" to intArrayOf(0, 5, 7, 0),   // I-IV-V-I
            "hiphop" to intArrayOf(0, 8, 10, 0),  // i-VI-VII
            "jazz" to intArrayOf(2, 7, 0, 0),     // ii-V-I
            "pop" to intArrayOf(0, 7, 9, 5),      // I-V-vi-IV
            "indie" to intArrayOf(0, 9, 5, 7),    // I-vi-IV-V (I-V-vi-IV 변형)
        )
    }
}
