package com.team8.soundwalk.data

import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.domain.Source
import com.team8.soundwalk.domain.WalkSnapshot
import com.team8.soundwalk.network.SensorApi
import com.team8.soundwalk.preprocess.Preprocessor

/**
 * BLE 로 받은 값을 전처리(범위 검사·시각 보정)한 뒤 서버(API-2)로 올린다.
 * 인증 없이 운영 데이터에 바로 반영되므로 [enabled] 가 꺼져 있으면 아무것도 보내지 않는다(FR-UP-01, FR-UP-07).
 */
class SnapshotUploader(
    private val api: SensorApi,
    private val registry: SensorRegistry,
    private val senderId: String,
    private val enabled: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = {},
    private val onPending: (Int) -> Unit = {},
) {
    private val queue = UploadQueue(clock) { item -> deliver(item) }

    suspend fun onSnapshot(snap: WalkSnapshot) {
        if (!enabled()) return
        val now = clock()
        for (state in snap.sensors) {
            val r = state.reading ?: continue
            if (r.source != Source.BLE) continue
            val site = registry.all.firstOrNull { it.id == r.sensorId } ?: continue
            // opensrc3·4 처럼 온도가 없는 값, 범위를 벗어난 값은 올리지 않는다(FR-UP-04).
            if (!Preprocessor.validTemp(r.tempC) || !Preprocessor.validEco2(r.eco2Ppm)) continue
            val at = Preprocessor.sanitizeTime(r.measuredAtMs, now)
            queue.offer(
                UploadItem(
                    mac = site.macAddress, sensor = site.labName, sender = senderId,
                    temp = r.tempC!!, co2 = r.eco2Ppm!!, timeSec = at / 1000.0,
                    rssi = state.rssi?.toInt(), key = "${site.labName}@$at",
                )
            )
        }
        queue.flush()
        onPending(queue.pending)
    }

    private suspend fun deliver(i: UploadItem): SendResult = try {
        val r = api.sensing(i.mac, i.sensor, i.sender, "mobile", i.temp, i.co2, i.timeSec, i.rssi)
        when {
            r.isSuccessful -> { log("서버로 보냄: ${i.sensor} ${"%.1f".format(i.temp)}℃"); SendResult.OK }
            r.code() in 400..499 -> { log("서버가 값을 받지 않았어요(${r.code()}): ${i.sensor}"); SendResult.DROP }
            else -> SendResult.RETRY
        }
    } catch (e: Exception) {
        log("업로드 실패, 다시 시도해요: ${e.message}")
        SendResult.RETRY
    }
}
