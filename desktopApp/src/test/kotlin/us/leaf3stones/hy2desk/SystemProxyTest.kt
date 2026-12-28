package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import us.leaf3stones.hy2desk.platform.SystemProxy

/**
 * Opt-in check against the real desktop: applies a temporary proxy on the host,
 * then restores the captured state and verifies it matches what was there
 * before. Run with -Phy2deskTestSystemProxy=1 (skipped otherwise).
 */
class SystemProxyTest {
    private val enabled: Boolean get() = System.getProperty("hy2desk.test.systemProxy") == "1"

    @Test
    fun `capture apply restore leaves the host proxy as it was`() {
        assumeTrue("opt-in test (-Phy2deskTestSystemProxy=1)", enabled)
        assumeTrue("system proxy not supported on this desktop", SystemProxy.supported)
        val before = SystemProxy.capture()
        assertNotNull(before)
        try {
            assertTrue("apply failed", SystemProxy.apply(18099, before))
            val during = SystemProxy.capture()
            assertNotEquals("apply did not change the system proxy", before, during)
        } finally {
            assertTrue("restore failed", SystemProxy.restore(before!!))
        }
        assertEquals("restore did not put the original settings back", before, SystemProxy.capture())

        val pacUrl = "http://127.0.0.1:18098/proxy.pac"
        try {
            assertTrue("PAC apply failed", SystemProxy.applyPac(pacUrl, before))
            val duringPac = SystemProxy.capture()
            assertNotEquals("PAC apply did not change the system proxy", before, duringPac)
        } finally {
            assertTrue("PAC restore failed", SystemProxy.restore(before))
        }
        assertEquals("PAC restore did not put the original settings back", before, SystemProxy.capture())
    }
}
