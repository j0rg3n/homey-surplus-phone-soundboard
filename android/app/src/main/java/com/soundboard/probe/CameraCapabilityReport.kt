package com.soundboard.probe

import com.soundboard.LockMode
import com.soundboard.TimestampSource

/** Plain data copied out of android.hardware.camera2.CameraCharacteristics, so the logic below is testable. */
data class CameraInfo(
    val id: String,
    val facing: Int?,
    val hardwareLevel: Int?,
    val capabilities: List<Int>,
    val timestampSource: Int?,
    val exposureRangeNs: Pair<Long, Long>?,
    val isoRange: Pair<Int, Int>?,
    val aeFpsRanges: List<Pair<Int, Int>>,
    val aeLockAvailable: Boolean,
    val awbLockAvailable: Boolean,
    val resultKeys: List<String>,
)

/** The camera2 numeric constants the report needs (values from CameraMetadata / CameraCharacteristics). */
object Camera2Const {
    const val CAP_MANUAL_SENSOR = 2
    const val CAP_RAW = 3
    const val CAP_BURST_CAPTURE = 6
    const val TIMESTAMP_UNKNOWN = 0
    const val TIMESTAMP_REALTIME = 1
    const val ROLLING_SHUTTER_SKEW_KEY = "android.sensor.rollingShutterSkew"

    fun hardwareLevelName(level: Int?): String = when (level) {
        0 -> "LIMITED"
        1 -> "FULL"
        2 -> "LEGACY"
        3 -> "LEVEL_3"
        4 -> "EXTERNAL"
        else -> "unknown"
    }

    fun facingName(facing: Int?): String = when (facing) {
        0 -> "front"
        1 -> "back"
        2 -> "external"
        else -> "unknown"
    }
}

/** How a probe session could run on this camera (SPEC §19.7.2). [lockMode] is null when it cannot. */
data class ProbeVerdict(
    val lockMode: String?,
    val timestampSource: String,
    val rollingShutterSkewReported: Boolean,
    val maxFps: Int,
    val notes: List<String>,
)

object CameraCapabilityReport {

    fun verdict(info: CameraInfo): ProbeVerdict {
        val manual = Camera2Const.CAP_MANUAL_SENSOR in info.capabilities &&
            info.exposureRangeNs != null && info.isoRange != null
        val lockMode = when {
            manual -> LockMode.MANUAL
            info.aeLockAvailable && info.awbLockAvailable -> LockMode.AE_LOCK
            else -> null
        }
        val realtime = info.timestampSource == Camera2Const.TIMESTAMP_REALTIME
        val notes = mutableListOf<String>()
        if (lockMode == LockMode.AE_LOCK) notes.add("No MANUAL_SENSOR: exposure can only be locked after auto-exposure settles.")
        if (lockMode == null) notes.add("Neither manual exposure nor AE/AWB lock is available: the probe cannot run on this camera.")
        if (!realtime) notes.add("Timestamp source is not REALTIME: frames would be stamped on arrival, so timing is less accurate.")
        return ProbeVerdict(
            lockMode = lockMode,
            timestampSource = if (realtime) TimestampSource.REALTIME else TimestampSource.ARRIVAL,
            rollingShutterSkewReported = Camera2Const.ROLLING_SHUTTER_SKEW_KEY in info.resultKeys,
            maxFps = info.aeFpsRanges.maxOfOrNull { it.second } ?: 0,
            notes = notes,
        )
    }

    fun toText(info: CameraInfo): String {
        val v = verdict(info)
        return buildString {
            appendLine("Camera ${info.id} (${Camera2Const.facingName(info.facing)})")
            appendLine("  hardware level: ${Camera2Const.hardwareLevelName(info.hardwareLevel)}")
            appendLine("  MANUAL_SENSOR: ${Camera2Const.CAP_MANUAL_SENSOR in info.capabilities}")
            appendLine("  RAW: ${Camera2Const.CAP_RAW in info.capabilities}, BURST_CAPTURE: ${Camera2Const.CAP_BURST_CAPTURE in info.capabilities}")
            appendLine("  timestamp source: ${when (info.timestampSource) {
                Camera2Const.TIMESTAMP_REALTIME -> "REALTIME"
                Camera2Const.TIMESTAMP_UNKNOWN -> "UNKNOWN"
                else -> "not reported"
            }}")
            appendLine("  exposure range: ${info.exposureRangeNs?.let { "${it.first / 1000} to ${it.second / 1000} us" } ?: "not reported"}")
            appendLine("  ISO range: ${info.isoRange?.let { "${it.first} to ${it.second}" } ?: "not reported"}")
            appendLine("  AE fps ranges: ${info.aeFpsRanges.joinToString(", ") { "${it.first}-${it.second}" }.ifEmpty { "none" }}")
            appendLine("  AE lock: ${info.aeLockAvailable}, AWB lock: ${info.awbLockAvailable}")
            appendLine("  rolling shutter skew in results: ${v.rollingShutterSkewReported}")
            appendLine("  PROBE: ${v.lockMode ?: "UNSUPPORTED"}, timestamps ${v.timestampSource}, up to ${v.maxFps} fps")
            v.notes.forEach { appendLine("  note: $it") }
        }
    }
}
