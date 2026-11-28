package com.soundboard.probe

import com.soundboard.ErrorCode
import com.soundboard.ProbeEndReason
import com.soundboard.protocol.ProbeApplied
import com.soundboard.protocol.ProbeRanges
import com.soundboard.protocol.Roi
import com.soundboard.protocol.SoundboardMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeHubTest {
    private class FakeHost(var reply: SoundboardMessage? = null) : ProbeHost {
        var emit: ((SoundboardMessage) -> Unit)? = null
        var stoppedWith: String? = null
        override suspend fun startSession(start: SoundboardMessage.ProbeStart, emit: (SoundboardMessage) -> Unit): SoundboardMessage {
            this.emit = emit
            return reply ?: ready(start.sessionId)
        }
        override fun stopSession(reason: String) {
            stoppedWith = reason
            emit?.invoke(SoundboardMessage.ProbeEnd("s1", reason, 0, 0.0, 0))
        }
    }

    private companion object {
        fun ready(id: String) = SoundboardMessage.ProbeReady(id, "ae_lock", "realtime",
            ProbeApplied(8000, 400, true, 30), ProbeRanges(100, 400000, 100, 3200, 30))
        fun start(id: String = "s1", roi: Roi = Roi(0.4, 0.4, 0.2, 0.2)) = SoundboardMessage.ProbeStart(id, roi, 8000, 400, 30)
    }

    private val hub = ProbeHub { 42L }
    private val a = Any()
    private val b = Any()

    @Test fun timeSyncEchoesIdWithPhoneClock() {
        val ack = hub.timeSync(SoundboardMessage.TimeSync(7))
        assertEquals(7, ack.id); assertEquals(42L, ack.phoneNs)
    }

    @Test fun badRoiIsRejected() = runBlocking {
        hub.attach(FakeHost())
        val r = hub.start(a, start(roi = Roi(0.9, 0.9, 0.2, 0.2))) {} as SoundboardMessage.Error
        assertEquals(ErrorCode.PROBE_BAD_ROI, r.code)
    }

    @Test fun noScreenMeansScreenClosed() = runBlocking {
        val r = hub.start(a, start()) {} as SoundboardMessage.Error
        assertEquals(ErrorCode.PROBE_SCREEN_CLOSED, r.code)
    }

    @Test fun startReturnsHostReply() = runBlocking {
        hub.attach(FakeHost())
        assertTrue(hub.start(a, start()) {} is SoundboardMessage.ProbeReady)
    }

    @Test fun secondSessionIsRejectedWhileOneRuns() = runBlocking {
        hub.attach(FakeHost())
        hub.start(a, start("s1")) {}
        val r = hub.start(b, start("s2")) {} as SoundboardMessage.Error
        assertEquals(ErrorCode.PROBE_SESSION_ACTIVE, r.code)
    }

    @Test fun failedStartFreesTheSlot() = runBlocking {
        val host = FakeHost(SoundboardMessage.Error(null, ErrorCode.PROBE_UNSUPPORTED, "no"))
        hub.attach(host)
        hub.start(a, start("s1")) {}
        host.reply = null
        assertTrue(hub.start(b, start("s2")) {} is SoundboardMessage.ProbeReady)
    }

    @Test fun hostEndingTheSessionFreesTheSlot() = runBlocking {
        val host = FakeHost(); hub.attach(host)
        hub.start(a, start("s1")) {}
        host.emit!!(SoundboardMessage.ProbeEnd("s1", ProbeEndReason.CAMERA_ERROR, 5, 29.0, 0))
        assertTrue(hub.start(b, start("s2")) {} is SoundboardMessage.ProbeReady)
    }

    @Test fun onlyTheOwnerCanStop() = runBlocking {
        val host = FakeHost(); hub.attach(host)
        hub.start(a, start("s1")) {}
        assertFalse(hub.stop(b, "s1"))
        assertEquals(null, host.stoppedWith)
        assertTrue(hub.stop(a, "s1"))
        assertEquals(ProbeEndReason.STOPPED, host.stoppedWith)
    }

    @Test fun disconnectOfOwnerEndsSessionWithConnectionLost() = runBlocking {
        val host = FakeHost(); hub.attach(host)
        hub.start(a, start("s1")) {}
        hub.release(b)
        assertEquals(null, host.stoppedWith)
        hub.release(a)
        assertEquals(ProbeEndReason.CONNECTION_LOST, host.stoppedWith)
    }

    @Test fun detachingTheScreenFreesTheSlot() = runBlocking {
        val host = FakeHost(); hub.attach(host)
        hub.start(a, start("s1")) {}
        hub.detach(host)
        val h2 = FakeHost(); hub.attach(h2)
        assertTrue(hub.start(b, start("s2")) {} is SoundboardMessage.ProbeReady)
    }
}
