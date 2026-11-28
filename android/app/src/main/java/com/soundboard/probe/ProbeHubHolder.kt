package com.soundboard.probe

import android.os.SystemClock

/** The one hub shared by the WebSocket server (service) and the probe screen (activity). */
object ProbeHubHolder {
    val hub = ProbeHub { SystemClock.elapsedRealtimeNanos() }
}
