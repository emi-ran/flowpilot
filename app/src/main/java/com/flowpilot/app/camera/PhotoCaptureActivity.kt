package com.flowpilot.app.camera

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.Gravity
import android.view.OrientationEventListener
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.flowpilot.app.R
import com.flowpilot.app.actions.ActionDiagnosticReason
import com.flowpilot.app.data.model.PhotoCamera
import com.flowpilot.app.ui.util.selectedLocaleContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A short, visible camera screen: shows the preview, takes one photo, saves it to
 * Pictures/FlowPilot and closes. Every failure path ends the request, which closes the screen.
 */
class PhotoCaptureActivity : Activity() {
    private var request: PhotoCaptureRequests.Request? = null
    private val thread = HandlerThread("flowpilot-photo").apply { start() }
    private val handler = Handler(thread.looper)
    private lateinit var texture: TextureView
    private var orientation: OrientationEventListener? = null
    @Volatile private var deviceDegrees = 0
    @Volatile private var saving = false
    @Volatile private var closed = false

    // Camera objects are touched only on [handler].
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var opened = false
    private var captureRequested = false
    private var sensorOrientation = 90
    private var front = false

    private var previewWidth = 1440
    private var previewHeight = 1080

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = intent.getLongExtra(EXTRA_PHOTO_REQUEST, -1L)
        val current = PhotoCaptureRequests.current?.takeIf { it.id == wanted && !it.result.isCompleted }
        if (current == null) {
            finish()
            return
        }
        request = current
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        texture = TextureView(this)
        // A view flip mirrors left and right on screen in every rotation without resizing the preview.
        if (flipsPreview(current.camera, current.mirror)) texture.scaleX = -1f
        val label = TextView(this).apply {
            text = selectedLocaleContext().getString(R.string.photo_capture_label)
            setTextColor(Color.WHITE)
            textSize = 16f
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding * 2, padding, padding)
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(texture, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
            addView(label, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitPreview() }
        }
        setContentView(root)
        orientation = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                // Flat on a table is reported as unknown; keep the last known way it was held.
                if (degrees != ORIENTATION_UNKNOWN) deviceDegrees = degrees
            }
        }
        current.result.invokeOnCompletion { runOnUiThread { finish() } }
        handler.postDelayed({ fail() }, TIMEOUT_MS)
    }

    override fun onResume() {
        super.onResume()
        val current = request ?: return
        current.shown.complete(Unit)
        orientation?.enable()
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = open(surface)
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = transformPreview()
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        texture.surfaceTexture?.let(::open)
    }

    override fun onPause() {
        orientation?.disable()
        // Never capture unseen: leaving the screen before the shot cancels it.
        if (!saving) fail()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (request != null) texture.post { fitPreview() }
    }

    override fun onDestroy() {
        if (!saving) fail()
        handler.post {
            closed = true
            closeCamera()
            thread.quitSafely()
        }
        super.onDestroy()
    }

    private fun fail(reason: ActionDiagnosticReason = ActionDiagnosticReason.PHOTO_NOT_SAVED) {
        request?.result?.complete(reason)
    }

    private fun open(surface: SurfaceTexture) {
        handler.post { guarded { openCamera(surface) } }
    }

    private fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Not enough memory for the photo")
            fail()
        } catch (t: Exception) {
            Log.e(TAG, "Camera failed: ${t.javaClass.simpleName}")
            fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        }
    }

    @SuppressLint("MissingPermission") // Checked by ActivityOwnCamera; a revoke throws into guarded().
    private fun openCamera(surface: SurfaceTexture) {
        val current = request ?: return
        if (opened || closed || current.result.isCompleted) return
        opened = true
        val manager = getSystemService(CameraManager::class.java)
        front = current.camera == PhotoCamera.FRONT
        val facing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
        } ?: return fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        val info = manager.getCameraCharacteristics(id)
        sensorOrientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
        val previews = map.getOutputSizes(SurfaceTexture::class.java)
        val preview = previews[bestFourByThree(previews.map { it.width to it.height }, MAX_PREVIEW_WIDTH)]
        val photos = map.getOutputSizes(ImageFormat.JPEG)
        val photo = photos[bestFourByThree(photos.map { it.width to it.height })]
        previewWidth = preview.width
        previewHeight = preview.height
        surface.setDefaultBufferSize(preview.width, preview.height)
        runOnUiThread { fitPreview() }
        reader = ImageReader.newInstance(photo.width, photo.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ source -> save(source) }, handler)
        }
        manager.openCamera(
            id,
            object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    if (closed || current.result.isCompleted) {
                        device.close()
                        return
                    }
                    camera = device
                    guarded { startPreview(device, surface, info) }
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    if (!saving) fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
                }

                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    if (!saving) fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
                }
            },
            handler,
        )
    }

    @Suppress("DEPRECATION") // The SessionConfiguration replacement needs API 28; minSdk is 26.
    private fun startPreview(device: CameraDevice, texture: SurfaceTexture, info: CameraCharacteristics) {
        val surface = Surface(texture).also { previewSurface = it }
        val output = reader?.surface ?: return
        device.createCaptureSession(
            listOf(surface, output),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    if (closed) return
                    session = configured
                    guarded {
                        val preview = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface)
                            autoSettings(info)
                        }.build()
                        val started = SystemClock.elapsedRealtime()
                        configured.setRepeatingRequest(
                            preview,
                            object : CameraCaptureSession.CaptureCallback() {
                                override fun onCaptureCompleted(
                                    s: CameraCaptureSession,
                                    r: CaptureRequest,
                                    result: TotalCaptureResult,
                                ) {
                                    val elapsed = SystemClock.elapsedRealtime() - started
                                    if (elapsed >= MAX_EXPOSURE_WAIT_MS || elapsed >= MIN_WAIT_MS && settled(result, info)) {
                                        capture(device, info)
                                    }
                                }
                            },
                            handler,
                        )
                    }
                }

                override fun onConfigureFailed(failed: CameraCaptureSession) =
                    fail(ActionDiagnosticReason.CAMERA_UNAVAILABLE)
            },
            handler,
        )
    }

    private fun hasAutoFocus(info: CameraCharacteristics): Boolean =
        info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            ?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true

    private fun CaptureRequest.Builder.autoSettings(info: CameraCharacteristics) {
        set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        if (hasAutoFocus(info)) {
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
    }

    private fun settled(result: TotalCaptureResult, info: CameraCharacteristics): Boolean {
        val exposure = result.get(CaptureResult.CONTROL_AE_STATE)
        val focus = result.get(CaptureResult.CONTROL_AF_STATE)
        val exposed = exposure != CaptureResult.CONTROL_AE_STATE_SEARCHING &&
            exposure != CaptureResult.CONTROL_AE_STATE_INACTIVE
        val focused = !hasAutoFocus(info) || focus == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
            focus == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED
        return exposed && focused
    }

    private fun capture(device: CameraDevice, info: CameraCharacteristics) {
        if (captureRequested || closed || request?.result?.isCompleted != false) return
        captureRequested = true
        guarded {
            val output = reader?.surface ?: return@guarded
            val still = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(output)
                autoSettings(info)
                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation(sensorOrientation, deviceDegrees, front))
            }.build()
            session?.capture(still, null, handler)
        }
    }

    private fun save(source: ImageReader) = guarded {
        val bytes = source.acquireNextImage()?.use { image ->
            val buffer = image.planes[0].buffer
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        } ?: return@guarded fail()
        val current = request ?: return@guarded
        if (current.result.isCompleted) return@guarded
        saving = true
        val photo = if (mirrorsPhoto(current.camera, current.mirror)) mirrorJpeg(bytes) ?: return@guarded fail() else bytes
        // Rewriting a large photo takes a moment; the request may have given up meanwhile.
        if (current.result.isCompleted) return@guarded
        val saved = writeToGallery(photo)
        current.result.complete(if (saved) null else ActionDiagnosticReason.PHOTO_NOT_SAVED)
    }

    private fun writeToGallery(bytes: ByteArray): Boolean {
        val name = "FlowPilot_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".jpg"
        val scoped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (scoped) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    @Suppress("DEPRECATION")
                    val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
                    check(folder.isDirectory || folder.mkdirs())
                    @Suppress("DEPRECATION")
                    put(MediaStore.Images.Media.DATA, File(folder, name).absolutePath)
                }
            }
            val created = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            uri = created
            checkNotNull(contentResolver.openOutputStream(created)).use { it.write(bytes) }
            if (scoped) {
                contentResolver.update(created, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
            true
        } catch (t: Exception) {
            Log.e(TAG, "Photo could not be saved: ${t.javaClass.simpleName}")
            uri?.let { runCatching { contentResolver.delete(it, null, null) } }
            false
        }
    }

    private fun closeCamera() {
        runCatching { session?.close() }
        runCatching { camera?.close() }
        runCatching { reader?.close() }
        runCatching { previewSurface?.release() }
        session = null
        camera = null
        reader = null
        previewSurface = null
    }

    private fun displayRotation(): Int {
        @Suppress("DEPRECATION")
        return windowManager.defaultDisplay.rotation
    }

    /** Sizes the preview to the camera's own aspect ratio so it is never stretched. */
    private fun fitPreview() {
        val parent = texture.parent as? View ?: return
        if (parent.width == 0 || parent.height == 0) return
        val rotation = displayRotation()
        val turned = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        // The buffer is in sensor coordinates; TextureView already turns it upright for the natural position.
        val sideways = (sensorOrientation % 180 != 0) != turned
        val contentWidth = if (sideways) previewHeight else previewWidth
        val contentHeight = if (sideways) previewWidth else previewHeight
        val scale = minOf(parent.width.toFloat() / contentWidth, parent.height.toFloat() / contentHeight)
        val width = (contentWidth * scale).toInt()
        val height = (contentHeight * scale).toInt()
        val params = texture.layoutParams
        if (params.width != width || params.height != height) {
            params.width = width
            params.height = height
            texture.post { texture.layoutParams = params }
        }
        transformPreview()
    }

    private fun transformPreview() {
        val width = texture.width.toFloat()
        val height = texture.height.toFloat()
        if (width == 0f || height == 0f) return
        val matrix = Matrix()
        val centerX = width / 2
        val centerY = height / 2
        when (val rotation = displayRotation()) {
            Surface.ROTATION_90, Surface.ROTATION_270 -> {
                val view = RectF(0f, 0f, width, height)
                val buffer = RectF(0f, 0f, previewHeight.toFloat(), previewWidth.toFloat())
                buffer.offset(centerX - buffer.centerX(), centerY - buffer.centerY())
                matrix.setRectToRect(view, buffer, Matrix.ScaleToFit.FILL)
                val scale = maxOf(height / previewHeight, width / previewWidth)
                matrix.postScale(scale, scale, centerX, centerY)
                matrix.postRotate(90f * (rotation - 2), centerX, centerY)
            }
            Surface.ROTATION_180 -> matrix.postRotate(180f, centerX, centerY)
        }
        texture.setTransform(matrix)
    }

    private companion object {
        const val TAG = "FlowPilotPhoto"
        const val FOLDER = "FlowPilot"
        const val TIMEOUT_MS = 7_000L
        const val MIN_WAIT_MS = 300L
        const val MAX_EXPOSURE_WAIT_MS = 1_200L
        const val MAX_PREVIEW_WIDTH = 1_920
    }
}
