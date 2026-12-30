package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class JsonCommandTokenTest {
    private val source = "\${notification.text}"

    @Test
    fun `split and compose preserve untouched sources`() {
        val sources = listOf(
            source to "",
            "@token=secret\n$source" to "secret",
            "@token=  secret \t\r\n$source" to "secret",
            "@token=\r\n$source" to "",
            "@token=secret" to "secret",
            " @token=literal\r\n$source" to "",
        )
        for ((raw, expectedToken) in sources) {
            val (token, template) = JsonCommandToken.split(raw)
            assertEquals(expectedToken, token)
            assertEquals(raw, JsonCommandToken.compose(token, template, raw))
        }
        assertEquals(source, JsonCommandToken.split("@token=  secret \t\r\n$source").template)
    }

    @Test
    fun `editing either field retains the other`() {
        val original = "@token= old \r\n$source"
        val updatedTemplate = "\${sms.body}\r\n"
        val edited = JsonCommandToken.compose("old", updatedTemplate, original)
        assertEquals(JsonCommandToken.Split("old", updatedTemplate), JsonCommandToken.split(edited))
        assertEquals(
            JsonCommandToken.Split("new", source),
            JsonCommandToken.split(JsonCommandToken.compose("new", source, original)),
        )
        assertEquals(source, JsonCommandToken.compose("", source, original))
        val reservedPrefix = "@token=literal\n$source"
        assertEquals(
            JsonCommandToken.Split("", reservedPrefix),
            JsonCommandToken.split(JsonCommandToken.compose("", reservedPrefix, original)),
        )
    }

    @Test
    fun `token input and complete stored source respect their limits`() {
        assertTrue(JsonCommandToken.isValidToken(""))
        assertTrue(JsonCommandToken.isValidToken("a".repeat(JsonCommandToken.MAX_LENGTH)))
        for (invalid in listOf(" leading", "trailing ", "one\ntwo", "one\rtwo", "one\u2028two", "a".repeat(129))) {
            assertFalse(JsonCommandToken.isValidToken(invalid))
        }
        assertFalse(JsonCommandToken.hasValidSource("@token=secret"))
        assertFalse(JsonCommandToken.hasValidSource("@token=secret\r\n \t"))
        val header = "@token=secret\n"
        val atLimit = header + "a".repeat(TemplateRenderer.MAX_TEMPLATE_LENGTH - header.length)
        assertTrue(JsonCommandToken.hasValidSource(atLimit))
        assertFalse(JsonCommandToken.hasValidSource(atLimit + "a"))
    }

    @Test
    fun `generated tokens decode to at least 16 bytes and are URL safe`() {
        val tokens = List(16) { JsonCommandToken.generate() }
        assertEquals(tokens.size, tokens.toSet().size)
        assertTrue(tokens.all {
            it.matches(Regex("[A-Za-z0-9_-]+")) &&
                JsonCommandToken.isValidToken(it) &&
                Base64.getUrlDecoder().decode(it).size >= 16
        })
    }

    @Test
    fun `example commands parse and authorize with or without a token`() {
        for (token in listOf("", "a\"b\\c\td", JsonCommandToken.generate())) {
            val example = JsonCommandToken.exampleCommand(token)
            assertEquals(1, example.lines().size)
            val parsed = JsonCommandParser.parse(example) as JsonCommandParser.Result.Success
            assertEquals(ActionType.TORCH_TOGGLE, parsed.action)
            assertEquals(token.takeIf { it.isNotEmpty() }, parsed.token)
            assertTrue(JsonCommandToken.isAuthorized(token, parsed.token))
            if (token.isNotEmpty()) assertFalse(JsonCommandToken.isAuthorized(token, null))
        }
    }
}
