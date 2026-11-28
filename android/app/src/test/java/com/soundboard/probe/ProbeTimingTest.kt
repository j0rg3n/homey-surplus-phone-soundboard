package com.soundboard.probe

import com.soundboard.protocol.ProbeFrame
import com.soundboard.protocol.Roi
import org.junit.Assert.*
import org.junit.Test

class ProbeTimingTest {

    private val centre = Roi(0.4, 0.4, 0.2, 0.2) // centre row at 0.5

    @Test
    fun `frame time is mid exposure when there is no skew`() {
        assertEquals(1_000_000_000L + 4_000_000L, ProbeTiming.frameTimeNs(1_000_000_000L, 8_000_000L, null, centre))
    }

    @Test
    fun `frame time adds the centre row share of rolling shutter skew`() {
        // skew 20 ms, centre row at 0.5 -> +10 ms; exposure 8 ms -> +4 ms.
        assertEquals(1_000_000_000L + 4_000_000L + 10_000_000L, ProbeTiming.frameTimeNs(1_000_000_000L, 8_000_000L, 20_000_000L, centre))
    }

    @Test
    fun `a region near the bottom of the frame is later than one near the top`() {
        val top = ProbeTiming.frameTimeNs(0L, 0L, 20_000_000L, Roi(0.0, 0.0, 0.1, 0.1))
        val bottom = ProbeTiming.frameTimeNs(0L, 0L, 20_000_000L, Roi(0.0, 0.9, 0.1, 0.1))
        assertTrue(bottom > top)
    }

    @Test
    fun `lock monitor reports locked while nothing changes`() {
        val m = LockMonitor()
        m.observe(8000, 400); m.observe(8000, 400)
        assertTrue(m.consumeLocked())
    }

    @Test
    fun `lock monitor flags a change once and then recovers`() {
        val m = LockMonitor()
        m.observe(8000, 400); m.observe(9000, 400)
        assertFalse(m.consumeLocked())
        m.observe(9000, 400)
        assertTrue(m.consumeLocked())
    }

    @Test
    fun `lock monitor flags an iso change`() {
        val m = LockMonitor()
        m.observe(8000, 400); m.observe(8000, 800)
        assertFalse(m.consumeLocked())
    }

    @Test
    fun `in manual mode a frame that differs from the request is unlocked even if steady`() {
        val m = LockMonitor(expected = 8000L to 400)
        m.observe(30000, 100); m.observe(30000, 100)
        assertFalse(m.consumeLocked())
    }

    @Test
    fun `in manual mode frames matching the request are locked`() {
        val m = LockMonitor(expected = 8000L to 400)
        m.observe(8000, 400); m.observe(8000, 400)
        assertTrue(m.consumeLocked())
    }

    private fun frame(tMs: Long, exposureUs: Long = 8000, iso: Int = 400) =
        ProbeFrame(tMs * 1_000_000L, 1.0, 2.0, 3.0, exposureUs, iso)

    @Test
    fun `batcher emits a numbered batch once 100 ms of frames have accumulated`() {
        val b = SampleBatcher("s1", LockMonitor())
        val batches = (0..25).mapNotNull { b.add(frame(it * 16L)) }
        assertEquals(listOf(0, 1, 2), batches.map { it.seq })
        assertTrue(batches.all { it.sessionId == "s1" })
        assertEquals(8, batches[0].frames.size) // frames at 0,16,...,96,112 ms; the one at 112 closes the batch
    }

    @Test
    fun `batcher flush returns the remainder and then nothing`() {
        val b = SampleBatcher("s1", LockMonitor())
        b.add(frame(0)); b.add(frame(16))
        val rest = b.flush()
        assertNotNull(rest)
        assertEquals(2, rest!!.frames.size)
        assertNull(b.flush())
    }

    @Test
    fun `batcher marks the batch containing an exposure change as unlocked`() {
        val b = SampleBatcher("s1", LockMonitor())
        b.add(frame(0)); b.add(frame(40, exposureUs = 20000))
        val batch = b.add(frame(120, exposureUs = 20000))!!
        assertFalse(batch.locked)
        val next = (b.add(frame(130, exposureUs = 20000)) ?: b.add(frame(240, exposureUs = 20000)))!!
        assertTrue(next.locked)
    }
}
