package com.flowpilot.app.actions

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.MediaStore
import com.flowpilot.app.camera.ActivityOwnCamera
import com.flowpilot.app.camera.hasCameraHardware
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.PhotoCamera
import com.flowpilot.app.data.model.PhotoMethod
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** FlowPilot's own camera screen. Returns null only after the photo file is saved. */
fun interface OwnCamera {
    suspend fun take(camera: PhotoCamera, mirror: Boolean): ActionDiagnosticReason?
}

/** Device facts the photo action needs; an interface so method choice is testable. */
interface PhotoDevice {
    fun hasCamera(camera: PhotoCamera): Boolean
    /** True when the screen is off or locked: neither method can show a camera then. */
    fun isLocked(): Boolean
    /** Package of the phone's camera app, or null when none handles the camera intent. */
    fun cameraPackage(): String?
}

/** Shell commands of the phone-camera method. None carries user text; all are allowlisted. */
@android.annotation.SuppressLint("SdCardPath") // Shell commands, run outside the app.
object PhotoCommands {
    const val FOREGROUND = "dumpsys activity activities"
    const val RECENT_PHOTOS = "find /sdcard/DCIM -type f -mmin -3"
    const val SHUTTER = "input keyevent 27"
    const val HOME = "input keyevent 3"

    private const val START = "am start -a android.media.action.STILL_IMAGE_CAMERA -p "
    private const val LENS_BACK = " --ei android.intent.extras.CAMERA_FACING 0" +
        " --ez android.intent.extra.USE_FRONT_CAMERA false"
    private const val LENS_FRONT = " --ei android.intent.extras.CAMERA_FACING 1" +
        " --ez android.intent.extra.USE_FRONT_CAMERA true --ez com.google.assistant.extra.USE_FRONT_CAMERA true"
    private val PACKAGE = Regex("""[a-zA-Z0-9_]+(\.[a-zA-Z0-9_]+)+""")

    fun start(packageName: String, camera: PhotoCamera): String =
        START + packageName + if (camera == PhotoCamera.FRONT) LENS_FRONT else LENS_BACK

    fun isStartCommand(command: String): Boolean {
        if (!command.startsWith(START)) return false
        val rest = command.removePrefix(START)
        return listOf(LENS_BACK, LENS_FRONT).any { rest.endsWith(it) && rest.removeSuffix(it).matches(PACKAGE) }
    }

    private val TOP = Regex("""topResumedActivity=ActivityRecord\{\S+ u\d+ ([\w.]+)/""")
    private val RESUMED = Regex("""ResumedActivity: ActivityRecord\{\S+ u\d+ ([\w.]+)/""")

    fun foregroundPackage(dump: String): String? =
        (TOP.find(dump) ?: RESUMED.find(dump))?.groupValues?.get(1)

    private val PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "heic", "heif", "dng")

    /** Finished photo files only: hidden/pending files and screenshots are not photos. */
    fun photoPaths(output: String): Set<String> = output.lineSequence().map { it.trim() }.filter { path ->
        path.startsWith("/sdcard/DCIM/") && "/." !in path && "/Screenshots/" !in path &&
            path.substringAfterLast('.').lowercase() in PHOTO_EXTENSIONS
    }.toSet()
}

/**
 * Takes one photo, either with the phone's camera app (driven through Shizuku) or with FlowPilot's
 * own visible camera screen. Success is reported only when a new photo file exists.
 */
class PhotoExecutor(
    context: Context,
    private val shizukuShell: ShizukuShellCompatible = ShizukuShell.instance,
    private val ownCamera: OwnCamera = ActivityOwnCamera(context),
    private val device: PhotoDevice = AndroidPhotoDevice(context),
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.TAKE_PHOTO)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult =
        runBlocking { executeAsync(action, parameters) }

    override suspend fun executeAsync(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.TAKE_PHOTO) return ActionResult(false, "Unsupported action for PhotoExecutor", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        // One camera at a time: a second rule waits for the first photo to finish.
        return lock.withLock {
            withContext(dispatcher) { take(parameters.photoCamera, parameters.photoMethod, parameters.photoMirror) }
        }
    }

    private suspend fun take(camera: PhotoCamera, method: PhotoMethod, mirror: Boolean): ActionResult {
        if (!device.hasCamera(camera)) return failure(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        if (device.isLocked()) return failure(ActionDiagnosticReason.SCREEN_LOCKED)

        var phoneFailure: ActionDiagnosticReason? = null
        if (method != PhotoMethod.FLOWPILOT) {
            val missing = when {
                !shizukuShell.isShizukuRunning() -> ActionDiagnosticReason.SHIZUKU_NOT_RUNNING
                !shizukuShell.hasPermission() -> ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED
                else -> null
            }
            if (missing != null) {
                if (method == PhotoMethod.PHONE_CAMERA) return failure(missing)
            } else {
                val shot = takeWithPhoneCamera(camera) ?: return success()
                if (method == PhotoMethod.PHONE_CAMERA || shot.mayHaveTaken) return failure(shot.reason)
                phoneFailure = shot.reason
            }
        }

        val reason = ownCamera.take(camera, mirror) ?: return success()
        // In automatic mode a phone-camera failure is the more useful reason when the fallback was never set up.
        val notSetUp = reason == ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED ||
            reason == ActionDiagnosticReason.OVERLAY_PERMISSION_REQUIRED
        return failure(if (notSetUp) phoneFailure ?: reason else reason)
    }

    /** [mayHaveTaken]: the shutter was pressed but the result could not be read, so retrying could duplicate. */
    private class PhoneFailure(val reason: ActionDiagnosticReason, val mayHaveTaken: Boolean = false)

    /** Returns null when a new photo appeared. */
    private suspend fun takeWithPhoneCamera(camera: PhotoCamera): PhoneFailure? {
        val packageName = device.cameraPackage()
            ?: return PhoneFailure(ActionDiagnosticReason.HANDLER_UNAVAILABLE)
        val before = recentPhotos() ?: return PhoneFailure(ActionDiagnosticReason.STATE_UNAVAILABLE)
        val wasInFront = foreground() == packageName
        if (shizukuShell.run(PhotoCommands.start(packageName, camera)).first != 0) {
            return PhoneFailure(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED)
        }
        try {
            if (!waitForFront(packageName)) return PhoneFailure(ActionDiagnosticReason.PHOTO_NOT_SAVED)
            pause(SETTLE_MS)
            // The key is sent only to a camera that is in front right now.
            if (foreground() != packageName) return PhoneFailure(ActionDiagnosticReason.PHOTO_NOT_SAVED)
            if (shizukuShell.run(PhotoCommands.SHUTTER).first != 0) {
                return PhoneFailure(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED)
            }
            var readable = false
            repeat(PHOTO_POLLS) {
                pause(PHOTO_POLL_MS)
                val now = recentPhotos()
                if (now != null) {
                    readable = true
                    if ((now - before).isNotEmpty()) return null
                }
            }
            return PhoneFailure(ActionDiagnosticReason.PHOTO_NOT_SAVED, mayHaveTaken = !readable)
        } finally {
            if (!wasInFront && foreground() == packageName) shizukuShell.run(PhotoCommands.HOME)
        }
    }

    private suspend fun waitForFront(packageName: String): Boolean {
        repeat(FRONT_POLLS) {
            if (foreground() == packageName) return true
            pause(FRONT_POLL_MS)
        }
        return false
    }

    private fun foreground(): String? {
        val (exitCode, output) = shizukuShell.run(PhotoCommands.FOREGROUND)
        return if (exitCode == 0) PhotoCommands.foregroundPackage(output) else null
    }

    private fun recentPhotos(): Set<String>? {
        val (exitCode, output) = shizukuShell.run(PhotoCommands.RECENT_PHOTOS)
        return if (exitCode == 0) PhotoCommands.photoPaths(output) else null
    }

    private fun success() = ActionResult(true, "Photo saved")

    private fun failure(reason: ActionDiagnosticReason): ActionResult {
        val message = when (reason) {
            ActionDiagnosticReason.SHIZUKU_NOT_RUNNING -> "Taking a photo with the phone's camera requires Shizuku (service not running)"
            ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED -> "Taking a photo with the phone's camera requires Shizuku permission"
            ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED -> "Camera permission is required"
            ActionDiagnosticReason.OVERLAY_PERMISSION_REQUIRED -> "Display over other apps is required to open the camera"
            ActionDiagnosticReason.CAMERA_UNAVAILABLE -> "The camera is missing, in use or could not be opened"
            ActionDiagnosticReason.SCREEN_LOCKED -> "Unlock the phone to take a photo"
            ActionDiagnosticReason.HANDLER_UNAVAILABLE -> "No camera app found"
            else -> "No new photo was saved"
        }
        return ActionResult(false, message, diagnostic = ActionDiagnostic(reason))
    }

    private companion object {
        val lock = Mutex()
        const val FRONT_POLL_MS = 250L
        const val FRONT_POLLS = 20
        const val SETTLE_MS = 1_500L
        const val PHOTO_POLL_MS = 500L
        /** 10 s, twice the slowest save measured, so a fallback does not follow a photo that is still coming. */
        const val PHOTO_POLLS = 20
    }
}

private class AndroidPhotoDevice(private val context: Context) : PhotoDevice {
    override fun hasCamera(camera: PhotoCamera): Boolean = context.hasCameraHardware(camera)

    override fun isLocked(): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive == false ||
            context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    override fun cameraPackage(): String? {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        val packages = context.packageManager
        val handlers = packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { it.activityInfo }
        val system = handlers.filter { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
        val preferred = packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return (system.firstOrNull { it.packageName == preferred } ?: system.firstOrNull() ?: handlers.firstOrNull())
            ?.packageName
    }
}
