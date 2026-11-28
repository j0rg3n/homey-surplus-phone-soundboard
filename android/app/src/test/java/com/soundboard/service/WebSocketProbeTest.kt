package com.soundboard.service

import com.soundboard.ErrorCode
import com.soundboard.data.SampleEntity
import com.soundboard.probe.ProbeHost
import com.soundboard.probe.ProbeHub
import com.soundboard.protocol.MessageProtocol
import com.soundboard.protocol.ProbeApplied
import com.soundboard.protocol.ProbeFrame
import com.soundboard.protocol.ProbeRanges
import com.soundboard.protocol.Roi
import com.soundboard.protocol.SoundboardMessage
import io.ktor.client.plugins.websocket.ClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class WebSocketProbeTest {

    private class FakeHost : ProbeHost {
        var emit: ((SoundboardMessage) -> Unit)? = null
        var stoppedWith: String? = null
        override suspend fun startSession(start: SoundboardMessage.ProbeStart, emit: (SoundboardMessage) -> Unit): SoundboardMessage {
            this.emit = emit
            // Samples arrive immediately, before the reply is returned: the server must still deliver ready first.
            emit(SoundboardMessage.ProbeSamples(start.sessionId, 0, true, listOf(ProbeFrame(1, 1.0, 2.0, 3.0, 8000, 400))))
            return SoundboardMessage.ProbeReady(start.sessionId, "ae_lock", "realtime",
                ProbeApplied(8000, 400, true, 30), ProbeRanges(100, 400000, 100, 3200, 30))
        }
        override fun stopSession(reason: String) {
            stoppedWith = reason
            emit?.invoke(SoundboardMessage.ProbeEnd("s1", reason, 1, 30.0, 0))
        }
    }

    private fun fakeEngine() = AudioEngine { object : Player {
        override fun prepare(filePath: String, volume: Float, loop: Boolean) {}
        override fun start() {}
        override fun stop() {}
        override fun release() {}
        override fun setVolume(volume: Float) {}
        override fun setOnCompletionListener(cb: () -> Unit) {}
        override fun setOnErrorListener(cb: (Int, Int) -> Boolean) {}
    }}

    private suspend fun ReceiveChannel<Frame>.nextMsg(): SoundboardMessage = withTimeout(2_000) {
        var f: Frame
        do { f = receive() } while (f !is Frame.Text)
        MessageProtocol.deserialize((f as Frame.Text).readText())
    }

    private suspend fun ClientWebSocketSession.hello() {
        send(Frame.Text(MessageProtocol.serialize(SoundboardMessage.Hello("1.0"))))
        assertTrue(incoming.nextMsg() is SoundboardMessage.HelloAck)
    }

    private suspend fun ClientWebSocketSession.say(m: SoundboardMessage) = send(Frame.Text(MessageProtocol.serialize(m)))
    private fun probeStart(id: String = "s1") = SoundboardMessage.ProbeStart(id, Roi(0.4, 0.4, 0.2, 0.2), 8000, 400, 30)

    @Test fun `time_sync is answered with the hub clock`() = testApplication {
        val hub = ProbeHub { 123L }
        application { soundboardWebSocketModule(fakeEngine(), SessionRegistry(), probeHub = hub) }
        createClient { install(WebSockets) }.webSocket("/") {
            hello()
            say(SoundboardMessage.TimeSync(9))
            assertEquals(SoundboardMessage.TimeSyncAck(9, 123L), incoming.nextMsg())
        }
    }

    @Test fun `probe_ready arrives before samples even if the host emits first`() = testApplication {
        val hub = ProbeHub { 0L }; hub.attach(FakeHost())
        application { soundboardWebSocketModule(fakeEngine(), SessionRegistry(), probeHub = hub) }
        createClient { install(WebSockets) }.webSocket("/") {
            hello()
            say(probeStart())
            assertTrue(incoming.nextMsg() is SoundboardMessage.ProbeReady)
            assertTrue(incoming.nextMsg() is SoundboardMessage.ProbeSamples)
        }
    }

    @Test fun `without a probe screen the client gets PROBE_SCREEN_CLOSED`() = testApplication {
        val hub = ProbeHub { 0L }
        application { soundboardWebSocketModule(fakeEngine(), SessionRegistry(), probeHub = hub) }
        createClient { install(WebSockets) }.webSocket("/") {
            hello()
            say(probeStart())
            assertEquals(ErrorCode.PROBE_SCREEN_CLOSED, (incoming.nextMsg() as SoundboardMessage.Error).code)
        }
    }

    @Test fun `without a hub probe messages report PROBE_UNSUPPORTED`() = testApplication {
        application { soundboardWebSocketModule(fakeEngine(), SessionRegistry()) }
        createClient { install(WebSockets) }.webSocket("/") {
            hello()
            say(probeStart())
            assertEquals(ErrorCode.PROBE_UNSUPPORTED, (incoming.nextMsg() as SoundboardMessage.Error).code)
        }
    }

    @Test fun `disconnecting the probe client ends its session`() = testApplication {
        val host = FakeHost(); val hub = ProbeHub { 0L }; hub.attach(host)
        application { soundboardWebSocketModule(fakeEngine(), SessionRegistry(), probeHub = hub) }
        createClient { install(WebSockets) }.webSocket("/") {
            hello(); say(probeStart()); incoming.nextMsg()
        }
        withTimeout(2_000) { while (host.stoppedWith == null) delay(10) }
        assertEquals("connection_lost", host.stoppedWith)
    }

    @Test fun `a probe client disconnecting does not stop sounds playing for another client`() = testApplication {
        val engine = fakeEngine(); val hub = ProbeHub { 0L }; hub.attach(FakeHost())
        val sample = SampleEntity(id = "snd1", name = "Test", filePath = "/f.mp3", durationMs = 1000L, defaultVolume = 100,
            loop = true, loopStartMs = 0L, loopEndMs = 1000L, createdAt = 0L)
        application {
            soundboardWebSocketModule(engine, SessionRegistry(), probeHub = hub, lookupSound = { sample })
        }
        val client = createClient { install(WebSockets) }
        client.webSocket("/") {
            hello()
            say(SoundboardMessage.Play("snd1", 100, "h1"))
            assertTrue(incoming.nextMsg() is SoundboardMessage.Started)
            // A second, probe-only client comes and goes.
            client.webSocket("/") { hello(); say(probeStart("s2")); incoming.nextMsg() }
            withTimeout(2_000) { while (hub.stop(Any(), "x")) delay(10) }
            delay(200)
            assertEquals(listOf("h1"), engine.activeHandles())
        }
    }
}
