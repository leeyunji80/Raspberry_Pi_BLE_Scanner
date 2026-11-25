package com.team8.soundwalk.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 센서 광고(Service Data, UUID 0x181A)의 13바이트 패킷.
 * 기존 실습 앱(SensorPacket.parse)의 바이트 순서를 그대로 이식했다. Little-Endian.
 *
 * | 오프셋 | 크기 | 필드 |
 * | 0 | 2 | temperature  int16 ÷100 (℃) |
 * | 2 | 2 | humidity     uint16 ÷100 (%) |
 * | 4 | 1 | AQI          uint8 |
 * | 5 | 2 | TVOC         uint16 (ppb) |
 * | 7 | 2 | eCO2         uint16 (ppm) |
 * | 9 | 4 | timestamp    uint32 (센서 시각, [추정] epoch 초) |
 */
/**
 * 연구실 센서(sensor 01~34, opensrc 5대 제외)의 8바이트 패킷. Little-Endian, **CO2 가 먼저**.
 * co2 uint16(ppm) + 기온×100 int16 + timestamp uint32. 습도·AQI·TVOC 는 없다.
 */
data class LabPacket(val co2Ppm: Int, val temperatureC: Float, val timestampRaw: Long, val hasTimestamp: Boolean = true) {
    companion object {
        /** 명세의 길이(CO2 + 기온 + 시각). */
        const val LENGTH = 8
        /**
         * 2026-11-25 현장 시험에서 연구실 센서가 **4바이트**(CO2 + 기온, 시각 없음)로 광고하는 것이 확인됐다.
         * 앞 4바이트의 순서는 8바이트 명세와 같다고 보고, 시각이 없으면 수신 시각을 쓴다.
         */
        const val SHORT_LENGTH = 4

        fun lengthOk(size: Int) = size == SHORT_LENGTH || size >= LENGTH

        fun parse(bytes: ByteArray?): LabPacket? {
            if (bytes == null || !lengthOk(bytes.size)) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val co2 = b.short.toInt() and 0xFFFF
            val temp = b.short.toInt() / 100f
            val has = bytes.size >= LENGTH
            val ts = if (has) b.int.toLong() and 0xFFFFFFFFL else 0L
            return LabPacket(co2, temp, ts, has)
        }

        /** 기온이 먼저인 순서(기온×100 int16, CO2 uint16)로 읽는다. 기본 순서가 말이 안 될 때만 쓰는 대안. */
        fun parseTempFirst(bytes: ByteArray?): LabPacket? {
            if (bytes == null || !lengthOk(bytes.size)) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val temp = b.short.toInt() / 100f
            val co2 = b.short.toInt() and 0xFFFF
            val has = bytes.size >= LENGTH
            val ts = if (has) b.int.toLong() and 0xFFFFFFFFL else 0L
            return LabPacket(co2, temp, ts, has)
        }

        /** 사람이 보기에 말이 되는 값인지(대기 CO2 200~20000ppm, 기온 -40~85℃). */
        fun plausible(p: LabPacket) = p.co2Ppm in 200..20000 && p.temperatureC in -40f..85f
    }
}

data class SensorPacket(
    val temperatureC: Float,
    val humidityPercent: Float,
    val aqi: Int,
    val tvocPpb: Int,
    val eco2Ppm: Int,
    val timestampRaw: Long,
) {
    companion object {
        const val PACKET_LENGTH = 13

        /**
         * 앞 13바이트만 읽는다. 13바이트보다 짧으면 null.
         * 센서 공용 API 명세(v4): "13 byte 뒤에 검증용 바이트(HMAC 태그 8바이트, 총 21바이트)가 추가될 수 있으므로
         * 앞 13 byte 만 읽으면 된다." → 길이가 정확히 13이어야 한다고 가정하면 새 펌웨어 센서를 전부 버리게 된다.
         */
        fun parse(bytes: ByteArray?): SensorPacket? {
            if (bytes == null || bytes.size < PACKET_LENGTH) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val temp = b.short.toInt() / 100f
            val hum = (b.short.toInt() and 0xFFFF) / 100f
            val aqi = b.get().toInt() and 0xFF
            val tvoc = b.short.toInt() and 0xFFFF
            val eco2 = b.short.toInt() and 0xFFFF
            val ts = b.int.toLong() and 0xFFFFFFFFL
            return SensorPacket(temp, hum, aqi, tvoc, eco2, ts)
        }
    }
}
