package com.team8.soundwalk.data

import com.team8.soundwalk.preprocess.Preprocessor

import com.team8.soundwalk.data.local.HistoryDao
import com.team8.soundwalk.data.local.HistoryPointEntity
import com.team8.soundwalk.data.local.HistoryRangeEntity
import com.team8.soundwalk.network.SensorApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/** 이력 캐시로 계산한 센서 한 대의 파생 값(DP-4). 이력이 부족하면 해당 값은 null(= "데이터 부족"). */
data class SensorStats(
    /** 오늘 0시부터의 1시간 평균 온도(그래프용, 오래된 것부터) */
    val todayPoints: List<Float>,
    /** 최근 1시간 온도 변화(℃) */
    val d1hTemp: Float?,
    /** 최근 1시간 CO2 변화(ppm) */
    val d1hCo2: Int?,
    /** 오늘 일교차(℃) = 오늘 최고 - 최저 */
    val dailyRange: Float?,
    /** 어제 같은 시각의 온도(℃) */
    val yesterdayTemp: Float?,
)

/**
 * 과거 이력(API-03)과 Room 캐시(SV-4).
 *  - **서버 부하를 막기 위해 어제·오늘의 짧은 구간만 받는다**(팀 원칙, 2026-11-25 수정. 예전에는 최근 7일을 받았다).
 *    ① 오늘 0시 ~ 지금(0시 직후에는 1시간 변화 계산을 위해 75분 전부터) ② 어제 같은 시각 앞뒤 15분.
 *    화면에 쓰는 값(오늘 그래프·일교차·최근 1시간 변화·어제 비교)은 모두 이 두 구간으로 계산된다.
 *  - 받은 기간은 기록해 두고 다시 부르지 않는다. 이후에는 캐시에 없는 구간만 받는다.
 *  - 한 번에 최대 [LIMIT] 행, 다음 페이지는 next_cursor 로 이어 받는다.
 *  - 요청 사이 [MIN_GAP_MS] 이상 띄운다(분당 20회 이하, 서버 한도 30회).
 *  - 429/503 은 Retry-After 초만큼 기다렸다가 같은 페이지를 다시 요청한다(최대 3번).
 */
class HistoryRepository(
    private val api: SensorApi,
    private val apiKey: String,
    private val dao: HistoryDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val log: (String) -> Unit = {},
    private val zone: ZoneId = ZoneId.of("Asia/Seoul"),
) {
    private val mutex = Mutex()
    private var lastCallAt = 0L

    val enabled: Boolean get() = apiKey.isNotBlank()

    /**
     * 오늘의 필요한 구간을 먼저 채운다. 어제 비교가 필요한 화면에선 두 구간을 독립적으로 요청한다.
     * @return 요청한 구간을 모두 조회했거나 캐시에 있으면 true. 실패해도 이미 받은 캐시는 쓴다.
     */
    suspend fun ensure(lab: String, includeYesterday: Boolean = true): Boolean {
        if (!enabled) return false
        return mutex.withLock {
            val now = clock() / 1000
            dao.prunePoints(now - KEEP_SEC)
            dao.pruneRanges(now - KEEP_SEC)
            var complete = true
            for ((from, to) in targets(now, includeYesterday)) {
                for ((s, e) in missing(dao.ranges(lab), from, to)) {
                    if (!fetch(lab, s, e)) {
                        complete = false
                        break
                    }
                }
            }
            complete
        }
    }

    /** 오늘 0시(또는 75분 전 중 이른 쪽)부터 지금까지. 비교할 때만 어제 같은 시각 ±15분을 추가한다. */
    private fun targets(now: Long, includeYesterday: Boolean): List<Pair<Long, Long>> = buildList {
        val midnight = Instant.ofEpochSecond(now).atZone(zone).toLocalDate().atStartOfDay(zone).toEpochSecond()
        add(minOf(midnight, now - 75 * 60) to now)
        if (includeYesterday) add((now - DAY_SEC - YESTERDAY_HALF_SEC) to (now - DAY_SEC + YESTERDAY_HALF_SEC))
    }

    /** 캐시에 있는 구간을 빼고 남는 구간. 끝부분 [REFRESH_SEC](10분) 미만의 틈은 무시해 너무 자주 부르지 않는다. */
    internal fun missing(ranges: List<HistoryRangeEntity>, from: Long, to: Long): List<Pair<Long, Long>> {
        val covered = ranges.map { maxOf(it.startSec, from) to minOf(it.endSec, to) }.filter { it.first < it.second }.sortedBy { it.first }
        val gaps = ArrayList<Pair<Long, Long>>()
        var cursor = from
        for ((s, e) in covered) {
            if (s > cursor) gaps += cursor to s
            cursor = maxOf(cursor, e)
        }
        if (cursor < to) gaps += cursor to to
        return gaps.filter { (s, e) -> e - s >= REFRESH_SEC }
    }

    private suspend fun fetch(lab: String, start: Long, end: Long): Boolean {
        val buckets = HashMap<Long, DoubleArray>() // bucket -> [tempSum, tempN, co2Sum, co2N]
        var cursor: String? = null
        var pages = 0
        do {
            var tries = 0
            while (true) {
                val wait = lastCallAt + MIN_GAP_MS - clock()
                if (wait > 0) pause(wait)
                lastCallAt = clock()
                val r = try {
                    api.history(apiKey, lab, start, end, LIMIT, cursor)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("이력 조회 오류($lab): ${e.message}")
                    return false
                }
                if (r.code() == 429 || r.code() == 503) {
                    if (++tries > 3) { log("이력 조회가 계속 거절돼요($lab, ${r.code()})"); return false }
                    val sec = r.headers()["Retry-After"]?.toLongOrNull() ?: 5L
                    log("이력 조회 대기 ${sec}초($lab, ${r.code()})")
                    pause(sec * 1000)
                    continue
                }
                if (!r.isSuccessful) { log("이력 조회 실패($lab): ${r.code()}"); return false }
                val body = r.body()
                body?.rows.orEmpty().forEach { row ->
                    val ts = row.timestamp ?: return@forEach
                    val b = buckets.getOrPut((ts.toLong() / BUCKET_SEC) * BUCKET_SEC) { DoubleArray(4) }
                    row.temp?.takeIf { Preprocessor.validTemp(it.toFloat()) }?.let { b[0] += it; b[1] += 1.0 }
                    row.co2?.let { b[2] += it.toDouble(); b[3] += 1.0 }
                }
                cursor = body?.nextCursor
                break
            }
            pages++
        } while (cursor != null && pages < MAX_PAGES)

        dao.insertPoints(buckets.map { (sec, v) ->
            HistoryPointEntity(lab, sec, if (v[1] > 0) (v[0] / v[1]).toFloat() else null, if (v[3] > 0) (v[2] / v[3]).toInt() else null)
        })
        dao.insertRange(HistoryRangeEntity(lab, start, end))
        log("이력 저장: $lab ${buckets.size}구간(${pages}번 요청)")
        return true
    }

    /** 캐시만으로 파생 값을 계산한다(서버를 부르지 않는다). */
    suspend fun stats(lab: String): SensorStats {
        val now = clock() / 1000
        val pts = dao.points(lab, now - DAY_SEC - 3600, now + 1)
        val validTemps = pts.filter { Preprocessor.validTemp(it.temp) }
        fun avgTemp(a: Long, b: Long) = validTemps.filter { it.bucketSec in a until b }.mapNotNull { it.temp }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        fun avgCo2(a: Long, b: Long) = pts.filter { it.bucketSec in a until b }.mapNotNull { it.co2 }.takeIf { it.isNotEmpty() }?.average()?.toInt()

        val midnight = Instant.ofEpochSecond(now).atZone(zone).toLocalDate().atStartOfDay(zone).toEpochSecond()
        val today = validTemps.filter { it.bucketSec >= midnight }
        val hourly = today.groupBy { (it.bucketSec - midnight) / 3600 }.toSortedMap().values.mapNotNull { h -> h.mapNotNull { it.temp }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }
        val todayTemps = today.mapNotNull { it.temp }

        val nowT = avgTemp(now - 15 * 60, now + 1)
        val agoT = avgTemp(now - 75 * 60, now - 45 * 60)
        val nowC = avgCo2(now - 15 * 60, now + 1)
        val agoC = avgCo2(now - 75 * 60, now - 45 * 60)
        return SensorStats(
            todayPoints = hourly,
            d1hTemp = if (nowT != null && agoT != null) nowT - agoT else null,
            d1hCo2 = if (nowC != null && agoC != null) nowC - agoC else null,
            dailyRange = if (todayTemps.size >= 2) todayTemps.max() - todayTemps.min() else null,
            yesterdayTemp = avgTemp(now - DAY_SEC - 15 * 60, now - DAY_SEC + 15 * 60),
        )
    }

    suspend fun cachedSensors(): List<String> = dao.cachedSensors()

    companion object {
        const val DAY_SEC = 24 * 3600L
        /** 캐시 보관 기간(이보다 오래된 값은 지운다). 어제 비교에 필요한 만큼만 둔다. */
        const val KEEP_SEC = 2 * DAY_SEC
        const val YESTERDAY_HALF_SEC = 15 * 60L
        const val BUCKET_SEC = 300L
        const val REFRESH_SEC = 600L
        const val LIMIT = 5000
        /** 오늘 구간(최대 24시간, 10초 간격이면 약 8,640행)도 2페이지면 끝난다. 더 많으면 멈춘다. */
        const val MAX_PAGES = 3
        const val MIN_GAP_MS = 3_000L
    }
}
