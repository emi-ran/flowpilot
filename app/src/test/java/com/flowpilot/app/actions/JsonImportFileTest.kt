package com.flowpilot.app.actions

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Test

class JsonImportFileTest {
    private val limit = JsonCommandParser.MAX_INPUT_LENGTH

    private fun read(bytes: ByteArray) = JsonImportFile.read(ByteArrayInputStream(bytes))

    @Test fun readsUtf8TextAndDropsTheByteOrderMark() {
        val json = """{"name":"Işık"}"""
        assertThat(read(json.toByteArray())).isEqualTo(JsonImportFile.Result.Text(json))
        assertThat(read(("\uFEFF" + json).toByteArray())).isEqualTo(JsonImportFile.Result.Text(json))
    }

    @Test fun appliesTheParserLimitInCharacters() {
        val longest = "€".repeat(limit)
        assertThat(read(("\uFEFF" + longest).toByteArray())).isEqualTo(JsonImportFile.Result.Text(longest))
        assertThat(read("a".repeat(limit + 1).toByteArray())).isEqualTo(JsonImportFile.Result.TooLarge)
    }

    @Test fun stopsReadingAnOversizedFile() {
        var served = 0
        val endless = object : InputStream() {
            override fun read(): Int {
                served++
                return 'a'.code
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                served += len
                b.fill('a'.code.toByte(), off, off + len)
                return len
            }
        }
        assertThat(JsonImportFile.read(endless)).isEqualTo(JsonImportFile.Result.TooLarge)
        assertThat(served).isEqualTo(JsonImportFile.MAX_BYTES + 1)
    }

    @Test fun reportsBinaryAndFailingStreamsAsUnreadable() {
        assertThat(read(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x7B, 0x00))).isEqualTo(JsonImportFile.Result.Unreadable)
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException()
        }
        assertThat(JsonImportFile.read(failing)).isEqualTo(JsonImportFile.Result.Unreadable)
    }
}
