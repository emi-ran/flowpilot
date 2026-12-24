@file:SuppressLint("ExifInterface") // Only reads the orientation of bytes this app's own capture produced.

package com.flowpilot.app.camera

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** A clockwise turn, followed by a left to right flip when [flip] is set. */
internal data class PixelTransform(val degrees: Int, val flip: Boolean) {
    fun matrix() = Matrix().apply {
        postRotate(degrees.toFloat())
        if (flip) postScale(-1f, 1f)
    }
}

/**
 * What turns the stored pixels into a mirrored photo: upright as the EXIF orientation says (the camera
 * may leave the turning to it, depending on how the phone is held), then flipped left to right.
 */
internal fun mirroredPixels(exifOrientation: Int): PixelTransform {
    val upright = when (exifOrientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> PixelTransform(0, true)
        ExifInterface.ORIENTATION_ROTATE_180 -> PixelTransform(180, false)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> PixelTransform(180, true)
        ExifInterface.ORIENTATION_TRANSPOSE -> PixelTransform(90, true)
        ExifInterface.ORIENTATION_ROTATE_90 -> PixelTransform(90, false)
        ExifInterface.ORIENTATION_TRANSVERSE -> PixelTransform(270, true)
        ExifInterface.ORIENTATION_ROTATE_270 -> PixelTransform(270, false)
        else -> PixelTransform(0, false)
    }
    return upright.copy(flip = !upright.flip)
}

/**
 * A new JPEG with the pixels themselves mirrored and upright, carrying no orientation flag. Null when
 * it cannot be made, including when the phone is out of memory.
 */
internal fun mirrorJpeg(jpeg: ByteArray): ByteArray? = try {
    val orientation = ExifInterface(ByteArrayInputStream(jpeg))
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { source ->
        val matrix = mirroredPixels(orientation).matrix()
        // Quarter turns and flips move whole pixels, so no filtering is needed.
        val turned = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, false)
        if (turned !== source) source.recycle()
        val output = ByteArrayOutputStream(jpeg.size)
        val encoded = turned.compress(Bitmap.CompressFormat.JPEG, MIRRORED_JPEG_QUALITY, output)
        turned.recycle()
        if (encoded) output.toByteArray() else null
    }
} catch (e: OutOfMemoryError) {
    null
} catch (e: Exception) {
    null
}

private const val MIRRORED_JPEG_QUALITY = 95
