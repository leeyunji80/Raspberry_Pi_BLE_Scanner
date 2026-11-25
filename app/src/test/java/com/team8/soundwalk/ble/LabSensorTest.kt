package com.team8.soundwalk.ble

import com.team8.soundwalk.data.CampusMapper
import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LabSensorTest {
    private val parser = AdvParser(SensorRegistry.default())

    /** 연구실 센서 8바이트: co2(uint16) + 기온×100(int16) + timestamp(uint32), Little-Endian */
    private fun lab(co2: Int, temp: Float, ts: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(co2.toShort()).putShort((temp * 100).toInt().toShort()).putInt(ts.toInt()).array()

    @Test fun `8바이트 패킷은 CO2 가 먼저다`() {
        val p = LabPacket.parse(lab(612, 14.37f, 1_795_000_000L))!!
        assertEquals(612, p.co2Ppm)
        assertEquals(14.37f, p.temperatureC, 0.001f)
        assertEquals(1_795_000_000L, p.timestampRaw)
    }

    @Test fun `8바이트보다 짧으면 null`() {
        assertNull(LabPacket.parse(ByteArray(7)))
    }

    @Test fun `연구실 센서 광고를 읽는다`() {
        val r = parser.parse("sensor 18", "AA:BB:CC:DD:EE:FF", -70, lab(700, 12.5f, 1_795_000_000L), 1000L)
        val ad = (r as AdvParser.Result.Ok).ad
        assertEquals("sensor 18", ad.sensorId)
        assertEquals(12.5f, ad.reading.tempC!!, 0.001f)
        assertEquals(700, ad.reading.eco2Ppm)
        assertNull(ad.reading.humidity)
        assertEquals("AA:BB:CC:DD:EE:FF", ad.reading.mac)
        assertEquals(Source.BLE, ad.reading.source)
    }

    @Test fun `이름 표기가 달라도 같은 센서다`() {
        assertEquals("sensor 05", AdvParser.labId("sensor5"))
        assertEquals("sensor 05", AdvParser.labId("sensor 05"))
        assertEquals("sensor 34", AdvParser.labId("Sensor 34"))
    }

    @Test fun `밑줄이나 하이픈이 들어간 이름도 같은 센서다`() {
        assertEquals("sensor 01", AdvParser.labId("sensor_01"))
        assertEquals("sensor 12", AdvParser.labId("sensor-12"))
        assertEquals("sensor 03", AdvParser.labId("SENSOR 3"))
        assertNull(AdvParser.labId("sensors 3"))
    }

    @Test fun `opensrc 5대의 연구실 번호와 범위 밖 번호는 연구실 센서로 보지 않는다`() {
        for (n in listOf(7, 15, 31, 32, 33)) assertNull(AdvParser.labId("sensor $n"))
        assertNull(AdvParser.labId("sensor 0"))
        assertNull(AdvParser.labId("sensor 35"))
        assertNull(AdvParser.labId("pws01"))
    }

    @Test fun `이름과 길이가 맞지 않으면 버린다`() {
        assertTrue(parser.parse("sensor 18", "A", -70, ByteArray(5), 0L) is AdvParser.Result.BadLength)
        assertTrue(parser.parse("sensor 18", "A", -70, ByteArray(13), 0L) is AdvParser.Result.BadLength)
        assertTrue(parser.parse("sensor 18", "A", -70, null, 0L) is AdvParser.Result.MissingServiceData)
    }

    @Test fun `관련 없는 광고는 무시한다`() {
        assertTrue(parser.parse("JBL Flip", "A", -50, lab(500, 20f, 1L), 0L) is AdvParser.Result.NotOurs)
        assertTrue(parser.parse(null, "A", -50, null, 0L) is AdvParser.Result.NotOurs)
    }

    @Test fun `새로 들린 센서가 목록에 추가되고 거리에 따라 level 이 계산된다`() {
        val t = ProximityTracker(listOf("opensrc1"))
        val now = 10_000L
        t.onAdvertisement(
            "sensor 18", -60,
            SensorReading("sensor 18", 12f, null, null, null, 700, now, Source.BLE), now,
        )
        val s = t.snapshot(now)
        val st = s.sensors.first { it.sensorId == "sensor 18" }
        assertTrue(st.level > 0.8f)
        assertEquals("sensor 18", s.user.nearestSensorId)
        assertEquals(2, s.sensors.size)
    }

    @Test fun `BLE id 를 지도 센서 id 로 바꾼다`() {
        assertEquals("s4", CampusMapper.campusIdOfBle("opensrc4"))
        assertEquals("x18", CampusMapper.campusIdOfBle("sensor 18"))
        assertEquals("x05", CampusMapper.campusIdOfBle("sensor 05"))
        assertNull(CampusMapper.campusIdOfBle("something"))
    }
}
