package com.flowpilot.app.engine

import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Local only: replays real Tap Lab recordings, which are not part of the repository.
 * Set FLOWPILOT_TAP_RECORDINGS to their folder; skipped otherwise.
 */
class DoubleTapRecordingsTest {

    /** [delivery] is how many samples of one sensor arrive before the other's, as with batching. */
    private fun replay(file: File, delivery: Int): Pair<List<Double>, List<Double>> {
        val found = mutableListOf<Double>()
        val detector = DoubleTapDetector(1f) { if (it.strongEnough) found += it.timeNs / 1e9 }
        val prompts = mutableListOf<Double>()
        val pending = mutableMapOf("acc" to mutableListOf<List<String>>(), "gyro" to mutableListOf())
        fun flush(sensor: String) {
            pending.getValue(sensor).forEach {
                val time = it[0].toLong()
                if (sensor == "acc") detector.accelerometer(time, it[2].toFloat(), it[3].toFloat(), it[4].toFloat())
                else detector.gyroscope(time, it[2].toFloat(), it[3].toFloat(), it[4].toFloat())
            }
            pending.getValue(sensor).clear()
        }
        file.useLines { lines ->
            lines.drop(1).map { it.split(',') }.forEach { row ->
                if (row[1] == "prompt") prompts += row[0].toLong() / 1e9
                val batch = pending[row[1]] ?: return@forEach
                batch += row
                if (batch.size >= delivery) flush(row[1])
            }
        }
        flush("acc")
        flush("gyro")
        return prompts to found
    }

    @Test
    fun `recordings match or beat the reference detector`() {
        val folder = System.getenv("FLOWPILOT_TAP_RECORDINGS")?.let(::File)
        assumeTrue("FLOWPILOT_TAP_RECORDINGS is not set", folder?.isDirectory == true)
        val required = mapOf("s01" to 10, "s02" to 2, "s03" to 6, "s04" to 7)
        val files = folder!!.listFiles { f -> f.extension == "csv" }!!.sortedBy { it.name }
        assertWithMessage("recordings").that(files.size).isAtLeast(13)
        files.forEach { file ->
            val scenario = file.name.take(3)
            // 20 samples are one 100 ms batch at 200 Hz.
            val results = listOf(1, 20).map { delivery ->
                val (prompts, found) = replay(file, delivery)
                val hits = prompts.count { prompt -> found.any { it - prompt > 0 && it - prompt < 1.6 } }
                Triple(prompts.size, hits, found.size)
            }
            val (prompts, hits, detections) = results[0]
            println("$scenario prompts=$prompts hit=$hits detections=$detections batched=${results[1].second}/${results[1].third}")
            assertWithMessage("$scenario batched").that(results[1]).isEqualTo(results[0])
            val needed = required[scenario]
            if (needed != null) assertWithMessage(scenario).that(hits).isAtLeast(needed)
            else assertWithMessage("$scenario false detections").that(detections).isEqualTo(0)
        }
    }
}
