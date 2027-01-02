package com.flowpilot.app.actions

import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.backup.ImportValidator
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

    @Test fun exportedBareRuleImportsTurnedOffWithoutItsIdentity() {
        val exported = BackupManager.exportSingleToString(sampleRule.copy(lastTriggeredAt = 5L, executionRevision = 7L))
        val (rule, reason) = parseCreateRuleJsonForImport(exported)
        assertThat(reason).isNull()
        assertThat(rule!!.name).isEqualTo("Imported rule")
        assertThat(rule.enabled).isFalse()
        assertThat(rule.id).isNotEqualTo("original-id")
        assertThat(rule.lastTriggeredAt).isEqualTo(0L)
        assertThat(rule.executionRevision).isEqualTo(0L)
        ImportValidator.validate(listOf(rule))
    }

    @Test fun redactedBareRuleIsRejected() {
        val exported = BackupManager.exportSingleToString(sampleRule.copy(phoneNumber = "+905551112233"))
        val (rule, reason) = parseCreateRuleJsonForImport(exported)
        assertThat(rule).isNull()
        assertThat(reason).isEqualTo(JsonRuleImportOutcome.Reason.REDACTED_VALUES)
    }

    @Test fun bareRuleKeepsTheCommandLimits() {
        fun reason(json: String) = parseCreateRuleJsonForImport(json).second
        val big = """{"name":"${"a".repeat(JsonCommandParser.MAX_INPUT_LENGTH)}","triggerEvent":"SCREEN_ON"}"""
        assertThat(reason(big)).isEqualTo(JsonRuleImportOutcome.Reason.INPUT_TOO_LARGE)
        val deep = """{"triggerEvent":"SCREEN_ON","x":${"[".repeat(100)}${"]".repeat(100)}}"""
        assertThat(reason(deep)).isEqualTo(JsonRuleImportOutcome.Reason.INVALID_SCHEMA)
        assertThat(reason("""{"name":"x","triggerEvent":"SCREEN_ON","unknown":1}"""))
            .isEqualTo(JsonRuleImportOutcome.Reason.INVALID_PARAMETERS)
    }

    @Test fun oneSurroundingCodeFenceIsRemoved() {
        val exported = BackupManager.exportSingleToString(sampleRule)
        listOf("```json\n$exported\n```", "\n  ```\r\n$exported\r\n```  \n", "``` JSON \n$exported\n```").forEach {
            val (rule, reason) = parseCreateRuleJsonForImport(it)
            assertThat(reason).isNull()
            assertThat(rule!!.name).isEqualTo("Imported rule")
        }
    }

    @Test fun jsonIsNotExtractedFromSurroundingText() {
        val block = "```json\n${BackupManager.exportSingleToString(sampleRule)}\n```"
        listOf("Here is your rule:\n$block", "$block\nEnjoy", "$block\nor\n$block", "```json\n$block\n```", "```json\n{}").forEach {
            assertThat(parseCreateRuleJsonForImport(it).first).isNull()
        }
    }

    @Test fun externalCommandParserStillRejectsACodeFence() {
        val fenced = "```json\n{\"version\":1,\"action\":\"TORCH_ON\",\"params\":{}}\n```"
        assertThat(JsonCommandParser.parse(fenced)).isInstanceOf(JsonCommandParser.Result.Error::class.java)
    }

    @Test fun externalCommandParserStillRejectsABareRule() {
        val parsed = JsonCommandParser.parse(BackupManager.exportSingleToString(sampleRule))
        assertThat(parsed).isInstanceOf(JsonCommandParser.Result.Error::class.java)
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
