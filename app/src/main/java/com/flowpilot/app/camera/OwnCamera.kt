package com.flowpilot.app.camera

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.flowpilot.app.actions.ActionDiagnosticReason
import com.flowpilot.app.actions.OwnCamera
import com.flowpilot.app.data.model.PhotoCamera
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

fun Context.hasCameraHardware(camera: PhotoCamera? = null): Boolean = packageManager.hasSystemFeature(
    when (camera) {
        PhotoCamera.BACK -> PackageManager.FEATURE_CAMERA
        PhotoCamera.FRONT -> PackageManager.FEATURE_CAMERA_FRONT
        null -> PackageManager.FEATURE_CAMERA_ANY
    },
)

/** Runtime permissions FlowPilot's camera needs on this Android version. */
fun cameraRuntimePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
        arrayOf(Manifest.permission.CAMERA)
    }

fun Context.hasCameraRuntimePermissions(): Boolean =
    cameraRuntimePermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** The single capture in flight, shared between the executor and [PhotoCaptureActivity]. */
internal object PhotoCaptureRequests {
    class Request(val camera: PhotoCamera, val mirror: Boolean) {
        val id = ids.incrementAndGet()
        /** Completed once the camera screen is visible; a blocked launch never completes it. */
        val shown = CompletableDeferred<Unit>()
        /** Null means the photo file is saved. Once completed the screen closes and nothing more is saved. */
        val result = CompletableDeferred<ActionDiagnosticReason?>()
    }

    private val ids = AtomicLong()
    @Volatile var current: Request? = null
}

internal const val EXTRA_PHOTO_REQUEST = "com.flowpilot.app.extra.PHOTO_REQUEST"

/** Opens the visible camera screen and waits for it to save a photo. */
internal class ActivityOwnCamera(context: Context) : OwnCamera {
    private val context = context.applicationContext

    override suspend fun take(camera: PhotoCamera, mirror: Boolean): ActionDiagnosticReason? {
        if (!context.hasCameraRuntimePermissions()) return ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED
        // Without this Android drops a background launch silently.
        if (!Settings.canDrawOverlays(context)) return ActionDiagnosticReason.OVERLAY_PERMISSION_REQUIRED

        val request = PhotoCaptureRequests.Request(camera, mirror)
        PhotoCaptureRequests.current = request
        try {
            context.startActivity(
                Intent(context, PhotoCaptureActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_PHOTO_REQUEST, request.id),
            )
            if (withTimeoutOrNull(SHOW_TIMEOUT_MS) { request.shown.await() } == null) {
                return ActionDiagnosticReason.PHOTO_NOT_SAVED
            }
            withTimeoutOrNull(CAPTURE_TIMEOUT_MS) { request.result.await() }
            // The activity may finish the request right at the deadline, so read the final value.
            request.result.complete(ActionDiagnosticReason.PHOTO_NOT_SAVED)
            return request.result.await()
        } finally {
            request.result.complete(ActionDiagnosticReason.PHOTO_NOT_SAVED)
            if (PhotoCaptureRequests.current === request) PhotoCaptureRequests.current = null
        }
    }

    private companion object {
        const val SHOW_TIMEOUT_MS = 3_000L
        const val CAPTURE_TIMEOUT_MS = 10_000L
    }
}
