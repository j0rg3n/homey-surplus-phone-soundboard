package com.soundboard.probe

import com.soundboard.ErrorCode
import com.soundboard.protocol.SoundboardMessage

/** The thing that actually owns the camera: the probe screen while it is showing (SPEC §19.7.2). */
interface ProbeHost {
    /**
     * Starts a session and returns [SoundboardMessage.ProbeReady] or [SoundboardMessage.Error].
     * Samples and the final [SoundboardMessage.ProbeEnd] go through [emit].
     */
    suspend fun startSession(start: SoundboardMessage.ProbeStart, emit: (SoundboardMessage) -> Unit): SoundboardMessage

    /** Ends the running session; the host emits [SoundboardMessage.ProbeEnd] with [reason]. */
    fun stopSession(reason: String)
}

/**
 * Routes probe requests from any connection to the probe screen and enforces the session rules:
 * one session at a time, only its owner may stop it, bad regions are rejected up front.
 */
class ProbeHub(private val clockNs: () -> Long) {
    private var host: ProbeHost? = null
    private var activeSessionId: String? = null
    private var activeOwner: Any? = null

    @Synchronized fun attach(h: ProbeHost) { host = h }

    @Synchronized fun detach(h: ProbeHost) {
        if (host === h) { host = null; activeSessionId = null; activeOwner = null }
    }

    /** Reply to time_sync: the phone clock as read at message receipt. */
    fun timeSync(msg: SoundboardMessage.TimeSync) = SoundboardMessage.TimeSyncAck(msg.id, clockNs())

    suspend fun start(owner: Any, msg: SoundboardMessage.ProbeStart, emit: (SoundboardMessage) -> Unit): SoundboardMessage {
        if (!msg.roi.isValid()) return err(ErrorCode.PROBE_BAD_ROI, "ROI must lie within the image: ${msg.roi}")
        val h: ProbeHost
        synchronized(this) {
            h = host ?: return err(ErrorCode.PROBE_SCREEN_CLOSED, "Open the Light probe screen on the phone first")
            if (activeSessionId != null) return err(ErrorCode.PROBE_SESSION_ACTIVE, "A probe session is already running")
            activeSessionId = msg.sessionId
            activeOwner = owner
        }
        val reply = try {
            h.startSession(msg) { m ->
                if (m is SoundboardMessage.ProbeEnd) clear(msg.sessionId)
                emit(m)
            }
        } catch (e: Exception) {
            err(ErrorCode.CAMERA_BUSY, e.message ?: "Camera could not be opened")
        }
        if (reply is SoundboardMessage.Error) clear(msg.sessionId)
        return reply
    }

    /** Stops the session if [owner] started it. Returns false if there was nothing of theirs to stop. */
    fun stop(owner: Any, sessionId: String): Boolean {
        val h: ProbeHost?
        synchronized(this) {
            if (activeSessionId != sessionId || activeOwner !== owner) return false
            h = host
        }
        h?.stopSession(com.soundboard.ProbeEndReason.STOPPED)
        return true
    }

    /** A connection went away: end its session, if any. */
    fun release(owner: Any) {
        val h: ProbeHost?
        synchronized(this) {
            if (activeOwner !== owner) return
            h = host
        }
        h?.stopSession(com.soundboard.ProbeEndReason.CONNECTION_LOST)
    }

    @Synchronized private fun clear(sessionId: String) {
        if (activeSessionId == sessionId) { activeSessionId = null; activeOwner = null }
    }

    private fun err(code: String, message: String) = SoundboardMessage.Error(null, code, message)
}
