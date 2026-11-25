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
        /** 길이는 맞지만 값이 말이 안 된다(바이트 형식이 예상과 다름). 현장에서 형식을 확인하도록 원본을 남긴다. */
        data class Implausible(val sensorId: String, val bytes: ByteArray) : Result
    }

    fun parse(
        deviceName: String?,
        mac: String?,
        rssi: Int,
        serviceData: ByteArray?,
        nowMs: Long,
    ): Result {
        val byName = registry.findByAdvertisedName(deviceName)
            ?: return parseLab(deviceName, mac, rssi, serviceData, nowMs)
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
        // 2026-11-25 현장: opensrc3 는 시각만 빼고 전부 0 을 보냈다. 이럴 때 AQI·TVOC·eCO2 의 0 도 측정값이 아니다.
        val allZero = bothZero && packet.aqi == 0 && packet.tvocPpb == 0 && packet.eco2Ppm == 0
        val reading = SensorReading(
            sensorId = byName.id,
            tempC = if (bothZero) null else packet.temperatureC,
            humidity = if (bothZero) null else packet.humidityPercent,
            // AQI 는 1~5 단계라 0 은 측정 실패다. eCO2 는 센서 최솟값이 400ppm 이라 0 은 측정 실패다.
            aqi = packet.aqi.takeIf { it in 1..5 },
            tvocPpb = if (allZero) null else packet.tvocPpb,
            eco2Ppm = packet.eco2Ppm.takeIf { it > 0 },
            // [추정] 센서 시각이 epoch 초라고 가정. 단위가 다르면 이 줄만 바꾸면 된다.
            measuredAtMs = packet.timestampRaw * 1000L,
            source = Source.BLE,
            mac = mac,
        )
        return Result.Ok(Advertisement(byName.id, rssi, reading, nowMs))
    }

    /**
     * 연구실 센서(`sensor N`) 광고. 이름으로 구분하고(opensrc 5대의 연구실 번호는 BLE 로는 opensrcN 이므로 제외),
     * Service Data 는 8바이트다. 이름과 길이가 맞지 않으면 버린다(센서 공용 API v4).
     */
    private fun parseLab(deviceName: String?, mac: String?, rssi: Int, serviceData: ByteArray?, nowMs: Long): Result {
        val id = labId(deviceName) ?: return Result.NotOurs
        if (serviceData == null) return Result.MissingServiceData(id)
        if (serviceData.size >= SensorPacket.PACKET_LENGTH || !LabPacket.lengthOk(serviceData.size)) return Result.BadLength(id, serviceData.size)
        var p = LabPacket.parse(serviceData) ?: return Result.BadLength(id, serviceData.size)
        if (!LabPacket.plausible(p)) {
            // 명세와 순서가 다를 수 있어 기온이 먼저인 순서로도 한 번 읽어 본다.
            p = LabPacket.parseTempFirst(serviceData)?.takeIf { LabPacket.plausible(it) } ?: return Result.Implausible(id, serviceData)
        }
        val reading = SensorReading(
            sensorId = id, tempC = p.temperatureC, humidity = null, aqi = null, tvocPpb = null, eco2Ppm = p.co2Ppm,
            // 시각이 없는 4바이트 패킷은 수신 시각을 쓴다.
            measuredAtMs = if (p.hasTimestamp) p.timestampRaw * 1000L else nowMs, source = Source.BLE, mac = mac,
        )
        return Result.Ok(Advertisement(id, rssi, reading, nowMs))
    }

    companion object {
        private val LAB_NAME = Regex("^sensor[\\s_-]*0*(\\d{1,2})$", RegexOption.IGNORE_CASE)
        /** opensrc 5대가 쓰는 연구실 센서 번호. 이 센서들은 BLE 에서는 opensrcN 이름으로만 광고한다. */
        private val OPENSRC_LAB_NUMBERS = setOf(7, 15, 31, 32, 33)

        /** 광고 이름이 연구실 센서면 `sensor 07` 형식의 id, 아니면 null. */
        fun labId(name: String?): String? {
            val n = LAB_NAME.matchEntire(name?.trim().orEmpty())?.groupValues?.get(1)?.toInt() ?: return null
            if (n !in 1..34 || n in OPENSRC_LAB_NUMBERS) return null
            return "sensor %02d".format(n)
        }
    }
}
