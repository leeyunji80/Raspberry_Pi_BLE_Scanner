package com.team8.soundwalk.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RssiFilterTest {
    @Test
    fun firstSampleIsUsedAsIs() {
        val f = RssiFilter(alpha = 0.5f)
        assertNull(f.get("a"))
        assertEquals(-60f, f.update("a", -60), 0.001f)
    }

    @Test
    fun smoothsTowardNewSamples() {
        val f = RssiFilter(alpha = 0.5f)
        f.update("a", -60)
        assertEquals(-70f, f.update("a", -80), 0.001f)
        assertEquals(-75f, f.update("a", -80), 0.001f)
    }

    @Test
    fun sensorsAreIndependent() {
        val f = RssiFilter()
        f.update("a", -50)
        f.update("b", -90)
        assertEquals(-50f, f.get("a")!!, 0.001f)
        assertEquals(-90f, f.get("b")!!, 0.001f)
    }
}
