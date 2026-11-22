package com.soundboard.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

@OptIn(ExperimentalCoroutinesApi::class)
class ListenerWatchdogTest {

    private val interval = 30_000L

    @Test fun `check does nothing while the server is listening`() = runTest {
        var restarts = 0
        val dog = ListenerWatchdog(backgroundScope, isListening = { true }, restart = { restarts++ })
        dog.check()
        assertEquals(0, restarts)
    }

    @Test fun `check restarts the server when it is not listening`() = runTest {
        var restarts = 0
        val dog = ListenerWatchdog(backgroundScope, isListening = { false }, restart = { restarts++ })
        dog.check()
        assertEquals(1, restarts)
    }

    @Test fun `a failing probe counts as not listening`() = runTest {
        var restarts = 0
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { throw IllegalStateException("probe broke") },
            restart = { restarts++ },
        )
        dog.check()
        assertEquals(1, restarts)
    }

    @Test fun `a failing restart is logged and does not throw`() = runTest {
        val messages = mutableListOf<String>()
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { false },
            restart = { throw IllegalStateException("address in use") },
            log = { messages += it },
        )
        dog.check()
        assertTrue(messages.any { it.contains("address in use") })
    }

    @Test fun `start checks once per interval and not before`() = runTest {
        var probes = 0
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { probes++; true },
            restart = {},
            intervalMs = interval,
        )
        dog.start()

        advanceTimeBy(interval - 1)
        runCurrent()
        assertEquals(0, probes)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, probes)

        advanceTimeBy(interval)
        runCurrent()
        assertEquals(2, probes)
        dog.stop()
    }

    @Test fun `keeps retrying the restart every interval until the server is back`() = runTest {
        var listening = false
        var restarts = 0
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { listening },
            restart = { restarts++; if (restarts == 3) listening = true },
            intervalMs = interval,
        )
        dog.start()

        repeat(5) {
            advanceTimeBy(interval)
            runCurrent()
        }

        assertEquals(3, restarts)
        dog.stop()
    }

    @Test fun `stop ends the checks`() = runTest {
        var probes = 0
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { probes++; true },
            restart = {},
            intervalMs = interval,
        )
        dog.start()
        advanceTimeBy(interval)
        runCurrent()
        dog.stop()
        advanceTimeBy(interval * 3)
        runCurrent()
        assertEquals(1, probes)
    }

    @Test fun `start twice does not double the checks`() = runTest {
        var probes = 0
        val dog = ListenerWatchdog(
            backgroundScope,
            isListening = { probes++; true },
            restart = {},
            intervalMs = interval,
        )
        dog.start()
        dog.start()
        advanceTimeBy(interval)
        runCurrent()
        assertEquals(1, probes)
        dog.stop()
    }

    // --- isPortListening: loopback socket only, no external network ---

    @Test fun `isPortListening is true for an open port`() = runTest {
        ServerSocket(0).use { server ->
            assertTrue(isPortListening(server.localPort))
        }
    }

    @Test fun `isPortListening is false once the port is closed`() = runTest {
        val port = ServerSocket(0).use { it.localPort }
        assertFalse(isPortListening(port, timeoutMs = 500))
    }
}
