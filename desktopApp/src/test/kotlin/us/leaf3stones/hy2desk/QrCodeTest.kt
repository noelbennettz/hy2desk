package us.leaf3stones.hy2desk

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.data.HysteriaUri
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.ui.QrCode

class QrCodeTest {
    @Test
    fun `share link QR contains a quiet zone and decodes back to the link`() {
        val profile = Profile(
            id = "qr-1",
            name = "Home 家裡",
            server = "example.com",
            port = 8443,
            auth = "secret-password",
            sni = "example.com",
            obfsPassword = "obfs",
            insecure = true,
            brutal = true,
            txMbps = 20,
            rxMbps = 50,
        )
        val link = HysteriaUri.build(profile)
        val matrix = QrCode.matrix(link)

        assertTrue(matrix.width > 20)
        assertEquals(matrix.width, matrix.height)
        for (y in 0 until 4) {
            for (x in 0 until matrix.width) assertTrue("quiet zone row $y", !matrix.get(x, y))
        }
        for (x in 0 until 4) {
            for (y in 0 until matrix.height) assertTrue("quiet zone column $x", !matrix.get(x, y))
        }
        var dark = 0
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) dark++
            }
        }
        assertTrue("QR should contain dark modules", dark > 100)

        // Scale modules up the way the dialog renders them; a 1 px/module image
        // is below QRCodeReader's finder-pattern detection scale.
        val scale = 8
        val width = matrix.width * scale
        val height = matrix.height * scale
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (!matrix.get(x, y)) continue
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        pixels[(y * scale + dy) * width + (x * scale + dx)] = 0xFF000000.toInt()
                    }
                }
            }
        }
        val bitmap = BinaryBitmap(
            HybridBinarizer(RGBLuminanceSource(width, height, pixels)),
        )
        val decoded = QRCodeReader().decode(bitmap)
        assertEquals(link, decoded.text)
    }
}
