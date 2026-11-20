package com.team8.soundwalk.data

import com.team8.soundwalk.mock.BASE_SENSORS
import com.team8.soundwalk.mock.MAP_H
import com.team8.soundwalk.mock.MAP_W
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.network.MapItem
import com.team8.soundwalk.preprocess.Preprocessor
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** `/sensor/api/map` 응답(API-1)을 화면용 센서 목록으로 바꾼다. 순수 함수라 단위 테스트가 쉽다. */
object CampusMapper {
    /** 연구실 이름 → 화면 id. opensrc1~5(s1~s5)는 BLE 로도 들리는 센서다. */
    val OPENSRC_LAB_TO_ID = mapOf("sensor 07" to "s1", "sensor 15" to "s2", "sensor 31" to "s3", "sensor 32" to "s4", "sensor 33" to "s5")
    private val LAB_NAME = Regex("^sensor\\s*0*(\\d{1,2})$", RegexOption.IGNORE_CASE)
    private const val PAD = 26f

    /** 연구실 이름을 `sensor 07` 형식으로 맞춘다. 센서가 아니면 null(pws01, vs01 등은 미사용). */
    fun normalizeLab(name: String?): String? {
        val m = LAB_NAME.matchEntire(name?.trim().orEmpty()) ?: return null
        return "sensor %02d".format(m.groupValues[1].toInt())
    }

    fun idOf(lab: String): String = OPENSRC_LAB_TO_ID[lab] ?: ("x" + lab.removePrefix("sensor "))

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

    /**
     * @return 센서 목록, 쓸 수 있는 센서가 없으면 null.
     * 같은 센서가 direct/mobile 로 두 번 나오면 time 이 최신인 항목만 쓴다(FR-SRV-04).
     */
    fun toSensors(items: List<MapItem>, nowMs: Long): List<MockSensor>? {
        val latest = HashMap<String, Pair<MapItem, Long>>()
        for (it in items) {
            val lab = normalizeLab(it.sensor) ?: continue
            if (it.latitude == null || it.longitude == null || it.temperature == null) continue
            val t = parseTime(it.time) ?: Long.MIN_VALUE
            val old = latest[lab]
            if (old == null || t > old.second) latest[lab] = it to t
        }
        if (latest.isEmpty()) return null

        val minLat = latest.values.minOf { it.first.latitude!! }
        val maxLat = latest.values.maxOf { it.first.latitude!! }
        val minLon = latest.values.minOf { it.first.longitude!! }
        val maxLon = latest.values.maxOf { it.first.longitude!! }
        // 위도 1도와 경도 1도의 길이가 다르므로 경도에 cos(위도)를 곱해 모양을 맞춘다.
        val kx = cos(Math.toRadians((minLat + maxLat) / 2))
        val w = max(1e-9, (maxLon - minLon) * kx)
        val h = max(1e-9, maxLat - minLat)
        val scale = min((MAP_W - 2 * PAD) / w, (MAP_H - 2 * PAD) / h)
        val offX = (MAP_W - w * scale) / 2
        val offY = (MAP_H - h * scale) / 2

        return latest.entries.sortedBy { it.key }.map { (lab, v) ->
            val (m, t) = v
            val id = idOf(lab)
            val no = lab.removePrefix("sensor ")
            val mock = BASE_SENSORS.firstOrNull { it.id == id && OPENSRC_LAB_TO_ID.containsValue(id) }
            val hours = if (m.fresh == false) {
                if (t == Long.MIN_VALUE) 2 else max(1, ((nowMs - t) / 3_600_000L).toInt())
            } else 0
            MockSensor(
                id = id, no = no, name = mock?.name ?: "센서 $no",
                temp = m.temperature!!.toFloat(), hum = -1, d1h = 0f, staleHours = hours,
                x = (offX + (m.longitude!! - minLon) * kx * scale).toFloat(),
                y = (offY + (maxLat - m.latitude!!) * scale).toFloat(),
                co2 = m.co2 ?: -1,
                bad = !Preprocessor.validTemp(m.temperature.toFloat()),
            )
        }
    }
}
