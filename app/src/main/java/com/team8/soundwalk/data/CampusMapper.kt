package com.team8.soundwalk.data

import com.team8.soundwalk.mock.BASE_SENSORS
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.network.MapItem
import com.team8.soundwalk.preprocess.Preprocessor
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

/** `/sensor/api/map` 응답(API-1)을 화면용 센서 목록으로 바꾼다. 순수 함수라 단위 테스트가 쉽다. */
object CampusMapper {
    /** 연구실 이름 → 화면 id. opensrc1~5(s1~s5)는 BLE 로도 들리는 센서다. */
    val OPENSRC_LAB_TO_ID = mapOf("sensor 07" to "s1", "sensor 15" to "s2", "sensor 31" to "s3", "sensor 32" to "s4", "sensor 33" to "s5")
    private val LAB_NAME = Regex("^sensor\\s*0*(\\d{1,2})$", RegexOption.IGNORE_CASE)

    /** 연구실 이름을 `sensor 07` 형식으로 맞춘다. 센서가 아니면 null(pws01, vs01 등은 미사용). */
    /** 이보다 오래된 측정은 "지금 값"으로 보지 않는다(1시간, DP-6) */
    const val STALE_MS = 3_600_000L

    fun normalizeLab(name: String?): String? {
        val m = LAB_NAME.matchEntire(name?.trim().orEmpty()) ?: return null
        return "sensor %02d".format(m.groupValues[1].toInt())
    }

    fun idOf(lab: String): String = OPENSRC_LAB_TO_ID[lab] ?: ("x" + lab.removePrefix("sensor "))

    /**
     * BLE 로 들린 센서 id → 지도의 센서 id.
     * opensrcN 은 s1~s5, 연구실 센서 `sensor 18` 은 x18. 알 수 없는 형식이면 null.
     */
    fun campusIdOfBle(bleId: String): String? {
        Regex("^opensrc(\\d)$").matchEntire(bleId)?.let { return "s" + it.groupValues[1] }
        val lab = normalizeLab(bleId) ?: return null
        return idOf(lab)
    }

    fun labOf(id: String): String? =
        OPENSRC_LAB_TO_ID.entries.firstOrNull { it.value == id }?.key
            ?: if (id.startsWith("x")) "sensor " + id.drop(1) else null

    /** 측정 시각(`Tue Nov 10 07:09:55 2026`, KST)을 epoch ms 로. 읽을 수 없으면 null. */
    fun parseTime(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return try {
            SimpleDateFormat("EEE MMM d HH:mm:ss yyyy", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("Asia/Seoul") }
                .parse(text.trim().replace(Regex("\\s+"), " "))?.time
        } catch (e: Exception) { null }
    }

    /** 같은 센서가 direct/mobile 로 두 번 나오면 time 이 최신인 항목만 쓴다(FR-SRV-04). 위치·온도가 없는 항목은 뺀다. */
    private fun latestByLab(items: List<MapItem>): Map<String, Pair<MapItem, Long>> {
        val latest = HashMap<String, Pair<MapItem, Long>>()
        for (it in items) {
            val lab = normalizeLab(it.sensor) ?: continue
            if (it.latitude == null || it.longitude == null || it.temperature == null) continue
            val t = parseTime(it.time) ?: Long.MIN_VALUE
            val old = latest[lab]
            if (old == null || t > old.second) latest[lab] = it to t
        }
        return latest
    }

    /** 센서 좌표 전체에 맞춘 위도·경도 → 지도 변환. 내 위치 점을 같은 지도에 찍는 데 쓴다. */
    fun projection(items: List<MapItem>): MapProjection? =
        MapProjection.fit(latestByLab(items).values.map { it.first.latitude!! to it.first.longitude!! })

    /** @return 센서 목록, 쓸 수 있는 센서가 없으면 null. */
    fun toSensors(items: List<MapItem>, nowMs: Long): List<MockSensor>? {
        val latest = latestByLab(items)
        if (latest.isEmpty()) return null
        val proj = projection(items) ?: return null

        return latest.entries.sortedBy { it.key }.map { (lab, v) ->
            val (m, t) = v
            val id = idOf(lab)
            val no = lab.removePrefix("sensor ")
            val mock = BASE_SENSORS.firstOrNull { it.id == id && OPENSRC_LAB_TO_ID.containsValue(id) }
            // 서버의 fresh 표시뿐 아니라 실제 측정 시각도 본다. 측정이 1시간보다 오래됐으면 지금 값이 아니다(DP-6).
            val ageMs = if (t == Long.MIN_VALUE) null else nowMs - t
            val stale = m.fresh == false || (ageMs != null && ageMs > STALE_MS)
            val hours = if (!stale) 0 else if (ageMs == null) 2 else max(1, (ageMs / 3_600_000L).toInt())
            MockSensor(
                id = id, no = no, name = mock?.name ?: "센서 $no",
                temp = m.temperature!!.toFloat(), hum = -1, d1h = 0f, staleHours = hours,
                x = proj.x(m.longitude!!), y = proj.y(m.latitude!!),
                co2 = m.co2 ?: -1,
                bad = !Preprocessor.validTemp(m.temperature.toFloat()),
                measuredAtMs = t.takeIf { it != Long.MIN_VALUE },
                lat = m.latitude, lon = m.longitude,
                // 오픈소스 센서 5대의 co2 는 eCO2(추정)이고 나머지는 실측 CO2 다.
                co2Kind = if (OPENSRC_LAB_TO_ID.containsKey(lab)) "eCO2" else "CO2",
                trendKnown = false,
            )
        }
    }
}
