package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    @Test fun sweepCoversTheOtherAddressesOfTheSameSubnet() {
        val t = Discovery.sweepTargets("10.0.0.20")
        assertEquals(253, t.size)
        assertFalse("10.0.0.20" in t)                 // not itself
        assertTrue("10.0.0.42" in t)                  // another device on the same network
        assertTrue(t.all { it.startsWith("10.0.0.") })
        assertEquals("10.0.0.1", t.first())
        assertEquals("10.0.0.254", t.last())
    }

    @Test fun nothingToSweepWithoutAUsableAddress() {
        assertTrue(Discovery.sweepTargets("").isEmpty())
        assertTrue(Discovery.sweepTargets("not-an-ip").isEmpty())
        assertTrue(Discovery.sweepTargets("fe80::1").isEmpty())
    }
}
