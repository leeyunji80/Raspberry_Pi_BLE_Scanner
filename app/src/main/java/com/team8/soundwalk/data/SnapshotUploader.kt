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
    /** 일시정지 중에는 업로드를 멈춘다(WK-6). */
    private val paused: () -> Boolean = { false },
    private val onOffline: (Boolean) -> Unit = {},
) {
    private val queue = UploadQueue(clock) { item -> deliver(item) }

    suspend fun onSnapshot(snap: WalkSnapshot) {
        if (!enabled() || paused()) return
        val now = clock()
        for (state in snap.sensors) {
            if (state.temperatureRejected) continue
            val r = state.reading ?: continue
            if (r.source != Source.BLE) continue
            // opensrc 는 BLE 이름이 아니라 연구실 이름(sensor 07)으로, 연구실 센서는 광고 이름 그대로 보낸다.
            val site = registry.all.firstOrNull { it.id == r.sensorId }
            val lab = site?.labName ?: r.sensorId.takeIf { it.startsWith("sensor ") } ?: continue
            val mac = site?.macAddress ?: r.mac ?: continue
            // opensrc3·4 처럼 온도가 없는 값, 범위를 벗어난 값은 올리지 않는다(FR-UP-04).
            if (!Preprocessor.validTemp(r.tempC) || !Preprocessor.validEco2(r.eco2Ppm)) continue
            val at = Preprocessor.sanitizeTime(r.measuredAtMs, now)
            queue.offer(
                UploadItem(
                    mac = mac, sensor = lab, sender = senderId,
                    temp = r.tempC!!, co2 = r.eco2Ppm!!, timeSec = at / 1000.0,
                    rssi = state.rssi?.toInt(), key = "$lab@$at",
                )
            )
        }
        queue.flush()
        onPending(queue.pending)
        onOffline(queue.offline)
    }

    private suspend fun deliver(i: UploadItem): SendResult = try {
        val r = api.sensing(i.mac, i.sensor, i.sender, "mobile", i.temp, i.co2, "%.3f".format(java.util.Locale.US, i.timeSec), i.rssi)
        when {
            r.code() == 200 && r.body()?.status == "success" -> {
                log("서버로 보냄: ${i.sensor} ${"%.1f".format(i.temp)}℃")
                SendResult.OK
            }
            r.isSuccessful -> {
                log("서버 저장 성공을 확인하지 못했어요(HTTP ${r.code()}): ${i.sensor}")
                SendResult.RETRY
            }
            r.code() in 400..499 -> { log("서버가 값을 받지 않았어요(${r.code()}): ${i.sensor}"); SendResult.DROP }
            else -> SendResult.RETRY
        }
    } catch (e: Exception) {
        log("업로드 실패, 다시 시도해요: ${e.message}")
        SendResult.RETRY
    }
}
