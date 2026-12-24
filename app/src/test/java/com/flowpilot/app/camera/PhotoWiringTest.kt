package com.flowpilot.app.camera

import android.Manifest
import android.content.pm.PackageManager
import android.media.ExifInterface
import com.flowpilot.app.actions.ActionDiagnosticReason
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.PhotoCamera
import com.flowpilot.app.data.model.PhotoMethod
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.permission.CapabilityManager
import com.flowpilot.app.permission.CapabilityStatus
import com.flowpilot.app.permission.PermissionKind
import com.flowpilot.app.permission.requiredPermissions
import com.google.common.truth.Truth.assertThat
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PhotoWiringTest {
    private val app = RuntimeEnvironment.getApplication()

    private fun rule(method: PhotoMethod = PhotoMethod.AUTOMATIC) = Automation(
        id = "r", name = "Photo", triggerEvent = TriggerEvent.SCREEN_ON, action = ActionType.TAKE_PHOTO,
        createdAt = 0, photoMethod = method,
    )

    @Test fun rulesSavedWithoutPhotoFieldsGetTheDefaults() {
        val json = Json { encodeDefaults = true }
        val stored = json.encodeToJsonElement(Automation.serializer(), rule()).jsonObject
        val old = JsonObject(stored - "photoCamera" - "photoMethod" - "photoMirror")
        val decoded = json.decodeFromJsonElement(Automation.serializer(), old)
        assertThat(decoded.photoCamera).isEqualTo(PhotoCamera.BACK)
        assertThat(decoded.photoMethod).isEqualTo(PhotoMethod.AUTOMATIC)
        assertThat(decoded.photoMirror).isFalse()

        val mirrored = rule().copy(photoCamera = PhotoCamera.FRONT, photoMirror = true)
        assertThat(json.decodeFromString(Automation.serializer(), json.encodeToString(Automation.serializer(), mirrored)))
            .isEqualTo(mirrored)
    }

    @Test fun mirrorSwitchShowsOnlyForFlowPilotsFrontCamera() {
        PhotoMethod.entries.forEach { method ->
            assertThat(showsMirrorSwitch(PhotoCamera.BACK, method)).isFalse()
            assertThat(showsMirrorSwitch(PhotoCamera.FRONT, method)).isEqualTo(method != PhotoMethod.PHONE_CAMERA)
        }
    }

    @Test fun previewAndSavedPhotoAlwaysAgree() {
        // The system mirrors the front preview, so "preview not flipped" means it looks mirrored.
        listOf(false, true).forEach { mirror ->
            assertThat(!flipsPreview(PhotoCamera.FRONT, mirror)).isEqualTo(mirror)
            assertThat(mirrorsPhoto(PhotoCamera.FRONT, mirror)).isEqualTo(mirror)
            assertThat(flipsPreview(PhotoCamera.BACK, mirror)).isFalse()
            assertThat(mirrorsPhoto(PhotoCamera.BACK, mirror)).isFalse()
        }
    }

    @Test fun mirroredPhotoIsFlippedAfterTurningUpright() {
        val exif = mapOf(
            0 to ExifInterface.ORIENTATION_NORMAL, 90 to ExifInterface.ORIENTATION_ROTATE_90,
            180 to ExifInterface.ORIENTATION_ROTATE_180, 270 to ExifInterface.ORIENTATION_ROTATE_270,
        )
        for (front in listOf(false, true)) {
            for (held in listOf(0, 90, 180, 270)) {
                val turn = jpegOrientation(if (front) 270 else 90, held, front)
                assertThat(mirroredPixels(exif.getValue(turn))).isEqualTo(PixelTransform(turn, flip = true))
            }
        }
        assertThat(mirroredPixels(ExifInterface.ORIENTATION_UNDEFINED)).isEqualTo(PixelTransform(0, flip = true))
    }

    @Test fun pixelsEndUpWhereTheMirroredUprightPictureHasThem() {
        // Where the stored pixel one step right and two steps down lands.
        fun lands(orientation: Int): Pair<Int, Int> {
            val point = floatArrayOf(1f, 2f)
            mirroredPixels(orientation).matrix().mapVectors(point)
            return point[0].roundToInt() to point[1].roundToInt()
        }
        assertThat(lands(ExifInterface.ORIENTATION_NORMAL)).isEqualTo(-1 to 2)
        assertThat(lands(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)).isEqualTo(1 to 2)
        assertThat(lands(ExifInterface.ORIENTATION_ROTATE_180)).isEqualTo(1 to -2)
        assertThat(lands(ExifInterface.ORIENTATION_FLIP_VERTICAL)).isEqualTo(-1 to -2)
        assertThat(lands(ExifInterface.ORIENTATION_TRANSPOSE)).isEqualTo(-2 to 1)
        assertThat(lands(ExifInterface.ORIENTATION_ROTATE_90)).isEqualTo(2 to 1)
        assertThat(lands(ExifInterface.ORIENTATION_TRANSVERSE)).isEqualTo(2 to -1)
        assertThat(lands(ExifInterface.ORIENTATION_ROTATE_270)).isEqualTo(-2 to -1)
    }

    @Test fun eachMethodAsksOnlyForItsOwnAccess() {
        val own = setOf(PermissionKind.CAMERA, PermissionKind.OVERLAY)
        assertThat(requiredPermissions(rule(PhotoMethod.PHONE_CAMERA))).containsExactly(PermissionKind.SHIZUKU)
        assertThat(requiredPermissions(rule(PhotoMethod.FLOWPILOT))).containsExactlyElementsIn(own)
        assertThat(requiredPermissions(rule())).containsExactlyElementsIn(own + PermissionKind.SHIZUKU)
    }

    @Test fun statusFollowsTheDeviceAndGrantedAccess() {
        val capabilities = CapabilityManager(app)
        fun status() = capabilities.statusFor(ActionType.TAKE_PHOTO, PhotoMethod.FLOWPILOT)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, false)
        assertThat(status()).isEqualTo(CapabilityStatus.UNSUPPORTED)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        assertThat(status()).isEqualTo(CapabilityStatus.PERMISSION_REQUIRED)
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        ShadowSettings.setCanDrawOverlays(true)
        assertThat(status()).isEqualTo(CapabilityStatus.AVAILABLE)
    }

    @Test fun ownCameraRefusesWithoutPermissionsAndOpensNothing() = runBlocking {
        val camera = ActivityOwnCamera(app)
        assertThat(camera.take(PhotoCamera.BACK, false)).isEqualTo(ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED)
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        ShadowSettings.setCanDrawOverlays(false)
        assertThat(camera.take(PhotoCamera.BACK, false)).isEqualTo(ActionDiagnosticReason.OVERLAY_PERMISSION_REQUIRED)
        assertThat(shadowOf(app).nextStartedActivity).isNull()
    }

    @Test fun photoFollowsHowThePhoneIsHeld() {
        assertThat(jpegOrientation(90, 0, front = false)).isEqualTo(90)
        assertThat(jpegOrientation(90, 91, front = false)).isEqualTo(180)
        assertThat(jpegOrientation(90, 269, front = false)).isEqualTo(0)
        assertThat(jpegOrientation(270, 0, front = true)).isEqualTo(270)
        assertThat(jpegOrientation(270, 90, front = true)).isEqualTo(180)
        assertThat(jpegOrientation(90, 359, front = false)).isEqualTo(90)
    }

    @Test fun previewAndPhotoPreferFourByThree() {
        val sizes = listOf(4000 to 2250, 4000 to 3000, 1920 to 1080, 1440 to 1080)
        assertThat(bestFourByThree(sizes)).isEqualTo(1)
        assertThat(bestFourByThree(sizes, maxWidth = 1920)).isEqualTo(3)
        assertThat(bestFourByThree(listOf(1280 to 720))).isEqualTo(0)
    }
}
