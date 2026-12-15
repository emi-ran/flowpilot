package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerEvent
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

class JsonCommandCreateRuleTest {
    private val sample = Automation(
        id = "x", name = "From agent", createdAt = 1L, triggerEvent = TriggerEvent.SCREEN_ON,
        actions = listOf(ActionType.TORCH_ON), enabled = true,
    )

    private fun command(token: String? = "secret", extra: String = ""): String {
        val rule = Json { encodeDefaults = true }.encodeToString(Automation.serializer(), sample)
        val tokenPart = token?.let { ""","token":"$it"""" }.orEmpty()
        return """{"version":1,"action":"CREATE_RULE"$tokenPart$extra,"params":{"rule":$rule}}"""
    }

    @Test fun parsesRuleAndIgnoresIdentityFields() {
        val parsed = JsonCommandParser.parse(command()) as JsonCommandParser.Result.CreateRule
        assertThat(parsed.rule.name).isEqualTo("From agent")
        assertThat(parsed.rule.id).isEqualTo("pending")
        assertThat(parsed.token).isEqualTo("secret")
    }

    @Test fun rejectsUnknownParamKeysAndBadRule() {
        assertThat(JsonCommandParser.parse("""{"version":1,"action":"CREATE_RULE","params":{"rule":{"name":1}}}"""))
            .isEqualTo(JsonCommandParser.Result.Error(JsonCommandParser.ErrorReason.INVALID_PARAMETERS))
        assertThat(JsonCommandParser.parse("""{"version":1,"action":"CREATE_RULE","params":{"rule":{},"x":1}}"""))
            .isEqualTo(JsonCommandParser.Result.Error(JsonCommandParser.ErrorReason.INVALID_PARAMETERS))
    }

    @Test fun createdRuleIsAlwaysDisabled() = runBlocking {
        var created: Automation? = null
        val outcome = JsonCommandExecution.execute(command(), "secret", { created = it }) { _, _ -> ActionResult(true, "") }
        assertThat(outcome.success).isTrue()
        assertThat(created?.enabled).isFalse()
    }

    @Test fun requiresConfiguredTokenAndMatch() = runBlocking {
        var calls = 0
        val noToken = JsonCommandExecution.execute(command(token = null), "", { calls++ }) { _, _ -> ActionResult(true, "") }
        val blankExpected = JsonCommandExecution.execute(command(), "", { calls++ }) { _, _ -> ActionResult(true, "") }
        val wrong = JsonCommandExecution.execute(command(token = "nope"), "secret", { calls++ }) { _, _ -> ActionResult(true, "") }
        assertThat(listOf(noToken.status, blankExpected.status, wrong.status)).containsExactly("unauthorized", "unauthorized", "unauthorized")
        assertThat(calls).isEqualTo(0)
    }

    @Test fun invalidRuleFromRepositoryIsInvalidCommand() = runBlocking {
        val outcome = JsonCommandExecution.execute(command(), "secret", { throw IllegalArgumentException("bad") }) { _, _ -> ActionResult(true, "") }
        assertThat(outcome.status).isEqualTo("invalid_command")
    }
}
