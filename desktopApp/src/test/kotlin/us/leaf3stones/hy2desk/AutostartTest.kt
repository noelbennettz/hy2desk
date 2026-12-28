package us.leaf3stones.hy2desk

import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.platform.Autostart

class AutostartTest {
    private val exe = "/opt/hy2desk/bin/hy2desk"

    @Test
    fun `login entries launch the app hidden in the tray`() {
        assertTrue(Autostart.windowsCommand(exe) == "\"$exe\" --hidden")

        val linux = Autostart.linuxEntry(exe)
        assertTrue(linux.contains("Exec=\"$exe\" --hidden"))
        assertTrue(linux.contains("X-GNOME-Autostart-enabled=true"))

        val mac = Autostart.macPlist(exe)
        assertTrue(mac.contains("<array><string>$exe</string><string>--hidden</string></array>"))
        assertTrue(mac.contains("<key>RunAtLoad</key><true/>"))
    }

    @Test
    fun `paths with spaces and XML characters stay quoted and escaped`() {
        val spaced = "C:\\Program Files\\Hy2desk\\hy2desk.exe"
        assertTrue(Autostart.windowsCommand(spaced) == "\"$spaced\" --hidden")
        assertTrue(Autostart.linuxEntry(spaced).contains("Exec=\"$spaced\" --hidden"))

        val escaped = Autostart.macPlist("/Applications/A & B/hy2desk")
        assertTrue(escaped.contains("<string>/Applications/A &amp; B/hy2desk</string>"))
        assertTrue(escaped.contains("<string>--hidden</string>"))
    }
}
