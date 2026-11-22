package com.soundboard.service

import android.net.wifi.WifiManager
import android.os.Build

/**
 * Keeps the Wi-Fi radio out of power-save while the service runs, so the phone keeps
 * answering Homey even when the screen is off. Low-latency mode exists from API 29;
 * below that the high-performance mode is the equivalent.
 *
 * Needs the WAKE_LOCK permission. A missing permission or Wi-Fi service is logged
 * through [log] and otherwise ignored: the soundboard still works, it just loses the
 * protection.
 */
class WifiLockHolder(
    private val wifiManager: WifiManager?,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val log: (String) -> Unit = {},
) {
    private var lock: WifiManager.WifiLock? = null

    val isHeld: Boolean get() = lock?.isHeld == true

    fun acquire() {
        if (isHeld) return
        val manager = wifiManager ?: run {
            log("No WifiManager available, Wi-Fi lock not acquired")
            return
        }
        try {
            val newLock = manager.createWifiLock(lockMode(), LOCK_TAG)
            newLock.setReferenceCounted(false)
            newLock.acquire()
            lock = newLock
            log("Wi-Fi lock acquired (mode ${lockMode()})")
        } catch (e: SecurityException) {
            log("Wi-Fi lock refused: ${e.message}")
        }
    }

    fun release() {
        val held = lock ?: return
        lock = null
        if (held.isHeld) held.release()
        log("Wi-Fi lock released")
    }

    internal fun lockMode(): Int =
        if (sdkInt >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }

    companion object {
        const val LOCK_TAG = "soundboard:wifi"
    }
}
