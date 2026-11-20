package com.team8.soundwalk.data

import com.team8.soundwalk.network.SensorApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 센서 하나의 최근 온도 흐름. [points] 는 오래된 것부터, [d1h] 는 최근 1시간 변화(℃). */
data class Trend(val points: List<Float>, val d1h: Float?)

/**
 * 과거 값 조회(API-3). **서버 부하를 막기 위해 어제~오늘 범위의 아주 짧은 구간만** 받는다.
 *
 * 지켜야 하는 한도(코드로 강제):
 *  - 시작 시각은 현재보다 [MAX_LOOKBACK_SEC](12시간) 이전으로 가지 않는다.
 *  - 한 번에 요청하는 구간은 [WINDOW_SEC](3분), 행 수는 [LIMIT] 이하. 다음 페이지(cursor)는 따라가지 않는다.
 *  - 요청 사이는 [MIN_GAP_MS] 이상 띄운다(서버 한도 분당 30회보다 훨씬 적게).
 *  - 같은 센서는 [CACHE_MS] 동안 다시 받지 않는다.
 *  - 429/503 이 오면 [BACKOFF_MS] 동안 모든 이력 요청을 멈춘다.
 */
class HistoryRepository(
    private val api: SensorApi,
    private val apiKey: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val log: (String) -> Unit = {},
) {
    private sealed interface Win {
        data class Ok(val avg: Float?) : Win
        data object Failed : Win
    }

    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, Trend?>>()
    private var lastCallAt = 0L
    private var blockedUntil = 0L

    val enabled: Boolean get() = apiKey.isNotBlank()

    /** [labName] 은 `sensor 07` 형식. 키가 없거나 막혔거나 실패하면 null. */
    suspend fun trend(labName: String): Trend? {
        if (!enabled) return null
        return mutex.withLock {
            cache[labName]?.let { (at, t) -> if (clock() - at < CACHE_MS) return@withLock t }
            if (clock() < blockedUntil) return@withLock null

            val avgs = ArrayList<Float?>()
            for (h in OFFSETS_HOURS) {
                val center = clock() / 1000.0 - h * 3600.0
                when (val w = window(labName, center - WINDOW_SEC / 2.0, center + WINDOW_SEC / 2.0)) {
                    is Win.Ok -> avgs += w.avg
                    Win.Failed -> { cache[labName] = clock() to null; return@withLock null }
                }
            }
            val points = avgs.filterNotNull()
            val latest = avgs.last()
            val hourAgo = avgs[OFFSETS_HOURS.indexOf(1)]
            val result = if (points.size >= 2) {
                Trend(points, if (latest != null && hourAgo != null) latest - hourAgo else null)
            } else null
            cache[labName] = clock() to result
            result
        }
    }

    private suspend fun window(lab: String, start: Double, end: Double): Win {
        val now = clock() / 1000.0
        require(end - start <= WINDOW_SEC + 1) { "이력 구간이 너무 깁니다" }
        require(start >= now - MAX_LOOKBACK_SEC - WINDOW_SEC) { "이력 시작이 너무 과거입니다" }

        val wait = lastCallAt + MIN_GAP_MS - clock()
        if (wait > 0) pause(wait)
        lastCallAt = clock()
        return try {
            val r = api.history(apiKey, lab, start, end, LIMIT)
            when {
                r.code() == 429 || r.code() == 503 -> {
                    val sec = r.headers()["Retry-After"]?.toLongOrNull() ?: 0L
                    blockedUntil = clock() + maxOf(BACKOFF_MS, sec * 1000)
                    log("이력 조회가 막혔어요(${r.code()}). 잠시 쉬어요")
                    Win.Failed
                }
                !r.isSuccessful -> { log("이력 조회 실패 ${r.code()}"); Win.Failed }
                else -> Win.Ok(r.body()?.rows.orEmpty().mapNotNull { it.temp?.toFloat() }.takeIf { it.isNotEmpty() }?.average()?.toFloat())
            }
        } catch (e: Exception) {
            log("이력 조회 오류: ${e.message}")
            Win.Failed
        }
    }

    companion object {
        const val WINDOW_SEC = 180
        const val MAX_LOOKBACK_SEC = 12 * 3600
        const val LIMIT = 30
        const val MIN_GAP_MS = 3_000L
        const val CACHE_MS = 10 * 60_000L
        const val BACKOFF_MS = 60_000L
        /** 지금으로부터 몇 시간 전 구간을 볼지(오래된 것부터). 모두 12시간 이내. */
        val OFFSETS_HOURS = listOf(12, 8, 4, 2, 1, 0)
    }
}
