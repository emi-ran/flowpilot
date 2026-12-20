package com.flowpilot.app.quicksettings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/**
 * Icons a rule tile can use. Quick Settings tints tile icons to one colour, so only flat glyphs
 * work; they are rendered to bitmaps from the Compose vectors the app already ships.
 */
object RuleTileIcons {

    const val DEFAULT = "Bolt"

    val all: Map<String, ImageVector> = linkedMapOf(
        "Bolt" to Icons.Filled.Bolt,
        "Home" to Icons.Filled.Home,
        "Star" to Icons.Filled.Star,
        "Favorite" to Icons.Filled.Favorite,
        "Lightbulb" to Icons.Filled.Lightbulb,
        "Notifications" to Icons.Filled.Notifications,
        "MusicNote" to Icons.Filled.MusicNote,
        "Wifi" to Icons.Filled.Wifi,
        "Bluetooth" to Icons.Filled.Bluetooth,
        "Call" to Icons.Filled.Call,
        "DirectionsCar" to Icons.Filled.DirectionsCar,
        "Work" to Icons.Filled.Work,
        "Bedtime" to Icons.Filled.Bedtime,
        "WbSunny" to Icons.Filled.WbSunny,
        "Alarm" to Icons.Filled.Alarm,
        "Lock" to Icons.Filled.Lock,
        "Flight" to Icons.Filled.Flight,
        "PhotoCamera" to Icons.Filled.PhotoCamera,
        "ShoppingCart" to Icons.Filled.ShoppingCart,
        "FlashlightOn" to Icons.Filled.FlashlightOn,
        "VolumeUp" to Icons.Filled.VolumeUp,
        "FitnessCenter" to Icons.Filled.FitnessCenter,
        "Place" to Icons.Filled.Place,
        "PlayArrow" to Icons.Filled.PlayArrow,
    )

    fun vector(key: String): ImageVector = all[key] ?: all.getValue(DEFAULT)

    /** Material icons are a flat list of paths, so groups and transforms are not handled. */
    fun platformIcon(key: String): Icon {
        val vector = vector(key)
        val bitmap = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SIZE_PX / vector.viewportWidth, SIZE_PX / vector.viewportHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        for (node in vector.root) {
            if (node !is VectorPath) continue
            val path = node.pathData.toPath().apply { fillType = node.pathFillType }
            canvas.drawPath(path.asAndroidPath(), paint)
        }
        return Icon.createWithBitmap(bitmap)
    }

    private const val SIZE_PX = 96
}
