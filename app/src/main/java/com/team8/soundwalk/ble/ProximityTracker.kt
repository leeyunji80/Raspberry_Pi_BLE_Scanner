package com.team8.soundwalk.ble

import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.SensorState
import com.team8.soundwalk.domain.UserState
import com.team8.soundwalk.domain.WalkSnapshot

/**
 * 광고를 받아 센서별 거리(음량)와 "가장 가까운 센서"를 계산한다.
 *
 * - RSSI → level: [strongDbm] 이상 1.0, [weakDbm] 이하 0.0, 사이는 선형. (현장 튜닝 대상)
 * - 마지막 수신 후 [lostAfterMs] 가 지나면 level 을 [fadeMs] 동안 0 으로 줄인다.
 * - 가장 가까운 센서 전환은 히스테리시스: 새 센서가 현재보다 [switchMarginDb] 이상 강할 때만.
 */
class ProximityTracker(
    private val sensorIds: List<String>,
    private val filter: RssiFilter = RssiFilter(),
    private val strongDbm: Float = -55f,
    private val weakDbm: Float = -90f,
    // 수업 자료(10주차): 폰 1대는 센서 광고를 약 2초에 1번 받는다. 4초면 한두 번만 놓쳐도 소리가 줄어들어서 6초로 둔다.
    private val lostAfterMs: Long = 6_000,
    private val fadeMs: Long = 4_000,
    private val switchMarginDb: Float = 6f,
) {
    /** 처음 목록(opensrc 5대) + 광고로 새로 들린 센서(연구실 센서 등) */
    private val ids = LinkedHashSet(sensorIds)
    private val lastSeen = HashMap<String, Long>()
    private val readings = HashMap<String, SensorReading>()
    private val rejectedTemperatureAt = HashMap<String, Long>()
    private var nearest: String? = null

    fun onAdvertisement(sensorId: String, rssi: Int, reading: SensorReading, nowMs: Long) {
        onSignal(sensorId, rssi, nowMs)
        onReading(reading)
        val rejectedAt = rejectedTemperatureAt[sensorId]
        if (reading.tempC != null && rejectedAt != null &&
            reading.measuredAtMs > rejectedAt && readings[sensorId] === reading
        ) {
            rejectedTemperatureAt.remove(sensorId)
        }
    }

    fun onRejectedTemperature(sensorId: String, rssi: Int, nowMs: Long, measuredAtMs: Long) {
        onSignal(sensorId, rssi, nowMs)
        val previousAt = readings[sensorId]?.measuredAtMs
        if (previousAt == null || measuredAtMs >= previousAt) {
            rejectedTemperatureAt.merge(sensorId, measuredAtMs, ::maxOf)
        }
    }

    /** 온도 이상값도 거리 신호는 보존하되 정상 측정값을 덮어쓰지 않는다. */
    fun onSignal(sensorId: String, rssi: Int, nowMs: Long) {
        ids += sensorId
        filter.update(sensorId, rssi)
        lastSeen[sensorId] = nowMs
    }

    /** 서버 등 다른 출처의 측정값 반영. 더 최신 측정 시각만 채택. level 에는 영향 없음. */
    fun onReading(reading: SensorReading, allowEqual: Boolean = false) {
        val prev = readings[reading.sensorId]
        val newer = prev == null ||
            reading.measuredAtMs > prev.measuredAtMs ||
            (allowEqual && reading.measuredAtMs == prev.measuredAtMs)
        if (newer) readings[reading.sensorId] = reading
    }

    fun levelFor(sensorId: String, nowMs: Long): Float {
        val rssi = filter.get(sensorId) ?: return 0f
        val seen = lastSeen[sensorId] ?: return 0f
        val base = ((rssi - weakDbm) / (strongDbm - weakDbm)).coerceIn(0f, 1f)
        val silent = nowMs - seen
        if (silent <= lostAfterMs) return base
        val fade = 1f - ((silent - lostAfterMs).toFloat() / fadeMs).coerceIn(0f, 1f)
        return base * fade
    }

    fun snapshot(nowMs: Long): WalkSnapshot {
        val states = ids.map { id ->
            val reading = readings[id]
            val seen = lastSeen[id]
            SensorState(
                sensorId = id,
                reading = reading,
                rssi = if (seen != null && seen + lostAfterMs + fadeMs >= nowMs) filter.get(id) else null,
                level = levelFor(id, nowMs),
                temperatureRejected = id in rejectedTemperatureAt,
                staleMinutes = reading?.let { ((nowMs - it.measuredAtMs) / 60_000L).toInt().coerceAtLeast(0) },
            )
        }
        updateNearest(states)
        return WalkSnapshot(states, UserState(nearest), nowMs)
    }

    private fun updateNearest(states: List<SensorState>) {
        val audible = states.filter { it.level > 0f && it.rssi != null }
        val best = audible.maxByOrNull { it.rssi!! }
        if (best == null) {
            nearest = null
            return
        }
        val current = states.firstOrNull { it.sensorId == nearest }
        if (current == null || current.level <= 0f || current.rssi == null) {
            nearest = best.sensorId
            return
        }
        if (best.sensorId != current.sensorId && best.rssi!! - current.rssi!! >= switchMarginDb) {
            nearest = best.sensorId
        }
    }
}
