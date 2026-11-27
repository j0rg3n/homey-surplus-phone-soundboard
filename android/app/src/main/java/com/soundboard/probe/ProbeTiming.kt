package com.soundboard.probe

import com.soundboard.protocol.ProbeFrame
import com.soundboard.protocol.Roi
import com.soundboard.protocol.SoundboardMessage

/** Frame time and exposure-lock bookkeeping for the light probe (SPEC §19.7.2). */
object ProbeTiming {

    /**
     * Time at the middle of the exposure of the ROI's centre row, in the sensor timestamp's timebase.
     * SENSOR_TIMESTAMP is the start of exposure of the first row; later rows start later by up to the
     * rolling-shutter skew, so the centre row is offset by its share of it.
     */
    fun frameTimeNs(sensorTimestampNs: Long, exposureNs: Long, rollingShutterSkewNs: Long?, roi: Roi): Long {
        val centreRow = roi.y + roi.h / 2.0
        val skewShare = ((rollingShutterSkewNs ?: 0L) * centreRow).toLong()
        return sensorTimestampNs + exposureNs / 2 + skewShare
    }
}

/**
 * Detects an exposure lock that is not holding. Feed it every frame's exposure and ISO as read back
 * from the capture result; [consumeLocked] reports whether anything moved since the last call.
 * With [expected] set (manual mode) a frame that differs from the request also counts as unlocked.
 */
class LockMonitor(private val expected: Pair<Long, Int>? = null) {
    private var last: Pair<Long, Int>? = null
    private var unlockedSinceLast = false

    fun observe(exposureUs: Long, iso: Int) {
        val now = exposureUs to iso
        val prev = last
        if (prev != null && prev != now) unlockedSinceLast = true
        if (expected != null && expected != now) unlockedSinceLast = true
        last = now
    }

    /** True if every frame since the previous call matched; resets the flag for the next batch. */
    fun consumeLocked(): Boolean {
        val locked = !unlockedSinceLast
        unlockedSinceLast = false
        return locked
    }
}

/** Groups frames into batches of about [batchNs] of frame time and numbers them (SPEC §19.7.4). */
class SampleBatcher(
    private val sessionId: String,
    private val monitor: LockMonitor,
    private val batchNs: Long = 100_000_000L,
) {
    private val pending = mutableListOf<ProbeFrame>()
    private var seq = 0

    /** Adds a frame; returns a finished batch when the pending span reaches [batchNs], else null. */
    fun add(frame: ProbeFrame): SoundboardMessage.ProbeSamples? {
        monitor.observe(frame.exposureUs, frame.iso)
        pending.add(frame)
        return if (frame.tNs - pending.first().tNs >= batchNs) drain() else null
    }

    /** Returns whatever is pending (for the end of a session), or null if nothing is. */
    fun flush(): SoundboardMessage.ProbeSamples? = if (pending.isEmpty()) null else drain()

    private fun drain(): SoundboardMessage.ProbeSamples {
        val batch = SoundboardMessage.ProbeSamples(sessionId, seq++, monitor.consumeLocked(), pending.toList())
        pending.clear()
        return batch
    }
}
