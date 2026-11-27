package com.soundboard.probe

import com.soundboard.protocol.Roi
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class RoiSamplerTest {

    /** Builds a plane of width x height samples, with extra row padding, filled by [fill](col, row). */
    private fun plane(width: Int, height: Int, rowPadding: Int = 0, fill: (Int, Int) -> Int): PlaneData {
        val stride = width + rowPadding
        val buf = ByteBuffer.allocate(stride * height)
        for (r in 0 until height) for (c in 0 until width) buf.put(r * stride + c, fill(c, r).toByte())
        return PlaneData(buf, stride, 1)
    }

    private val whole = Roi(0.0, 0.0, 1.0, 1.0)

    @Test
    fun `mid grey frame converts to equal channels`() {
        val rgb = RoiSampler.meanRgb(8, 8, plane(8, 8) { _, _ -> 100 }, plane(4, 4) { _, _ -> 128 }, plane(4, 4) { _, _ -> 128 }, whole)
        assertEquals(100.0, rgb.r, 1e-6)
        assertEquals(100.0, rgb.g, 1e-6)
        assertEquals(100.0, rgb.b, 1e-6)
    }

    @Test
    fun `only the region of interest is averaged`() {
        // Left half dark (20), right half bright (220); sample the right half.
        val y = plane(8, 8) { c, _ -> if (c < 4) 20 else 220 }
        val c = plane(4, 4) { _, _ -> 128 }
        val right = RoiSampler.meanRgb(8, 8, y, c, c, Roi(0.5, 0.0, 0.5, 1.0))
        val left = RoiSampler.meanRgb(8, 8, y, c, c, Roi(0.0, 0.0, 0.5, 1.0))
        assertEquals(220.0, right.g, 1e-6)
        assertEquals(20.0, left.g, 1e-6)
    }

    @Test
    fun `row padding is skipped using the row stride`() {
        // 6 wide with 10 bytes of garbage padding per row; padding must not enter the mean.
        val y = plane(6, 4, rowPadding = 10) { _, _ -> 50 }
        val padded = PlaneData(
            ByteBuffer.allocate(16 * 4).also { b -> for (i in 0 until 64) b.put(i, if (i % 16 < 6) 50 else 255.toByte()) },
            16, 1,
        )
        val c = plane(3, 2) { _, _ -> 128 }
        assertEquals(50.0, RoiSampler.meanRgb(6, 4, padded, c, c, whole).g, 1e-6)
        assertEquals(50.0, RoiSampler.meanRgb(6, 4, y, c, c, whole).g, 1e-6)
    }

    @Test
    fun `interleaved chroma with pixel stride two is read correctly`() {
        // NV21-like: U and V share one buffer with pixelStride 2.
        val y = plane(4, 4) { _, _ -> 128 }
        val interleaved = ByteBuffer.allocate(2 * 2 * 2)
        for (i in 0 until 4) { interleaved.put(i * 2, 200.toByte()); interleaved.put(i * 2 + 1, 60.toByte()) }
        val u = PlaneData(interleaved, 4, 2)
        val v = PlaneData(interleaved, 4, 2).let { PlaneData(ByteBuffer.wrap(interleaved.array(), 1, 7).slice(), 4, 2) }
        val rgb = RoiSampler.meanRgb(4, 4, y, u, v, whole)
        val expected = RoiSampler.yuvToRgb(128.0, 200.0, 60.0)
        assertEquals(expected.r, rgb.r, 1e-6)
        assertEquals(expected.b, rgb.b, 1e-6)
    }

    @Test
    fun `bt601 full range conversion of known colours`() {
        val red = RoiSampler.yuvToRgb(76.245, 84.972, 255.0)
        // Pure red needs V=255.5, which a byte cannot hold, so allow one level of quantisation error.
        assertEquals(255.0, red.r, 1.0)
        assertEquals(0.0, red.g, 1.0)
        val white = RoiSampler.yuvToRgb(255.0, 128.0, 128.0)
        assertEquals(255.0, white.b, 1e-6)
    }

    @Test
    fun `out of gamut values are clamped to 0 to 255`() {
        val c = RoiSampler.yuvToRgb(250.0, 128.0, 255.0)
        assertEquals(255.0, c.r, 0.0)
        assertTrue(c.g in 0.0..255.0)
    }

    @Test
    fun `a tiny region still averages at least one pixel`() {
        val y = plane(8, 8) { c, r -> if (c == 3 && r == 3) 200 else 10 }
        val c = plane(4, 4) { _, _ -> 128 }
        val rgb = RoiSampler.meanRgb(8, 8, y, c, c, Roi(0.375, 0.375, 0.01, 0.01))
        assertEquals(200.0, rgb.g, 1e-6)
    }

    @Test
    fun `an invalid roi is rejected`() {
        val p = plane(4, 4) { _, _ -> 0 }
        assertThrows(IllegalArgumentException::class.java) {
            RoiSampler.meanRgb(4, 4, p, p, p, Roi(0.9, 0.9, 0.5, 0.5))
        }
    }
}
