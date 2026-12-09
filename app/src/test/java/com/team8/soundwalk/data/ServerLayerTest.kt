package com.team8.soundwalk.data

import com.team8.soundwalk.network.HistoryResponse
import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.SensorState
import com.team8.soundwalk.domain.Source
import com.team8.soundwalk.domain.UserState
import com.team8.soundwalk.domain.WalkSnapshot
import com.team8.soundwalk.network.HistoryRow
import com.team8.soundwalk.network.MapItem
import com.team8.soundwalk.network.SensorApi
import com.team8.soundwalk.network.SensingResponse
import com.team8.soundwalk.preprocess.Preprocessor
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CampusMapperTest {
    private fun item(sensor: String, lat: Double, lon: Double, t: Int, time: String, fresh: Boolean = true, mode: String = "direct") =
        MapItem(sensor, lat, lon, t.toDouble(), 600, time, fresh, mode)

    private val now = CampusMapper.parseTime("Tue Nov 10 09:00:00 2026")!!

    @Test fun `연구실 이름을 sensor 두자리로 맞추고 미사용 센서는 버린다`() {
        assertEquals("sensor 07", CampusMapper.normalizeLab("sensor7"))
        assertEquals("sensor 07", CampusMapper.normalizeLab("sensor 07"))
        assertNull(CampusMapper.normalizeLab("pws01"))
        assertNull(CampusMapper.normalizeLab("vs01"))
    }

    @Test fun `opensrc 5대는 s1~s5 로 연결된다`() {
        val s = CampusMapper.toSensors(
            listOf(item("sensor 07", 36.63, 127.45, 8, "Tue Nov 10 08:59:00 2026"), item("sensor 18", 36.62, 127.46, 9, "Tue Nov 10 08:59:00 2026")), now,
        )!!
        assertEquals(listOf("s1", "x18"), s.map { it.id }.sortedBy { if (it == "s1") 0 else 1 })
        assertEquals("도서관 뒷편", s.first { it.id == "s1" }.name)
        assertEquals("센서 18", s.first { it.id == "x18" }.name)
        assertEquals(-1, s.first().hum)
    }

    @Test fun `같은 센서가 두 번 나오면 시각이 최신인 것을 쓴다`() {
        val s = CampusMapper.toSensors(
            listOf(
                item("sensor 33", 36.63, 127.45, 5, "Tue Nov 10 08:00:00 2026", mode = "direct"),
                item("sensor 33", 36.63, 127.45, 9, "Tue Nov 10 08:50:00 2026", mode = "mobile"),
            ), now,
        )!!
        assertEquals(1, s.size)
        assertEquals(9f, s[0].temp)
    }

    @Test fun `fresh 가 false 이면 몇 시간 전인지 계산한다`() {
        val s = CampusMapper.toSensors(listOf(item("sensor 18", 36.62, 127.46, 9, "Tue Nov 10 06:00:00 2026", fresh = false)), now)!!
        assertEquals(3, s[0].staleHours)
    }

    @Test fun `좌표는 지도 안에 들어온다`() {
        val s = CampusMapper.toSensors(
            listOf(item("sensor 01", 36.620, 127.450, 8, "Tue Nov 10 08:59:00 2026"), item("sensor 02", 36.640, 127.470, 9, "Tue Nov 10 08:59:00 2026")), now,
        )!!
        s.forEach {
            assertTrue(it.x in 0f..358f)
            assertTrue(it.y in 0f..272f)
        }
    }

    @Test fun `쓸 수 있는 센서가 없으면 null`() {
        assertNull(CampusMapper.toSensors(listOf(item("pws01", 36.6, 127.4, 5, "Tue Nov 10 08:59:00 2026")), now))
    }
}

class PreprocessorTest {
    @Test fun `범위 경계`() {
        assertTrue(Preprocessor.validTemp(-20f)); assertTrue(Preprocessor.validTemp(70f))
        assertFalse(Preprocessor.validTemp(70.1f)); assertFalse(Preprocessor.validTemp(null))
        assertTrue(Preprocessor.validEco2(400)); assertFalse(Preprocessor.validEco2(399)); assertFalse(Preprocessor.validEco2(10_001))
    }

    @Test fun `시각이 하루 넘게 어긋나면 수신 시각을 쓴다`() {
        val now = 1_800_000_000_000L
        assertEquals(now, Preprocessor.sanitizeTime(now - 25 * 3_600_000L, now))
        assertEquals(now - 1000, Preprocessor.sanitizeTime(now - 1000, now))
    }

    @Test fun `스파이크`() {
        assertTrue(Preprocessor.isSpike(20f, listOf(12f, 12f, 12f)))
        assertFalse(Preprocessor.isSpike(13f, listOf(12f, 12f, 12f)))
        assertFalse(Preprocessor.isSpike(20f, listOf(12f)))
    }
}

class UploadQueueTest {
    private var now = 1_000_000L
    private fun item(sensor: String, key: String) = UploadItem("mac", sensor, "me", 10f, 600, 1.0, -70, key)

    @Test fun `같은 센서는 10초에 1건만`() {
        val q = UploadQueue({ now }) { SendResult.OK }
        assertTrue(q.offer(item("sensor 07", "a")))
        assertFalse(q.offer(item("sensor 07", "b")))
        now += 11_000
        assertTrue(q.offer(item("sensor 07", "c")))
        assertTrue(q.offer(item("sensor 15", "d")))
    }

    @Test fun `같은 측정값은 다시 보내지 않는다`() {
        val q = UploadQueue({ now }, minIntervalMs = 0) { SendResult.OK }
        assertTrue(q.offer(item("sensor 07", "a")))
        assertFalse(q.offer(item("sensor 07", "a")))
    }

    @Test fun `실패하면 대기 후 재시도하고 성공하면 비운다`() = runBlocking {
        var ok = false
        var calls = 0
        val q = UploadQueue({ now }) { calls++; if (ok) SendResult.OK else SendResult.RETRY }
        q.offer(item("sensor 07", "a"))
        q.flush()
        assertEquals(1, q.pending); assertEquals(1, calls)
        q.flush() // 아직 대기 중
        assertEquals(1, calls)
        ok = true
        now += 6_000
        assertEquals(1, q.flush())
        assertEquals(0, q.pending)
    }

    @Test fun `400 은 버린다`() = runBlocking {
        val q = UploadQueue({ now }) { SendResult.DROP }
        q.offer(item("sensor 07", "a"))
        q.flush()
        assertEquals(0, q.pending)
    }

    @Test fun `큐는 100건을 넘기지 않는다`() {
        val q = UploadQueue({ now }, minIntervalMs = 0) { SendResult.RETRY }
        repeat(150) { q.offer(item("s$it", "k$it")) }
        assertEquals(100, q.pending)
    }
}

/** Room 대신 쓰는 메모리 DAO */
private class FakeHistoryDao : com.team8.soundwalk.data.local.HistoryDao {
    val points = LinkedHashMap<Pair<String, Long>, com.team8.soundwalk.data.local.HistoryPointEntity>()
    val ranges = ArrayList<com.team8.soundwalk.data.local.HistoryRangeEntity>()
    override suspend fun insertPoints(p: List<com.team8.soundwalk.data.local.HistoryPointEntity>) { p.forEach { points[it.sensor to it.bucketSec] = it } }
    override suspend fun insertRange(r: com.team8.soundwalk.data.local.HistoryRangeEntity) { ranges += r }
    override suspend fun ranges(sensor: String) = ranges.filter { it.sensor == sensor }.sortedBy { it.startSec }
    override suspend fun points(sensor: String, fromSec: Long, toSec: Long) =
        points.values.filter { it.sensor == sensor && it.bucketSec >= fromSec && it.bucketSec < toSec }.sortedBy { it.bucketSec }
    override suspend fun cachedSensors() = ranges.map { it.sensor }.distinct()
    override suspend fun prunePoints(beforeSec: Long) { points.entries.removeIf { it.value.bucketSec < beforeSec } }
    override suspend fun pruneRanges(beforeSec: Long) { ranges.removeIf { it.endSec < beforeSec } }
}

class SnapshotUploaderTest {
    private class FakeApi(private val response: Response<SensingResponse>) : SensorApi {
        override suspend fun map(): List<MapItem> = error("Unexpected map request")
        override suspend fun sensing(mac: String, sensor: String, sender: String, mode: String,
            temp: Float, co2: Int, time: String, rssi: Int?
        ): Response<SensingResponse> = response
        override suspend fun history(apiKey: String, sensor: String, start: Long, end: Long,
            limit: Int, cursor: String?
        ): Response<HistoryResponse> = error("Unexpected history request")
    }

    @Test fun `HTTP 200과 success가 모두 확인되면 전송 대기열에서 뺀다`() = runBlocking {
        assertEquals(0, pendingAfter(Response.success(SensingResponse("success", null, 1L, null))))
        val errorBody = SensingResponse("error", null, null, "Storage failure")
        assertEquals(1, pendingAfter(Response.success(errorBody)))
        assertEquals(1, pendingAfter(Response.success(null)))
        assertEquals(1, pendingAfter(Response.success(202, SensingResponse("success", null, 1L, null))))
    }

    private suspend fun pendingAfter(response: Response<SensingResponse>): Int {
        val now = 1_800_000_000_000L
        val reading = SensorReading("sensor 04", 20f, null, null, null, 600, now, Source.BLE, "02:00:00:00:00:04")
        val snapshot = WalkSnapshot(listOf(SensorState("sensor 04", reading, -60f, 1f, 0)), UserState("sensor 04"), now)
        var pending = -1
        val uploader = SnapshotUploader(FakeApi(response), SensorRegistry(emptyList()), "test",
            enabled = { true }, clock = { now }, onPending = { pending = it })
        uploader.onSnapshot(snapshot)
        return pending
    }
}

class HistoryRepositoryTest {
    private class Call(val start: Double, val end: Double, val limit: Int, val cursor: String?)

    private class FakeApi(val onCall: (Call) -> Response<HistoryResponse>) : SensorApi {
        val calls = ArrayList<Call>()
        override suspend fun map(): List<MapItem> = emptyList()
        override suspend fun sensing(mac: String, sensor: String, sender: String, mode: String, temp: Float, co2: Int, time: String, rssi: Int?): Response<SensingResponse> =
            throw UnsupportedOperationException()
        override suspend fun history(apiKey: String, sensor: String, start: Long, end: Long, limit: Int, cursor: String?): Response<HistoryResponse> {
            val c = Call(start.toDouble(), end.toDouble(), limit, cursor)
            calls += c
            return onCall(c)
        }
    }

    private val day = 24 * 3600L
    private var now = 1_800_000_000_000L
    private val nowSec get() = now / 1000

    private fun rows(vararg pairs: Pair<Long, Double>) =
        pairs.map { (ts, t) -> HistoryRow(ts.toDouble(), t, 600, "direct") }

    @Test fun `키가 없으면 호출하지 않는다`() = runBlocking {
        val api = FakeApi { Response.success(HistoryResponse(0, emptyList(), null)) }
        assertFalse(HistoryRepository(api, "", FakeHistoryDao()).ensure("sensor 07"))
        assertTrue(api.calls.isEmpty())
    }

    @Test fun `처음에는 어제 같은 시각 앞뒤 15분과 오늘 구간만 받는다(7일을 받지 않는다)`() = runBlocking {
        val api = FakeApi { Response.success(HistoryResponse(1, rows(nowSec - 60 to 12.0), null)) }
        val dao = FakeHistoryDao()
        val repo = HistoryRepository(api, "key", dao, { now }, { now += it })
        assertTrue(repo.ensure("sensor 07"))
        assertEquals(2, api.calls.size)
        // 모든 요청이 어제·오늘(48시간) 안이다.
        api.calls.forEach { assertTrue("start=${it.start}", nowSec - it.start.toLong() <= 2 * day) }
        // ① 오늘 구간은 지금에서 끝나고 하루를 넘지 않는다
        assertEquals(nowSec.toDouble(), api.calls[0].end, 5.0)
        assertTrue(api.calls[0].end - api.calls[0].start <= day)
        // ② 어제 같은 시각 ±15분
        assertEquals((nowSec - day - 900).toDouble(), api.calls[1].start, 5.0)
        assertEquals(1800.0, api.calls[1].end - api.calls[1].start, 5.0)
    }

    @Test fun `어제 비교가 실패해도 오늘 이력으로 두 음악 입력을 계산한다`() = runBlocking {
        val api = FakeApi { c ->
            if (c.end < nowSec - day / 2) Response.error(400, "".toResponseBody())
            else Response.success(HistoryResponse(2, rows(nowSec - 3600 to 10.0, nowSec - 60 to 12.0), null))
        }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { now += it })
        assertFalse(repo.ensure("sensor 07"))
        assertEquals(2, api.calls.size)
        val stats = repo.stats("sensor 07")
        assertEquals(2f, stats.d1hTemp!!, 0.01f)
        assertEquals(2f, stats.dailyRange!!, 0.01f)
        assertNull(stats.yesterdayTemp)
    }

    @Test fun `걷는 중 갱신은 오늘의 빠진 끝 구간만 채운다`() = runBlocking {
        val api = FakeApi { c ->
            Response.success(HistoryResponse(1, rows(c.end.toLong() - 60 to 12.0), null))
        }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { now += it })
        assertTrue(repo.ensure("sensor 07", includeYesterday = false))
        val firstEnd = api.calls.single().end
        now += 5 * 60_000
        assertTrue(repo.ensure("sensor 07", includeYesterday = false))
        assertEquals(1, api.calls.size)
        now += 5 * 60_000
        assertTrue(repo.ensure("sensor 07", includeYesterday = false))
        assertEquals(2, api.calls.size)
        assertEquals(firstEnd, api.calls.last().start, 0.0)
        assertEquals(nowSec.toDouble(), api.calls.last().end, 0.0)
    }

    @Test fun `다음 페이지는 이어 받되 3페이지에서 멈춘다`() = runBlocking {
        val api = FakeApi { c -> Response.success(HistoryResponse(1, rows(nowSec - 60 to 12.0), "more")) }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { now += it })
        repo.ensure("sensor 07")
        assertEquals(2 * HistoryRepository.MAX_PAGES, api.calls.size)
        assertEquals(3, HistoryRepository.MAX_PAGES)
    }

    @Test fun `받은 기간은 다시 부르지 않고 빠진 구간만 받는다`() = runBlocking {
        val api = FakeApi { Response.success(HistoryResponse(0, emptyList(), null)) }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { now += it })
        repo.ensure("sensor 07")
        val first = api.calls.size
        repo.ensure("sensor 07") // 바로 다시: 호출 없음
        assertEquals(first, api.calls.size)
        now += 3600_000 // 1시간 뒤: 어제·오늘 각각 새로 생긴 1시간 남짓만
        repo.ensure("sensor 07")
        assertEquals(first + 2, api.calls.size)
        api.calls.takeLast(2).forEach { c -> assertTrue("${c.end - c.start}", c.end - c.start in 1700.0..4000.0) }
    }

    @Test fun `요청 사이에 간격을 둔다`() = runBlocking {
        var waited = 0L
        val api = FakeApi { c -> Response.success(HistoryResponse(0, emptyList(), if (c.cursor == null) "a" else null)) }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { waited += it; now += it })
        repo.ensure("sensor 07")
        assertTrue(waited >= HistoryRepository.MIN_GAP_MS)
    }

    @Test fun `429 면 Retry-After 만큼 기다렸다가 다시 요청한다`() = runBlocking {
        var waited = 0L
        var n = 0
        val api = FakeApi {
            if (n++ == 0) Response.error<HistoryResponse>(
                "".toResponseBody(),
                okhttp3.Response.Builder()
                    .code(429).message("x").protocol(okhttp3.Protocol.HTTP_1_1).header("Retry-After", "7")
                    .request(okhttp3.Request.Builder().url("http://localhost/").build()).build(),
            ) else Response.success(HistoryResponse(0, emptyList(), null))
        }
        val repo = HistoryRepository(api, "key", FakeHistoryDao(), { now }, { waited += it; now += it })
        assertTrue(repo.ensure("sensor 07"))
        // 오늘 구간: 429 → 다시 요청(2회), 어제 구간: 1회
        assertEquals(3, api.calls.size)
        assertTrue(waited >= 7000)
    }

    @Test fun `캐시로 1시간 변화와 일교차와 어제 같은 시각을 계산한다`() = runBlocking {
        val dao = FakeHistoryDao()
        val b = { sec: Long -> (sec / 300) * 300 }
        dao.insertPoints(listOf(
            com.team8.soundwalk.data.local.HistoryPointEntity("sensor 07", b(nowSec - 60), 12f, 700),
            com.team8.soundwalk.data.local.HistoryPointEntity("sensor 07", b(nowSec - 3600), 10f, 600),
            com.team8.soundwalk.data.local.HistoryPointEntity("sensor 07", b(nowSec - day), 8f, 500),
        ))
        val st = HistoryRepository(FakeApi { throw IllegalStateException() }, "key", dao, { now }).stats("sensor 07")
        assertEquals(2f, st.d1hTemp!!, 0.01f)
        assertEquals(100, st.d1hCo2)
        assertEquals(8f, st.yesterdayTemp!!, 0.01f)
    }
}
