package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.PhotoCamera
import com.flowpilot.app.data.model.PhotoMethod
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val CAMERA_APP = "com.android.camera"
private const val NEW_PHOTO = "/sdcard/DCIM/Camera/IMG_2.jpg"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PhotoExecutorTest {

    /** A phone whose camera app is in front once started and saves a photo [savesAfterPolls] polls after the key. */
    private class Phone(
        var running: Boolean = true,
        var granted: Boolean = true,
        private val comesToFront: Boolean = true,
        private val savesAfterPolls: Int? = 1,
        private val leavesFrontAfterStart: Boolean = false,
        private val frontBefore: String = "com.example.launcher",
        private val findFailsAfterKey: Boolean = false,
    ) : ShizukuShellCompatible {
        val commands = mutableListOf<String>()
        private var front = frontBefore
        private var pressed = false
        private var polls = 0
        private var frontReads = 0

        override fun isShizukuRunning() = running
        override fun hasPermission() = granted

        override fun run(command: String): Pair<Int, String> {
            commands += command
            return when {
                command.startsWith("am start ") -> {
                    if (comesToFront) front = CAMERA_APP
                    0 to ""
                }
                command == PhotoCommands.FOREGROUND -> {
                    // The second read after the start is the check made just before the key.
                    if (leavesFrontAfterStart && front == CAMERA_APP && ++frontReads > 1) front = "com.example.other"
                    0 to "    topResumedActivity=ActivityRecord{1a2b u0 $front/.Main t7}"
                }
                command == PhotoCommands.SHUTTER -> { pressed = true; 0 to "" }
                command == PhotoCommands.RECENT_PHOTOS -> {
                    val old = "/sdcard/DCIM/Camera/IMG_1.jpg"
                    if (pressed && findFailsAfterKey) return 1 to ""
                    if (pressed) polls++
                    val saved = savesAfterPolls != null && polls >= savesAfterPolls
                    0 to if (saved) "$old\n$NEW_PHOTO" else old
                }
                command == PhotoCommands.HOME -> { front = frontBefore; 0 to "" }
                else -> -1 to "unexpected"
            }
        }

        val pressedShutter get() = PhotoCommands.SHUTTER in commands
    }

    private class Own(private val reason: ActionDiagnosticReason? = null) : OwnCamera {
        val taken = mutableListOf<PhotoCamera>()
        val mirrored = mutableListOf<Boolean>()
        override suspend fun take(camera: PhotoCamera, mirror: Boolean): ActionDiagnosticReason? {
            taken += camera
            mirrored += mirror
            return reason
        }
    }

    private class Device(
        var front: Boolean = true,
        var any: Boolean = true,
        var locked: Boolean = false,
        var app: String? = CAMERA_APP,
    ) : PhotoDevice {
        override fun hasCamera(camera: PhotoCamera) = any && (camera == PhotoCamera.BACK || front)
        override fun isLocked() = locked
        override fun cameraPackage() = app
    }

    private var waitedMs = 0L

    private fun executor(shell: Phone, own: OwnCamera = Own(), device: Device = Device()) = PhotoExecutor(
        RuntimeEnvironment.getApplication(), shell, own, device,
        pause = { waitedMs += it }, dispatcher = Dispatchers.Unconfined,
    )

    private fun PhotoExecutor.take(method: PhotoMethod, camera: PhotoCamera = PhotoCamera.BACK) = runBlocking {
        executeAsync(ActionType.TAKE_PHOTO, ActionParameters(photoCamera = camera, photoMethod = method))
    }

    @Test fun mirrorReachesFlowPilotsCamera() = runBlocking<Unit> {
        val own = Own()
        val parameters = ActionParameters(photoCamera = PhotoCamera.FRONT, photoMethod = PhotoMethod.FLOWPILOT, photoMirror = true)
        executor(Phone(), own).executeAsync(ActionType.TAKE_PHOTO, parameters)
        executor(Phone(), own).take(PhotoMethod.FLOWPILOT, PhotoCamera.FRONT)
        assertThat(own.mirrored).containsExactly(true, false).inOrder()
    }

    @Test fun automaticUsesThePhonesCameraWhenShizukuIsReady() {
        val phone = Phone()
        val own = Own()
        assertThat(executor(phone, own).take(PhotoMethod.AUTOMATIC).success).isTrue()
        assertThat(phone.pressedShutter).isTrue()
        assertThat(own.taken).isEmpty()
        assertThat(phone.commands.last()).isEqualTo(PhotoCommands.HOME)
        assertThat(phone.commands.all(CommandUserService::isCommandAllowed)).isTrue()
    }

    @Test fun automaticUsesFlowPilotWithoutShizuku() {
        for (phone in listOf(Phone(running = false), Phone(granted = false))) {
            val own = Own()
            assertThat(executor(phone, own).take(PhotoMethod.AUTOMATIC, PhotoCamera.FRONT).success).isTrue()
            assertThat(phone.commands).isEmpty()
            assertThat(own.taken).containsExactly(PhotoCamera.FRONT)
        }
    }

    @Test fun phonesCameraNeverSwitchesMethod() {
        val own = Own()
        val off = executor(Phone(running = false), own).take(PhotoMethod.PHONE_CAMERA)
        assertThat(off.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING)
        val noPhoto = executor(Phone(savesAfterPolls = null), own).take(PhotoMethod.PHONE_CAMERA)
        assertThat(noPhoto.success).isFalse()
        assertThat(noPhoto.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.PHOTO_NOT_SAVED)
        assertThat(own.taken).isEmpty()
    }

    @Test fun flowPilotMethodRunsNoShellCommand() {
        val phone = Phone()
        val own = Own()
        assertThat(executor(phone, own).take(PhotoMethod.FLOWPILOT).success).isTrue()
        assertThat(phone.commands).isEmpty()
        assertThat(own.taken).hasSize(1)
    }

    @Test fun noKeyUnlessTheCameraIsInFront() {
        for (phone in listOf(Phone(comesToFront = false), Phone(leavesFrontAfterStart = true))) {
            val result = executor(phone).take(PhotoMethod.PHONE_CAMERA)
            assertThat(result.success).isFalse()
            assertThat(phone.pressedShutter).isFalse()
            // Home is not pressed over someone else's screen.
            assertThat(phone.commands).doesNotContain(PhotoCommands.HOME)
        }
    }

    @Test fun cameraAlreadyOpenIsLeftOpen() {
        val phone = Phone(frontBefore = CAMERA_APP)
        assertThat(executor(phone).take(PhotoMethod.PHONE_CAMERA).success).isTrue()
        assertThat(phone.commands).doesNotContain(PhotoCommands.HOME)
    }

    @Test fun latePhotoIsSuccessAndNotDuplicated() {
        val own = Own()
        // 7.5 s after the key, later than the slowest save measured on a phone.
        assertThat(executor(Phone(savesAfterPolls = 15), own).take(PhotoMethod.AUTOMATIC).success).isTrue()
        assertThat(own.taken).isEmpty()
    }

    @Test fun automaticFallsBackOnlyAfterTheFullWait() {
        val own = Own()
        assertThat(executor(Phone(savesAfterPolls = null), own).take(PhotoMethod.AUTOMATIC).success).isTrue()
        assertThat(own.taken).hasSize(1)
        assertThat(waitedMs).isAtLeast(10_000L)
    }

    @Test fun unreadablePhotoFolderAfterTheKeyDoesNotTakeASecondPhoto() {
        val own = Own()
        assertThat(executor(Phone(findFailsAfterKey = true), own).take(PhotoMethod.AUTOMATIC).success).isFalse()
        assertThat(own.taken).isEmpty()
    }

    @Test fun failedFallbackSetupReportsThePhoneCameraProblem() {
        val own = Own(ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED)
        val result = executor(Phone(savesAfterPolls = null), own).take(PhotoMethod.AUTOMATIC)
        assertThat(result.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.PHOTO_NOT_SAVED)
        val only = executor(Phone(), own).take(PhotoMethod.FLOWPILOT)
        assertThat(only.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED)
    }

    @Test fun missingCameraAndLockedScreenStopBeforeAnything() {
        val phone = Phone()
        val own = Own()
        val noFront = executor(phone, own, Device(front = false)).take(PhotoMethod.AUTOMATIC, PhotoCamera.FRONT)
        assertThat(noFront.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        val none = executor(phone, own, Device(any = false)).take(PhotoMethod.AUTOMATIC)
        assertThat(none.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        val locked = executor(phone, own, Device(locked = true)).take(PhotoMethod.AUTOMATIC)
        assertThat(locked.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.SCREEN_LOCKED)
        assertThat(phone.commands).isEmpty()
        assertThat(own.taken).isEmpty()
    }

    @Test fun twoPhotosNeverOverlap() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var started = 0
        val slow = OwnCamera { _, _ -> started++; gate.await(); null }
        val executor = executor(Phone(), slow)
        val parameters = ActionParameters(photoMethod = PhotoMethod.FLOWPILOT)
        val first = async(Dispatchers.Unconfined) { executor.executeAsync(ActionType.TAKE_PHOTO, parameters) }
        val second = async(Dispatchers.Unconfined) { executor.executeAsync(ActionType.TAKE_PHOTO, parameters) }
        yield()
        assertThat(started).isEqualTo(1)
        gate.complete(Unit)
        assertThat(first.await().success && second.await().success).isTrue()
        assertThat(started).isEqualTo(2)
    }

    @Test fun onlyTheFixedCameraCommandsAreAllowed() {
        val start = PhotoCommands.start(CAMERA_APP, PhotoCamera.FRONT)
        assertThat(start).contains("-p $CAMERA_APP --ei android.intent.extras.CAMERA_FACING 1")
        assertThat(CommandUserService.isCommandAllowed(start)).isTrue()
        assertThat(CommandUserService.isCommandAllowed(PhotoCommands.start("a.b; reboot", PhotoCamera.BACK))).isFalse()
        assertThat(CommandUserService.isCommandAllowed("$start --es x y")).isFalse()
        assertThat(CommandUserService.isCommandAllowed("input keyevent 24")).isFalse()
    }

    @Test fun parsesForegroundAndNewPhotos() {
        assertThat(PhotoCommands.foregroundPackage("  mResumedActivity: ActivityRecord{9 u0 a.b.c/.X t1}")).isEqualTo("a.b.c")
        assertThat(PhotoCommands.foregroundPackage("nothing")).isNull()
        val listed = "/sdcard/DCIM/Camera/a.jpg\n/sdcard/DCIM/Camera/.pending-1-b.jpg\n" +
            "/sdcard/DCIM/Screenshots/c.jpg\n/sdcard/DCIM/.thumbnails/d.jpg\n/sdcard/DCIM/Camera/e.mp4\nfind: error"
        assertThat(PhotoCommands.photoPaths(listed)).containsExactly("/sdcard/DCIM/Camera/a.jpg")
    }
}
