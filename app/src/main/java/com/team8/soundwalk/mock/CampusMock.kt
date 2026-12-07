package com.team8.soundwalk.mock

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 프로토타입(캠퍼스_사운드워크_프로토타입.html)의 목업 데이터와 계산 규칙을 그대로 옮긴 파일.
 * 실제 BLE 값이 들어오는 센서(opensrc1~5 = s1~s5)는 [Campus.withLive] 로 온도·습도를 덮어쓴다.
 * 서버 연동이 되면 이 파일의 센서 목록과 걷기 기록을 실제 데이터로 교체한다.
 */

data class Genre(val id: String, val name: String, val tempo: String, val inst: String, val ready: Boolean, val minBpm: Int = 90, val maxBpm: Int = 90)

val GENRES = listOf(
    Genre("ballad", "발라드", "60~80 BPM", "피아노와 현악기", true, 60, 80),
    Genre("hiphop", "힙합", "85~95 BPM", "드럼 비트와 베이스", true, 85, 95),
    Genre("jazz", "재즈", "90~120 BPM", "피아노와 색소폰", true, 90, 120),
    Genre("pop", "팝", "100~130 BPM", "신시 리드와 드럼", true, 100, 130),
    Genre("indie", "인디", "75~105 BPM", "기타와 가벼운 퍼커션", true, 75, 105),
)
val READY_GENRES = GENRES.filter { it.ready }
fun genreName(id: String) = GENRES.first { it.id == id }.name

/** 장르별로 센서 값이 어떤 소리를 바꾸는지(프로토타입 `m`). */
val GENRE_RULES: Map<String, List<Pair<String, String>>> = mapOf(
    "ballad" to listOf(
        "온도" to "피아노형 주선율 음역", "캠퍼스 평균과의 차이" to "피아노·현악기 화음 밝기",
        "최근 1시간 온도 변화" to "피아노 선율 방향", "CO2/eCO2" to "현악기 반주 음색",
        "캠퍼스 온도 순위" to "피아노·현악기 레이어", "최근 1시간 CO2 변화" to "현악기 음색 변화 방향",
        "오늘 일교차" to "피아노 강약 폭",
    ),
    "hiphop" to listOf(
        "온도" to "베이스 주선율 음역", "캠퍼스 평균과의 차이" to "패드 화음 밝기",
        "최근 1시간 온도 변화" to "베이스 선율 방향", "CO2/eCO2" to "패드 반주 음색",
        "캠퍼스 온도 순위" to "비트·패드 레이어", "최근 1시간 CO2 변화" to "패드 음색 변화 방향",
        "오늘 일교차" to "베이스·비트 강약 폭",
    ),
    "jazz" to listOf(
        "온도" to "색소폰 주선율 음역", "캠퍼스 평균과의 차이" to "피아노 화음 밝기",
        "최근 1시간 온도 변화" to "색소폰 선율 방향", "CO2/eCO2" to "피아노 반주 음색",
        "캠퍼스 온도 순위" to "피아노·베이스·드럼 레이어", "최근 1시간 CO2 변화" to "피아노 음색 변화 방향",
        "오늘 일교차" to "색소폰 강약 폭",
    ),
    "pop" to listOf(
        "온도" to "신스 리드 음역", "캠퍼스 평균과의 차이" to "패드 화음 밝기",
        "최근 1시간 온도 변화" to "신스 선율 방향", "CO2/eCO2" to "패드 반주 음색",
        "캠퍼스 온도 순위" to "신스·드럼 레이어", "최근 1시간 CO2 변화" to "패드 음색 변화 방향",
        "오늘 일교차" to "신스 리드 강약 폭",
    ),
    "indie" to listOf(
        "온도" to "기타형 주선율 음역", "캠퍼스 평균과의 차이" to "기타 화음 밝기",
        "최근 1시간 온도 변화" to "기타형 선율 방향", "CO2/eCO2" to "기타 반주 음색",
        "캠퍼스 온도 순위" to "기타·퍼커션 레이어", "최근 1시간 CO2 변화" to "기타 음색 변화 방향",
        "오늘 일교차" to "기타 강약 폭",
    ),
)

/** 모든 장르에서 같은 규칙(프로토타입 `h`). */
val COMMON_RULES = listOf(
    "센서와의 거리" to "구역 소리의 크기", "걷는 속도" to "빠르기(장르 범위 안)", "시간대" to "배경 분위기", "오래된 데이터" to "전체 소리를 먹먹하게",
)

data class MockSensor(
    val id: String, val no: String, val name: String,
    val temp: Float, val hum: Int, val d1h: Float, val staleHours: Int,
    val x: Float, val y: Float,
    /** 서버 지도에서 받은 이산화탄소(ppm). 모르면 -1 */
    val co2: Int = -1,
    /** 온도가 범위를 벗어난 비정상 값(FR-PRE-01) */
    val bad: Boolean = false,
    /** 이 값을 잰 시각(epoch ms). 서버 지도의 time, BLE 로 들었으면 받은 시각. 모르면 null */
    val measuredAtMs: Long? = null,
    /** "CO2"(일반 센서 실측) 또는 "eCO2"(오픈소스 센서 추정). 둘을 섞어 쓰지 않도록 따로 표시한다. */
    val co2Kind: String = "CO2",
    /** 오픈소스 센서를 BLE 로 들었을 때만 있는 값 */
    val aqi: Int? = null,
    val tvoc: Int? = null,
    /** 이력으로 계산한 파생 값(DP-4). 모르면 null */
    val d1hCo2: Int? = null,
    val dailyRange: Float? = null,
    /** 최근 1시간 온도 변화(d1h)를 알고 있는지. 서버 이력을 아직 못 받았으면 false */
    val trendKnown: Boolean = true,
    /** 서버가 알려 준 센서 설치 위치(WGS84). 목업이면 NaN */
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
) {
    /**
     * 순위·평균에 쓸 수 있는 센서: 값이 정상이고 지금(1시간 안) 갱신 중이다(FR-PRE-06, 서버의 fresh 기준).
     * 2026-11-25: 예전 기준(24시간 안)은 아침 7시 값과 한낮 값을 같이 비교해 가장 따뜻한/추운 곳 차이가 10℃ 넘게 벌어졌다.
     */
    val invalidTemperature: Boolean get() = bad || !com.team8.soundwalk.preprocess.Preprocessor.validTemp(temp)
    val usable: Boolean get() = !invalidTemperature && staleHours == 0
    /** 비교·화면·음악용 온도. temp는 원시 측정값으로 보존한다. */
    val calibratedTemp: Float get() = com.team8.soundwalk.preprocess.Preprocessor.actualTemp(id, temp)

    /** 목록에 보여 줄 상태 문구. 정상이면 null. */
    val problemText: String? get() = when {
        invalidTemperature -> "온도 측정값 확인 필요"
        staleHours >= 48 -> "${staleHours / 24}일 전 데이터"
        staleHours > 0 -> "${staleHours}시간 전 데이터"
        else -> null
    }

    /** 습도는 BLE 로 직접 듣는 opensrc 5대만 값이 있다. 없으면 -1. */
    val humText: String? get() = if (hum >= 0) "습도 $hum%" else null

    /** "CO₂ 612ppm" 또는 "eCO₂ 612ppm(추정)". 값이 없으면 null */
    val co2Text: String? get() = if (co2 < 0) null else if (co2Kind == "eCO2") "eCO₂ ${co2}ppm(추정)" else "CO₂ ${co2}ppm"
}

val BASE_SENSORS = listOf(
    MockSensor("s1", "01", "도서관 뒷편", 9.8f, 52, .6f, 0, 270f, 92f),
    MockSensor("s2", "02", "사회과학대 입구", 8.4f, 55, .4f, 0, 214f, 126f),
    MockSensor("s3", "03", "이마트24 건너편", 7.9f, 57, .3f, 0, 160f, 160f),
    MockSensor("s4", "04", "테니스장 앞", 6.1f, 63, -.2f, 0, 104f, 192f),
    MockSensor("s5", "05", "테니스장 건너편", 6.7f, 61, .1f, 0, 50f, 224f),
    MockSensor("s6", "06", "센서 06", 8.9f, 54, .5f, 0, 92f, 62f),
    MockSensor("s7", "07", "센서 07", 7.2f, 59, 0f, 0, 306f, 206f),
    MockSensor("s8", "08", "센서 08", 8.1f, 56, .2f, 0, 190f, 44f),
    MockSensor("s9", "09", "센서 09", 7.5f, 60, -.1f, 2, 258f, 166f),
    MockSensor("s10", "10", "센서 10", 9.1f, 51, .7f, 0, 322f, 60f),
    MockSensor("s11", "11", "센서 11", 6.9f, 62, -.3f, 5, 40f, 122f),
    MockSensor("s12", "12", "센서 12", 7.7f, 58, .2f, 0, 176f, 236f),
)

const val MAP_W = 358f
const val MAP_H = 272f

/** 지도의 길(프로토타입 `v`). */
val ROADS: List<List<Pair<Float, Float>>> = listOf(
    listOf(14f to 246f, 50f to 224f, 104f to 192f, 160f to 160f, 214f to 126f, 270f to 92f, 322f to 60f, 350f to 42f),
    listOf(160f to 160f, 126f to 110f, 92f to 62f, 70f to 26f),
    listOf(92f to 62f, 190f to 44f, 270f to 92f),
    listOf(214f to 126f, 258f to 166f, 306f to 206f, 344f to 236f),
    listOf(104f to 192f, 176f to 236f, 232f to 262f),
    listOf(40f to 122f, 104f to 192f),
)

/** 지도에 이름을 표시하는 센서(프로토타입 `ir`). */
val LABELLED_SENSORS = setOf("s1", "s2", "s3", "s4", "s5")

/** 처음 들어 본 센서(프로토타입 `y`). */
val INITIAL_HEARD = listOf("s1", "s2", "s3", "s4")

/** 실제 BLE 센서 id(opensrc4) → 목업 센서 id(s4). */
fun mockIdOf(realId: String): String? = Regex("^opensrc(\\d+)$").matchEntire(realId)?.let { "s${it.groupValues[1]}" }

/** 온도·순위로 계산하는 캠퍼스 상태. [sensors] 가 바뀌면 새로 만든다. */
class Campus(
    val sensors: List<MockSensor>,
    /** 서버에서 받은 실제 센서면 true(목업이면 false) */
    val real: Boolean = false,
    /** 센서별 최근 온도 흐름(이력 API, 오래된 것부터) */
    val trends: Map<String, List<Float>> = emptyMap(),
    /** 캠퍼스의 실제 바깥 기온(기준 기온, 기상 데이터). 모르면 null */
    val refTemp: Float? = null,
) {
    /** 평균과 순위는 유효한 최신 온도만 사용한다. */
    private val good = sensors.filter { it.usable }
    /**
     * 순위·평균·가장 따뜻한/추운 곳이 어떤 값으로 계산됐는지(언제, 몇 곳). 목업이면 null.
     * 예: "1시간 안에 갱신된 8곳 기준 · 11:41~11:42 측정"
     */
    fun basisText(nowMs: Long = System.currentTimeMillis()): String? {
        if (!real) return null
        if (good.isEmpty()) return "비교 가능한 최신 온도 데이터 없음"
        val times = good.mapNotNull { it.measuredAtMs }
        val span = if (times.isEmpty()) "" else {
            val a = fmtMeasured(times.min(), nowMs); val b = fmtMeasured(times.max(), nowMs)
            if (a == b) " · $a 측정" else " · $a~$b 측정"
        }
        val head = if (good.all { it.usable }) "1시간 안에 갱신된 ${good.size}곳 기준"
        else "지금 갱신 중인 센서가 없어 최근 값 ${good.size}곳 기준"
        return head + span
    }

    /**
     * 센서 주변의 실제 기온 추정(방법 A, 2026-12-02 팀 결정).
     * 주변 온도 = 기준 기온 + (이 센서의 보정 온도 − 캠퍼스 센서 보정 온도 평균).
     * 센서 공통의 발열·햇빛 편향은 평균을 빼면 사라지고, 센서 사이의 차이(그늘·양지 등)만 남는다.
     * 기준 기온을 모르면 센서 보정 온도를 그대로 쓴다.
     */
    fun aroundOf(calibrated: Float?): Float {
        if (calibrated == null) return refTemp ?: Float.NaN
        return refTemp?.let { it + (differenceOf(calibrated) ?: 0f) } ?: calibrated
    }

    fun differenceOf(calibrated: Float?): Float? =
        calibrated?.takeIf { good.isNotEmpty() }?.minus(average)

    fun calibratedTemperature(id: String, raw: Float? = null): Float? {
        val s = sensor(id)
        if (raw == null && !s.usable) return null
        return (raw ?: s.temp).takeIf { com.team8.soundwalk.preprocess.Preprocessor.validTemp(it) }
            ?.let { com.team8.soundwalk.preprocess.Preprocessor.actualTemp(id, it) }
    }

    fun aroundTemp(id: String): Float = aroundOf(calibratedTemperature(id))
    /** 캠퍼스 평균 주변 기온(= 기준 기온). 기준 기온을 모르면 센서 보정 평균 */
    val aroundAverage: Float get() = refTemp ?: average

    /** 순위·평균에 쓰는 센서 수 */
    val usableCount: Int get() = good.size
    /** 1시간 안에 실제로 측정된 센서가 하나라도 있는지. 없으면 홈·지도에 온도를 보여 주지 않는다. */
    val hasFresh: Boolean get() = real && sensors.any { it.usable }
    /** 쓸 수 있는 센서는 따뜻한 순, 멈췄거나 이상한 센서는 맨 뒤 */
    val ranked = good.sortedByDescending { it.calibratedTemp } + sensors.filter { it !in good }.sortedBy { it.staleHours }
    val average = good.map { it.calibratedTemp }.average().toFloat()
    val warmest get() = good.maxByOrNull { it.calibratedTemp }
    val coldest get() = good.minByOrNull { it.calibratedTemp }

    /** 서버 응답에 없는 센서(예: 꺼진 센서)는 목업 값으로 대신해 화면이 멈추지 않게 한다. */
    fun sensor(id: String): MockSensor = sensors.firstOrNull { it.id == id }
        ?: BASE_SENSORS.firstOrNull { it.id == id }?.let { if (real) it.copy(bad = true) else it }
        ?: MockSensor(id, id.removePrefix("x"), "센서 " + id.removePrefix("x"), Float.NaN, -1, 0f, 0, MAP_W / 2, MAP_H / 2, bad = true)
    /** 온도가 같으면 같은 순위(서버 온도는 정수라 동점이 많다). */
    fun rank(id: String): Int {
        val s = sensor(id)
        if (s !in good) return sensors.size
        return good.count { it.calibratedTemp > s.calibratedTemp } + 1
    }

    /** 순위로 정한 색 구간(0 차가움 … 5 따뜻함). */
    fun tone(id: String): Int {
        if (sensor(id) !in good) return 0
        return min(5, floor((good.size - rank(id)).toFloat() / good.size * 6).toInt())
    }

    fun place(id: String): String {
        if (sensor(id) !in good) return if (sensor(id).invalidTemperature) "온도 측정값 확인 필요" else "오래된 데이터라 순위에서 빠진 곳"
        val r = rank(id)
        return when (r) {
            1 -> "지금 캠퍼스에서 가장 따뜻한 곳"
            good.size -> "지금 캠퍼스에서 가장 추운 곳"
            else -> "캠퍼스에서 ${r}번째로 따뜻한 곳"
        }
    }

    /** 오늘 온도 변화 10점(프로토타입 `ne`). */
    fun history(id: String): List<Float> {
        val s = sensor(id)
        if (real) return trends[id]?.takeIf { it.size >= 2 } ?: listOf(s.temp, s.temp)
        val base = s.temp - s.d1h
        val k = .8f + (s.no.toInt() % 4) * .12f
        val pts = listOf(1.4f, .9f, .3f, -.4f, -.9f, -1.2f, -.8f, -.3f).map { round1(base + it * k) }
        return pts + round1(base) + s.temp
    }

    /** BLE 로 받은 실제 값을 해당 센서에 덮어쓴다. */
    /** BLE 로 받은 실제 값(원시값)을 해당 센서에 덮어쓴다. */
    fun withLive(live: Map<String, LiveValue>): Campus {
        if (live.isEmpty()) return this
        val knownIds = sensors.mapTo(HashSet()) { it.id }
        val stations = sensors + live.keys.filterNot { it in knownIds }.map(::sensor)
        return Campus(stations.map { s ->
            val v = live[s.id] ?: return@map s
            val validLiveTemp = v.temp?.takeIf { com.team8.soundwalk.preprocess.Preprocessor.validTemp(it) }
            val useLiveTemperature = !v.temperatureRejected && validLiveTemp != null &&
                v.staleHours == 0 && v.measuredAtMs != null &&
                (s.measuredAtMs == null || v.measuredAtMs >= s.measuredAtMs)
            s.copy(
                temp = if (useLiveTemperature) validLiveTemp!! else s.temp,
                hum = v.humidity?.toInt() ?: s.hum,
                co2 = v.co2 ?: s.co2, co2Kind = v.co2Kind ?: s.co2Kind, aqi = v.aqi ?: s.aqi, tvoc = v.tvoc ?: s.tvoc,
                staleHours = if (useLiveTemperature) v.staleHours else s.staleHours,
                bad = v.temperatureRejected || (v.temp != null && validLiveTemp == null) || (!useLiveTemperature && s.bad),
                measuredAtMs = if (useLiveTemperature) v.measuredAtMs else s.measuredAtMs,
            )
        }, real, trends, refTemp)
    }
}

fun round1(v: Float) = Math.round(v * 10f) / 10f

/** 측정 시각 표시: 오늘이면 "11:42", 다른 날이면 "11/24 12:20" */
fun fmtMeasured(ms: Long, nowMs: Long = System.currentTimeMillis()): String {
    val zone = java.util.TimeZone.getTimeZone("Asia/Seoul")
    val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.KOREA).apply { timeZone = zone }
    val sameDay = day.format(java.util.Date(ms)) == day.format(java.util.Date(nowMs))
    val f = java.text.SimpleDateFormat(if (sameDay) "HH:mm" else "M/d HH:mm", java.util.Locale.KOREA).apply { timeZone = zone }
    return f.format(java.util.Date(ms))
}
/** 화면용 온도 포맷. 이미 보정된 값만 전달한다(중복 보정 방지). */
fun fmtTemp(v: Float) = if (v.isFinite()) "약 %.1f℃".format(v) else "온도 데이터 없음"
/** 센서가 잰 그대로의 값(보정 전). 진단·설명용 */
fun fmtSensorTemp(v: Float) = "%.1f℃".format(v)
/** 주변 실제 기온으로 환산한 값(센서 함체 발열 편향을 뺌) */
fun fmtAroundTemp(v: Float) = "주변 약 %.1f℃".format(v)
/** 센서가 잰 값 표시용 짧은 문구 */
fun fmtMeasuredTemp(v: Float) = "센서 측정 %.1f℃".format(v)

/** 온도 → 색 구간(프로토타입 `ae`). */
fun toneOfTemp(t: Float) = max(0, min(5, floor((t - 3f) / 9f * 6f).toInt()))

fun fnv(s: String): Int {
    var t = 2166136261L.toInt()
    for (ch in s) t = (t xor ch.code) * 16777619
    return t
}

/** BLE 로 방금 받은 센서 값 */
data class LiveValue(
    val temp: Float?, val humidity: Float?, val co2: Int?, val co2Kind: String?,
    val aqi: Int?, val tvoc: Int?, val measuredAtMs: Long?, val staleHours: Int,
    val temperatureRejected: Boolean,
)

data class CoverSpec(
    val tone: Int,
    val genre: String,
    val seed: Int,
    val sensorId: String? = null,
    val stickerTone: Int = tone,
    val useShoeFallback: Boolean = false,
)

fun sensorCover(campus: Campus, id: String, genre: String) = CoverSpec(campus.tone(id), genre, fnv(id), sensorId = id)

// ───────── 걷기 기록 ─────────
/** 걷기 중 지난 센서 하나와 그때의 값(WD-5). co2Kind 는 "CO2"(실측) 또는 "eCO2"(추정). */
data class WalkPass(
    val sensorId: String, val atMs: Long, val temp: Float?, val co2: Int?, val co2Kind: String?, val humidity: Float? = null,
)

data class Walk(
    val id: String, val title: String, val date: String, val time: String, val genre: String,
    val seconds: Int, val sensorIds: List<String>, val offset: Float, val saved: Boolean,
    val passes: List<WalkPass> = emptyList(),
    val avgSpeed: Float? = null,
    val seed: Int = 0,
    val representativeSensorId: String? = null,
)

val INITIAL_WALKS = listOf(
    Walk("w1", "아침 등굣길", "2026-11-13", "08:50", "hiphop", 720, listOf("s4", "s3", "s2", "s1"), 0f, true),
    Walk("w2", "도서관 가는 길", "2026-11-12", "18:05", "jazz", 900, listOf("s5", "s4", "s2", "s1"), -3.5f, false),
    Walk("w3", "점심 가는 길", "2026-11-12", "12:30", "hiphop", 540, listOf("s4", "s3", "s2"), 2f, true),
    Walk("w4", "1교시 가는 길", "2026-11-11", "08:45", "ballad", 660, listOf("s4", "s3", "s2", "s1"), -1.5f, false),
    Walk("w5", "저녁 산책", "2026-11-10", "19:20", "jazz", 1080, listOf("s1", "s2", "s3", "s5"), -2.4f, true),
    Walk("w6", "월요일 등굣길", "2026-11-09", "08:52", "hiphop", 720, listOf("s4", "s3", "s2", "s1"), -3.6f, false),
    Walk("w7", "공강 산책", "2026-11-06", "16:10", "ballad", 840, listOf("s3", "s2", "s1"), 3f, false),
    Walk("w8", "학생식당 가는 길", "2026-11-04", "12:20", "jazz", 600, listOf("s2", "s3", "s4"), 1.2f, false),
    Walk("w9", "첫 걷기", "2026-11-02", "08:48", "hiphop", 780, listOf("s4", "s3", "s2", "s1"), 2.4f, true),
)

/** 지날 때 기록한 온도가 있으면 그 값, 없으면(예전 기록) 지금 값으로 대신한다. */
fun Campus.walkTemp(w: Walk, sensorId: String): Float? {
    val pass = w.passes.firstOrNull { it.sensorId == sensorId }
    return if (pass != null) pass.temp else sensor(sensorId).takeIf { it.usable }?.let { it.temp + w.offset }
}

fun Campus.walkCalibratedTemp(w: Walk, sensorId: String): Float? =
    walkTemp(w, sensorId)?.let { calibratedTemperature(sensorId, it) }

fun Campus.walkUsable(w: Walk) = w.sensorIds.filter { walkCalibratedTemp(w, it) != null }
fun Campus.walkAverage(w: Walk) = walkUsable(w).mapNotNull { walkCalibratedTemp(w, it) }.average().toFloat()
fun Campus.walkWarm(w: Walk) = walkUsable(w).maxByOrNull { walkCalibratedTemp(w, it)!! }
fun Campus.walkCold(w: Walk) = walkUsable(w).minByOrNull { walkCalibratedTemp(w, it)!! }
fun Campus.walkCover(w: Walk, genre: String = w.genre): CoverSpec {
    val sensorId = w.representativeSensorId?.takeIf { it in w.sensorIds } ?: w.sensorIds.firstOrNull()
    val walkTone = toneOfTemp(walkAverage(w))
    return CoverSpec(
        tone = walkTone,
        genre = genre,
        seed = fnv(sensorId ?: w.id),
        sensorId = sensorId,
        stickerTone = sensorId?.let { tone(it) } ?: walkTone,
        useShoeFallback = true,
    )
}

val DAY_NAMES = listOf("일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일")
fun parseDate(s: String): LocalDate = LocalDate.parse(s)
fun fmtDate(d: LocalDate) = "${d.monthValue}월 ${d.dayOfMonth}일 ${DAY_NAMES[d.dayOfWeek.value % 7]}"
fun fmtDate(s: String) = fmtDate(parseDate(s))
fun fmtDuration(sec: Int) = if (sec < 60) "${max(1, sec)}초" else "${Math.round(sec / 60f)}분"
fun fmtClock(sec: Float): String {
    val t = max(0, floor(sec).toInt())
    return "${t / 60}:${"%02d".format(t % 60)}"
}

fun walkTitleFor(hour: Int) = when {
    hour < 5 -> "밤 걷기"; hour < 11 -> "아침 걷기"; hour < 14 -> "점심 걷기"
    hour < 18 -> "오후 걷기"; hour < 22 -> "저녁 걷기"; else -> "밤 걷기"
}

// ───────── 소리의 뜻 ─────────
data class Meaning(val sound: String, val reason: String)

/** 센서 값이 어떤 소리가 되는지 설명하는 문장(프로토타입 `_e`). */
fun Campus.meanings(sensorId: String, genre: String, offset: Float = 0f, tempOverride: Float? = null): List<Meaning> {
    val rules = GENRE_RULES[genre] ?: GENRE_RULES.getValue("hiphop")
    fun inst(key: String) = rules.first { it.first == key }.second
    val s = sensor(sensorId)
    val raw = tempOverride ?: (s.temp + offset).takeIf { s.usable }
    val corrected = calibratedTemperature(sensorId, raw)
    val diff = differenceOf(corrected)
    val rank = rank(sensorId)
    val total = usableCount
    val around = aroundOf(corrected)
    val step = min(4, max(0, (around / 30f * 5).toInt())) // 주변 기온 0~30℃ 5단계(SG-2)
    val tier = if (!s.usable || total <= 1) 1 else ((rank - 1) * 3 / total).coerceIn(0, 2) // 0 상, 1 중, 2 하(순위에서 빠지면 중)
    val out = mutableListOf(
        Meaning("${inst("온도")} ${listOf("가장 낮음", "낮음", "가운데", "높음", "가장 높음")[step]}", if (!around.isFinite()) "온도 데이터 없음" else if (corrected == null) "외부 기준 기온 ${fmtTemp(around)}" else "주변 온도 ${fmtTemp(around)}"),
        Meaning(
            "${inst("캠퍼스 평균과의 차이")} " + when { diff == null -> "중간"; diff > 0.5f -> "밝음"; diff < -0.5f -> "어두움"; else -> "중간" },
            if (diff == null) "비교 가능한 온도 데이터 없음" else if (abs(diff) < 0.05f) "캠퍼스 평균과 같음" else "캠퍼스 평균보다 ${"%.1f".format(abs(diff))}℃ ${if (diff < 0) "추움" else "따뜻함"}",
        ),
        Meaning(
            "${inst("최근 1시간 온도 변화")} " + if (!s.usable || !s.trendKnown) "유지" else when { s.d1h >= 0.5f -> "올라감"; s.d1h <= -0.5f -> "내려감"; else -> "유지" },
            if (!s.usable || !s.trendKnown) "최근 1시간 변화 데이터 부족" else if (abs(s.d1h) < 0.05f) "최근 1시간 변화 없음"
            else "최근 1시간 ${"%.1f".format(abs(s.d1h))}℃ ${if (s.d1h > 0) "오름" else "내림"}",
        ),
        Meaning(
            "${inst("CO2/eCO2")} " + if (s.co2 < 0) "기본" else when { s.co2 >= 1200 -> "어둡고 부드러움"; s.co2 >= 800 -> "조금 부드러움"; else -> "또렷함" },
            (s.co2Text ?: "CO₂ 데이터 없음") + " · 공기질 경보가 아닌 음악 표현",
        ),
        Meaning(
            "${inst("캠퍼스 온도 순위")} " + listOf("3겹", "2겹", "1겹")[tier],
            if (!s.usable) place(sensorId) else if (rank == 1) "캠퍼스에서 가장 따뜻함" else if (rank >= total) "캠퍼스에서 가장 추움" else "캠퍼스에서 ${rank}번째로 따뜻함",
        ),
        Meaning(
            "${inst("오늘 일교차")} " + (s.dailyRange?.takeIf { s.usable }?.let { if (it >= 10f) "큼" else if (it >= 5f) "보통" else "작음" } ?: "보통"),
            s.dailyRange?.takeIf { s.usable }?.let { "오늘 일교차(0시~지금) ${"%.1f".format(it)}℃" } ?: "오늘 일교차 데이터 부족",
        ),
    )
    if (s.staleHours > 0) out += Meaning("전체 소리 먹먹함", "${s.staleHours}시간 전 데이터")
    return out
}

// ───────── 재생 목록(트랙) ─────────
data class Track(
    val id: String, val kind: String, val title: String, val subtitle: String, val context: String,
    val duration: Int, val cover: CoverSpec, val genre: String,
    val walkId: String? = null, val sensorId: String? = null,
)

fun Campus.walkTrack(w: Walk, genre: String = w.genre) = Track(
    "walk:${w.id}:$genre", "walk", w.title, "${genreName(genre)} 30초 요약", "내 기록", 30, walkCover(w, genre), genre, walkId = w.id,
)

fun Campus.sensorTrack(s: MockSensor, genre: String) = Track(
    "sensor:${s.id}:$genre", "sensor", s.name, "${genreName(genre)} 지금 소리", "사운드 지도", 15, sensorCover(this, s.id, genre), genre, sensorId = s.id,
)

fun Campus.previewTrack(g: Genre) = Track(
    "preview:${g.id}", "preview", "${g.name} 미리 듣기", g.inst, "장르", 12,
    CoverSpec(toneOfTemp(average), g.id, fnv(g.id)), g.id,
)

fun soundtrackTrack(genre: String) = Track(
    "soundtrack", "soundtrack", "나의 캠퍼스 사운드트랙", "2026 가을 ${genreName(genre)}", "캠퍼스 랩드", 96,
    CoverSpec(6, genre, 7), genre,
)


// ───────── 랩드 ─────────
data class WrappedStats(
    val top: List<Pair<MockSensor, Int>>, val coldest: Walk?, val genres: List<Triple<String, String, Int>>,
    val totalSeconds: Int, val count: Int, val heardCount: Int, val favorite: String,
)

fun Campus.wrappedStats(walks: List<Walk>, heardCount: Int): WrappedStats {
    val counts = LinkedHashMap<String, Int>()
    val secs = READY_GENRES.associate { it.id to 0 }.toMutableMap()
    var total = 0
    for (w in walks) {
        w.sensorIds.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        secs[w.genre] = (secs[w.genre] ?: 0) + w.seconds
        total += w.seconds
    }
    val top = counts.entries.sortedByDescending { it.value }.take(5).map { sensor(it.key) to it.value }
    val genres = READY_GENRES.map { Triple(it.id, it.name, secs[it.id] ?: 0) }.sortedByDescending { it.third }
    return WrappedStats(top, walks.filter { walkAverage(it).isFinite() }.minByOrNull { walkAverage(it) }, genres, total, walks.size, heardCount, genres.first().first)
}
