package com.flowpilot.app.actions

import java.io.InputStream
import java.nio.ByteBuffer

/** Reads a picked file into the import text field, within the parser's input limit. */
object JsonImportFile {
    /** A UTF-8 byte order mark plus at most three bytes for each character the parser accepts. */
    internal const val MAX_BYTES = JsonCommandParser.MAX_INPUT_LENGTH * 3 + 3

    sealed class Result {
        data class Text(val content: String) : Result()
        data object TooLarge : Result()
        data object Unreadable : Result()
    }

    fun read(stream: InputStream): Result = try {
        // One byte past the limit is enough to tell that the file is too large.
        val bytes = ByteArray(MAX_BYTES + 1)
        var size = 0
        while (size < bytes.size) {
            val count = stream.read(bytes, size, bytes.size - size)
            if (count < 0) break
            size += count
        }
        if (size > MAX_BYTES) {
            Result.TooLarge
        } else {
            // The decoder rejects bytes that are not UTF-8 instead of replacing them.
            val content = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString().removePrefix("\uFEFF")
            if (content.length > JsonCommandParser.MAX_INPUT_LENGTH) Result.TooLarge else Result.Text(content)
        }
    } catch (_: Exception) {
        Result.Unreadable
    }
}
