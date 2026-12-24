package com.flowpilot.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentLinkedQueue

/** An unknown or transitional state is never treated as Wi-Fi off. */
internal fun stableWifiState(state: Int?): Boolean? = when (state) {
    WifiManager.WIFI_STATE_ENABLED -> true
    WifiManager.WIFI_STATE_DISABLED -> false
    else -> null
}

internal class WifiRadioReducer {
    private var previous: Boolean? = null

    fun update(raw: Int): Boolean? {
        val current = stableWifiState(raw) ?: return null
        val before = previous
        previous = current
        return current.takeIf { before != null && before != current }
    }
}

/** Independent of SSID callbacks and location access. Register only for enabled radio triggers. */
internal class WifiRadioTracker(private val context: Context) {
    private val changes = ConcurrentLinkedQueue<Boolean>()
    private var receiver: BroadcastReceiver? = null

    @Synchronized fun start() {
        if (receiver != null) return
        val manager = context.getSystemService(WifiManager::class.java) ?: return
        val reducer = WifiRadioReducer()
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                synchronized(this@WifiRadioTracker) {
                    if (receiver !== this || intent.action != WifiManager.WIFI_STATE_CHANGED_ACTION) return
                    val raw = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                    reducer.update(raw)?.let { changes.add(it); EngineWake.wake() }
                }
            }
        }
        try {
            reducer.update(manager.wifiState)
            ContextCompat.registerReceiver(context, listener, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            receiver = listener
        } catch (_: SecurityException) {
            // No usable radio service on this device.
        }
    }

    fun drain(): List<Boolean> = buildList {
        while (true) add(changes.poll() ?: break)
    }

    @Synchronized fun stop() {
        val old = receiver ?: return
        receiver = null
        changes.clear()
        try { context.unregisterReceiver(old) } catch (_: IllegalArgumentException) { }
    }
}
