package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.ui.JsonRuleImportOutcome
import com.flowpilot.app.ui.parseCreateRuleJsonForImport
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ImportRuleFromJsonTest {
    private val sampleRule = Automation(
        id = "original-id",
        name = "Imported rule",
        createdAt = 123L,
        triggerEvent = TriggerEvent.SCREEN_ON,
        actions = listOf(ActionType.TORCH_ON),
        enabled = true,
    )

    @Test
    fun wellFormedPlainRuleIsNotReportedAsASyntaxError() {
        val (rule, reason) = parseCreateRuleJsonForImport(
            """{"name":"x","triggerEvent":"CHARGER_CONNECTED","actions":["TAKE_SCREENSHOT"],"action":"TAKE_SCREENSHOT"}""",
        )
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.NOT_CREATE_RULE)
    }

    private fun createRuleCommand(
        version: Int = 1,
        extraRootKey: String = "",
        rule: Automation = sampleRule,
    ): String {
        val ruleJson = Json { encodeDefaults = true }.encodeToString(Automation.serializer(), rule)
        return """{"version":$version,"action":"CREATE_RULE"$extraRootKey,"params":{"rule":$ruleJson}}"""
    }

    @Test fun validCreateRuleJsonReturnsDisabledRule() {
        val (rule, reason) = parseCreateRuleJsonForImport("  ${createRuleCommand()}  ")
        assertThat(reason).isNull()
        assertThat(rule).isNotNull()
        assertThat(rule!!.name).isEqualTo("Imported rule")
        assertThat(rule.enabled).isFalse()
    }

    @Test fun nonCreateRuleCommandReturnsNotCreateRule() {
        val (rule, reason) = parseCreateRuleJsonForImport("""{"version":1,"action":"TORCH_ON","params":{}}""")
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.NOT_CREATE_RULE)
    }

    @Test fun malformedJsonReturnsInvalidJson() {
        val (rule, reason) = parseCreateRuleJsonForImport("{not valid json")
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.INVALID_JSON)
    }

    @Test fun oversizedInputReturnsInputTooLarge() {
        val oversized = """{"version":1,"action":"TORCH_ON","params":{"x":"${"a".repeat(JsonCommandParser.MAX_INPUT_LENGTH)}"}}"""
        val (rule, reason) = parseCreateRuleJsonForImport(oversized)
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.INPUT_TOO_LARGE)
    }

    @Test fun unsupportedVersionReturnsUnsupportedVersion() {
        val (rule, reason) = parseCreateRuleJsonForImport(createRuleCommand(version = 2))
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.UNSUPPORTED_VERSION)
    }

    @Test fun extraRootKeyReturnsInvalidSchema() {
        val (rule, reason) = parseCreateRuleJsonForImport(createRuleCommand(extraRootKey = ""","extra":1"""))
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.INVALID_SCHEMA)
    }

    @Test fun missingRuleObjectReturnsInvalidParameters() {
        val (rule, reason) = parseCreateRuleJsonForImport("""{"version":1,"action":"CREATE_RULE","params":{}}""")
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.INVALID_PARAMETERS)
    }

    @Test fun invalidRulePayloadReturnsInvalidParameters() {
        val (rule, reason) = parseCreateRuleJsonForImport("""{"version":1,"action":"CREATE_RULE","params":{"rule":{"name":123}}}""")
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.INVALID_PARAMETERS)
    }
}
