package com.team8.soundwalk.music

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * 규칙 기반 음악 엔진 v2(설계 문서 5.5절 SG-1~SG-14, docs/음악엔진_설계.md). 안드로이드 API 를 쓰지 않아 단위 테스트가 된다.
 *
 * 입력 변수([params], 모두 0..1, 이름은 [MusicParams] 와 같다)
 *  - temp: 온도(0~30℃) → 주선율 음역 5단계(SG-2)
 *  - diff: 캠퍼스 평균과의 차이 0=어두움/0.5=중간/1=밝음 → 화음 진행·음계(SG-3)
 *  - trend: 최근 1시간 온도 변화 0=하행/0.5=유지/1=상행 → 프레이즈 윤곽(SG-4)
 *  - co2, co2trend: CO2 와 그 변화 → 반주 버스 저역통과, 높을수록 어둡게(SG-5, SG-7, 반주에만)
 *  - rank: 온도 순위 0=하/0.5=중/1=상 → 레이어 1·2·3개(SG-6)
 *  - range: 오늘 일교차(0~15℃) → 강박과 약박의 세기 차이(SG-8)
 *  - tempo: 걷는 속도(0~2m/s) → 장르 BPM 범위 안의 빠르기(SG-9), 모르면 0.5 = 중간 BPM
 *  - tod: 시간대 0=아침/⅓=낮/⅔=저녁/1=밤 → 배경 패드 밝기와 밀도(SG-13)
 *  - stale: 1 이면 오래된 데이터 → 전체 출력 먹먹하게(SG-14)
 *
 * 변수는 마디 경계에서만 반영하고 연속 값(temp, co2, range, tempo)은 한 마디에 최대 0.2만 움직인다(SG-11, SG-12).
 * 소리 크기는 센서별 level 중 가장 큰 값(SG-10)을 따르고, [hold] 로 센서가 잠깐 끊겨도 작게 유지할 수 있다(QR-01).
 *
 * 연주: 16분음표 16칸 격자, 장르별 스윙과 작은 타이밍 흔들림(휴머나이즈), 2마디 동기 → 8마디 악절 선율,
 * 장르별 진행과 성부 진행, 장르별 반주·베이스·드럼 패턴. 소리는 [bank] 의 실제 악기 샘플을 음높이에 맞게
 * 재생 속도를 바꿔(r = 2^((목표음-기준음)/12), 선형 보간) 내고, 샘플이 없으면 예전 합성음으로 대신한다.
 * 베이스(힙합 서브)와 배경 패드는 합성음이다. 출력은 스테레오이고 가벼운 잔향을 더한다.
 */
class SynthCore(val sampleRate: Int = 44100, seed: Int = 7, bank: SampleBank? = null) {
    /** 악기 샘플. null 이면 합성음만 쓴다. 다른 스레드에서 읽어 와 나중에 넣어도 된다. */
    @Volatile var bank: SampleBank? = bank
    @Volatile var genre: String = "hiphop"
    @Volatile var levels: Map<String, Float> = emptyMap()
    @Volatile var params: Map<String, Float> = emptyMap()
    @Volatile var volume: Float = 0.7f
    @Volatile var muted: Boolean = false
    /** 센서가 하나도 안 들려도 유지할 최소 크기(0..1). 0 이면 무음이다. */
    @Volatile var hold: Float = 0f
    /** 다른 앱 알림 때문에 잠시 줄이는 배율(오디오 포커스 duck). 포커스가 돌아오면 1 로 되돌린다. */
    @Volatile var duck: Float = 1f

    /** 테스트용: 선율 음을 낼 때마다 (MIDI, 마디 안 칸, 지금 화음의 음이름 집합) 을 알려 준다. */
    internal var melodyTrace: ((midi: Int, step: Int, chordPcs: Set<Int>) -> Unit)? = null

    private val rnd = Random(seed)
    private var noiseSeed = (seed * 747796405 + 1) or 1
    private val voices = ArrayList<Voice>()
    private val applied = HashMap<String, Float>()
    private var first = true

    // 시간·구조
    private var step = 0L
    private var toNext = 0.0
    private var stepLen = sampleRate * 60.0 / 90.0 / 4.0
    private var bar = -1L
    private var periodStart = 0L
    private var rel = 0L
    private var cur = ""
    private var style: Style = Styles.ALL.getValue("hiphop")
    private var chord: Chord = style.bright[0][0]
    private var nextChord: Chord = chord
    private var comp: IntArray? = null
    private var nextComp: IntArray = IntArray(0)
    private var gtr: IntArray = IntArray(0)
    private var pattern = 0
    private var motif: Motif? = null
    private var barNotes: List<MNote> = emptyList()
    private var lastMel: Int? = null
    private var padHarm = 0.3f

    // 믹스
    private val reverb = Reverb(sampleRate)
    private val wet = FloatArray(2)
    private var wetGain = 0.5f
    private var accA = 1f
    private var accL = 0f
    private var accR = 0f
    private var accS = 0f
    private var mA = 1f
    private var m1L = 0f
    private var m2L = 0f
    private var m1R = 0f
    private var m2R = 0f
    private var master = 0f
    private val masterK = 1f - exp(-1f / (0.08f * sampleRate))
    private var tmp = FloatArray(0)
    private var genreGain = 1f

    private class Voice(
        val pcm: FloatArray?, val inc: Double, val kind: Int, val freq: Double,
        val gain: Float, val gl: Float, val gr: Float, val send: Float, val acc: Boolean,
        var delay: Int, var dur: Int, var rel: Int, val attack: Int, val choke: Int,
    ) {
        var pos = 0.0
        var age = 0
        var phase = 0.0
        var ks: FloatArray? = null
        var ksIdx = 0
        var done = false
    }

    private data class MNote(val step: Int, val len: Int, val midi: Int, val vel: Float)
    private class Motif(val onsets: List<IntArray>, val contour: IntArray)

    /** 반영된(마디 경계에서 적용된) 변수 값 */
    fun applied(name: String): Float = applied[name] ?: 0.5f
    private fun a(name: String) = applied(name)

    /** 지금 빠르기. 장르 BPM 범위 안에서 걷는 속도(tempo)에 비례한다(SG-9). */
    fun bpm(): Double {
        val (lo, hi) = BPM[cur.ifEmpty { genre }] ?: BPM.getValue("hiphop")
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

    // ───────────────────────── 시간 ─────────────────────────

    private fun hz(midi: Double) = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
    private fun t16() = (stepLen / sampleRate).toFloat()

    /** 타이밍 흔들림(초). 표준편차 약 [ms] 밀리초(Senn 2018 등: 작게, 5~10ms). */
    private fun hum(ms: Float) = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f) * 2f * ms / 1000f

    /** 스윙 지연(초). Linn 정의: 16분 스윙 (p-0.5)×2×16분, 8분 스윙 (p-0.5)×4×16분. [hat] 은 하이햇·라이드처럼 더 미는 악기. */
    private fun sw(s: Int, hat: Boolean = false): Float = when (cur) {
        "hiphop" -> if (s % 2 == 1) ((if (hat) 0.62f else 0.58f) - 0.5f) * 2f * t16() else 0f
        "jazz" -> if (s % 4 == 2) (jazzSwing(hat) - 0.5f) * 4f * t16() else 0f
        "indie" -> if (s % 2 == 1) 0.02f * 2f * t16() else 0f
        else -> 0f
    }

    /** 재즈 스윙 비율은 빠를수록 작다(Friberg & Sundström 2002). 라이드 약 69%, 선율·컴핑은 그보다 곧게. */
    private fun jazzSwing(ride: Boolean): Float {
        val p = (0.69f - 0.06f * ((bpm().toFloat() - 100f) / 26f)).coerceIn(0.6f, 0.7f)
        return if (ride) p else p - 0.07f
    }

    /** 강약(SG-8): 일교차가 크면 약박이 더 여려진다. 벨로시티 흔들림 ±6%. */
    private fun accent(s: Int): Float {
        val r = a("range")
        val base = when {
            s % 8 == 0 -> 1f
            s % 4 == 0 -> 0.9f
            s % 2 == 0 -> 1f - 0.3f * r
            else -> 1f - 0.5f * r
        }
        return base * (1f + (rnd.nextFloat() - 0.5f) * 0.12f)
    }

    private fun todIndex() = (a("tod") * 3 + 0.5f).toInt().coerceIn(0, 3)
    private fun padAmp() = floatArrayOf(1f, 1.15f, 0.9f, 0.65f)[todIndex()]
    private fun padEvery() = intArrayOf(1, 1, 1, 2)[todIndex()]
    private fun trendMode() = when {
        a("trend") > 0.75f -> 1
        a("trend") < 0.25f -> -1
        else -> 0
    }

    // ───────────────────────── 화성 ─────────────────────────

    private fun chordAt(r: Long): Chord {
        val d = a("diff")
        val group = when {
            d > 0.75f -> style.bright
            d < 0.25f -> style.dark
            else -> style.neutral
        }
        return group[((r / 8) % group.size).toInt()][(r % 4).toInt()]
    }

    private fun fifth(c: Chord) = c.tones.firstOrNull { it in 6..8 } ?: 7
    private fun third(c: Chord) = c.tones.firstOrNull { it in 2..5 } ?: 4

    /** 베이스 근음. [Style.bassBase] 아래 2반음 ~ 위 9반음 안에 둔다. */
    private fun bassRoot(c: Chord = chord): Int {
        var n = style.bassBase + c.root
        while (n > style.bassBase + 9) n -= 12
        while (n < style.bassBase - 2) n += 12
        return n
    }

    /** 다음 화음 근음으로 가는 접근음(반음 아래 또는 온음 위) */
    private fun approach(next: Chord): Int = bassRoot(next) + if (rnd.nextBoolean()) -1 else 2

    /**
     * 성부 진행: 화음의 자리바꿈 가운데 앞 화음과 움직임이 가장 작은 것(가장 낮은 음은 compBase~+11).
     * 4음 이상 화음은 근음을 빼고(베이스가 근음을 맡는다) 3·5·7·9음으로 쌓는다(루트리스 보이싱).
     */
    private fun lead(prev: IntArray?, c: Chord): IntArray {
        val tones = if (c.tones.size >= 4) c.tones.filter { it != 0 } else c.tones.toList()
        val pcs = tones.map { Math.floorMod(c.root + it, 12) }.distinct().sorted()
        val low = style.compBase
        val center = low + 9f
        var best = IntArray(0)
        var bestCost = Float.MAX_VALUE
        for (r in pcs.indices) {
            val v = IntArray(pcs.size)
            var last = Int.MIN_VALUE
            for (j in pcs.indices) {
                var n = style.tonic + pcs[(r + j) % pcs.size]
                while (n <= last) n += 12
                v[j] = n
                last = n
            }
            val k = Math.floorDiv(low - v[0] + 11, 12) * 12
            for (j in v.indices) v[j] += k
            val mean = v.average().toFloat()
            var cost = 0.25f * abs(mean - center)
            cost += when {
                prev == null -> abs(mean - center)
                prev.size == v.size -> v.indices.sumOf { abs(v[it] - prev[it]) }.toFloat()
                else -> abs(mean - prev.average().toFloat()) * v.size
            }
            if (cost < bestCost) { bestCost = cost; best = v }
        }
        return best
    }

    /** 어쿠스틱 기타 열린 화음 모양(최대 6줄): 근음(E2~D#3), 5음, 옥타브, 3음, 7·9음 또는 5음, 두 옥타브 근음 */
    private fun guitarShape(c: Chord): IntArray {
        val r = 40 + Math.floorMod(style.tonic + c.root - 40, 12)
        val f = fifth(c)
        val ext = if (c.tones.size >= 4) (if (c.tones[3] >= 12) c.tones[3] else 12 + c.tones[3]) else 12 + f
        return intArrayOf(r, r + f, r + 12, r + 12 + third(c), r + ext, r + 24).distinct().sorted().toIntArray()
    }

    /**
     * 선율 음계(화음-음계): 장르의 7음 음계를 그대로 쓰되, 음계 밖 화음음(예: 재즈 VI7♭9 의 F#, E♭)이 있으면
     * 그 음과 반음으로 부딪히는 비화성 음계음을 빼고 그 화음음을 넣는다. 약박의 짧은 경과음은 음계음으로 두고
     * (순차 해결은 [makeMelody] 에서 확인), 강박과 긴 음은 화음음으로 맞춘다.
     */
    private fun chordScale(c: Chord): IntArray {
        val base = if (a("diff") < 0.25f) style.minorScale else style.majorScale
        val ct = c.tones.map { Math.floorMod(c.root + it, 12) }.toSet()
        val chromatic = ct.filter { it !in base }
        val keep = base.filter { x -> x in ct || chromatic.none { abs(Math.floorMod(x - it + 6, 12) - 6) == 1 } }
        return (keep + chromatic).distinct().sorted().toIntArray()
    }

    private fun isChordTone(midi: Int, c: Chord = chord) = c.contains(midi, style.tonic)

    /** [m] 에서 가장 가까운 화음음. 같은 거리면 앞 음([prev])에 가까운 쪽. */
    private fun snap(m: Int, prev: Int?): Int {
        var best = m
        var bestCost = Int.MAX_VALUE
        for (c in m - 6..m + 6) if (isChordTone(c)) {
            val cost = abs(c - m) * 100 + (if (prev == null) 0 else abs(c - prev))
            if (cost < bestCost) { bestCost = cost; best = c }
        }
        return best
    }

    // ───────────────────────── 선율 ─────────────────────────

    private fun parse(tpl: String): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (i in tpl.indices) if (tpl[i] == 'x') {
            var len = 1
            while (i + len < tpl.length && tpl[i + len] == '-') len++
            out += intArrayOf(i, len)
        }
        return out
    }

    /**
     * 2마디 동기: 장르 리듬 틀 하나 + 음계 칸 윤곽. 순차 진행이 대부분이고(Vos & Troost),
     * 도약 뒤에는 반대 방향으로 한 칸 돌아오며(Schellenberg 1997), 윤곽 폭은 ±3칸(약 한 옥타브)으로 묶는다.
     */
    private fun newMotif(): Motif {
        val list = TEMPLATES.getValue(cur)
        val on = parse(list[rnd.nextInt(list.size)])
        val mode = trendMode()
        val c = IntArray(on.size)
        var leap = 0
        for (i in 1 until on.size) {
            val dir = when (mode) {
                1 -> 1
                -1 -> -1
                else -> if (i <= on.size / 2) 1 else -1 // 유지: 아치형
            }
            val r = rnd.nextFloat()
            val mv = when {
                leap != 0 -> -Integer.signum(leap)
                r < 0.55f -> dir
                r < 0.70f -> 0
                r < 0.85f -> -dir
                else -> dir * (2 + rnd.nextInt(2))
            }
            leap = if (abs(mv) >= 2) mv else 0
            c[i] = (c[i - 1] + mv).coerceIn(-3, 3)
        }
        return Motif(on, c)
    }

    private fun degMidi(d: Int, sc: IntArray) = style.melodyBase + sc[Math.floorMod(d, sc.size)] + 12 * Math.floorDiv(d, sc.size)

    /**
     * 한 마디의 선율. 8마디 악절 = 동기 A(1~2마디) → A′(3~4, 끝음만 바꿈) → A 또는 반복 진행(5~6) → 종지(7~8).
     * 강박(1·3박)과 긴 음은 화음음, 마지막 음은 길게. 상승 추세는 3번째 프레이즈를 위로 옮기고 열린 끝(2·5도),
     * 하강은 높게 시작해 아래로 옮기고 으뜸음으로 닫는다(SG-4). 음역 중심은 온도 5단계(SG-2).
     */
    private fun makeMelody(layers: Int): List<MNote> {
        val p = ((rel / 2) % 4).toInt()
        val half = (rel % 2).toInt()
        if ((p == 0 && half == 0) || motif == null) motif = newMotif()
        if (cur == "hiphop" && layers == 1 && (p == 0 || p == 2)) return emptyList() // 힙합 1레이어: 주고받기처럼 성기게
        val m = motif!!
        val mode = trendMode()
        val center = (min(4, (a("temp") * 5).toInt()) - 2) * 2
        val anchor = ANCHORS[mode + 1][p]
        val sc = chordScale(chord)
        val vel = MEL_VEL.getValue(cur)
        val notes = ArrayList<MNote>()
        var prev = lastMel
        if (p == 3 && half == 1) {
            val cad = parse(CADENCE.getValue(cur))
            val targetPc = Math.floorMod(style.tonic + (if (mode == 1) (if (rnd.nextBoolean()) 2 else 7) else 0), 12)
            val from = prev ?: degMidi(center, sc)
            var target = (from - 6..from + 6).minByOrNull { if (Math.floorMod(it, 12) == targetPc) abs(it - from) else 99 } ?: from
            if (!isChordTone(target)) target = snap(target, prev)
            cad.forEachIndexed { i, o ->
                val n = if (i == cad.lastIndex) target else {
                    // 끝음 바로 앞의 접근음: 닫는 종지는 위에서, 열린 종지는 아래에서 들어온다. 강박이면 화음음으로.
                    val above = mode != 1
                    val cand = (1..7).map { if (above) target + it else target - it }
                    if (o[0] % 8 == 0) cand.firstOrNull { isChordTone(it) } ?: target
                    else cand.firstOrNull { x -> sc.contains(Math.floorMod(x - style.tonic, 12)) } ?: target
                }
                notes += MNote(o[0], o[1], n, vel * (if (i == cad.lastIndex) 0.9f else 0.8f))
            }
        } else {
            m.onsets.forEachIndexed { i, o ->
                if (o[0] / 16 != half) return@forEachIndexed
                var d = center + anchor + m.contour[i]
                if (p == 1 && i == m.onsets.lastIndex) d += if (mode == -1) -1 else 1
                var midi = degMidi(d, sc)
                val strong = o[0] % 8 == 0 || o[1] >= 4
                if (strong && !isChordTone(midi)) midi = snap(midi, prev)
                notes += MNote(o[0] % 16, o[1], midi, vel)
                prev = midi
            }
            // 비화성음은 다음 음으로 순차(2반음 이하) 해결한다. 아니면 화음음으로 바꾼다.
            for (j in 0 until notes.size - 1) {
                val n = notes[j]
                if (!isChordTone(n.midi) && abs(notes[j + 1].midi - n.midi) > 2) notes[j] = n.copy(midi = snap(n.midi, if (j > 0) notes[j - 1].midi else lastMel))
            }
        }
        // 안전 음역(G3~E6). 벗어나면 마디 전체를 옥타브 옮긴다.
        if (notes.isNotEmpty()) {
            val hi = notes.maxOf { it.midi }
            val lo = notes.minOf { it.midi }
            val shift = when {
                hi > 88 -> -12
                lo < 55 -> 12
                else -> 0
            }
            if (shift != 0) for (j in notes.indices) notes[j] = notes[j].copy(midi = notes[j].midi + shift)
            lastMel = notes.last().midi
        }
        return notes
    }

    // ───────────────────────── 연주 ─────────────────────────

    private fun noise(): Float {
        var x = noiseSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        noiseSeed = x
        return (x and 0xFFFFFF) / 8388608f - 1f
    }

    /**
     * 음 하나를 예약한다. [lenSteps] 는 16분음표 단위 길이(드럼은 샘플 끝까지), [delaySec] 는 스윙·휴머나이즈 지연.
     * 모든 음은 [LOOKAHEAD] 만큼 늦춰 예약해 앞당기는 흔들림도 낼 수 있게 한다.
     */
    private fun play(name: String, midi: Double, vel: Float, lenSteps: Float, acc: Boolean, delaySec: Float = 0f, pan: Float = Float.NaN) {
        val ins = INST[name] ?: return
        if (vel <= 0.01f) return
        val zone = if (ins.synthOnly) null else bank?.zone(name, midi)
        val p = (if (pan.isNaN()) ins.pan else pan).coerceIn(-1f, 1f)
        val th = (p + 1f) * (PI.toFloat() / 4f)
        val delay = (sampleRate * (LOOKAHEAD + delaySec)).toInt().coerceAtLeast(0)
        val life = when {
            ins.drum && zone != null -> Int.MAX_VALUE
            ins.drum -> (ins.life * sampleRate).toInt()
            else -> (lenSteps * stepLen).toInt().coerceAtLeast(1)
        }
        if (ins.choke != 0) for (v in voices) if (v.choke == ins.choke && v.delay == 0 && v.age < v.dur) {
            v.dur = v.age
            v.rel = (0.04f * sampleRate).toInt()
        }
        if (voices.size >= MAX_VOICES) voices.maxByOrNull { if (it.age < it.dur) it.age else -1 }?.let {
            it.dur = min(it.dur, it.age)
            it.rel = min(it.rel, (0.01f * sampleRate).toInt())
        }
        val g = vel.pow(1.6f) * ins.trim * (if (zone == null) ins.synthTrim else 1f)
        val v = Voice(
            pcm = zone?.pcm,
            inc = zone?.let { 2.0.pow((midi - it.rootMidi) / 12.0) * it.rate / sampleRate } ?: 0.0,
            kind = ins.synth, freq = hz(midi), gain = g, gl = cos(th), gr = sin(th), send = ins.send, acc = acc,
            delay = delay, dur = life, rel = (ins.relMs * sampleRate / 1000f).toInt().coerceAtLeast(1),
            attack = (ins.atkMs * sampleRate / 1000f).toInt(), choke = ins.choke,
        )
        if (zone == null && ins.synth == GUITAR) {
            val b = FloatArray(max(2, (sampleRate / v.freq).toInt())) { noise() }
            for (i in 1 until b.size) b[i] = (b[i] + b[i - 1]) * 0.5f
            v.ks = b
        }
        voices += v
    }

    private fun chordHit(inst: String, notes: IntArray, vel: Float, len: Float, spread: Float, delay: Float = 0f, notesVel: Float = 0.94f) {
        val base = delay + hum(6f)
        notes.forEachIndexed { i, n ->
            play(inst, n.toDouble(), vel * notesVel.pow(i), len, true, base + i * spread, pan = if (inst == "piano") -0.1f + 0.08f * i else Float.NaN)
        }
    }

    private fun strings(v: IntArray, vel: Float) {
        val top = v.takeLast(3)
        top.forEachIndexed { i, n -> play("strings", n.toDouble(), vel, 15.5f, true, hum(5f), pan = (i - 1) * 0.45f) }
        play("strings", (bassRoot() + 12).toDouble(), vel * 0.85f, 15.5f, true, hum(5f), pan = 0f)
    }

    /** 배경 패드(SG-13): 아침·낮은 3음까지 밝게, 밤은 두 마디에 한 번 작게. */
    private fun bgPad() {
        val r = bassRoot() + 12
        val notes = arrayListOf(r, r + fifth(chord))
        if (todIndex() <= 1) notes += r + 12 + third(chord)
        val vel = 0.5f * padAmp() * (if (cur == "jazz") 0.7f else 1f)
        notes.forEachIndexed { i, n -> play("pad", n.toDouble(), vel, 16f * padEvery() - 0.5f, true, 0f, pan = (i - 1) * 0.6f) }
    }

    private fun strum(down: Boolean, vel: Float, len: Float, s: Int) {
        val notes = if (down) gtr else gtr.takeLast(4).reversed().toIntArray()
        val gap = if (down) 0.011f else 0.008f
        val base = sw(s) + hum(5f)
        notes.forEachIndexed { i, n ->
            val v = vel * (if (down) 1f - 0.05f * i else 0.72f - 0.04f * i)
            play("guitar", n.toDouble(), v, len, true, base + i * gap, pan = -0.35f + 0.12f * i)
        }
    }

    private fun onBar() {
        applyParams()
        bar++
        val g = if (Styles.ALL.containsKey(genre)) genre else "hiphop"
        if (g != cur) { // 장르는 마디 경계에서만 바꾸고, 악절을 처음부터 시작한다
            cur = g
            style = Styles.ALL.getValue(g)
            periodStart = bar
            comp = null
            motif = null
            lastMel = null
        }
        rel = bar - periodStart
        stepLen = sampleRate * 60.0 / bpm() / 4.0
        chord = chordAt(rel)
        nextChord = chordAt(rel + 1)
        val c = lead(comp, chord)
        comp = c
        nextComp = lead(c, nextChord)
        gtr = guitarShape(chord)
        pattern = rnd.nextInt(3)
        // 반주 음색(SG-5, SG-7): CO2 가 높을수록, 1시간 사이 늘었으면 한 단계 더 어둡게(반주 버스 저역통과)
        val dark = (a("co2") + (a("co2trend") - 0.5f) * 0.3f).coerceIn(0f, 1f)
        accA = lpCoef(ACC_OPEN * (ACC_CLOSED / ACC_OPEN).pow(dark))
        // 오래된 데이터(SG-14): 전체 출력 2단 저역통과
        val st = a("stale")
        mA = if (st < 0.01f) 1f else lpCoef(18000f * (1200f / 18000f).pow(st))
        wetGain = WET.getValue(cur)
        genreGain = GENRE_GAIN.getValue(cur)
        padHarm = floatArrayOf(0.35f, 0.4f, 0.2f, 0.08f)[todIndex()]
        barNotes = makeMelody(layers())
    }

    private fun lpCoef(fc: Float) = (1f - exp(-2f * PI.toFloat() * fc / sampleRate)).coerceIn(0f, 1f)

    /** 16분음표 한 칸마다 불린다. 한 마디는 16칸(4/4). */
    private fun onStep() {
        val s = (step % 16).toInt()
        if (s == 0) onBar()
        val layers = layers()
        if (s == 0 && rel % padEvery() == 0L) bgPad()
        when (cur) {
            "ballad" -> ballad(s, layers)
            "jazz" -> jazz(s, layers)
            "pop" -> pop(s, layers)
            "indie" -> indie(s, layers)
            else -> hiphop(s, layers)
        }
        if (barNotes.isNotEmpty()) {
            val inst = if (cur == "jazz" && layers >= 3) "sax" else MEL_INST.getValue(cur)
            val pcs = melodyTrace?.let { chord.tones.map { t -> Math.floorMod(style.tonic + chord.root + t, 12) }.toSet() }
            for (n in barNotes) if (n.step == s) {
                play(inst, n.midi.toDouble(), n.vel * accent(s), n.len - 0.15f, false, sw(s) + hum(7f), pan = 0.05f)
                if (pcs != null) melodyTrace?.invoke(n.midi, s, pcs)
            }
        }
        step++
    }

    /** 발라드: 피아노 화음+선율 / +왼손 아르페지오·현악 / +킥 1·11, 크로스스틱 5·13, 여린 16분 하이햇 */
    private fun ballad(s: Int, layers: Int) {
        val v = comp ?: return
        val root = bassRoot().toDouble()
        val acc = accent(s)
        if (s == 0) {
            chordHit("piano", v, 0.44f * acc, 15f, 0.012f)
            if (layers == 1) play("piano", root, 0.55f, 15.5f, true, hum(5f), pan = -0.25f)
        }
        if (layers == 1 && s == 8) chordHit("piano", v, 0.36f * acc, 7.5f, 0.012f)
        if (layers >= 2) {
            if (s % 2 == 0) {
                val f = fifth(chord)
                val t = third(chord)
                val arp = intArrayOf(0, f, 12, 12 + t, 12 + f, 12 + t, 12, f)
                play("piano", root + arp[s / 2], (if (s == 0) 0.56f else 0.38f) * acc, 6f, true, hum(6f), pan = -0.25f)
            }
            if (s == 0) strings(v, 0.32f)
        }
        if (layers >= 3) {
            val fill = rel % 8 == 7L
            if (s == 0 || s == 10) play("kick", 60.0, if (s == 0) 0.6f else 0.42f, 1f, false, hum(3f))
            if (s == 4 || s == 12) play("xstick", 60.0, 0.5f * acc, 1f, false, hum(3f))
            play("hat", 60.0, (if (s % 2 == 0) 0.26f else 0.16f) * acc, 1f, false, hum(3f))
            if (fill && (s == 14 || s == 15)) play("xstick", 60.0, 0.34f, 1f, false, hum(3f))
        }
    }

    /** 힙합(로파이 붐뱁): 로즈 화음+킥 1·7·11·스네어 5·13(늦게)·8분 하이햇 / +서브 베이스+선율 / +16분 하이햇·고스트·현악 */
    private fun hiphop(s: Int, layers: Int) {
        val v = comp ?: return
        val acc = accent(s)
        val root = bassRoot().toDouble()
        val fill = rel % 8 == 7L
        val openHat = layers >= 3 && s == 14 && rel % 2 == 1L && !fill
        if (s == 0) chordHit("ep", v, 0.52f, 9.5f, 0.008f)
        if (s == 10) chordHit("ep", v, 0.38f, 5.5f, 0.008f, sw(s))
        if (s == 0 || s == 10 || (s == 6 && pattern != 2)) play("lkick", 60.0, if (s == 0) 0.85f else 0.62f, 1f, false, hum(3f))
        if (s == 4 || s == 12) play("lsnare", 60.0, 0.72f, 1f, false, 0.010f + hum(3f))
        if (s % 2 == 0 && !openHat && !(fill && s >= 14)) play("lhat", 60.0, (if (s % 4 == 0) 0.42f else 0.32f) * acc, 1f, false, hum(3f))
        if (layers >= 2) {
            if (s == 0) play("sub", root, 0.8f, 6f, true, hum(2f))
            if (s == 10) play("sub", root, 0.66f, 4f, true, hum(2f))
            if (s == 14 && pattern == 1) play("sub", approach(nextChord).toDouble(), 0.5f, 1.8f, true, hum(2f))
            if (fill && s == 14) play("lsnare", 60.0, 0.45f, 1f, false, hum(3f))
            if (fill && s == 15) play("lsnare", 60.0, 0.34f, 1f, false, sw(s) + hum(3f))
        }
        if (layers >= 3) {
            if (s % 2 == 1) play("lhat", 60.0, 0.2f * acc, 1f, false, sw(s, true) + hum(3f))
            if ((s == 9 || s == 15) && !fill) play("lsnare", 60.0, 0.26f, 1f, false, sw(s) + hum(4f)) // 고스트 노트
            if (openHat) play("lohat", 60.0, 0.32f, 1f, false, hum(3f))
            if (s == 0) strings(v, 0.24f)
        }
    }

    /** 재즈: 선율+베이스 2-feel / +찰스턴 컴핑(루트리스)+워킹 베이스 / +브러시·라이드, 선율을 색소폰으로 */
    private fun jazz(s: Int, layers: Int) {
        val v = comp ?: return
        val root = bassRoot()
        val fill = rel % 8 == 7L
        if (layers == 1) {
            if (s == 0) play("ubass", root.toDouble(), 0.75f, 7.5f, true, hum(4f))
            if (s == 8) play("ubass", (root + fifth(chord)).toDouble(), 0.62f, 7.5f, true, hum(4f))
        } else if (s % 4 == 0) {
            val n = when (s / 4) {
                0 -> root
                1 -> root + (if (rnd.nextBoolean()) third(chord) else 2)
                2 -> root + fifth(chord)
                else -> approach(nextChord)
            }
            play("ubass", n.toDouble(), if (s % 8 == 4) 0.72f else 0.66f, 3.8f, true, hum(4f))
        }
        if (layers >= 2) {
            val hits = when (pattern) {
                0 -> intArrayOf(0, 6)   // 찰스턴: 1박, 2박 반
                1 -> intArrayOf(6, 14)  // 2박 반, 4박 반(다음 화음 앞당김)
                else -> intArrayOf(4, 10)
            }
            val i = hits.indexOf(s)
            if (i >= 0) {
                val anticip = pattern == 1 && s == 14
                val len = if (i == 0) (hits[1] - hits[0]).toFloat() - 0.5f else 3f
                chordHit("piano", if (anticip) nextComp else v, if (s % 4 == 2) 0.46f else 0.42f, len, 0.006f, sw(s))
            }
        }
        if (layers >= 3) {
            if (s % 4 == 0 || s == 6 || s == 14) { // spang-a-lang
                val vel = when {
                    s % 8 == 4 -> 0.58f
                    s % 4 == 2 -> 0.4f
                    else -> 0.5f
                }
                play("bride", 60.0, vel, 1f, false, sw(s, true) + hum(3f))
            }
            if (s == 4 || s == 12) play("bhat", 60.0, 0.4f, 1f, false, hum(3f))
            if (s % 4 == 0) play("kick", 60.0, 0.2f, 1f, false, hum(4f)) // 페더링
            if (s == 0 && rel % 2 == 0L) play("stir", 60.0, 0.3f, 1f, false)
            if (fill) {
                if (s == 10) play("brush", 60.0, 0.36f, 1f, false, sw(s) + hum(3f))
                if (s == 12) play("brush", 60.0, 0.42f, 1f, false, hum(3f))
                if (s == 14) { play("brush", 60.0, 0.55f, 1f, false, sw(s) + hum(3f)); play("kick", 60.0, 0.4f, 1f, false, sw(s)) }
            } else if ((s == 14 && pattern == 0) || (s == 10 && pattern == 2)) {
                play("brush", 60.0, 0.28f, 1f, false, sw(s) + hum(3f))
            }
        }
    }

    /** 팝: 피아노 화음(3-3-2)+선율 / +킥 4분·클랩 5·13·하이햇 뒷박·베이스 8분 / +16분 하이햇·현악 */
    private fun pop(s: Int, layers: Int) {
        val v = comp ?: return
        val acc = accent(s)
        val root = bassRoot().toDouble()
        val fill = rel % 8 == 7L
        if (s == 0 || s == 6 || s == 12) chordHit("piano", v, (if (s == 0) 0.5f else 0.42f) * acc, if (s == 12) 3.8f else 5.8f, 0.006f)
        if (layers == 1 && s == 0) play("piano", root + 12, 0.5f, 12f, true, hum(5f), pan = -0.25f)
        if (layers >= 2) {
            if (s % 2 == 0) {
                val n = when (s) {
                    14 -> approach(nextChord).toDouble()
                    6 -> root + 12
                    else -> root
                }
                play("ebass", n, (if (s == 0) 0.75f else 0.58f) * acc, 1.8f, true, hum(4f))
            }
            if (s % 4 == 0) play("ekick", 60.0, if (s == 0) 0.85f else 0.75f, 1f, false, hum(2f))
            if (s == 4 || s == 12) play("eclap", 60.0, 0.62f, 1f, false, hum(3f))
            if (s % 4 == 2 && !(fill && s == 14)) play("ehat", 60.0, 0.36f * acc, 1f, false, hum(2f))
            if (fill && s >= 13) play("eclap", 60.0, 0.35f + 0.1f * (s - 13), 1f, false, hum(2f))
            if (fill && s == 14) play("ekick", 60.0, 0.6f, 1f, false, hum(2f))
        }
        if (layers >= 3) {
            if (s % 2 == 1 && !(fill && s >= 13)) play("ehat", 60.0, 0.18f * acc, 1f, false, hum(2f))
            if (s == 14 && rel % 2 == 1L && !fill) play("eohat", 60.0, 0.3f, 1f, false, hum(2f))
            if (s == 0) strings(v, 0.26f)
        }
    }

    /** 인디(어쿠스틱): 기타 스트럼(성기게)+선율+셰이커 / +킥 1·9·탬버린 5·13·베이스, D DU UDU / +스톰프 클랩·현악 */
    private fun indie(s: Int, layers: Int) {
        val acc = accent(s)
        val root = bassRoot().toDouble()
        val fill = rel % 8 == 7L
        val pat = if (layers == 1) STRUM_SPARSE else STRUM_FULL
        val c = pat[s]
        if (c != '.') {
            val next = (s + 1 until 16).firstOrNull { pat[it] != '.' } ?: 16
            strum(c == 'D', (if (s == 0) 0.62f else if (c == 'D') 0.52f else 0.4f) * acc, (next - s).toFloat() + 0.5f, s)
        }
        play("shaker", 60.0, (if (s % 2 == 0) 0.32f else 0.2f) * acc, 1f, false, sw(s, true) + hum(4f))
        if (layers >= 2) {
            if (s == 0 || s == 8) play("kick", 60.0, if (s == 0) 0.7f else 0.6f, 1f, false, hum(3f))
            if (s == 4 || s == 12) play("tamb", 60.0, 0.42f, 1f, false, hum(4f))
            when (s) {
                0 -> play("ubass", root, 0.72f, 5.5f, true, hum(4f))
                6 -> play("ubass", root + fifth(chord), 0.5f, 1.8f, true, hum(4f))
                8 -> play("ubass", root, 0.62f, 5.5f, true, hum(4f))
                14 -> play("ubass", approach(nextChord).toDouble(), 0.52f, 1.8f, true, hum(4f))
            }
            if (fill && s >= 12) play("tamb", 60.0, 0.3f + 0.05f * (s - 12), 1f, false, sw(s, true) + hum(3f))
            if (fill && s == 14) play("kick", 60.0, 0.5f, 1f, false, hum(3f))
        }
        if (layers >= 3) {
            if (s == 4 || s == 12) play("clap", 60.0, 0.55f, 1f, false, hum(4f))
            if (s == 0) strings(comp ?: return, 0.22f)
        }
    }

    // ───────────────────────── 소리 만들기 ─────────────────────────

    /** [n] 개의 모노 샘플(-1..1). 스테레오를 만든 뒤 좌우를 평균한다. */
    fun render(out: FloatArray, n: Int) {
        if (tmp.size < 2 * n) tmp = FloatArray(2 * n)
        renderStereo(tmp, n)
        for (i in 0 until n) out[i] = (tmp[2 * i] + tmp[2 * i + 1]) * 0.5f
    }

    /** [frames] 프레임의 스테레오 샘플을 [out] 에 왼쪽·오른쪽 번갈아 쓴다(-1..1). */
    fun renderStereo(out: FloatArray, frames: Int) {
        val maxLevel = levels.values.maxOrNull()?.coerceIn(0f, 1f) ?: 0f
        // 센서가 안 들리면 무음, 가까워질수록 커진다. hold 가 있으면 그 크기만큼은 유지한다(QR-01).
        val target = if (muted) 0f else max(maxLevel, hold.coerceIn(0f, 1f)) * volume.coerceIn(0f, 1f) * duck.coerceIn(0f, 1f)
        for (k in 0 until frames) {
            if (toNext <= 0.0) {
                onStep()
                toNext += stepLen
            }
            toNext -= 1.0
            var mL = 0f; var mR = 0f; var aL = 0f; var aR = 0f; var sM = 0f; var sA = 0f
            var i = 0
            while (i < voices.size) {
                val v = voices[i]
                if (v.delay > 0) { v.delay--; i++; continue }
                val x = voiceOut(v)
                if (v.done) {
                    val last = voices.removeAt(voices.size - 1)
                    if (i < voices.size) voices[i] = last
                    continue
                }
                if (v.acc) { aL += x * v.gl; aR += x * v.gr; sA += x * v.send } else { mL += x * v.gl; mR += x * v.gr; sM += x * v.send }
                i++
            }
            accL += accA * (aL - accL)
            accR += accA * (aR - accR)
            accS += accA * (sA - accS)
            reverb.process(sM + accS, wet)
            val l = mL + accL + wet[0] * wetGain
            val r = mR + accR + wet[1] * wetGain
            m1L += mA * (l - m1L); m2L += mA * (m1L - m2L)
            m1R += mA * (r - m1R); m2R += mA * (m1R - m2R)
            master += (target - master) * masterK
            val g = master * OUT_GAIN * genreGain
            out[2 * k] = soft(m2L * g)
            out[2 * k + 1] = soft(m2R * g)
        }
    }

    /** 0.6 까지는 그대로, 그 위는 부드럽게 눌러 1 을 넘지 않게 한다. */
    private fun soft(x: Float): Float {
        val a = abs(x)
        if (a <= 0.6f) return x
        val y = 0.6f + 0.4f * tanh((a - 0.6f) / 0.4f)
        return if (x < 0) -y else y
    }

    private fun voiceOut(v: Voice): Float {
        var env = if (v.age < v.attack) v.age.toFloat() / v.attack else 1f
        if (v.age >= v.dur) {
            val k = v.age - v.dur
            if (k >= v.rel) { v.done = true; return 0f }
            val r = 1f - k.toFloat() / v.rel
            env *= r * r
        }
        val pcm = v.pcm
        val x = if (pcm != null) {
            val i = v.pos.toInt()
            if (i + 1 >= pcm.size) { v.done = true; return 0f }
            val f = (v.pos - i).toFloat()
            v.pos += v.inc
            pcm[i] + (pcm[i + 1] - pcm[i]) * f
        } else synth(v)
        v.age++
        return x * env * v.gain
    }

    /** 샘플이 없을 때의 합성음(v1 과 같은 계열), 힙합 서브 베이스와 배경 패드 */
    private fun synth(v: Voice): Float {
        val t = v.age.toDouble() / sampleRate
        val w = 2 * PI * v.freq / sampleRate
        return when (v.kind) {
            PLUCK -> {
                v.phase += w
                val p = v.phase
                (min(1.0, t / 0.004) * exp(-t * 2.6) * (sin(p) + 0.35 * sin(2 * p) + 0.1 * sin(3 * p))).toFloat()
            }
            GUITAR -> {
                val b = v.ks!!
                val i = v.ksIdx
                val n = (i + 1) % b.size
                val o = b[i]
                b[i] = (b[i] + b[n]) * 0.5f * 0.996f
                v.ksIdx = n
                o
            }
            PAD -> {
                v.phase += w
                ((sin(v.phase) + padHarm * sin(2 * v.phase) + 0.3 * sin(v.phase * 1.004)) * 0.5).toFloat()
            }
            BASS -> {
                v.phase += w
                (min(1.0, t / 0.005) * exp(-t * 4.5) * (sin(v.phase) + 0.4 * sin(2 * v.phase))).toFloat()
            }
            SUB -> {
                v.phase += w
                (min(1.0, t / 0.004) * (0.7 + 0.3 * exp(-t * 6)) * (sin(v.phase) + 0.28 * sin(2 * v.phase) + 0.12 * sin(3 * v.phase)) * 0.8).toFloat()
            }
            KICK -> {
                v.phase += 2 * PI * (45.0 + 95.0 * exp(-t * 28.0)) / sampleRate
                (exp(-t * 9) * sin(v.phase)).toFloat()
            }
            HAT -> noise() * exp(-t * 55).toFloat() * 0.5f
            OHAT -> noise() * exp(-t * 12).toFloat() * 0.4f
            SNARE -> {
                v.phase += 2 * PI * 190.0 / sampleRate
                noise() * exp(-t * 16).toFloat() * 0.8f + (sin(v.phase) * exp(-t * 20) * 0.5).toFloat()
            }
            BRUSH -> noise() * exp(-t * 9).toFloat() * 0.4f
            else -> { // SAX
                val vib = 1.0 + 0.004 * sin(2 * PI * 5.5 * t)
                v.phase += w * vib
                val p = v.phase
                (min(1.0, t / 0.05) * exp(-t * 1.2) * (sin(p) + 0.5 * sin(2 * p) + 0.33 * sin(3 * p) + 0.2 * sin(4 * p)) * 0.6).toFloat()
            }
        }
    }

    private class Inst(
        val synth: Int, val relMs: Float, val atkMs: Float, val send: Float, val pan: Float, val trim: Float,
        val drum: Boolean = false, val choke: Int = 0, val life: Float = 0f,
        val synthOnly: Boolean = false, val synthTrim: Float = 1f,
    )

    companion object {
        private const val PLUCK = 0
        private const val PAD = 1
        private const val BASS = 2
        private const val KICK = 3
        private const val HAT = 4
        private const val SNARE = 5
        private const val SAX = 6
        private const val GUITAR = 8
        private const val BRUSH = 9
        private const val SUB = 10
        private const val OHAT = 11
        private const val MAX_VOICES = 64
        private const val MAX_STEP = 0.2f
        private const val LOOKAHEAD = 0.03f
        private const val ACC_OPEN = 12000f
        private const val ACC_CLOSED = 900f
        private const val OUT_GAIN = 1.0f

        val KEYS = listOf("temp", "diff", "trend", "co2", "co2trend", "rank", "range", "tempo", "tod", "stale")
        /** 한 마디에 0.2 씩만 움직이는 연속 값(SG-12). 나머지는 단계 값이라 마디 경계에서 바로 바뀐다. */
        private val CONTINUOUS = setOf("temp", "co2", "range", "tempo")

        /** 장르별 빠르기 범위(GE-1, SG-9). 근거는 docs/음악엔진_설계.md 4절. */
        val BPM = mapOf("ballad" to (62 to 76), "hiphop" to (84 to 96), "jazz" to (100 to 126), "pop" to (100 to 128), "indie" to (92 to 116))

        private val INST: Map<String, Inst> = mapOf(
            "piano" to Inst(PLUCK, 280f, 0f, 0.30f, 0.05f, 1.0f, synthTrim = 0.5f),
            "ep" to Inst(PLUCK, 240f, 0f, 0.24f, -0.12f, 0.9f, synthTrim = 0.5f),
            "guitar" to Inst(GUITAR, 160f, 0f, 0.20f, -0.25f, 0.8f, synthTrim = 0.6f),
            "ubass" to Inst(BASS, 90f, 0f, 0.03f, 0f, 1.3f, synthTrim = 0.7f),
            "ebass" to Inst(BASS, 70f, 0f, 0.02f, 0f, 1.2f, synthTrim = 0.7f),
            "sax" to Inst(SAX, 120f, 15f, 0.26f, 0.08f, 0.9f, synthTrim = 0.5f),
            "strings" to Inst(PAD, 650f, 260f, 0.45f, 0f, 0.55f, synthTrim = 0.3f),
            "sub" to Inst(SUB, 60f, 4f, 0f, 0f, 0.5f, synthOnly = true),
            "pad" to Inst(PAD, 1200f, 900f, 0.4f, 0f, 0.18f, synthOnly = true),
            "kick" to Inst(KICK, 30f, 0f, 0.03f, 0f, 1f, drum = true, life = 0.35f),
            "lkick" to Inst(KICK, 30f, 0f, 0.03f, 0f, 1f, drum = true, life = 0.35f),
            "ekick" to Inst(KICK, 30f, 0f, 0.03f, 0f, 0.8f, drum = true, life = 0.35f),
            "snare" to Inst(SNARE, 30f, 0f, 0.15f, 0.05f, 0.9f, drum = true, life = 0.25f),
            "lsnare" to Inst(SNARE, 30f, 0f, 0.12f, 0.05f, 0.9f, drum = true, life = 0.25f),
            "xstick" to Inst(SNARE, 30f, 0f, 0.15f, 0.08f, 0.9f, drum = true, life = 0.1f),
            "clap" to Inst(SNARE, 30f, 0f, 0.15f, 0.05f, 0.9f, drum = true, life = 0.2f),
            "eclap" to Inst(SNARE, 30f, 0f, 0.15f, 0.05f, 0.8f, drum = true, life = 0.2f),
            "brush" to Inst(BRUSH, 30f, 0f, 0.15f, 0.05f, 0.9f, drum = true, life = 0.3f),
            "stir" to Inst(BRUSH, 30f, 0f, 0.10f, -0.1f, 0.7f, drum = true, life = 0.6f),
            "hat" to Inst(HAT, 30f, 0f, 0.06f, 0.3f, 0.8f, drum = true, choke = 1, life = 0.08f),
            "lhat" to Inst(HAT, 30f, 0f, 0.06f, 0.3f, 0.8f, drum = true, choke = 1, life = 0.08f),
            "ehat" to Inst(HAT, 30f, 0f, 0.06f, 0.3f, 0.6f, drum = true, choke = 1, life = 0.08f),
            "bhat" to Inst(HAT, 30f, 0f, 0.06f, 0.3f, 0.8f, drum = true, choke = 1, life = 0.08f),
            "ohat" to Inst(OHAT, 30f, 0f, 0.08f, 0.3f, 0.7f, drum = true, choke = 1, life = 0.35f),
            "lohat" to Inst(OHAT, 30f, 0f, 0.08f, 0.3f, 0.7f, drum = true, choke = 1, life = 0.35f),
            "eohat" to Inst(OHAT, 30f, 0f, 0.08f, 0.3f, 0.6f, drum = true, choke = 1, life = 0.35f),
            "ride" to Inst(OHAT, 30f, 0f, 0.12f, -0.3f, 0.8f, drum = true, life = 0.5f),
            "bride" to Inst(OHAT, 30f, 0f, 0.12f, -0.3f, 0.8f, drum = true, life = 0.5f),
            "shaker" to Inst(HAT, 30f, 0f, 0.08f, 0.4f, 0.7f, drum = true, life = 0.08f),
            "tamb" to Inst(HAT, 30f, 0f, 0.10f, -0.35f, 0.7f, drum = true, life = 0.15f),
        )

        /** 장르별 잔향 양(Freeverb 젖은 신호 배율). 발라드가 가장 넓고 힙합이 가장 건조하다. */
        private val WET = mapOf("ballad" to 0.9f, "hiphop" to 0.5f, "jazz" to 0.6f, "pop" to 0.55f, "indie" to 0.65f)
        private val MEL_INST = mapOf("ballad" to "piano", "hiphop" to "piano", "jazz" to "piano", "pop" to "ep", "indie" to "piano")
        private val MEL_VEL = mapOf("ballad" to 0.9f, "hiphop" to 0.72f, "jazz" to 0.8f, "pop" to 0.85f, "indie" to 0.76f)
        /** 장르마다 들리는 크기(LUFS)를 비슷하게 맞추는 출력 배율. 12/01 샘플 렌더 측정값(발라드 -22, 힙합 -17, 재즈 -21, 팝 -17, 인디 -20.5 LUFS) 기준. */
        private val GENRE_GAIN = mapOf("ballad" to 1.4f, "hiphop" to 0.85f, "jazz" to 1.2f, "pop" to 0.82f, "indie" to 1.15f)

        /** 추세별 프레이즈 기준 높이(음계 칸): [하강, 유지(아치), 상승] × [A, A′, A/반복 진행, 종지] */
        private val ANCHORS = arrayOf(intArrayOf(2, 1, 0, -1), intArrayOf(0, 1, 0, -1), intArrayOf(-2, -1, 0, 1))

        /**
         * 선율 리듬 틀(2마디 = 32칸): x 음 시작, - 이어서 끌기, . 쉼. 2마디마다 1박 이상 쉰다(M5).
         * 발라드는 4분·8분 위주로 길게, 힙합은 16분 당김음으로 성기게, 재즈는 8분 줄기와 앞당김,
         * 팝은 반복하기 쉬운 8분 당김음, 인디는 점음표가 섞인 포크풍.
         */
        internal val TEMPLATES: Map<String, List<String>> = mapOf(
            "ballad" to listOf(
                "x---x-x-x-----.." + "x---x-------....",
                "....x-x-x---x---" + "x-----x-x-------",
                "x-----x-x---x-x-" + "x-----------....",
            ),
            "hiphop" to listOf(
                "x--.x-x...x-x---" + "......x-x--x----",
                "...x--x---x-...." + "x--x--x-x-------",
                "x-------..x-x-x-" + "x-----..x---....",
            ),
            "jazz" to listOf(
                "x-x-x-x-x---..x-" + "--x-x-x-x---....",
                "..x-x-x-x-x-x---" + "x---..x-x-x-x...",
                "x---x-x---x-x-x-" + "x-------....x-x-",
            ),
            "pop" to listOf(
                "..x-x-x---x-x---" + "x-x-x-------....",
                "x--x--x-x---x-x-" + "x-------......x-",
                "x-x---x-x---x---" + "x-x---x---......",
            ),
            "indie" to listOf(
                "x-x-x---x-x-x---" + "x---x---x---....",
                "....x-x-x-x-x---" + "x-----x-x---....",
                "x--x--x-x-x-x---" + "x--x--x-----....",
            ),
        )

        /** 8마디째(종지) 리듬: 끝음을 두 배 이상 길게(M6) */
        internal val CADENCE = mapOf(
            "ballad" to "x-----------....",
            "hiphop" to "x-------........",
            "jazz" to "x---x-------....",
            "pop" to "x---x-------....",
            "indie" to "x-----------....",
        )

        /** 인디 스트럼: D 내려치기, U 올려치기. 1레이어는 성기게, 2레이어부터 D DU UDU. */
        private const val STRUM_SPARSE = "D.......D......."
        private const val STRUM_FULL = "D...D.U...U.D.U."
    }
}
