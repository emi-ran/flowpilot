package com.flowpilot.app.actions

import android.media.session.PlaybackState
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.diagnostics.ReasonCode
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaControlExecutorTest {
    private class Session(
        override val packageName: String = "player",
        override var state: Int? = PlaybackState.STATE_PAUSED,
        override var actions: Long = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS,
    ) : MediaControlSession {
        var command: String? = null
        var failure: Exception? = null
        private fun send(value: String) { failure?.let { throw it }; command = value }
        override fun play() = send("play")
        override fun pause() = send("pause")
        override fun next() = send("next")
        override fun previous() = send("previous")
    }

    @Test fun dispatchesAllFiveActions() {
        val cases = listOf(
            Triple(ActionType.MEDIA_PLAY, PlaybackState.STATE_PAUSED, "play"),
            Triple(ActionType.MEDIA_PAUSE, PlaybackState.STATE_PLAYING, "pause"),
            Triple(ActionType.MEDIA_TOGGLE, PlaybackState.STATE_PAUSED, "play"),
            Triple(ActionType.MEDIA_TOGGLE, PlaybackState.STATE_PLAYING, "pause"),
            Triple(ActionType.MEDIA_NEXT, PlaybackState.STATE_PLAYING, "next"),
            Triple(ActionType.MEDIA_PREVIOUS, PlaybackState.STATE_PLAYING, "previous"),
        )
        for ((action, state, expected) in cases) {
            val session = Session(state = state)
            val result = MediaControlExecutor({ true }, { listOf(session) }).execute(action)
            assertThat(result.success).isTrue()
            assertThat(result.message).contains("not verified")
            assertThat(result.detail).contains("sessions=1, package=player, state=")
            assertThat(session.command).isEqualTo(expected)
        }
    }

    @Test fun selectsPriorityOrExactRequestedPackageWithoutFallback() {
        val first = Session("first")
        val second = Session("second")
        val executor = MediaControlExecutor({ true }, { listOf(first, second) })
        assertThat(executor.execute(ActionType.MEDIA_PLAY).success).isTrue()
        assertThat(first.command).isEqualTo("play")
        first.command = null
        assertThat(executor.execute(ActionType.MEDIA_PLAY, ActionParameters(mediaTargetPackage = " second ")).success).isTrue()
        assertThat(second.command).isEqualTo("play")
        second.command = null
        val missing = executor.execute(ActionType.MEDIA_PLAY, ActionParameters(mediaTargetPackage = "missing"))
        assertThat(missing.success).isFalse()
        assertThat(missing.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.MEDIA_SESSION_UNAVAILABLE)
        assertThat(first.command).isNull()
        assertThat(second.command).isNull()
    }

    @Test fun refusesMissingPermissionServiceAndSession() {
        var queried = false
        val denied = MediaControlExecutor({ false }, { queried = true; emptyList() }).execute(ActionType.MEDIA_PLAY)
        assertThat(denied.success).isFalse()
        assertThat(denied.resultCode).isEqualTo(ActionResultCode.PERMISSION_REQUIRED)
        assertThat(denied.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.NOTIFICATION_PERMISSION_REQUIRED)
        assertThat(queried).isFalse()
        assertThat(MediaControlExecutor({ true }, { null }).execute(ActionType.MEDIA_PLAY).diagnostic?.reason).isEqualTo(ActionDiagnosticReason.STATE_UNAVAILABLE)
        assertThat(MediaControlExecutor({ true }, { emptyList() }).execute(ActionType.MEDIA_PLAY).diagnostic?.reason).isEqualTo(ActionDiagnosticReason.MEDIA_SESSION_UNAVAILABLE)
    }

    @Test fun rejectsUnsupportedCommandsAndUnknownToggleState() {
        val session = Session(actions = 0)
        val executor = MediaControlExecutor({ true }, { listOf(session) })
        val unsupported = executor.execute(ActionType.MEDIA_PLAY)
        assertThat(unsupported.message).contains("does not support")
        assertThat(unsupported.reasonCode).isEqualTo(ReasonCode.UNSUPPORTED_ACTION)
        assertThat(unsupported.detail).contains("sessions=1, package=player, state=PAUSED, missing=MEDIA_PLAY")
        session.state = null
        assertThat(executor.execute(ActionType.MEDIA_TOGGLE).message).contains("state")
        assertThat(executor.execute(ActionType.MEDIA_TOGGLE).diagnostic?.reason).isEqualTo(ActionDiagnosticReason.STATE_UNAVAILABLE)
        val invalid = executor.execute(ActionType.SET_MEDIA_VOLUME)
        assertThat(invalid.success).isFalse()
        assertThat(invalid.reasonCode).isEqualTo(ReasonCode.UNSUPPORTED_ACTION)
        assertThat(session.command).isNull()
    }

    @Test fun alreadyDesiredStateIsReportedAsSuccessWithNote() {
        val session = Session(state = PlaybackState.STATE_PLAYING)
        val executor = MediaControlExecutor({ true }, { listOf(session) })
        val play = executor.execute(ActionType.MEDIA_PLAY)
        assertThat(play.success).isTrue()
        assertThat(play.resultCode).isEqualTo(ActionResultCode.ALREADY_IN_STATE)
        assertThat(play.reasonCode).isEqualTo(ReasonCode.ALREADY_IN_STATE)
        assertThat(play.detail).isEqualTo("sessions=1, package=player, state=PLAYING")
        session.state = PlaybackState.STATE_STOPPED
        val pause = executor.execute(ActionType.MEDIA_PAUSE)
        assertThat(pause.success).isTrue()
        assertThat(pause.resultCode).isEqualTo(ActionResultCode.ALREADY_IN_STATE)
        assertThat(pause.reasonCode).isEqualTo(ReasonCode.ALREADY_IN_STATE)
        assertThat(pause.detail).isEqualTo("sessions=1, package=player, state=STOPPED")
        assertThat(session.command).isNull()
    }

    @Test fun reportsPermissionRevocationAndCommandFailureWithoutLeakingException() {
        val denied = MediaControlExecutor({ true }, { throw SecurityException("private") }).execute(ActionType.MEDIA_PLAY)
        assertThat(denied.resultCode).isEqualTo(ActionResultCode.PERMISSION_REQUIRED)
        assertThat(denied.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.NOTIFICATION_PERMISSION_REQUIRED)
        assertThat(denied.message).doesNotContain("private")
        val session = Session().apply { failure = IllegalStateException("private") }
        val failed = MediaControlExecutor({ true }, { listOf(session) }).execute(ActionType.MEDIA_PLAY)
        assertThat(failed.success).isFalse()
        assertThat(failed.message).isEqualTo("Media command failed")
        assertThat(failed.reasonCode).isEqualTo(ReasonCode.SYSTEM_COMMAND_FAILED)
        assertThat(failed.detail).contains("sessions=1, package=player, state=PAUSED")
        assertThat(failed.detail).contains("exception=IllegalStateException")
        assertThat(failed.detail).doesNotContain("private")
    }
}
