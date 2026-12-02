package com.team8.soundwalk.data

import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.mock.fmtSensorTemp
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.preprocess.Preprocessor
import com.team8.soundwalk.preprocess.SensorCalibration
import org.junit.Assert.*
import org.junit.Test

/** DP-2: known offsets, unverified sensors, alias consistency, raw data preservation. */
class CalibrationTest {
    @Test fun sensorSpecificOffsets() {
        assertEquals(6.7f, Preprocessor.actualTemp("sensor 04", 12f), 0.001f)
        assertEquals(5f, Preprocessor.actualTemp("sensor 06", 12f), 0.001f)
        assertEquals("약 6.7℃", fmtTemp(Preprocessor.actualTemp("sensor 04", 12f)))
        assertEquals("12.0℃", fmtSensorTemp(12f))
    }

    @Test fun aliasesAllUseSameCalibration() {
        assertEquals(4.7f, SensorCalibration.offset("opensrc1"), 0.001f)
        assertEquals(4.7f, SensorCalibration.offset("s1"), 0.001f)
        assertEquals(4.7f, SensorCalibration.offset("sensor 07"), 0.001f)
        assertEquals(5.3f, SensorCalibration.offset("x04"), 0.001f)
        assertEquals(6.6f, SensorCalibration.offset("opensrc5"), 0.001f)
    }

    @Test fun missingCalibrationUsesCampusMedianOffset() {
        assertEquals(6.6f, SensorCalibration.DEFAULT_OFFSET, 0.001f)
        for (id in listOf("sensor 02", "sensor 05", "s3", "opensrc4", "unknown")) {
            assertFalse(SensorCalibration.hasVerifiedOffset(id))
            assertEquals(12f - 6.6f, Preprocessor.actualTemp(id, 12f), 0.001f)
        }
    }

    @Test fun unverifiedSensorIsNotAlwaysWarmest() {
        // 같은 원시값이면 보정표 유무와 상관없이 비슷한 기온으로 보여야 한다(보정 없는 센서가 늘 1위가 되던 문제).
        val verified = MockSensor("x04", "04", "A", 12f, -1, 0f, 0, 0f, 0f)   // 편차 5.3
        val unverified = MockSensor("x05", "05", "B", 12f, -1, 0f, 0, 0f, 0f) // 공통 6.6
        val c = Campus(listOf(verified, unverified), real = true)
        assertEquals("x04", c.warmest?.id)
        assertEquals(1.3f, verified.calibratedTemp - unverified.calibratedTemp, 0.001f)
    }

    @Test fun rankingAndAverageUseCorrectedValuesWithoutChangingRaw() {
        val a = MockSensor("x01", "01", "A", 12f, -1, 0f, 0, 0f, 0f)
        val b = MockSensor("x04", "04", "B", 11f, -1, 0f, 0, 0f, 0f)
        val c = Campus(listOf(a, b), real = true)
        assertEquals("x04", c.warmest?.id)
        assertEquals(5.05f, c.average, 0.001f)
        assertEquals(12f, a.temp, 0.001f)
    }
}
