package com.team8.soundwalk.data

import com.team8.soundwalk.preprocess.TemperatureSpikeFilter
import com.team8.soundwalk.preprocess.TemperatureSpikeFilter.Result
import com.team8.soundwalk.ble.ProximityTracker
import com.team8.soundwalk.ble.RssiFilter
import com.team8.soundwalk.domain.SensorReading
import com.team8.soundwalk.domain.Source
import org.junit.Assert.*
import org.junit.Test

class TemperatureSpikeFilterTest {
    @Test fun sameTimestampStillChecksRawTemperatureRange() {
        val f = TemperatureSpikeFilter()
        assertEquals(Result.ACCEPT, f.check("opensrc4", 1, 1, 20f))
        assertEquals(Result.OUT_OF_RANGE, f.check("opensrc4", 1, 2, 73f))
    }

    @Test fun rejectedTemperatureKeepsSignalUntilNewValidMeasurement() {
        val tracker = ProximityTracker(listOf("a"), filter = RssiFilter(alpha = 1f))
        val reading = SensorReading("a", 20f, null, null, null, 700, 100, Source.BLE)
        tracker.onAdvertisement("a", -55, reading, 100)
        tracker.onRejectedTemperature("a", -55, 200, 100)
        tracker.onAdvertisement("a", -55, reading.copy(tempC = 21f), 300)
        val rejected = tracker.snapshot(300).sensors.single()
        assertEquals(1f, rejected.level, 0.001f)
        assertEquals(20f, rejected.reading!!.tempC!!, 0.001f)
        assertTrue(rejected.temperatureRejected)
        tracker.onAdvertisement("a", -55, reading.copy(tempC = 21f, measuredAtMs = 400), 400)
        assertFalse(tracker.snapshot(400).sensors.single().temperatureRejected)
    }
    @Test fun spikeIsRejectedAndDoesNotPolluteBaseline() {
        val f = TemperatureSpikeFilter()
        assertEquals(Result.ACCEPT, f.check("a",1,1,10.1f))
        assertEquals(Result.ACCEPT, f.check("a",2,2,10.3f))
        assertEquals(Result.ACCEPT, f.check("a",3,3,10.2f))
        assertEquals(Result.SPIKE, f.check("a",4,4,25.8f))
        assertEquals(Result.SPIKE, f.check("a",4,5,25.8f))
        assertEquals(Result.ACCEPT, f.check("a",5,6,10.4f))
    }

    @Test fun duplicateTimestampIsNotAnExtraMeasurement() {
        val f = TemperatureSpikeFilter()
        repeat(5) { assertEquals(Result.ACCEPT, f.check("a",1,it.toLong(),10f)) }
        assertEquals(Result.ACCEPT, f.check("a",2,10,20f))
    }

    @Test fun separateSensorBaselinesAndRangeChecks() {
        val f = TemperatureSpikeFilter()
        for (i in 1L..3L) f.check("a",i,i,10f)
        assertEquals(Result.ACCEPT, f.check("b",4,4,30f))
        assertEquals(Result.OUT_OF_RANGE, f.check("a",5,5,71f))
        assertEquals(Result.MISSING, f.check("a",6,6,null))
        assertEquals(Result.ACCEPT, f.check("a",7,7,13f))
        assertEquals(Result.SPIKE, f.check("a",8,8,13.1f))
    }

    @Test fun obsoleteBaselineResetsAfterTenMinutes() {
        val f = TemperatureSpikeFilter()
        for (i in 1L..3L) f.check("a",i,i,10f)
        assertEquals(Result.SPIKE, f.check("a",4,10,20f))
        assertEquals(Result.ACCEPT, f.check("a",5,600004,20f))
    }

    @Test fun signalOnlyDoesNotOverwriteValidRawReading() {
        val t = ProximityTracker(listOf("a"), filter = RssiFilter(alpha = 1f))
        val reading = SensorReading("a",10f,null,null,null,700,100,Source.BLE)
        t.onAdvertisement("a",-80,reading,100)
        t.onSignal("a",-55,200)
        val state = t.snapshot(200).sensors.single()
        assertEquals(10f, state.reading!!.tempC!!, 0.001f)
        assertEquals(1f, state.level, 0.001f)
        assertEquals(100L, state.reading!!.measuredAtMs)
    }
}
