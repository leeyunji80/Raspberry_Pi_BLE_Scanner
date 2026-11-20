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

data class Genre(val id: String, val name: String, val tempo: String, val inst: String, val ready: Boolean)

val GENRES = listOf(
    Genre("ballad", "발라드", "60에서 80 BPM", "피아노와 현악기", true),
    Genre("hiphop", "힙합", "85에서 95 BPM", "드럼 비트와 베이스", true),
    Genre("jazz", "재즈", "곡마다 다른 빠르기", "피아노와 색소폰", true),
    Genre("pop", "팝", "100에서 130 BPM", "신시사이저와 4박 킥", false),
    Genre("indie", "인디", "곡마다 다른 빠르기", "어쿠스틱 기타", false),
)
val READY_GENRES = GENRES.filter { it.ready }
fun genreName(id: String) = GENRES.first { it.id == id }.name

/** 장르별로 센서 값이 어떤 소리를 바꾸는지(프로토타입 `m`). */
val GENRE_RULES: Map<String, List<Pair<String, String>>> = mapOf(
    "ballad" to listOf(
        "온도" to "피아노 멜로디 음높이", "습도" to "현악기 울림", "캠퍼스 평균과의 차이" to "장조와 단조 화음",
        "최근 1시간 변화" to "선율이 오르내리는 방향", "캠퍼스 안 순위" to "쌓이는 악기 수",
        "이슬점" to "배경 소리 두께", "오늘 일교차" to "셈여림의 폭",
    ),
    "hiphop" to listOf(
        "온도" to "베이스 음높이", "습도" to "샘플 소리의 먹먹함", "캠퍼스 평균과의 차이" to "킥 드럼 세기",
        "최근 1시간 변화" to "하이햇 쪼개기", "캠퍼스 안 순위" to "드럼 패턴 종류",
        "이슬점" to "스네어 잔향", "오늘 일교차" to "비트 변주 빈도",
    ),
    "jazz" to listOf(
        "온도" to "색소폰 멜로디 음높이", "습도" to "공간 울림", "캠퍼스 평균과의 차이" to "즉흥 연주의 음 개수",
        "최근 1시간 변화" to "워킹 베이스 방향", "캠퍼스 안 순위" to "화음 복잡도",
        "이슬점" to "브러시 드럼 질감", "오늘 일교차" to "솔로 길이",
    ),
)

/** 모든 장르에서 같은 규칙(프로토타입 `h`). */
val COMMON_RULES = listOf(
    "센서와의 거리" to "소리 크기", "시간대" to "배경 분위기", "걷는 속도" to "빠르기", "오래된 데이터" to "먹먹한 소리",
)

data class MockSensor(
    val id: String, val no: String, val name: String,
    val temp: Float, val hum: Int, val d1h: Float, val staleHours: Int,
    val x: Float, val y: Float,
    /** 서버 지도에서 받은 이산화탄소(ppm). 모르면 -1 */
    val co2: Int = -1,
    /** 온도가 범위를 벗어난 비정상 값(FR-PRE-01) */
    val bad: Boolean = false,
) {
    /** 순위·평균에 쓸 수 있는 센서: 값이 정상이고 하루 넘게 멈추지 않았다(FR-PRE-06). */
    val usable: Boolean get() = !bad && staleHours < 24

    /** 목록에 보여 줄 상태 문구. 정상이면 null. */
    val problemText: String? get() = when {
        bad -> "센서 값이 이상해요"
        staleHours >= 48 -> "${staleHours / 24}일 전 데이터"
        staleHours > 0 -> "${staleHours}시간 전 데이터"
        else -> null
    }

    /** 습도는 BLE 로 직접 듣는 opensrc 5대만 값이 있다. 없으면 -1. */
    val humText: String? get() = if (hum >= 0) "습도 $hum%" else null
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
) {
    private val good = sensors.filter { it.usable }.ifEmpty { sensors }
    /** 쓸 수 있는 센서는 따뜻한 순, 멈췄거나 이상한 센서는 맨 뒤 */
    val ranked = good.sortedByDescending { it.temp } + sensors.filter { it !in good }.sortedBy { it.staleHours }
    val average = good.map { it.temp }.average().toFloat()
    val warmest get() = good.maxBy { it.temp }
    val coldest get() = good.minBy { it.temp }

    /** 서버 응답에 없는 센서(예: 꺼진 센서)는 목업 값으로 대신해 화면이 멈추지 않게 한다. */
    fun sensor(id: String) = sensors.firstOrNull { it.id == id } ?: BASE_SENSORS.first { it.id == id }
    /** 온도가 같으면 같은 순위(서버 온도는 정수라 동점이 많다). */
    fun rank(id: String): Int {
        val s = sensor(id)
        if (s !in good) return sensors.size
        return good.count { it.temp > s.temp } + 1
    }

    /** 순위로 정한 색 구간(0 차가움 … 5 따뜻함). */
    fun tone(id: String): Int {
        if (sensor(id) !in good) return 0
        return min(5, floor((good.size - rank(id)).toFloat() / good.size * 6).toInt())
    }

    fun place(id: String): String {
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
    fun withLive(live: Map<String, Pair<Float?, Float?>>): Campus {
        if (live.isEmpty()) return this
        return Campus(sensors.map { s ->
            val v = live[s.id] ?: return@map s
            s.copy(temp = v.first ?: s.temp, hum = v.second?.toInt() ?: s.hum, staleHours = 0)
        }, real, trends)
    }
}

fun round1(v: Float) = Math.round(v * 10f) / 10f
fun fmtTemp(v: Float) = "%.1f℃".format(v)

/** 온도 → 색 구간(프로토타입 `ae`). */
fun toneOfTemp(t: Float) = max(0, min(5, floor((t - 3f) / 9f * 6f).toInt()))

fun fnv(s: String): Int {
    var t = 2166136261L.toInt()
    for (ch in s) t = (t xor ch.code) * 16777619
    return t
}

data class CoverSpec(val tone: Int, val genre: String, val seed: Int)

fun sensorCover(campus: Campus, id: String, genre: String) = CoverSpec(campus.tone(id), genre, fnv(id))

// ───────── 걷기 기록 ─────────
data class Walk(
    val id: String, val title: String, val date: String, val time: String, val genre: String,
    val seconds: Int, val sensorIds: List<String>, val offset: Float, val saved: Boolean,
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

fun Campus.walkTemp(w: Walk, sensorId: String) = sensor(sensorId).temp + w.offset
/** 걷기에서 지나간 센서 중 값이 정상이고 멈추지 않은 것만 계산에 쓴다(없으면 전부). */
fun Campus.walkUsable(w: Walk) = w.sensorIds.filter { sensor(it).usable }.ifEmpty { w.sensorIds }
fun Campus.walkAverage(w: Walk) = walkUsable(w).map { walkTemp(w, it) }.average().toFloat()
fun Campus.walkWarm(w: Walk) = walkUsable(w).maxBy { walkTemp(w, it) }
fun Campus.walkCold(w: Walk) = walkUsable(w).minBy { walkTemp(w, it) }
fun Campus.walkCover(w: Walk, genre: String = w.genre) = CoverSpec(toneOfTemp(walkAverage(w)), genre, fnv(w.id))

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
fun Campus.meanings(sensorId: String, genre: String, offset: Float = 0f): List<Meaning> {
    val g = if (genre == "ballad" || genre == "jazz") genre else "hiphop"
    val s = sensor(sensorId)
    val total = sensors.size
    val rank = rank(sensorId)
    val diff = s.temp - average
    val cold = diff < 0
    val same = abs(diff) < .05f
    val upper = rank <= total / 2f
    val rising = s.d1h > .05f
    val falling = s.d1h < -.05f
    val humid = s.hum >= 58
    val humKnown = s.hum >= 0
    fun pick(ballad: String, hiphop: String, jazz: String) = when (g) { "ballad" -> ballad; "jazz" -> jazz; else -> hiphop }

    val out = mutableListOf(
        Meaning(
            if (same) pick("화음이 머무름", "킥 드럼 보통", "즉흥 음이 보통")
            else pick(if (cold) "단조 화음" else "장조 화음", if (cold) "킥 드럼 약함" else "킥 드럼 셈", if (cold) "즉흥 음이 적음" else "즉흥 음이 많음"),
            if (same) "캠퍼스 평균과 같음" else "캠퍼스 평균보다 ${"%.1f".format(abs(diff))}℃ ${if (cold) "추움" else "따뜻함"}",
        ),
        Meaning(
            pick(
                if (upper) "피아노 멜로디 높음" else "피아노 멜로디 낮음",
                if (upper) "베이스 높음" else "베이스 낮음",
                if (upper) "색소폰 멜로디 높음" else "색소폰 멜로디 낮음",
            ),
            "온도 ${fmtTemp(s.temp + offset)}",
        ),
        Meaning(
            pick(
                if (rising) "선율이 올라감" else if (falling) "선율이 내려감" else "선율이 머무름",
                if (rising) "하이햇 잘게 쪼갬" else if (falling) "하이햇 느슨함" else "하이햇 그대로",
                if (rising) "워킹 베이스 올라감" else if (falling) "워킹 베이스 내려감" else "워킹 베이스 머무름",
            ),
            if (rising) "최근 1시간 ${"%.1f".format(s.d1h)}℃ 오름"
            else if (falling) "최근 1시간 ${"%.1f".format(abs(s.d1h))}℃ 내림" else "최근 1시간 변화 없음",
        ),
        Meaning(
            if (!humKnown) pick("현악기 울림 보통", "샘플 소리 보통", "공간 울림 보통") else pick(
                if (humid) "현악기 울림 김" else "현악기 울림 짧음",
                if (humid) "샘플 소리 먹먹함" else "샘플 소리 또렷함",
                if (humid) "공간 울림 큼" else "공간 울림 작음",
            ),
            if (humKnown) "습도 ${s.hum}%" else "습도 값 없음(기본값)",
        ),
        Meaning(
            pick(
                if (upper) "악기 여러 겹" else "악기 한두 겹",
                if (upper) "드럼 패턴 촘촘함" else "드럼 패턴 단순함",
                if (upper) "화음 복잡함" else "화음 단순함",
            ),
            if (rank == 1) "캠퍼스에서 가장 따뜻함" else if (rank == total) "캠퍼스에서 가장 추움" else "캠퍼스에서 ${rank}번째로 따뜻함",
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

// ───────── 걷기(라이브) ─────────
/** 걷는 길: 테니스장 건너편 → 도서관 뒷편 (프로토타입 `Se`). */
val WALK_PATH = listOf("s5", "s4", "s3", "s2", "s1")
const val WALK_LENGTH = 400f
const val WALK_SPEED = 6.5f

fun walkLevels(dist: Float) = WALK_PATH.mapIndexed { i, id -> id to max(0f, 1 - abs(dist - i * 100f) / 100f) }
fun nearestOnPath(dist: Float) = WALK_PATH[(Math.round(dist / 100f)).coerceIn(0, WALK_PATH.size - 1)]
fun Campus.positionOnPath(dist: Float): Pair<Float, Float> {
    val t = (dist / 100f).coerceIn(0f, (WALK_PATH.size - 1).toFloat())
    val i = min(WALK_PATH.size - 2, floor(t).toInt())
    val a = sensor(WALK_PATH[i]); val b = sensor(WALK_PATH[i + 1]); val f = t - i
    return (a.x + (b.x - a.x) * f) to (a.y + (b.y - a.y) * f)
}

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
    val top = counts.entries.sortedByDescending { it.value }.take(3).map { sensor(it.key) to it.value }
    val genres = READY_GENRES.map { Triple(it.id, it.name, secs[it.id] ?: 0) }.sortedByDescending { it.third }
    return WrappedStats(top, walks.minByOrNull { walkAverage(it) }, genres, total, walks.size, heardCount, genres.first().first)
}
