package com.flowpilot.app.actions

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.SoundPreset
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SoundExecutorTest {
    private class FakeMediaPlayer(
        private val failOnPrepare: Boolean = false,
    ) : MediaPlayer() {
        var appliedAudioAttributes: AudioAttributes? = null
        var dataSourceUri: Uri? = null
        var playing: Boolean = false
        var stopped: Boolean = false
        var released: Boolean = false
        var completionListener: OnCompletionListener? = null
        var errorListener: OnErrorListener? = null

        override fun setAudioAttributes(attributes: AudioAttributes) {
            appliedAudioAttributes = attributes
        }

        override fun setDataSource(context: Context, uri: Uri) {
            dataSourceUri = uri
        }

        override fun setOnCompletionListener(listener: OnCompletionListener?) {
            completionListener = listener
        }

        override fun setOnErrorListener(listener: OnErrorListener?) {
            errorListener = listener
        }

        override fun prepare() {
            if (failOnPrepare) throw IllegalStateException("prepare failed")
        }

        override fun start() {
            playing = true
        }

        override fun isPlaying(): Boolean = playing

        override fun stop() {
            playing = false
            stopped = true
        }

        override fun release() {
            playing = false
            released = true
        }

        fun triggerCompletion() {
            playing = false
            completionListener?.onCompletion(this)
        }

        fun triggerError() {
            playing = false
            errorListener?.onError(this, MEDIA_ERROR_UNKNOWN, 0)
        }
    }

    private fun unlockReceiverCount(): Int =
        shadowOf(RuntimeEnvironment.getApplication()).registeredReceivers.count { wrapper ->
            wrapper.intentFilter.hasAction(Intent.ACTION_USER_PRESENT)
        }

    @Test fun execute_playsSelectedSystemSound() {
        var played = false
        val result = SoundExecutor(
            RuntimeEnvironment.getApplication(),
            playUri = { uri, _ -> played = uri.scheme == "content"; true },
        ).execute(ActionType.PLAY_SOUND, ActionParameters(soundPreset = SoundPreset.NOTIFICATION))

        assertThat(result.success).isTrue()
        assertThat(played).isTrue()
    }

    @Test fun execute_returnsFailure_whenCustomFileMissing() {
        val result = SoundExecutor(
            RuntimeEnvironment.getApplication(),
            playUri = { _, _ -> error("must not play") },
        ).execute(ActionType.PLAY_SOUND, ActionParameters(soundPreset = SoundPreset.CUSTOM))

        assertThat(result.success).isFalse()
        assertThat(result.message).contains("unavailable")
    }

    @Test fun stopPreview_isSafe_whenNothingIsPlaying() {
        SoundExecutor(RuntimeEnvironment.getApplication(), playUri = { _, _ -> true }).stopPreview()
    }

    @Test fun execute_whenPlayThrowsSyntheticSecretAndPrivateUri_returnsSafeGenericFailure() {
        val secret = "SYNTHETIC_SECRET_DO_NOT_PERSIST"
        val privateUri = "content://com.flowpilot.test.provider/synthetic/private/uri"
        val result = SoundExecutor(
            RuntimeEnvironment.getApplication(),
            playUri = { _, _ -> throw RuntimeException("Failed to access $privateUri: $secret") },
        ).execute(ActionType.PLAY_SOUND, ActionParameters(soundPreset = SoundPreset.CUSTOM, soundUri = privateUri))

        assertThat(result.success).isFalse()
        assertThat(result.message).doesNotContain(secret)
        assertThat(result.message).doesNotContain(privateUri)
        assertThat(result.message).isEqualTo("Sound could not be played")
    }

    @Test fun execute_usesAlarmUsageOnlyForAlarmPreset() {
        val app = RuntimeEnvironment.getApplication()
        val expectedUsages = mapOf(
            SoundPreset.ALARM to AudioAttributes.USAGE_ALARM,
            SoundPreset.NOTIFICATION to AudioAttributes.USAGE_NOTIFICATION_EVENT,
            SoundPreset.RINGTONE to AudioAttributes.USAGE_NOTIFICATION_EVENT,
            SoundPreset.CUSTOM to AudioAttributes.USAGE_NOTIFICATION_EVENT,
        )

        for ((preset, expectedUsage) in expectedUsages) {
            val player = FakeMediaPlayer()
            val executor = SoundExecutor(app, playerFactory = { player })
            val params = ActionParameters(
                soundPreset = preset,
                soundUri = if (preset == SoundPreset.CUSTOM) "content://media/audio/1" else "",
            )
            val result = executor.execute(ActionType.PLAY_SOUND, params)

            assertThat(result.success).isTrue()
            assertThat(player.appliedAudioAttributes?.usage).isEqualTo(expectedUsage)
            executor.stopPreview()
        }
    }

    @Test fun execute_stopOnUnlockTrue_stopsPlaybackAndUnregistersReceiverOnUserPresent() {
        val app = RuntimeEnvironment.getApplication()
        val baselineReceivers = unlockReceiverCount()
        val player = FakeMediaPlayer()
        val executor = SoundExecutor(app, playerFactory = { player })

        val result = executor.execute(
            ActionType.PLAY_SOUND,
            ActionParameters(soundPreset = SoundPreset.ALARM, soundDurationMs = 30_000, soundStopOnUnlock = true),
        )

        assertThat(result.success).isTrue()
        assertThat(player.playing).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)

        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        ShadowLooper.idleMainLooper()

        assertThat(player.stopped).isTrue()
        assertThat(player.released).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)
    }

    @Test fun execute_stopOnUnlockFalse_doesNotRegisterReceiverOrStopOnUnlock() {
        val app = RuntimeEnvironment.getApplication()
        val baselineReceivers = unlockReceiverCount()
        val player = FakeMediaPlayer()
        val executor = SoundExecutor(app, playerFactory = { player })

        val result = executor.execute(
            ActionType.PLAY_SOUND,
            ActionParameters(soundPreset = SoundPreset.ALARM, soundDurationMs = 30_000, soundStopOnUnlock = false),
        )

        assertThat(result.success).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)

        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        ShadowLooper.idleMainLooper()

        assertThat(player.playing).isTrue()
        assertThat(player.stopped).isFalse()
        executor.stopPreview()
    }

    @Test fun execute_unregistersUnlockReceiver_onCompletionErrorTimeoutReplacementAndStopPreview() {
        val app = RuntimeEnvironment.getApplication()
        val baselineReceivers = unlockReceiverCount()

        // 1. Completion
        val completedPlayer = FakeMediaPlayer()
        val executor = SoundExecutor(app, playerFactory = { completedPlayer })
        assertThat(
            executor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = true)).success,
        ).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)
        completedPlayer.triggerCompletion()
        assertThat(completedPlayer.released).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)

        // 2. Error
        val errorPlayer = FakeMediaPlayer()
        val errorExecutor = SoundExecutor(app, playerFactory = { errorPlayer })
        assertThat(
            errorExecutor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = true)).success,
        ).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)
        errorPlayer.triggerError()
        assertThat(errorPlayer.released).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)

        // 3. Duration timeout
        val timeoutPlayer = FakeMediaPlayer()
        val timeoutExecutor = SoundExecutor(app, playerFactory = { timeoutPlayer })
        assertThat(
            timeoutExecutor.execute(
                ActionType.PLAY_SOUND,
                ActionParameters(soundDurationMs = 2_000, soundStopOnUnlock = true),
            ).success,
        ).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)
        ShadowLooper.idleMainLooper(2_000, TimeUnit.MILLISECONDS)
        assertThat(timeoutPlayer.stopped).isTrue()
        assertThat(timeoutPlayer.released).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)

        // 4. Replacement by a newer sound
        val firstPlayer = FakeMediaPlayer()
        val secondPlayer = FakeMediaPlayer()
        var callIndex = 0
        val replaceExecutor = SoundExecutor(app, playerFactory = { if (callIndex++ == 0) firstPlayer else secondPlayer })
        assertThat(
            replaceExecutor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = true)).success,
        ).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)
        assertThat(
            replaceExecutor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = false)).success,
        ).isTrue()
        assertThat(firstPlayer.stopped).isTrue()
        assertThat(firstPlayer.released).isTrue()
        assertThat(secondPlayer.playing).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)
        replaceExecutor.stopPreview()

        // 5. Explicit stopPreview
        val stopPlayer = FakeMediaPlayer()
        val stopExecutor = SoundExecutor(app, playerFactory = { stopPlayer })
        assertThat(
            stopExecutor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = true)).success,
        ).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers + 1)
        stopExecutor.stopPreview()
        assertThat(stopPlayer.stopped).isTrue()
        assertThat(stopPlayer.released).isTrue()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)

        // 6. Prepare failure leaves no receiver registered
        val failingExecutor = SoundExecutor(app, playerFactory = { FakeMediaPlayer(failOnPrepare = true) })
        assertThat(
            failingExecutor.execute(ActionType.PLAY_SOUND, ActionParameters(soundStopOnUnlock = true)).success,
        ).isFalse()
        assertThat(unlockReceiverCount()).isEqualTo(baselineReceivers)
    }

    @Test fun automationSerialization_defaultsSoundStopOnUnlockToFalse_andRoundTripsTrue() {
        val legacyJson = """{"id":"r1","name":"Find phone","actions":["PLAY_SOUND"],"soundPreset":"ALARM","soundDurationMs":30000,"createdAt":1}"""
        val decodedLegacy = testJson.decodeFromString(Automation.serializer(), legacyJson)
        assertThat(decodedLegacy.soundStopOnUnlock).isFalse()
        assertThat(ActionParametersFactory.create(decodedLegacy).soundStopOnUnlock).isFalse()

        val withStopOnUnlock = decodedLegacy.copy(soundStopOnUnlock = true)
        val encoded = testJson.encodeToString(Automation.serializer(), withStopOnUnlock)
        val decodedRoundTrip = testJson.decodeFromString(Automation.serializer(), encoded)
        assertThat(decodedRoundTrip.soundStopOnUnlock).isTrue()
        assertThat(ActionParametersFactory.create(decodedRoundTrip).soundStopOnUnlock).isTrue()

        val createRuleCmd = """{"version":1,"action":"CREATE_RULE","params":{"rule":{"name":"Find phone","triggerEvent":"SMS_RECEIVED","actions":["PLAY_SOUND"],"soundPreset":"ALARM","soundDurationMs":60000,"soundStopOnUnlock":true}}}"""
        val parsed = JsonCommandParser.parse(createRuleCmd) as JsonCommandParser.Result.CreateRule
        assertThat(parsed.rule.soundStopOnUnlock).isTrue()
    }

    companion object {
        private val testJson = Json { ignoreUnknownKeys = true }
    }
}
