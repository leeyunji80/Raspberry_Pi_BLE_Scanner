package com.team8.soundwalk.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorRegistryTest {
    private val registry = SensorRegistry.default()

    @Test
    fun findsByAdvertisedNameVariants() {
        assertEquals("opensrc1", registry.findByAdvertisedName("opensrc1")?.id)
        assertEquals("opensrc3", registry.findByAdvertisedName("OPENSRC_3")?.id)
        assertEquals("opensrc5", registry.findByAdvertisedName(" opensrc_team5 ")?.id)
        assertEquals("opensrc2", registry.findByAdvertisedName("opensrc_week2")?.id)
    }

    @Test
    fun rejectsOutOfRangeAndOtherNames() {
        assertNull(registry.findByAdvertisedName("opensrc0"))
        assertNull(registry.findByAdvertisedName("opensrc6"))
        assertNull(registry.findByAdvertisedName("someone-else"))
        assertNull(registry.findByAdvertisedName(null))
    }

    @Test
    fun macLookupIgnoresCase() {
        assertEquals("opensrc1", registry.findByMac("88:a2:9e:9b:5f:09")?.id)
        assertNull(registry.findByMac("00:00:00:00:00:00"))
    }

    @Test
    fun identifyRequiresNameAndMacToMatch() {
        assertEquals("opensrc2", registry.identify("opensrc2", "88:A2:9E:9B:5E:6A")?.id)
        // 이름은 1번인데 MAC 은 2번 → 거부
        assertNull(registry.identify("opensrc1", "88:A2:9E:9B:5E:6A"))
    }
}
