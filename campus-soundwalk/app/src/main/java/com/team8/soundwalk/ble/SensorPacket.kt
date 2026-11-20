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
