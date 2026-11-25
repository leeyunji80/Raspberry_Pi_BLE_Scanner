package com.team8.soundwalk.data

import com.team8.soundwalk.mock.fmtSensorTemp
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.preprocess.Preprocessor
import org.junit.Assert.assertEquals
import org.junit.Test

/** 고정 보정(FR-PRE-02): 센서는 실제보다 약 7℃ 높게 잰다(2026-11-25 현장: 센서 12℃ / 기상청 4℃). */
class CalibrationTest {
    @Test fun `센서 12도는 실제 약 5도로 보인다`() {
        assertEquals(5f, Preprocessor.actualTemp(12f), 0.001f)
        assertEquals("약 5.0℃", fmtTemp(12f))
    }

    @Test fun `센서 측정값은 보정 없이 그대로 보인다`() {
        assertEquals("12.0℃", fmtSensorTemp(12f))
    }

    @Test fun `모든 센서에서 같은 값을 빼므로 센서 사이의 차이는 그대로다`() {
        val a = 13f; val b = 9.5f
        assertEquals(a - b, Preprocessor.actualTemp(a) - Preprocessor.actualTemp(b), 0.001f)
    }
}
