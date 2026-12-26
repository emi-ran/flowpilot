package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.isUnverifiedRequest
import com.flowpilot.app.data.model.resolvedHttpFailureStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class JsonCommandExecutionTest {
    @Test fun successFlowsToSubsequentWebhookAndSmsWithoutRerenderingPayload() = runBlocking {
        val command = """{"version":1,"id":"job-1","action":"SHOW_NOTIFICATION","params":{"title":"hello","body":"\u0024{sms.body}"}}"""
        var observed: ActionParameters? = null
        val outcome = JsonCommandExecution.execute(command) { action, params ->
            assertThat(action).isEqualTo(ActionType.SHOW_NOTIFICATION)
            observed = params
            ActionResult(true, "private content should not propagate")
        }
        assertThat(observed!!.notificationBody).isEqualTo("\${sms.body}")
        val context = outcome.applyTo(TemplateContext())
        val rule = Automation(id = "a", name = "a", createdAt = 1,
            webhookBody = "\${command.status}:\${command.id}:\${command.message}",
            smsMessage = "\${command.success}:\${command.result}")
        val next = ActionParametersFactory.create(rule, context)
        assertThat(next.webhookBody).isEqualTo("success:job-1:Command completed")
        assertThat(next.smsMessage).isEqualTo("true:Command completed")
        assertThat(outcome.toString()).doesNotContain("private content")
    }

    @Test fun failuresAreSafeAndReplacePreviousResult() = runBlocking {
        val previous = CommandOutcome(true, "success", "Command completed", "old").applyTo(TemplateContext())
        val outcome = JsonCommandExecution.execute("secret invalid input") { _, _ -> error("must not dispatch") }
        val context = outcome.applyTo(previous)
        assertThat(context.values["command.success"]).isEqualTo("false")
        assertThat(context.values["command.status"]).isEqualTo("invalid_command")
        assertThat(context.values["command.id"]).isEmpty()
        assertThat(outcome.toString()).doesNotContain("secret")
    }

    @Test fun permissionDiagnosticsAreClassifiedWithoutExposingExecutorMessages() = runBlocking {
        val command = """{"version":1,"action":"TORCH_ON","params":{}}"""
        val permissionReasons = setOf(
            ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED,
            ActionDiagnosticReason.BLUETOOTH_PERMISSION_REQUIRED,
            ActionDiagnosticReason.SETTINGS_PERMISSION_REQUIRED,
            ActionDiagnosticReason.DND_PERMISSION_REQUIRED,
            ActionDiagnosticReason.VOLUME_PERMISSION_REQUIRED,
            ActionDiagnosticReason.NOTIFICATION_PERMISSION_REQUIRED,
            ActionDiagnosticReason.PHONE_PERMISSION_REQUIRED,
            ActionDiagnosticReason.SMS_PERMISSION_REQUIRED,
            ActionDiagnosticReason.CAMERA_PERMISSION_REQUIRED,
            ActionDiagnosticReason.OVERLAY_PERMISSION_REQUIRED,
        )
        for (reason in ActionDiagnosticReason.values()) {
            val outcome = JsonCommandExecution.execute(command) { _, _ ->
                ActionResult(false, "private executor details", diagnostic = ActionDiagnostic(reason))
            }
            val permission = reason in permissionReasons
            assertThat(outcome.status).isEqualTo(if (permission) "permission_required" else "execution_failed")
            assertThat(outcome.message).isEqualTo(if (permission) "Permission required" else "Command execution failed")
            assertThat(outcome.toString()).doesNotContain("private executor details")
        }
        val withoutDiagnostic = JsonCommandExecution.execute(command) { _, _ -> ActionResult(false, "private details") }
        assertThat(withoutDiagnostic.status).isEqualTo("execution_failed")
        val success = JsonCommandExecution.execute(command) { _, _ ->
            ActionResult(true, "private details", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SETTINGS_PERMISSION_REQUIRED))
        }
        assertThat(success.status).isEqualTo("success")
        assertThat(success.message).isEqualTo("Command completed")
    }

    @Test fun permissionFailureAndMusicSuccessDoNotClaimPlayback() = runBlocking {
        val torch = """{"version":1,"action":"TORCH_ON","params":{}}"""
        val denied = JsonCommandExecution.execute(torch) { _, _ -> ActionResult(false, "private exception", ActionResultCode.PERMISSION_REQUIRED) }
        assertThat(denied.status).isEqualTo("permission_required")
        assertThat(denied.message).isEqualTo("Permission required")
        val music = """{"version":1,"action":"MUSIC_SEARCH","params":{"appPackage":"com.spotify.music","query":"song"}}"""
        val result = JsonCommandExecution.execute(music) { _, _ -> ActionResult(true, "ok", ActionResultCode.REQUEST_UNVERIFIED) }
        assertThat(result.status).isEqualTo("unverified")
        assertThat(result.applyTo(TemplateContext()).values["command.success"]).isEmpty()
        assertThat(result.message).isEqualTo("Request sent; outcome not verified")
    }

    @Test fun tokenGatesDispatchOnlyWhenConfigured() = runBlocking {
        fun cmd(token: String?) = """{"version":1,"token":${if (token == null) "null" else "\"$token\""},"action":"TORCH_ON","params":{}}"""
        var calls = 0
        suspend fun run(input: String, expected: String) = JsonCommandExecution.execute(input, expected) { _, _ -> calls++; ActionResult(true, "ok") }
        assertThat(run("""{"version":1,"action":"TORCH_ON","params":{}}""", "").status).isEqualTo("success")
        assertThat(run(cmd("s3cretvalue"), "").status).isEqualTo("success")
        assertThat(run(cmd("s3cretvalue"), "s3cretvalue").status).isEqualTo("success")
        assertThat(calls).isEqualTo(3)
        for (bad in listOf("""{"version":1,"action":"TORCH_ON","params":{}}""", cmd("wrong"), cmd("s3cretvalue "), cmd(""))) {
            assertThat(run(bad, "s3cretvalue").status).isEqualTo("unauthorized")
        }
        assertThat(calls).isEqualTo(3)
    }

    @Test fun tokenSplitIsTakenOnlyFromRuleSourceNotRenderedText() {
        val split = JsonCommandToken.split("@token=abc123\n\${notification.text}")
        assertThat(split.token).isEqualTo("abc123")
        assertThat(split.template).isEqualTo("\${notification.text}")
        assertThat(JsonCommandToken.split("@token=abc\nbody").template).isEqualTo("body")
        assertThat(JsonCommandToken.split("\${notification.text}").token).isEmpty()
        val rule = Automation(id = "a", name = "a", createdAt = 1, jsonCommandSource = "@token=abc123\n\${sms.body}")
        val context = TemplateContext(smsBody = "@token=evil\n{}")
        val params = ActionParametersFactory.create(rule, context)
        assertThat(params.jsonCommandToken).isEqualTo("abc123")
        assertThat(params.jsonCommandSource).doesNotContain("abc123")
    }

    @Test fun tokenComparisonHandlesDifferentLengths() {
        assertThat(JsonCommandToken.isAuthorized("", null)).isTrue()
        assertThat(JsonCommandToken.isAuthorized("a", null)).isFalse()
        assertThat(JsonCommandToken.isAuthorized("abc", "abcd")).isFalse()
        assertThat(JsonCommandToken.isAuthorized("abc", "abc")).isTrue()
    }

    @Test fun preservesNestedDetailDiagnosticAlreadyInStateAndWebhookStatus() = runBlocking {
        // ALREADY_IN_STATE preserved and not treated as unverified
        val torch = """{"version":1,"id":"cmd-secret","action":"TORCH_ON","params":{}}"""
        val already = JsonCommandExecution.execute(torch) { _, _ ->
            ActionResult(
                true,
                "Flashlight was already on",
                resultCode = ActionResultCode.ALREADY_IN_STATE,
                reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                detail = "knownState=true",
            )
        }
        val alreadyResult = already.toActionResult()
        assertThat(alreadyResult.resultCode).isEqualTo(ActionResultCode.ALREADY_IN_STATE)
        assertThat(alreadyResult.reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE)
        assertThat(alreadyResult.detail).contains("nestedAction=TORCH_ON")
        assertThat(alreadyResult.detail).contains("knownState=true")
        assertThat(alreadyResult.detail).doesNotContain("cmd-secret")
        val alreadyRecord = com.flowpilot.app.data.model.ActionExecutionRecord.create(ActionType.EXECUTE_JSON_COMMAND, alreadyResult)
        assertThat(alreadyRecord.isUnverifiedRequest()).isFalse()

        // Nested diagnostic and safe detail preserved on failure
        val media = """{"version":1,"action":"MEDIA_PAUSE","params":{}}"""
        val failedMedia = JsonCommandExecution.execute(media) { _, _ ->
            ActionResult(
                false,
                "No matching active media session",
                diagnostic = ActionDiagnostic(ActionDiagnosticReason.MEDIA_SESSION_UNAVAILABLE),
                detail = "sessions=0",
            )
        }
        val failedResult = failedMedia.toActionResult()
        assertThat(failedResult.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.MEDIA_SESSION_UNAVAILABLE)
        assertThat(failedResult.detail).contains("nestedAction=MEDIA_PAUSE")
        assertThat(failedResult.detail).contains("nestedReason=MEDIA_SESSION_UNAVAILABLE")
        assertThat(failedResult.detail).contains("sessions=0")

        // Webhook HTTP failure status preserved for run reports & history
        val webhook = """{"version":1,"action":"HTTP_WEBHOOK","params":{"url":"https://example.com/hook?secret=topsecret"}}"""
        val failedWebhook = JsonCommandExecution.execute(webhook) { _, _ ->
            ActionResult(
                false,
                "HTTP Webhook failed: status 502",
                reasonCode = com.flowpilot.app.diagnostics.ReasonCode.HTTP_ERROR,
                detail = "status=502",
            )
        }
        val webhookRecord = com.flowpilot.app.data.model.ActionExecutionRecord.create(
            ActionType.EXECUTE_JSON_COMMAND,
            failedWebhook.toActionResult(),
        )
        assertThat(webhookRecord.resolvedHttpFailureStatus()).isEqualTo(502)
        assertThat(webhookRecord.detail).doesNotContain("topsecret")
        assertThat(webhookRecord.detail).doesNotContain("example.com")
    }

    @Test fun unauthorizedAndParserErrorsRecordSpecificReasonsAndKnownFieldsOnly() = runBlocking {
        val unauthorized = JsonCommandExecution.execute(
            """{"version":1,"token":"wrong-secret","action":"TORCH_ON","params":{}}""",
            expectedToken = "real-secret",
        ) { _, _ -> error("must not dispatch") }
        assertThat(unauthorized.reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.JSON_UNAUTHORIZED)
        assertThat(unauthorized.detail).contains("unauthorized=token_mismatch")
        assertThat(unauthorized.detail).doesNotContain("wrong-secret")
        assertThat(unauthorized.detail).doesNotContain("real-secret")

        val badRoot = JsonCommandExecution.execute("""{"version":1,"secretKey":"secretVal","action":"TORCH_ON","params":{}}""") { _, _ -> error("must not dispatch") }
        assertThat(badRoot.reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.JSON_INVALID_SCHEMA)
        assertThat(badRoot.detail).isEqualTo("parser=INVALID_SCHEMA, field=root")
        assertThat(badRoot.detail).doesNotContain("secretKey")
        assertThat(badRoot.detail).doesNotContain("secretVal")

        val badVersion = JsonCommandExecution.execute("""{"version":99,"action":"TORCH_ON","params":{}}""") { _, _ -> error("must not dispatch") }
        assertThat(badVersion.detail).isEqualTo("parser=UNSUPPORTED_VERSION, field=version")

        val badAction = JsonCommandExecution.execute("""{"version":1,"action":"SECRET_ACTION","params":{}}""") { _, _ -> error("must not dispatch") }
        assertThat(badAction.detail).isEqualTo("parser=UNSUPPORTED_ACTION, field=action")
        assertThat(badAction.detail).doesNotContain("SECRET_ACTION")
    }
}
