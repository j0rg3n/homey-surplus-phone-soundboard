package com.soundboard.service

import android.net.wifi.WifiManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiLockHolderTest {

    private val lock = mockk<WifiManager.WifiLock>(relaxed = true)
    private val manager = mockk<WifiManager>()

    private fun holder(sdk: Int = 34, log: (String) -> Unit = {}) =
        WifiLockHolder(manager, sdkInt = sdk, log = log)

    private fun lockIsHeld(held: Boolean) = every { lock.isHeld } returns held

    @Test fun `uses low latency mode on API 29 and above`() {
        assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, holder(sdk = 29).lockMode())
        assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, holder(sdk = 34).lockMode())
    }

    @Test fun `uses high performance mode below API 29`() {
        @Suppress("DEPRECATION")
        assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, holder(sdk = 28).lockMode())
        @Suppress("DEPRECATION")
        assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, holder(sdk = 26).lockMode())
    }

    @Test fun `acquire creates a non reference counted lock and acquires it`() {
        every { manager.createWifiLock(any(), any()) } returns lock
        lockIsHeld(false)

        holder().acquire()

        verify { manager.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, WifiLockHolder.LOCK_TAG) }
        verify { lock.setReferenceCounted(false) }
        verify(exactly = 1) { lock.acquire() }
    }

    @Test fun `acquire twice only acquires once`() {
        every { manager.createWifiLock(any(), any()) } returns lock
        val h = holder()
        lockIsHeld(false)
        h.acquire()
        lockIsHeld(true)
        h.acquire()

        verify(exactly = 1) { manager.createWifiLock(any(), any()) }
        verify(exactly = 1) { lock.acquire() }
    }

    @Test fun `release releases a held lock and a second release is harmless`() {
        every { manager.createWifiLock(any(), any()) } returns lock
        val h = holder()
        lockIsHeld(false)
        h.acquire()
        lockIsHeld(true)

        h.release()
        h.release()

        verify(exactly = 1) { lock.release() }
    }

    @Test fun `release without acquire does nothing`() {
        holder().release()
        verify(exactly = 0) { manager.createWifiLock(any(), any()) }
    }

    @Test fun `isHeld reflects the underlying lock`() {
        every { manager.createWifiLock(any(), any()) } returns lock
        val h = holder()
        assertFalse(h.isHeld)
        lockIsHeld(false)
        h.acquire()
        lockIsHeld(true)
        assertTrue(h.isHeld)
    }

    @Test fun `missing permission is logged and does not throw`() {
        every { manager.createWifiLock(any(), any()) } returns lock
        every { lock.isHeld } returns false
        every { lock.acquire() } throws SecurityException("no WAKE_LOCK")
        val messages = mutableListOf<String>()

        val h = holder(log = { messages += it })
        h.acquire()

        assertFalse(h.isHeld)
        assertTrue(messages.any { it.contains("refused") })
    }

    @Test fun `missing WifiManager is logged and does not throw`() {
        val messages = mutableListOf<String>()
        WifiLockHolder(null, sdkInt = 34, log = { messages += it }).acquire()
        assertTrue(messages.any { it.contains("No WifiManager") })
    }
}
