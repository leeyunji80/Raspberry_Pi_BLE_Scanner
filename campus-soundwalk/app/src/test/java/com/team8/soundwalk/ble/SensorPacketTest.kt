package com.team8.soundwalk.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SensorPacketTest {

    private fun packet(
        temp100: Int, hum100: Int, aqi: Int, tvoc: Int, eco2: Int, ts: Long,
    ): ByteArray = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
        .putShort(temp100.toShort())
        .putShort(hum100.toShort())
        .put(aqi.toByte())
        .putShort(tvoc.toShort())
        .putShort(eco2.toShort())
        .putInt(ts.toInt())
        .array()

    @Test
    fun parsesAllFields() {
        val p = SensorPacket.parse(packet(2350, 5520, 2, 120, 650, 1_763_000_000L))!!
        assertEquals(23.5f, p.temperatureC, 0.001f)
        assertEquals(55.2f, p.humidityPercent, 0.001f)
        assertEquals(2, p.aqi)
        assertEquals(120, p.tvocPpb)
        assertEquals(650, p.eco2Ppm)
        assertEquals(1_763_000_000L, p.timestampRaw)
    }

    @Test
    fun negativeTemperatureIsSigned() {
        val p = SensorPacket.parse(packet(-350, 4000, 1, 0, 400, 1L))!!
        assertEquals(-3.5f, p.temperatureC, 0.001f)
    }

    @Test
    fun unsignedFieldsDoNotGoNegative() {
        // humidity 65535 → 655.35, eco2 60000 → 부호 있는 short 로 읽으면 음수가 되는 값
        val p = SensorPacket.parse(packet(0, 0xFFFF, 255, 0xFFFF, 60000, 0xFFFFFFFFL))!!
        assertEquals(655.35f, p.humidityPercent, 0.01f)
        assertEquals(255, p.aqi)
        assertEquals(65535, p.tvocPpb)
        assertEquals(60000, p.eco2Ppm)
        assertEquals(0xFFFFFFFFL, p.timestampRaw)
    }

    @Test
    fun tooShortReturnsNull() {
        assertNull(SensorPacket.parse(null))
        assertNull(SensorPacket.parse(ByteArray(12)))
    }

    @Test
    fun extraTrailingBytesAreIgnored() {
        // 21바이트 = 13바이트 + HMAC 태그 8바이트. 앞 13바이트만 읽어야 한다.
        val base = packet(2350, 5520, 2, 120, 650, 1_763_000_000L)
        val withTag = base + ByteArray(8) { 0x7F }
        val p = SensorPacket.parse(withTag)!!
        assertEquals(23.5f, p.temperatureC, 0.001f)
        assertEquals(1_763_000_000L, p.timestampRaw)
    }
}
