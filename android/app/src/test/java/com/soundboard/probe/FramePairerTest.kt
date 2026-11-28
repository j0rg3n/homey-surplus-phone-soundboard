package com.soundboard.probe

import com.soundboard.protocol.ProbeFrame
import com.soundboard.protocol.Roi
import org.junit.Assert.assertEquals
import org.junit.Test

class FramePairerTest {
    private val roi = Roi(0.4, 0.4, 0.2, 0.2)
    private val out = mutableListOf<ProbeFrame>()
    private fun pairer(arrival: (() -> Long)? = null, max: Int = 16) =
        FramePairer(roi, null, arrival, max) { out.add(it) }

    @Test fun pixelsFirstThenMeta() {
        val p = pairer()
        p.onPixels(1_000_000_000, RgbMean(10.0, 20.0, 30.0))
        assertEquals(0, out.size)
        p.onMeta(1_000_000_000, 8_000_000, 400)
        assertEquals(1, out.size)
        assertEquals(ProbeFrame(1_004_000_000, 10.0, 20.0, 30.0, 8000, 400), out[0])
    }

    @Test fun metaFirstThenPixels() {
        val p = pairer()
        p.onMeta(5, 2_000_000, 100)
        p.onPixels(5, RgbMean(1.0, 2.0, 3.0))
        assertEquals(1, out.size)
        assertEquals(2000L, out[0].exposureUs)
    }

    @Test fun interleavedFramesPairByTimestamp() {
        val p = pairer()
        p.onPixels(1, RgbMean(1.0, 0.0, 0.0)); p.onPixels(2, RgbMean(2.0, 0.0, 0.0))
        p.onMeta(2, 0, 100); p.onMeta(1, 0, 100)
        assertEquals(listOf(2.0, 1.0), out.map { it.r })
    }

    @Test fun arrivalClockReplacesSensorTime() {
        val p = pairer(arrival = { 777L })
        p.onPixels(1, RgbMean(0.0, 0.0, 0.0)); p.onMeta(1, 1_000_000, 100)
        assertEquals(777L, out[0].tNs)
    }

    @Test fun unmatchedHalvesAreEvictedAndCountedAsDropped() {
        val p = pairer(max = 2)
        for (i in 1L..5L) p.onPixels(i, RgbMean(0.0, 0.0, 0.0))
        assertEquals(3, p.dropped)
        p.onMeta(1, 0, 100)        // frame 1 was evicted: no match, stays as a pending meta
        assertEquals(0, out.size)
        p.onMeta(5, 0, 100)
        assertEquals(1, out.size)
        assertEquals(1, p.emitted)
    }
}
