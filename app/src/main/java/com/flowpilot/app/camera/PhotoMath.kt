package com.flowpilot.app.camera

import com.flowpilot.app.data.model.PhotoCamera
import com.flowpilot.app.data.model.PhotoMethod

/**
 * Clockwise rotation the JPEG needs, from the sensor mounting angle and how the phone is held
 * ([deviceDegrees], clockwise from its natural position as OrientationEventListener reports it).
 */
internal fun jpegOrientation(sensorOrientation: Int, deviceDegrees: Int, front: Boolean): Int {
    val rounded = (deviceDegrees + 45) / 90 * 90
    val device = if (front) -rounded else rounded
    return ((sensorOrientation + device) % 360 + 360) % 360
}

/** Index of the largest 4:3 size no wider than [maxWidth]; falls back to the largest usable size. */
internal fun bestFourByThree(sizes: List<Pair<Int, Int>>, maxWidth: Int = Int.MAX_VALUE): Int {
    val fitting = sizes.indices.filter { sizes[it].first <= maxWidth }.ifEmpty { sizes.indices.toList() }
    val fourByThree = fitting.filter { sizes[it].first * 3 == sizes[it].second * 4 }
    return fourByThree.ifEmpty { fitting }.maxBy { sizes[it].first.toLong() * sizes[it].second }
}

/** Android mirrors the front preview by itself, so it is flipped back unless a mirrored photo is wanted. */
internal fun flipsPreview(camera: PhotoCamera, mirror: Boolean): Boolean = camera == PhotoCamera.FRONT && !mirror

/** The camera's own JPEG is not mirrored, so only a mirrored front photo has to be rewritten. */
internal fun mirrorsPhoto(camera: PhotoCamera, mirror: Boolean): Boolean = camera == PhotoCamera.FRONT && mirror

internal fun showsMirrorSwitch(camera: PhotoCamera, method: PhotoMethod): Boolean =
    camera == PhotoCamera.FRONT && method != PhotoMethod.PHONE_CAMERA
