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
            .isEqualTo(JsonCommandParser.Result.Error(JsonCommandParser.ErrorReason.INVALID_PARAMETERS, "rule"))
        assertThat(JsonCommandParser.parse("""{"version":1,"action":"CREATE_RULE","params":{"rule":{},"x":1}}"""))
            .isEqualTo(JsonCommandParser.Result.Error(JsonCommandParser.ErrorReason.INVALID_PARAMETERS, "params"))
    }

    @Test fun createdRuleIsAlwaysDisabled() = runBlocking {
        var created: Automation? = null
        val outcome = JsonCommandExecution.execute(command(), "secret", { created = it }) { _, _ -> ActionResult(true, "") }
        assertThat(outcome.success).isTrue()
        assertThat(created?.enabled).isFalse()
    }

    @Test fun tokenIsOptionalButMustMatchWhenConfigured() = runBlocking {
        var calls = 0
        val noToken = JsonCommandExecution.execute(command(token = null), "", { calls++ }) { _, _ -> ActionResult(true, "") }
        assertThat(noToken.status).isEqualTo("success")
        assertThat(calls).isEqualTo(1)
        val missing = JsonCommandExecution.execute(command(token = null), "secret", { calls++ }) { _, _ -> ActionResult(true, "") }
        val wrong = JsonCommandExecution.execute(command(token = "nope"), "secret", { calls++ }) { _, _ -> ActionResult(true, "") }
        assertThat(listOf(missing.status, wrong.status)).containsExactly("unauthorized", "unauthorized")
        assertThat(calls).isEqualTo(1)
    }

    @Test fun invalidRuleFromRepositoryIsInvalidCommand() = runBlocking {
        val outcome = JsonCommandExecution.execute(command(), "secret", { throw IllegalArgumentException("bad") }) { _, _ -> ActionResult(true, "") }
        assertThat(outcome.status).isEqualTo("invalid_command")
    }

    @Test fun deeplyNestedInputIsRejectedBeforeRecursiveParsing() {
        val depth = 80
        val nested = "{\"a\":".repeat(depth) + "1" + "}".repeat(depth)
        assertThat(JsonCommandParser.parse(nested))
            .isEqualTo(JsonCommandParser.Result.Error(JsonCommandParser.ErrorReason.INVALID_SCHEMA, "root"))
    }
}
