package com.soundboard

object Constants {
    const val DEFAULT_PORT = 8765
    const val PING_INTERVAL_MS = 15_000L
    const val PING_TIMEOUT_COUNT = 3
    const val RECONNECT_BASE_MS = 1_000L
    const val RECONNECT_MAX_MS = 30_000L
    const val HELLO_TIMEOUT_MS = 5_000L
    const val PROTOCOL_VERSION = "1.0"

    const val SETTINGS_PREFS = "soundboard_settings"
    const val PREF_DEVICE_NAME = "device_name"
    const val PREF_PORT = "port"
}

object Msg {
    const val PLAY = "play"
    const val STOP = "stop"
    const val STOP_ALL = "stop_all"
    const val HELLO = "hello"
    const val HELLO_ACK = "hello_ack"
    const val LIBRARY_UPDATE = "library_update"
    const val STARTED = "started"
    const val DONE = "done"
    const val PING = "ping"
    const val PONG = "pong"
    const val ERROR = "error"
    const val MUTE = "mute"
    const val UNMUTE = "unmute"
    const val MUTE_STATE = "mute_state"
    const val TIME_SYNC = "time_sync"
    const val TIME_SYNC_ACK = "time_sync_ack"
    const val PROBE_START = "probe_start"
    const val PROBE_STOP = "probe_stop"
    const val PROBE_READY = "probe_ready"
    const val PROBE_SAMPLES = "probe_samples"
    const val PROBE_END = "probe_end"
}

object DoneReason {
    const val COMPLETED = "completed"
    const val STOPPED = "stopped"
    const val CONNECTION_LOST = "connection_lost"
}

object ErrorCode {
    const val SOUND_NOT_FOUND = "SOUND_NOT_FOUND"
    const val HANDLE_NOT_FOUND = "HANDLE_NOT_FOUND"
    const val PLAYBACK_FAILED = "PLAYBACK_FAILED"
    const val UNKNOWN_MESSAGE = "UNKNOWN_MESSAGE"
    const val PROBE_UNSUPPORTED = "PROBE_UNSUPPORTED"
    const val PROBE_SESSION_ACTIVE = "PROBE_SESSION_ACTIVE"
    const val CAMERA_BUSY = "CAMERA_BUSY"
    const val CAMERA_PERMISSION_DENIED = "CAMERA_PERMISSION_DENIED"
    const val PROBE_BAD_ROI = "PROBE_BAD_ROI"
    const val PROBE_SCREEN_CLOSED = "PROBE_SCREEN_CLOSED"
}

/** SPEC §19.7.2: how exposure is held fixed during a probe session. */
object LockMode {
    const val MANUAL = "manual"
    const val AE_LOCK = "ae_lock"
}

/** SPEC §19.7.2: where frame timestamps come from. */
object TimestampSource {
    const val REALTIME = "realtime"
    const val ARRIVAL = "arrival"
}

/** SPEC §19.7.4: why a probe session ended. */
object ProbeEndReason {
    const val STOPPED = "stopped"
    const val CAMERA_ERROR = "camera_error"
    const val CONNECTION_LOST = "connection_lost"
    const val PERMISSION_REVOKED = "permission_revoked"
}
