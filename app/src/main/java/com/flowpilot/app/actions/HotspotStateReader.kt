package com.flowpilot.app.actions

import android.content.Context
import android.net.TetheringInterface
import android.net.TetheringManager
import android.os.Build
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val READ_TIMEOUT_SECONDS = 2L

/**
 * One-shot read of the Wi-Fi hotspot state. Android only reports it through a callback, so this
 * waits for the first delivery and returns null when none arrives.
 */
internal fun readHotspotEnabled(context: Context): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
    val manager = context.getSystemService(TetheringManager::class.java) ?: return null
    val delivered = CountDownLatch(1)
    // The latch publishes the write to the waiting thread.
    var enabled: Boolean? = null
    val callback = object : TetheringManager.TetheringEventCallback {
        override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
            enabled = interfaces.any { it.type == TetheringManager.TETHERING_WIFI }
            delivered.countDown()
        }
    }
    // Direct executor: waiting for a main-thread callback could deadlock the caller.
    manager.registerTetheringEventCallback({ it.run() }, callback)
    return try {
        delivered.await(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        enabled
    } finally {
        manager.unregisterTetheringEventCallback(callback)
    }
}
