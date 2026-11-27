package com.soundboard.probe

import com.soundboard.protocol.Roi
import java.nio.ByteBuffer

/** One image plane, mirroring android.media.Image.Plane so the maths can be tested without a camera. */
class PlaneData(val buffer: ByteBuffer, val rowStride: Int, val pixelStride: Int)

/** Mean colour of a region, 0-255, gamma-encoded. */
data class RgbMean(val r: Double, val g: Double, val b: Double)

/**
 * Reduces a YUV_420_888 frame to the mean colour of a region of interest (SPEC §19.7.2).
 * Chroma planes are half resolution in both directions. Conversion is BT.601 full range,
 * applied to the mean Y, U and V (equivalent to averaging per-pixel RGB while nothing clips).
 */
object RoiSampler {

    fun meanRgb(width: Int, height: Int, y: PlaneData, u: PlaneData, v: PlaneData, roi: Roi): RgbMean {
        require(roi.isValid()) { "Invalid ROI: $roi" }
        val x0 = (roi.x * width).toInt().coerceIn(0, width - 1)
        val y0 = (roi.y * height).toInt().coerceIn(0, height - 1)
        val x1 = ((roi.x + roi.w) * width).toInt().coerceIn(x0 + 1, width)
        val y1 = ((roi.y + roi.h) * height).toInt().coerceIn(y0 + 1, height)

        val meanY = planeMean(y, x0, y0, x1, y1)
        // Chroma sample (cx, cy) covers luma pixels (2cx..2cx+1, 2cy..2cy+1).
        val cx0 = x0 / 2
        val cy0 = y0 / 2
        val cx1 = maxOf(cx0 + 1, (x1 + 1) / 2)
        val cy1 = maxOf(cy0 + 1, (y1 + 1) / 2)
        val meanU = planeMean(u, cx0, cy0, cx1, cy1)
        val meanV = planeMean(v, cx0, cy0, cx1, cy1)
        return yuvToRgb(meanY, meanU, meanV)
    }

    fun yuvToRgb(y: Double, u: Double, v: Double): RgbMean {
        val d = u - 128.0
        val e = v - 128.0
        return RgbMean(
            r = (y + 1.402 * e).coerceIn(0.0, 255.0),
            g = (y - 0.344136 * d - 0.714136 * e).coerceIn(0.0, 255.0),
            b = (y + 1.772 * d).coerceIn(0.0, 255.0),
        )
    }

    private fun planeMean(p: PlaneData, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var sum = 0L
        var count = 0
        for (row in y0 until y1) {
            for (col in x0 until x1) {
                sum += p.buffer.get(row * p.rowStride + col * p.pixelStride).toInt() and 0xFF
                count++
            }
        }
        return sum.toDouble() / count
    }
}
