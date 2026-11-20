package com.team8.soundwalk.ble

import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.Source

/** 안드로이드 API 에 의존하지 않는 광고 해석기(JVM 단위 테스트 가능). */
class AdvParser(private val registry: SensorRegistry) {

    /** 해석된 광고 1건. */
    data class Advertisement(
        val sensorId: String,
        val rssi: Int,
        val reading: SensorReading,
        val receivedAtMs: Long,
    )

    /** 해석 결과. 실패 이유는 현장 진단 로그용. */
    sealed interface Result {
        data class Ok(val ad: Advertisement) : Result

        /** 우리 센서가 아님(무시해도 되는 광고). */
        data object NotOurs : Result
        data class MacMismatch(val name: String, val mac: String) : Result
        data class MissingServiceData(val sensorId: String) : Result
        data class BadLength(val sensorId: String, val length: Int) : Result
    }

    fun parse(
        deviceName: String?,
        mac: String?,
        rssi: Int,
        serviceData: ByteArray?,
        nowMs: Long,
    ): Result {
        val byName = registry.findByAdvertisedName(deviceName) ?: return Result.NotOurs
        val byMac = registry.findByMac(mac)
        if (byMac == null || byMac.id != byName.id) {
            return Result.MacMismatch(deviceName.orEmpty(), mac.orEmpty())
        }
        if (serviceData == null) return Result.MissingServiceData(byName.id)
        val packet = SensorPacket.parse(serviceData)
            ?: return Result.BadLength(byName.id, serviceData.size)

        // 센서 공용 API 명세(v4): opensrc3, opensrc4 는 센서 문제로 온도/습도를 0 으로 보낸다.
        // 온도와 습도가 동시에 0 이면 측정 실패로 보고 값 없음(null)으로 취급한다.
        val bothZero = packet.temperatureC == 0f && packet.humidityPercent == 0f
        val reading = SensorReading(
            sensorId = byName.id,
            tempC = if (bothZero) null else packet.temperatureC,
            humidity = if (bothZero) null else packet.humidityPercent,
            aqi = packet.aqi,
            tvocPpb = packet.tvocPpb,
            eco2Ppm = packet.eco2Ppm,
            // [추정] 센서 시각이 epoch 초라고 가정. 단위가 다르면 이 줄만 바꾸면 된다.
            measuredAtMs = packet.timestampRaw * 1000L,
            source = Source.BLE,
        )
        return Result.Ok(Advertisement(byName.id, rssi, reading, nowMs))
    }
}
