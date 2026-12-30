package com.flowpilot.app.actions

import android.app.Activity
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.RuleFlow
import com.flowpilot.app.data.model.TermuxCommand
import com.flowpilot.app.diagnostics.ReasonCode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

class TermuxCommandTest {
    private val rule = Automation(id = "termux", name = "Test rule", createdAt = 1L)
    private val action = ActionType.RUN_TERMUX_COMMAND

    @Test
    fun resolvesOneArgumentPerLineBeforeRendering() {
        val command = TermuxCommand("~/script", "--flag\r\n{value}\n\n; literal", "~/")
        val resolved = TermuxArguments.resolve(command) { if (it == "{value}") "one value\n--other" else it }
        assertThat(resolved).containsExactly("--flag", "one value\n--other", "", "; literal").inOrder()
        assertThat(TermuxArguments.resolve(command.copy(arguments = ""))).isEmpty()
        for (ending in listOf("\n", "\r\n", "\r")) {
            assertThat(TermuxArguments.resolve(command.copy(arguments = "a$ending"))).containsExactly("a")
            assertThat(TermuxArguments.resolve(command.copy(arguments = "a$ending$ending")))
                .containsExactly("a", "").inOrder()
        }
        assertThat(TermuxArguments.resolve(command.copy(path = "{variable}/script"))).isNull()
        assertThat(TermuxArguments.resolve(command.copy(workingDirectory = "relative"))).isNull()
        assertThat(TermuxArguments.resolve(command) { "invalid\u0000" }).isNull()
    }

    @Test
    fun parsesArgumentsAsLiteralLinesAndUsesBackgroundByDefault() {
        val parsed = JsonCommandParser.parse(
            """{"version":1,"action":"RUN_TERMUX_COMMAND","params":{"path":"~/script","arguments":"one value\n--literal; text"}}""",
        ) as JsonCommandParser.Result.Success
        assertThat(parsed.parameters.termuxArguments).containsExactly("one value", "--literal; text").inOrder()
        assertThat(parsed.parameters.termux.background).isTrue()
        assertThat(JsonCommandParser.parse(
            """{"version":1,"action":"RUN_TERMUX_COMMAND","params":{"path":"~/script","arguments":["a","b"]}}""",
        )).isInstanceOf(JsonCommandParser.Result.Error::class.java)
    }

    @Test
    fun shellCommandReachesBashExactlyAndDoesNotRenderVariables() {
        val command = "  printf '%s\\n' \$VAR \${VAR} {VAR} \${notification.text}\n  echo done  "
        val config = TermuxCommand(command = command)
        val context = TemplateContext(values = mapOf("VAR" to "replaced", "notification.text" to "untrusted"))
        val parameters = ActionParametersFactory.create(rule.copy(termux = config), context)

        assertThat(TermuxArguments.executable(config)).isEqualTo("/data/data/com.termux/files/usr/bin/bash")
        assertThat(TermuxArguments.workingDirectory(config)).isEqualTo("/data/data/com.termux/files/home")
        assertThat(parameters.termuxArguments).containsExactly("-c", command).inOrder()
        assertThat(TermuxArguments.resolve(config.copy(command = " \n"))).isNull()
        assertThat(TermuxArguments.resolve(config.copy(command = "echo\u0000text"))).isNull()
        assertThat(TermuxArguments.resolve(config.copy(command = "x".repeat(TemplateRenderer.MAX_TEMPLATE_LENGTH + 1)))).isNull()
    }

    @Test
    fun selectedModeKeepsBothInputsAndLegacyPathDefaultsToAdvanced() {
        val legacy = Json.decodeFromString(TermuxCommand.serializer(), """{"path":"~/script"}""")
        assertThat(legacy.usesAdvanced).isTrue()
        assertThat(TermuxArguments.resolve(legacy)).isEmpty()
        assertThat(TermuxArguments.executable(legacy)).isEqualTo("~/script")

        val both = legacy.copy(command = "echo shell", arguments = "advanced", advanced = false)
        assertThat(TermuxArguments.resolve(both)).containsExactly("-c", "echo shell").inOrder()
        assertThat(TermuxArguments.resolve(both.copy(advanced = true))).containsExactly("advanced")
        assertThat(TermuxArguments.resolve(both.copy(command = ""))).isNull()
    }

    @Test
    fun jsonAcceptsLiteralShellFormAndRejectsMixedForms() {
        val json = "{\"version\":1,\"action\":\"RUN_TERMUX_COMMAND\",\"params\":{\"command\":\"echo \${VAR}\"}}"
        val parsed = JsonCommandParser.parse(json) as JsonCommandParser.Result.Success
        assertThat(parsed.parameters.termuxArguments).containsExactly("-c", "echo \${VAR}").inOrder()
        assertThat(JsonCommandParser.parse(
            """{"version":1,"action":"RUN_TERMUX_COMMAND","params":{"command":"echo ok","path":"~/script"}}""",
        )).isInstanceOf(JsonCommandParser.Result.Error::class.java)

        val context = TemplateContext(values = mapOf("VAR" to "untrusted", "notification.text" to json, "key" to "command"))
        fun source(template: String) = ActionParametersFactory.create(rule.copy(jsonCommandSource = template), context).jsonCommandSource
        assertThat(source(json)).isEqualTo(json)
        assertThat(source("\${notification.text}")).isEqualTo(json)
        assertThat(source(json.replace("command", "\${key}"))).isEmpty()
    }

    @Test
    fun nativeAndRemoteDispatchHaveSeparateGates() {
        assertThat(TermuxPreferences().rejection(null)).isEqualTo(ReasonCode.TERMUX_DISABLED)
        assertThat(TermuxPreferences().rejection(true)).isEqualTo(ReasonCode.TERMUX_DISABLED)
        assertThat(TermuxPreferences(enabled = true).rejection(null)).isNull()
        assertThat(TermuxPreferences(enabled = true).rejection(true)).isEqualTo(ReasonCode.TERMUX_REMOTE_DENIED)
        assertThat(TermuxPreferences(enabled = true, remote = true).rejection(false)).isEqualTo(ReasonCode.TERMUX_REMOTE_DENIED)
        assertThat(TermuxPreferences(enabled = true, remote = true).rejection(true)).isNull()
    }

    @Test
    fun jsonPropagatesOnlyAMatchedConfiguredToken() = runBlocking {
        for ((expected, supplied, authorization) in listOf(
            Triple("", "", false),
            Triple("", "caller-chosen", false),
            Triple("required", "wrong", null),
            Triple("required", "required", true),
        )) {
            for ((action, params) in listOf(
                "RUN_TERMUX_COMMAND" to """{"path":"~/script"}""",
                "RUN_TERMUX_COMMAND" to """{"command":"echo ok"}""",
                "SET_RULE_ENABLED" to """{"ruleName":"Test rule","enabled":true}""",
            )) {
                var called = false
                val outcome = JsonCommandExecution.execute(
                    """{"version":1,"token":"$supplied","action":"$action","params":$params}""",
                    expectedToken = expected,
                ) { _, parameters ->
                    called = true
                    assertThat(parameters.termuxRemoteTokenMatched).isEqualTo(authorization)
                    ActionResult(true, "ok")
                }
                assertThat(called).isEqualTo(authorization != null)
                if (!called) assertThat(outcome.reasonCode).isEqualTo(ReasonCode.JSON_UNAUTHORIZED)
            }
        }
    }

    @Test
    fun remoteEnablePolicyCoversBothBranchesAndJsonRelays() {
        val protectedRules = listOf(
            rule.copy(actions = listOf(action)),
            rule.copy(flow = RuleFlow(elseActions = listOf(action))),

        )
        for (target in protectedRules) {
            assertThat(TermuxPreferences().rejectsRuleEnable(target, true)).isTrue()
            assertThat(TermuxPreferences(enabled = true).rejectsRuleEnable(target, true)).isTrue()
            assertThat(TermuxPreferences(enabled = true, remote = true).rejectsRuleEnable(target, false)).isTrue()
            assertThat(TermuxPreferences(enabled = true, remote = true).rejectsRuleEnable(target, true)).isFalse()
        }
        val relays = listOf(
            rule.copy(actions = listOf(ActionType.EXECUTE_JSON_COMMAND)),
            rule.copy(flow = RuleFlow(elseActions = listOf(ActionType.EXECUTE_JSON_COMMAND))),
        )
        for (target in relays) {
            assertThat(TermuxPreferences().rejectsRuleEnable(target, false)).isFalse()
            assertThat(TermuxPreferences(enabled = true).rejectsRuleEnable(target, false)).isFalse()
            assertThat(TermuxPreferences(enabled = true, remote = true).rejectsRuleEnable(target, false)).isTrue()
            assertThat(TermuxPreferences(enabled = true, remote = true).rejectsRuleEnable(target, true)).isFalse()
        }
        assertThat(TermuxPreferences().rejectsRuleEnable(rule, false)).isFalse()
    }

    @Test
    fun createRuleArrivesDisabledAndItsTermuxActionIsProtected() = runBlocking {
        val input = """{"version":1,"action":"CREATE_RULE","params":{"rule":{"name":"Test rule","enabled":true,"actions":["RUN_TERMUX_COMMAND"],"termux":{"path":"~/script"}}}}"""
        var created: Automation? = null
        val outcome = JsonCommandExecution.execute(input, createRule = { created = it }) { _, _ ->
            error("CREATE_RULE must use the separate creation path")
        }
        assertThat(outcome.success).isTrue()
        val target = checkNotNull(created)
        assertThat(target.enabled).isFalse()
        assertThat(TermuxPreferences(enabled = true, remote = true).rejectsRuleEnable(target, false)).isTrue()
    }

    @Test
    fun resultMappingOnlyExposesAnExitCode() {
        assertThat(TermuxResult(Activity.RESULT_OK, 0).toActionResult().resultCode).isEqualTo(ActionResultCode.COMPLETED)
        val failure = TermuxResult(Activity.RESULT_OK, 7).toActionResult()
        assertThat(failure.success).isFalse()
        assertThat(failure.reasonCode).isEqualTo(ReasonCode.TERMUX_COMMAND_FAILED)
        assertThat(failure.detail).isEqualTo("exitCode=7")
        assertThat(TermuxResult(1, 0).toActionResult().reasonCode).isEqualTo(ReasonCode.TERMUX_REFUSED)
        assertThat(TermuxResult(null, null).toActionResult().reasonCode).isEqualTo(ReasonCode.TERMUX_REFUSED)
    }

    @Test
    fun remoteShellFailureKeepsTermuxReasonAndExitCode() = runBlocking {
        val outcome = JsonCommandExecution.execute(
            """{"version":1,"token":"required","action":"RUN_TERMUX_COMMAND","params":{"command":"exit 7"}}""",
            expectedToken = "required",
        ) { _, _ -> TermuxResult(Activity.RESULT_OK, 7).toActionResult() }

        val result = outcome.toActionResult()
        assertThat(result.success).isFalse()
        assertThat(result.reasonCode).isEqualTo(ReasonCode.TERMUX_COMMAND_FAILED)
        assertThat(result.detail).contains("nestedReason=TERMUX_COMMAND_FAILED")
        assertThat(result.detail).contains("exitCode=7")
    }

    @Test
    fun storedRuleWithoutTermuxFieldsUsesDefaults() {
        val decoded = Json.decodeFromString(
            Automation.serializer(),
            """{"id":"termux","name":"Test rule","createdAt":1}""",
        )
        assertThat(decoded).isEqualTo(rule)
    }
}
