package com.soundboard.probe

import com.soundboard.protocol.ProbeFrame
import com.soundboard.protocol.Roi

/**
 * Camera2 delivers a frame's pixels (ImageReader) and its metadata (CaptureResult) on separate
 * callbacks in no fixed order. They share the sensor timestamp; this joins them and counts frames
 * that never found their other half.
 */
class FramePairer(
    private val roi: Roi,
    private val rollingShutterSkewNs: Long?,
    private val arrivalClockNs: (() -> Long)?,
    private val maxPending: Int = 16,
    private val emit: (ProbeFrame) -> Unit,
) {
    private class Pixels(val r: Double, val g: Double, val b: Double)
    private class Meta(val exposureNs: Long, val iso: Int)

    private val pixels = LinkedHashMap<Long, Pixels>()
    private val metas = LinkedHashMap<Long, Meta>()

    var emitted = 0; private set
    var dropped = 0; private set

    @Synchronized fun onPixels(sensorTimestampNs: Long, mean: RgbMean) {
        val m = metas.remove(sensorTimestampNs)
        if (m != null) join(sensorTimestampNs, Pixels(mean.r, mean.g, mean.b), m)
        else { pixels[sensorTimestampNs] = Pixels(mean.r, mean.g, mean.b); evict(pixels) }
    }

    @Synchronized fun onMeta(sensorTimestampNs: Long, exposureNs: Long, iso: Int) {
        val p = pixels.remove(sensorTimestampNs)
        if (p != null) join(sensorTimestampNs, p, Meta(exposureNs, iso))
        else { metas[sensorTimestampNs] = Meta(exposureNs, iso); evict(metas) }
    }

    private fun join(ts: Long, p: Pixels, m: Meta) {
        val t = arrivalClockNs?.invoke() ?: ProbeTiming.frameTimeNs(ts, m.exposureNs, rollingShutterSkewNs, roi)
        emitted++
        emit(ProbeFrame(t, p.r, p.g, p.b, m.exposureNs / 1000, m.iso))
    }

    private fun <T> evict(map: LinkedHashMap<Long, T>) {
        while (map.size > maxPending) {
            val first = map.keys.first()
            map.remove(first)
            dropped++
        }
    }
}
