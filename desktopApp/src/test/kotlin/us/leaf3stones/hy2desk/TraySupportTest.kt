package us.leaf3stones.hy2desk

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.platform.TraySupport

class TraySupportTest {
    @Test
    fun `appindicator and tray extensions count as GNOME tray providers`() {
        assertTrue(
            TraySupport.extensionNamesProvideTray(
                "ding@rastersoft.com\nubuntu-appindicators@ubuntu.com\nubuntu-dock@ubuntu.com\n",
            ),
        )
        assertTrue(TraySupport.extensionNamesProvideTray("appindicator@example.org\n"))
        assertTrue(TraySupport.extensionNamesProvideTray("tray-icons@example.org\n"))
        assertFalse(
            TraySupport.extensionNamesProvideTray(
                "ding@rastersoft.com\nubuntu-dock@ubuntu.com\ntiling-assistant@ubuntu.com\n",
            ),
        )
        assertFalse(TraySupport.extensionNamesProvideTray(""))
    }
}
