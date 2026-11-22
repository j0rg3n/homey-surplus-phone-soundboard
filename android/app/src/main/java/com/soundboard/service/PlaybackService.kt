package com.soundboard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.soundboard.Constants
import com.soundboard.data.PlaybackRepository
import com.soundboard.data.SampleRepository
import com.soundboard.protocol.MessageProtocol
import com.soundboard.protocol.SoundInfo
import com.soundboard.protocol.SoundboardMessage
import dagger.hilt.android.AndroidEntryPoint
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class PlaybackService : Service() {

    @Inject lateinit var sampleRepository: SampleRepository
    @Inject lateinit var playbackRepository: PlaybackRepository

    private var server: ApplicationEngine? = null
    private lateinit var wifiLock: WifiLockHolder
    private lateinit var watchdog: ListenerWatchdog
    private val audioEngine = AudioEngine()
    val sessionRegistry = SessionRegistry()

    @Volatile private var cachedSounds: List<SoundInfo> = emptyList()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        // applicationContext: WifiManager obtained from a Service context can leak it.
        wifiLock = WifiLockHolder(
            applicationContext.getSystemService(WifiManager::class.java),
            log = { Log.d(TAG, it) },
        )
        wifiLock.acquire()
        startWebSocketServer()
        watchdog = ListenerWatchdog(
            scope = serviceScope,
            isListening = { isPortListening(Constants.DEFAULT_PORT) },
            restart = { restartWebSocketServer() },
            log = { Log.w(TAG, it) },
        ).also { it.start() }
        observeLibrary()
        observeStopRequests()
        observeMuted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        if (::watchdog.isInitialized) watchdog.stop()
        server?.stop(gracePeriodMillis = 500, timeoutMillis = 2_000)
        if (::wifiLock.isInitialized) wifiLock.release()
        Log.d(TAG, "Service destroyed")
    }

    suspend fun broadcastLibraryUpdate(sounds: List<SoundInfo>) {
        val frame = Frame.Text(
            MessageProtocol.serialize(SoundboardMessage.LibraryUpdate(sounds))
        )
        sessionRegistry.all().forEach { session ->
            try {
                session.send(frame)
            } catch (_: Exception) {
            }
        }
    }

    private fun startAsForeground() {
        val mgr = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Soundboard", NotificationManager.IMPORTANCE_LOW)
            )
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Soundboard active")
            .setContentText("Waiting for sounds")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            else
                0
        )
    }

    private fun startWebSocketServer() {
        val port = Constants.DEFAULT_PORT
        Log.d(TAG, "Starting WebSocket server on port $port")

        // A failure to bind (port still in TIME_WAIT, interface not up yet) must not
        // kill the service: the watchdog retries.
        try {
            server = embeddedServer(CIO, port = port) {
                soundboardWebSocketModule(
                    audioEngine = audioEngine,
                    registry = sessionRegistry,
                    deviceName = Build.MODEL,
                    sounds = { cachedSounds },
                    lookupSound = { id -> sampleRepository.getById(id) },
                    playbackRepository = playbackRepository,
                )
            }.also { it.start(wait = false) }
            Log.d(TAG, "WebSocket server started")
        } catch (e: Exception) {
            server = null
            Log.e(TAG, "WebSocket server failed to start on port $port", e)
        }
    }

    private fun restartWebSocketServer() {
        try {
            server?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        } catch (e: Exception) {
            Log.w(TAG, "Stopping the old WebSocket server failed", e)
        }
        server = null
        startWebSocketServer()
    }

    private fun observeLibrary() {
        serviceScope.launch {
            sampleRepository.observeAll().collect { samples ->
                cachedSounds = samples.map { it.toSoundInfo() }
                broadcastLibraryUpdate(cachedSounds)
            }
        }
    }

    private fun observeStopRequests() {
        serviceScope.launch {
            playbackRepository.stopRequests.collect { handle ->
                audioEngine.stop(handle)
            }
        }
    }

    private fun observeMuted() {
        serviceScope.launch {
            playbackRepository.isMuted.collect { muted ->
                updateNotification(muted)
            }
        }
    }

    private fun updateNotification(muted: Boolean) {
        val count = playbackRepository.getAll().size
        val contentText = when {
            muted && count > 0 -> "Muted · $count sound${if (count == 1) "" else "s"} playing"
            muted -> "Muted · Waiting for sounds"
            count > 0 -> "$count sound${if (count == 1) "" else "s"} playing"
            else -> "Waiting for sounds"
        }
        val mgr = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Soundboard active")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
        mgr.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val TAG = "PlaybackService"
        private const val CHANNEL_ID = "soundboard_service"
        private const val NOTIFICATION_ID = 1
    }
}

private fun com.soundboard.data.SampleEntity.toSoundInfo() = SoundInfo(
    id = id,
    name = name,
    durationMs = durationMs,
    loop = loop,
    loopStartMs = loopStartMs,
    loopEndMs = loopEndMs,
    defaultVolume = defaultVolume,
)
