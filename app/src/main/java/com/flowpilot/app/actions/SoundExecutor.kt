package com.flowpilot.app.actions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.SoundPreset

/** Plays selected current system sound or persisted user-selected audio URI. */
class SoundExecutor(
    private val context: Context,
    private val playUri: ((Uri, Int) -> Boolean)? = null,
    private val playerFactory: () -> MediaPlayer = { MediaPlayer() },
) : ActionExecutor {
    private val appContext: Context = context.applicationContext ?: context
    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activePlayer: MediaPlayer? = null
    private var unlockReceiver: BroadcastReceiver? = null
    private var timeoutRunnable: Runnable? = null

    override val supportedTypes = setOf(ActionType.PLAY_SOUND)

    private fun play(uri: Uri, durationMs: Int, preset: SoundPreset, stopOnUnlock: Boolean): Boolean {
        stopPreview()
        val player = playerFactory()
        synchronized(lock) {
            activePlayer = player
        }
        try {
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(audioUsageFor(preset))
                        .build(),
                )
                setDataSource(context, uri)
                setOnCompletionListener { completed ->
                    onPlaybackEnded(completed)
                }
                setOnErrorListener { failed, _, _ ->
                    onPlaybackEnded(failed)
                    true
                }
                prepare()
                start()
            }
        } catch (error: Throwable) {
            synchronized(lock) {
                if (activePlayer === player) activePlayer = null
            }
            releaseQuietly(player)
            throw error
        }

        if (!player.isPlaying) {
            synchronized(lock) {
                if (activePlayer === player) activePlayer = null
            }
            releaseQuietly(player)
            return false
        }

        val receiver = if (stopOnUnlock) {
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_USER_PRESENT) {
                        stopIfCurrent(player)
                    }
                }
            }
        } else {
            null
        }
        val timeout = Runnable { stopIfCurrent(player) }

        val stillActive = synchronized(lock) {
            if (activePlayer === player) {
                unlockReceiver = receiver
                timeoutRunnable = timeout
                true
            } else {
                false
            }
        }
        if (!stillActive) {
            return true
        }

        if (receiver != null) {
            try {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    IntentFilter(Intent.ACTION_USER_PRESENT),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            } catch (error: Throwable) {
                synchronized(lock) {
                    if (activePlayer === player) {
                        activePlayer = null
                        unlockReceiver = null
                        timeoutRunnable = null
                    }
                }
                stopAndReleaseQuietly(player)
                throw error
            }
        }

        mainHandler.postDelayed(timeout, durationMs.toLong())
        return true
    }

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.PLAY_SOUND) return ActionResult(false, "Unsupported action for sound", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        val uri = when (parameters.soundPreset) {
            SoundPreset.NOTIFICATION -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            SoundPreset.ALARM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            SoundPreset.RINGTONE -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            SoundPreset.CUSTOM -> parameters.soundUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
        } ?: return ActionResult(false, "Selected sound is unavailable", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_UNAVAILABLE))
        return try {
            val durationMs = parameters.soundDurationMs.coerceIn(1_000, 60_000)
            val played = playUri?.invoke(uri, durationMs)
                ?: play(uri, durationMs, parameters.soundPreset, parameters.soundStopOnUnlock)
            if (played) ActionResult(true, "Sound played") else ActionResult(false, "Sound could not be played", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
        } catch (t: Throwable) {
            ActionResult(false, "Sound could not be played", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }

    fun stopPreview() {
        val player: MediaPlayer?
        val receiver: BroadcastReceiver?
        val timeout: Runnable?
        synchronized(lock) {
            player = activePlayer
            receiver = unlockReceiver
            timeout = timeoutRunnable
            activePlayer = null
            unlockReceiver = null
            timeoutRunnable = null
        }
        timeout?.let(mainHandler::removeCallbacks)
        receiver?.let(::unregisterQuietly)
        player?.let(::stopAndReleaseQuietly)
    }

    private fun stopIfCurrent(target: MediaPlayer) {
        val receiver: BroadcastReceiver?
        val timeout: Runnable?
        val shouldStop: Boolean
        synchronized(lock) {
            shouldStop = activePlayer === target
            if (shouldStop) {
                activePlayer = null
                receiver = unlockReceiver
                timeout = timeoutRunnable
                unlockReceiver = null
                timeoutRunnable = null
            } else {
                receiver = null
                timeout = null
            }
        }
        if (!shouldStop) return
        timeout?.let(mainHandler::removeCallbacks)
        receiver?.let(::unregisterQuietly)
        stopAndReleaseQuietly(target)
    }

    private fun onPlaybackEnded(ended: MediaPlayer) {
        val receiver: BroadcastReceiver?
        val timeout: Runnable?
        synchronized(lock) {
            if (activePlayer === ended) {
                activePlayer = null
                receiver = unlockReceiver
                timeout = timeoutRunnable
                unlockReceiver = null
                timeoutRunnable = null
            } else {
                receiver = null
                timeout = null
            }
        }
        timeout?.let(mainHandler::removeCallbacks)
        receiver?.let(::unregisterQuietly)
        releaseQuietly(ended)
    }

    private fun unregisterQuietly(receiver: BroadcastReceiver) {
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun stopAndReleaseQuietly(player: MediaPlayer) {
        try {
            if (player.isPlaying) player.stop()
        } catch (_: IllegalStateException) {
        } finally {
            releaseQuietly(player)
        }
    }

    private fun releaseQuietly(player: MediaPlayer) {
        try {
            player.release()
        } catch (_: IllegalStateException) {
        }
    }

    companion object {
        internal fun audioUsageFor(preset: SoundPreset): Int = when (preset) {
            SoundPreset.ALARM -> AudioAttributes.USAGE_ALARM
            SoundPreset.NOTIFICATION,
            SoundPreset.RINGTONE,
            SoundPreset.CUSTOM,
            -> AudioAttributes.USAGE_NOTIFICATION_EVENT
        }
    }
}
