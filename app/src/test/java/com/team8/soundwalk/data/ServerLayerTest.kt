package com.team8.soundwalk.data

import com.team8.soundwalk.network.HistoryResponse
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

    @Test fun `같은 센서는 60초에 1건만`() {
        val q = UploadQueue({ now }) { SendResult.OK }
        assertTrue(q.offer(item("sensor 07", "a")))
        assertFalse(q.offer(item("sensor 07", "b")))
        now += 61_000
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

class HistoryRepositoryTest {
    private class FakeApi(val onCall: (String, Double, Double, Int) -> Response<HistoryResponse>) : SensorApi {
        val calls = ArrayList<Triple<Double, Double, Int>>()
        override suspend fun map(): List<MapItem> = emptyList()
        override suspend fun sensing(mac: String, sensor: String, sender: String, mode: String, temp: Float, co2: Int, time: Double, rssi: Int?): Response<SensingResponse> =
            throw UnsupportedOperationException()
        override suspend fun history(apiKey: String, sensor: String, start: Double, end: Double, limit: Int): Response<HistoryResponse> {
            calls += Triple(start, end, limit)
            return onCall(sensor, start, end, limit)
        }
    }

    private fun ok(vararg temps: Double) = Response.success(HistoryResponse(temps.size, temps.map { HistoryRow(0.0, it, 600, "direct") }, null))

    @Test fun `키가 없으면 호출하지 않는다`() = runBlocking {
        val api = FakeApi { _, _, _, _ -> ok(10.0) }
        assertNull(HistoryRepository(api, "").trend("sensor 07"))
        assertTrue(api.calls.isEmpty())
    }

    @Test fun `구간은 짧고 12시간 이내이며 행 수는 제한된다`() = runBlocking {
        var now = 1_800_000_000_000L
        val api = FakeApi { _, _, _, _ -> ok(10.0, 12.0) }
        val repo = HistoryRepository(api, "key", { now }, { now += it })
        val t = repo.trend("sensor 07")
        assertNotNull(t)
        assertEquals(6, api.calls.size)
        api.calls.forEach { (s, e, l) ->
            assertTrue(e - s <= 181)
            assertTrue(l <= 30)
            assertTrue(now / 1000.0 - s <= 12 * 3600 + 400)
        }
    }

    @Test fun `같은 센서는 캐시를 쓰고 요청 간격을 둔다`() = runBlocking {
        var now = 1_800_000_000_000L
        var waited = 0L
        val api = FakeApi { _, _, _, _ -> ok(10.0, 11.0) }
        val repo = HistoryRepository(api, "key", { now }, { waited += it; now += it })
        repo.trend("sensor 07")
        val first = api.calls.size
        repo.trend("sensor 07")
        assertEquals(first, api.calls.size)
        assertTrue(waited >= (first - 1) * HistoryRepository.MIN_GAP_MS)
    }

    @Test fun `429 가 오면 한동안 모두 멈춘다`() = runBlocking {
        var now = 1_800_000_000_000L
        val api = FakeApi { _, _, _, _ -> Response.error(429, "".toResponseBody()) }
        val repo = HistoryRepository(api, "key", { now }, { now += it })
        assertNull(repo.trend("sensor 07"))
        val n = api.calls.size
        assertEquals(1, n)
        assertNull(repo.trend("sensor 15"))
        assertEquals(n, api.calls.size)
    }

    @Test fun `최근 1시간 변화를 계산한다`() = runBlocking {
        var now = 1_800_000_000_000L
        val base = now / 1000.0
        val api = FakeApi { _, s, _, _ ->
            val hoursAgo = Math.round((base - s) / 3600.0)
            ok(if (hoursAgo == 0L) 12.0 else if (hoursAgo == 1L) 10.0 else 8.0)
        }
        val t = HistoryRepository(api, "key", { now }, { now += it }).trend("sensor 07")!!
        assertEquals(2f, t.d1h!!, 0.2f)
    }
}
