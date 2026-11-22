package com.soundboard.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Periodically checks that the WebSocket server still accepts connections and runs
 * [restart] when it does not. Also covers a server that failed to bind at start-up:
 * the next check simply tries again.
 */
class ListenerWatchdog(
    private val scope: CoroutineScope,
    private val isListening: suspend () -> Boolean,
    private val restart: suspend () -> Unit,
    private val intervalMs: Long = DEFAULT_INTERVAL_MS,
    private val log: (String) -> Unit = {},
) {
    private var job: Job? = null

    fun start() {
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                delay(intervalMs)
                check()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    internal suspend fun check() {
        val listening = try {
            isListening()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (listening) return

        log("Server is not accepting connections, restarting")
        try {
            restart()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Server restart failed, will retry: ${e.message}")
        }
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 30_000L
    }
}

/** True if something accepts a TCP connection on [host]:[port] within [timeoutMs]. */
suspend fun isPortListening(
    port: Int,
    host: String = "127.0.0.1",
    timeoutMs: Int = 1_000,
): Boolean = withContext(Dispatchers.IO) {
    try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
        true
    } catch (e: IOException) {
        false
    }
}
