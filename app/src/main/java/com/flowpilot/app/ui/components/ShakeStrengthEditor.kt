package com.flowpilot.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.flowpilot.app.R
import com.flowpilot.app.data.model.Automation
import android.os.Handler
import android.os.Looper
import com.flowpilot.app.engine.DeviceShakeTracker
import com.flowpilot.app.engine.DoubleTapTracker
import com.flowpilot.app.engine.StrengthTest
import com.flowpilot.app.engine.StrengthTestStatus
import com.flowpilot.app.engine.TapTest
import com.flowpilot.app.engine.ShakeTest
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Slider maximum: never above what this phone's sensor can report, nor below a stored strength. */
internal fun shakeSliderMax(sensorRange: Float?, threshold: Float): Float =
    maxOf((sensorRange ?: Float.MAX_VALUE) - SensorManager.GRAVITY_EARTH, 32f, threshold)
        .coerceAtMost(Automation.MAX_SHAKE_THRESHOLD)

/** Required shake force: the slider, and a test that runs no actions and saves nothing. */
@Composable
internal fun ShakeStrengthEditor(threshold: Float, label: String, onThresholdChange: (Float) -> Unit) {
    val context = LocalContext.current
    val sensorRange = remember(context) {
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.maximumRange
    }
    val strengthRange = Automation.MIN_SHAKE_THRESHOLD..remember(sensorRange) { shakeSliderMax(sensorRange, threshold) }
    StrengthSlider(
        title = "${stringResource(R.string.shake_strength)}: $label",
        value = threshold,
        range = strengthRange,
        onValueChange = { onThresholdChange(it.roundToInt().toFloat()) },
        gentle = R.string.shake_end_gentle,
        hard = R.string.shake_end_hard,
    )
    if (sensorRange == null) return
    StrengthTester(
        threshold = threshold,
        range = strengthRange,
        waiting = R.string.shake_test_waiting,
        meterDescription = R.string.shake_test_meter,
        create = { ShakeTest(threshold, lastShakeMs = System.currentTimeMillis()) },
        listen = { update ->
            val tracker = DeviceShakeTracker(context, onSample = { netAccel, nowMs ->
                update { it.sample(netAccel, nowMs) }
            })
            tracker.start()
            tracker::stop
        },
    )
}

/** The same for the double tap on the back. */
@Composable
internal fun TapStrengthEditor(threshold: Float, label: String, onThresholdChange: (Float) -> Unit) {
    val context = LocalContext.current
    if (!remember(context) { DoubleTapTracker.isAvailable(context) }) {
        Text(
            stringResource(R.string.tap_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        return
    }
    val range = Automation.MIN_TAP_STRENGTH..Automation.MAX_TAP_STRENGTH
    StrengthSlider(
        title = "${stringResource(R.string.tap_strength)}: $label",
        value = threshold,
        range = range,
        onValueChange = { onThresholdChange((it * 10).roundToInt() / 10f) },
        gentle = R.string.tap_end_gentle,
        hard = R.string.tap_end_hard,
    )
    StrengthTester(
        threshold = threshold,
        range = range,
        waiting = R.string.tap_test_waiting,
        meterDescription = R.string.tap_test_meter,
        create = { TapTest(threshold, lastAttemptMs = System.currentTimeMillis()) },
        listen = { update ->
            val main = Handler(Looper.getMainLooper())
            val tracker = DoubleTapTracker(context) { tap ->
                main.post { update { it.tap(tap, System.currentTimeMillis()) } }
            }
            // Report from the softest setting, so a weak pair can be called weak.
            tracker.updateThreshold(Automation.MIN_TAP_STRENGTH)
            tracker.start()
            tracker::stop
        },
    )
}

@Composable
private fun StrengthSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    gentle: Int,
    hard: Int,
) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(value = value.coerceIn(range), onValueChange = onValueChange, valueRange = range)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(gentle, hard).forEach {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun <T : StrengthTest> StrengthTester(
    threshold: Float,
    range: ClosedFloatingPointRange<Float>,
    waiting: Int,
    meterDescription: Int,
    create: () -> T,
    /** Starts the sensor; returns how to stop it. */
    listen: (update: ((T) -> T) -> Unit) -> () -> Unit,
) {
    val context = LocalContext.current
    var test by remember { mutableStateOf<T?>(null) }
    val testing = test != null
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { test = null }

    // Leaving composition (collapsed, removed or screen left) unregisters the sensor as well.
    if (testing) {
        DisposableEffect(Unit) {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            val stop = listen { change ->
                test?.let { before ->
                    val after = change(before)
                    test = after
                    if (after.detections > before.detections) {
                        vibrator?.vibrate(
                            VibrationEffect.createOneShot(StrengthTest.FEEDBACK_MS, VibrationEffect.DEFAULT_AMPLITUDE),
                        )
                    }
                }
            }
            onDispose { stop() }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                if (test?.timedOut(System.currentTimeMillis()) == true) test = null
            }
        }
        LaunchedEffect(threshold) {
            @Suppress("UNCHECKED_CAST")
            run { test = test?.withThreshold(threshold) as T? }
        }
    }

    Spacer(Modifier.height(8.dp))
    test?.let { current ->
        StrengthMeter(current, range, stringResource(meterDescription))
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(
                when (current.status) {
                    StrengthTestStatus.WAITING -> waiting
                    StrengthTestStatus.DETECTED -> R.string.shake_test_detected
                    StrengthTestStatus.TOO_WEAK -> R.string.shake_test_weak
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (current.status == StrengthTestStatus.DETECTED) successAccent() else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(6.dp))
    }
    OutlinedButton(
        onClick = { test = if (testing) null else create() },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(stringResource(if (testing) R.string.shake_test_stop else R.string.shake_test))
    }
}

/** Live force on the slider's own scale, with the held peak and the chosen strength marked. */
@Composable
private fun StrengthMeter(test: StrengthTest, strengthRange: ClosedFloatingPointRange<Float>, description: String) {
    fun fraction(value: Float) =
        ((value - strengthRange.start) / (strengthRange.endInclusive - strengthRange.start)).coerceIn(0f, 1f)
    // Compose scales the duration by the system animator setting, so "remove animations" snaps.
    val level by animateFloatAsState(fraction(test.level), tween(90), label = "strengthLevel")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val fill = if (test.status == StrengthTestStatus.DETECTED) successAccent() else MaterialTheme.colorScheme.primary
    val mark = MaterialTheme.colorScheme.onSurface
    // The inset matches the slider thumb, so the mark sits under it.
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(16.dp)
            .semantics { contentDescription = description },
    ) {
        val bar = 8.dp.toPx()
        val top = (size.height - bar) / 2
        val radius = CornerRadius(bar / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, bar), radius)
        drawRoundRect(fill, Offset(0f, top), Size(size.width * level, bar), radius)
        val line = 3.dp.toPx()
        fun x(value: Float) = (size.width * fraction(value) - line / 2).coerceIn(0f, size.width - line)
        if (test.peak > strengthRange.start) drawRect(fill, Offset(x(test.peak), top), Size(line, bar))
        drawRect(mark, Offset(x(test.threshold), 0f), Size(line, size.height))
    }
}
