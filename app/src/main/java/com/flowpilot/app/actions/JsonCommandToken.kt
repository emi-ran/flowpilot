package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Optional shared-secret check for JSON commands.
 *
 * The secret lives in the rule's encrypted source template as a first line `@token=<secret>`; it is
 * split off before rendering, so incoming notification or SMS text can never define or alter it.
 * Senders include the same value as the root `"token"` string of the command.
 */
object JsonCommandToken {
    const val PREFIX = "@token="
    const val MAX_LENGTH = 128
    private val random = SecureRandom()

    data class Split(val token: String, val template: String)

    /** Separates a leading `@token=` line from the template. Sources without it are returned unchanged. */
    fun split(rawSource: String): Split {
        if (!rawSource.startsWith(PREFIX)) return Split("", rawSource)
        val end = rawSource.indexOfFirst { it == '\n' || it == '\r' }.let { if (it < 0) rawSource.length else it }
        val token = rawSource.substring(PREFIX.length, end).trim()
        var rest = end
        if (rest < rawSource.length && rawSource[rest] == '\r') rest++
        if (rest < rawSource.length && rawSource[rest] == '\n') rest++
        return Split(token, rawSource.substring(rest))
    }

    fun isValidToken(token: String): Boolean =
        token.length <= MAX_LENGTH && token == token.trim() &&
            token.none { it in "\r\n\u000B\u000C\u0085\u2028\u2029" }

    /** Reuses the stored bytes when neither editor field changed, including legacy headers. */
    fun compose(token: String, template: String, originalSource: String = ""): String {
        val original = split(originalSource)
        if (token == original.token && template == original.template) return originalSource
        require(token == original.token || isValidToken(token))
        // A template that starts with the reserved prefix still belongs to the template field.
        return if (token.isNotEmpty() || template.startsWith(PREFIX)) "$PREFIX$token\n$template" else template
    }

    fun hasValidSource(rawSource: String): Boolean =
        rawSource.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH && split(rawSource).template.isNotBlank()

    fun generate(): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(16).also(random::nextBytes))

    fun exampleCommand(token: String): String = buildJsonObject {
        put("version", 1)
        if (token.isNotEmpty()) put("token", token)
        put("action", ActionType.TORCH_TOGGLE.name)
        put("params", buildJsonObject {})
    }.toString()

    /** True when no token is required, or when [provided] equals [expected] (constant-time comparison). */
    fun isAuthorized(expected: String, provided: String?): Boolean {
        if (expected.isBlank()) return true
        if (provided == null) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val a = digest.digest(expected.toByteArray(Charsets.UTF_8))
        val b = digest.digest(provided.toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(a, b)
    }
}
