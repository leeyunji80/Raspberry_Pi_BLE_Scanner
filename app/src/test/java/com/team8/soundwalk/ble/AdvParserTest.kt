package com.team8.soundwalk.ble

import com.team8.soundwalk.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdvParserTest {
    private val parser = AdvParser(SensorRegistry.default())

    private fun validData(): ByteArray = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
        .putShort(2000).putShort(6000).put(1).putShort(10).putShort(500).putInt(1_000).array()

    @Test
    fun okAdvertisementBecomesReading() {
        val r = parser.parse("opensrc1", "88:A2:9E:9B:5F:09", -70, validData(), nowMs = 5L)
        val ad = (r as AdvParser.Result.Ok).ad
        assertEquals("opensrc1", ad.sensorId)
        assertEquals(-70, ad.rssi)
        assertEquals(20.0f, ad.reading.tempC!!, 0.001f)
        assertEquals(60.0f, ad.reading.humidity!!, 0.001f)
        assertEquals(1_000_000L, ad.reading.measuredAtMs) // 초 → ms
        assertEquals(Source.BLE, ad.reading.source)
    }

    @Test
    fun unknownDeviceIsIgnored() {
        assertEquals(AdvParser.Result.NotOurs, parser.parse("Galaxy Buds", "AA:AA:AA:AA:AA:AA", -50, validData(), 0))
    }

    @Test
    fun macMismatchIsReported() {
        val r = parser.parse("opensrc1", "00:11:22:33:44:55", -60, validData(), 0)
        assertTrue(r is AdvParser.Result.MacMismatch)
    }

    @Test
    fun zeroTempAndHumidityMeansNoValue() {
        val zero = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0).putShort(0).put(2).putShort(200).putShort(693).putInt(1_000).array()
        val ad = (parser.parse("opensrc4", "D8:3A:DD:79:8F:80", -85, zero, 0) as AdvParser.Result.Ok).ad
        assertEquals(null, ad.reading.tempC)
        assertEquals(null, ad.reading.humidity)
        assertEquals(693, ad.reading.eco2Ppm) // 나머지 값은 살린다
    }

    @Test
    fun taggedPacketWith21BytesIsAccepted() {
        val r = parser.parse("opensrc1", "88:A2:9E:9B:5F:09", -70, validData() + ByteArray(8), 0)
        assertTrue(r is AdvParser.Result.Ok)
    }

    @Test
    fun missingOrBadServiceDataIsReported() {
        assertTrue(parser.parse("opensrc1", "88:A2:9E:9B:5F:09", -60, null, 0) is AdvParser.Result.MissingServiceData)
        val bad = parser.parse("opensrc1", "88:A2:9E:9B:5F:09", -60, ByteArray(5), 0)
        assertEquals(5, (bad as AdvParser.Result.BadLength).length)
    }
}
