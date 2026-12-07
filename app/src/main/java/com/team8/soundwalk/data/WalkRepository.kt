package com.team8.soundwalk.data

import android.content.SharedPreferences
import com.google.gson.Gson
import com.team8.soundwalk.data.local.WalkDao
import com.team8.soundwalk.data.local.WalkEntity
import com.team8.soundwalk.data.local.WalkPassEntity
import com.team8.soundwalk.mock.Walk
import com.team8.soundwalk.mock.WalkPass

/** 장르 구간 하나(걷는 중 장르를 바꾸면 늘어난다). */
data class GenreSegment(val genre: String, val startMs: Long)

/**
 * 걷기 기록 저장소(RC-8). 스마트폰 안의 Room DB(soundwalk.db)에 저장하고 서버로 보내지 않는다.
 * 예전 버전이 설정 파일에 JSON 으로 저장한 기록은 처음 한 번 Room 으로 옮긴다.
 */
class WalkRepository(private val dao: WalkDao, private val prefs: SharedPreferences) {
    private val gson = Gson()

    suspend fun load(): List<Walk> {
        migrateFromPrefs()
        val passes = dao.passes().groupBy { it.walkId }
        return dao.walks().map { e -> e.toWalk(passes[e.id].orEmpty()) }
    }

    suspend fun save(w: Walk, segments: List<GenreSegment>) {
        dao.insert(w.toEntity(segments), w.passes.mapIndexed { i, p -> p.toEntity(w.id, i) })
    }

    suspend fun delete(id: String) = dao.delete(id)
    suspend fun setSaved(id: String, saved: Boolean) = dao.setSaved(id, saved)

    private suspend fun migrateFromPrefs() {
        val json = prefs.getString("walks", null) ?: return
        runCatching { gson.fromJson(json, Array<Walk>::class.java)?.toList().orEmpty() }.getOrDefault(emptyList()).forEach { w ->
            // 예전 기록에는 passes 가 없을 수 있다(Gson 은 기본값을 채우지 않아 null 이 들어온다).
            @Suppress("SENSELESS_COMPARISON")
            val passes = if (w.passes == null) emptyList() else w.passes
            dao.insert(w.copy(passes = passes).toEntity(listOf(GenreSegment(w.genre, 0L))), passes.mapIndexed { i, p -> p.toEntity(w.id, i) })
        }
        prefs.edit().remove("walks").apply()
    }

    companion object {
        /**
         * 대표 장르: 누적 재생 시간이 가장 긴 장르, 동률이면 마지막 구간 장르(6.6절).
         */
        fun mainGenre(segments: List<GenreSegment>, endMs: Long): String {
            if (segments.isEmpty()) return "hiphop"
            val total = LinkedHashMap<String, Long>()
            segments.forEachIndexed { i, s ->
                val end = segments.getOrNull(i + 1)?.startMs ?: endMs
                total[s.genre] = (total[s.genre] ?: 0L) + (end - s.startMs).coerceAtLeast(0)
            }
            val best = total.values.max()
            val tied = total.filterValues { it == best }.keys
            return segments.last { it.genre in tied }.genre
        }

        fun encode(segments: List<GenreSegment>) = segments.joinToString(",") { "${it.genre}@${it.startMs}" }
        fun decode(text: String) = text.split(",").mapNotNull { part ->
            val (g, t) = part.split("@").takeIf { it.size == 2 } ?: return@mapNotNull null
            GenreSegment(g, t.toLongOrNull() ?: 0L)
        }
    }
}

private fun WalkEntity.toWalk(passes: List<WalkPassEntity>) = Walk(
    id = id, title = title, date = date, time = startTime, genre = genre, seconds = seconds,
    sensorIds = passes.sortedBy { it.order }.map { it.sensorId }, offset = 0f, saved = saved,
    passes = passes.sortedBy { it.order }.map { WalkPass(it.sensorId, it.atMs, it.temp, it.co2, it.co2Kind, it.humidity) },
    avgSpeed = avgSpeed, seed = seed, representativeSensorId = representativeSensorId,
)

private fun Walk.toEntity(segments: List<GenreSegment>) = WalkEntity(
    id = id, title = title, date = date, startTime = time, genre = genre,
    genreSegments = WalkRepository.encode(segments), seconds = seconds, avgSpeed = avgSpeed, seed = seed, saved = saved,
    representativeSensorId = representativeSensorId,
)

private fun WalkPass.toEntity(walkId: String, order: Int) =
    WalkPassEntity(walkId, order, sensorId, atMs, temp, co2, co2Kind, humidity)
