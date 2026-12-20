package com.flowpilot.app.engine

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.TetheringInterface
import android.net.TetheringManager
import android.nfc.NfcManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.RequiresApi

/** Only retain callbacks while an enabled trigger or a condition actually uses their state. */
internal class DeviceSettingsReader(
    private val context: Context,
    private val elapsedRealtimeMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var hotspot: Observation? = null
    private var torch: Observation? = null
    private var nextHotspotRetryMs: Long = 0L
    private var nextTorchRetryMs: Long = 0L

    private class Observation {
        private var enabled: Boolean? = null
        private var generation = 0L
        @Synchronized fun update(value: Boolean?) {
            if (enabled != value) { enabled = value; generation++ }
        }
        @Synchronized fun reading(): SettingReading? = enabled?.let { SettingReading(if (it) 1 else 0, generation = generation) }
        var close: () -> Unit = {}
    }

    @Synchronized fun watch(keys: Set<String>) {
        val now = elapsedRealtimeMs()
        if ("HOTSPOT" !in keys) {
            runCatching { hotspot?.close?.invoke() }
            hotspot = null
            nextHotspotRetryMs = 0L
        } else if (hotspot == null && Build.VERSION.SDK_INT >= 36 && now >= nextHotspotRetryMs) {
            val registered = try { observeHotspot() } catch (_: Exception) { null }
            hotspot = registered
            nextHotspotRetryMs = if (registered == null) now + RETRY_BACKOFF_MS else 0L
        }
        if ("TORCH" !in keys) {
            runCatching { torch?.close?.invoke() }
            torch = null
            nextTorchRetryMs = 0L
        } else if (torch == null && now >= nextTorchRetryMs) {
            val registered = try { observeTorch() } catch (_: Exception) { null }
            torch = registered
            nextTorchRetryMs = if (registered == null) now + RETRY_BACKOFF_MS else 0L
        }
    }

    @RequiresApi(36)
    private fun observeHotspot(): Observation? {
        val result = Observation()
        val manager = context.getSystemService(TetheringManager::class.java) ?: return null
        val callback = object : TetheringManager.TetheringEventCallback {
            override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
                result.update(interfaces.any { it.type == TetheringManager.TETHERING_WIFI })
            }
        }
        manager.registerTetheringEventCallback(context.mainExecutor, callback)
        result.close = { manager.unregisterTetheringEventCallback(callback) }
        return result
    }

    private fun observeTorch(): Observation? {
        val result = Observation()
        val manager = context.getSystemService(CameraManager::class.java) ?: return null
        val cameras = manager.cameraIdList.associateWith { manager.getCameraCharacteristics(it) }
            .filterValues { it.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        val target = cameras.entries.firstOrNull {
            it.value.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }?.key ?: cameras.keys.firstOrNull() ?: return null
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == target) result.update(enabled)
            }
            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId == target) result.update(null)
            }
        }
        manager.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        result.close = { manager.unregisterTorchCallback(callback) }
        return result
    }

    private fun Boolean.reading() = SettingReading(if (this) 1 else 0)
    private fun volume(stream: Int): SettingReading? {
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        val max = audio.getStreamMaxVolume(stream)
        return if (max > 0) SettingReading(audio.getStreamVolume(stream), max) else null
    }

    private fun readOne(key: String): SettingReading? {
        val resolver = context.contentResolver
        return when (key) {
            "HOTSPOT" -> hotspot?.reading()
            "TORCH" -> torch?.reading()
            "BATTERY_SAVER" -> context.getSystemService(PowerManager::class.java)?.isPowerSaveMode?.reading()
            "DARK_THEME" -> when (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                Configuration.UI_MODE_NIGHT_YES -> true.reading()
                Configuration.UI_MODE_NIGHT_NO -> false.reading()
                else -> null
            }
            "NFC" -> context.getSystemService(NfcManager::class.java)?.defaultAdapter?.isEnabled?.reading()
            "BLUETOOTH" -> try {
                if (Build.VERSION.SDK_INT >= 31 &&
                    context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED) return null
                when (context.getSystemService(BluetoothManager::class.java)?.adapter?.state) {
                    BluetoothAdapter.STATE_ON -> true.reading()
                    BluetoothAdapter.STATE_OFF -> false.reading()
                    else -> null
                }
            } catch (_: SecurityException) { null }
            "AUTO_ROTATE" -> SettingReading(Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION))
            "AUTO_BRIGHTNESS" -> SettingReading(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE))
            "SCREEN_BRIGHTNESS" -> SettingReading(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS))
            "SCREEN_TIMEOUT" -> SettingReading(Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT))
            "MEDIA_VOLUME" -> volume(AudioManager.STREAM_MUSIC)
            "NOTIFICATION_VOLUME" -> volume(AudioManager.STREAM_NOTIFICATION)
            "ALARM_VOLUME" -> volume(AudioManager.STREAM_ALARM)
            else -> null
        }
    }

    @Synchronized fun read(keys: Set<String>): Map<String, SettingReading> = buildMap {
        for (key in keys) {
            val value = try { readOne(key) } catch (_: Exception) { null }
            if (value != null) put(key, value)
        }
    }

    companion object {
        internal const val RETRY_BACKOFF_MS = 60_000L
    }
}
