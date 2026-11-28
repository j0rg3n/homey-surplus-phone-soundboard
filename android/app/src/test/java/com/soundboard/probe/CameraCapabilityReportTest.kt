package com.soundboard.probe

import com.soundboard.LockMode
import com.soundboard.TimestampSource
import org.junit.Assert.*
import org.junit.Test

class CameraCapabilityReportTest {

    private fun info(
        capabilities: List<Int> = listOf(Camera2Const.CAP_MANUAL_SENSOR),
        exposure: Pair<Long, Long>? = 100_000L to 125_000_000L,
        iso: Pair<Int, Int>? = 50 to 1600,
        timestampSource: Int? = Camera2Const.TIMESTAMP_REALTIME,
        aeLock: Boolean = true,
        awbLock: Boolean = true,
        resultKeys: List<String> = emptyList(),
        fps: List<Pair<Int, Int>> = listOf(15 to 30, 30 to 30),
    ) = CameraInfo("0", 1, 0, capabilities, timestampSource, exposure, iso, fps, aeLock, awbLock, resultKeys)

    @Test
    fun `manual sensor with ranges gives manual mode and realtime timestamps`() {
        val v = CameraCapabilityReport.verdict(info())
        assertEquals(LockMode.MANUAL, v.lockMode)
        assertEquals(TimestampSource.REALTIME, v.timestampSource)
        assertEquals(30, v.maxFps)
        assertTrue(v.notes.isEmpty())
    }

    @Test
    fun `without manual sensor but with ae and awb lock it falls back to ae_lock`() {
        val v = CameraCapabilityReport.verdict(info(capabilities = emptyList()))
        assertEquals(LockMode.AE_LOCK, v.lockMode)
        assertTrue(v.notes.any { it.contains("MANUAL_SENSOR") })
    }

    @Test
    fun `manual sensor flag without reported ranges is not trusted`() {
        val v = CameraCapabilityReport.verdict(info(exposure = null))
        assertEquals(LockMode.AE_LOCK, v.lockMode)
    }

    @Test
    fun `no manual and no locks is unsupported`() {
        val v = CameraCapabilityReport.verdict(info(capabilities = emptyList(), awbLock = false))
        assertNull(v.lockMode)
        assertTrue(v.notes.any { it.contains("cannot run") })
    }

    @Test
    fun `unknown timestamp source falls back to arrival stamping with a note`() {
        val v = CameraCapabilityReport.verdict(info(timestampSource = Camera2Const.TIMESTAMP_UNKNOWN))
        assertEquals(TimestampSource.ARRIVAL, v.timestampSource)
        assertTrue(v.notes.any { it.contains("REALTIME") })
    }

    @Test
    fun `rolling shutter skew is detected from the result keys`() {
        assertTrue(CameraCapabilityReport.verdict(info(resultKeys = listOf(Camera2Const.ROLLING_SHUTTER_SKEW_KEY))).rollingShutterSkewReported)
        assertFalse(CameraCapabilityReport.verdict(info()).rollingShutterSkewReported)
    }

    @Test
    fun `max fps is the highest upper bound or zero when none are reported`() {
        assertEquals(60, CameraCapabilityReport.verdict(info(fps = listOf(15 to 30, 30 to 60))).maxFps)
        assertEquals(0, CameraCapabilityReport.verdict(info(fps = emptyList())).maxFps)
    }

    @Test
    fun `text report states the probe mode and the key capabilities`() {
        val text = CameraCapabilityReport.toText(info())
        assertTrue(text.contains("Camera 0 (back)"))
        assertTrue(text.contains("MANUAL_SENSOR: true"))
        assertTrue(text.contains("exposure range: 100 to 125000 us"))
        assertTrue(text.contains("PROBE: manual"))
    }

    @Test
    fun `text report says UNSUPPORTED when the probe cannot run`() {
        val text = CameraCapabilityReport.toText(info(capabilities = emptyList(), aeLock = false))
        assertTrue(text.contains("PROBE: UNSUPPORTED"))
    }
}
