package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.diagnostics.DiagnosticText
import com.flowpilot.app.diagnostics.ReasonCode

/** Per-run, in-memory result; command IDs and payloads are never part of history records. */
internal data class CommandOutcome(
    val success: Boolean,
    val status: String,
    val message: String,
    val id: String = "",
    val reasonCode: ReasonCode? = null,
    val detail: String? = null,
    val diagnostic: ActionDiagnostic? = null,
    val resultCode: ActionResultCode? = null,
) {
    /** The single mapping from a command outcome to the history-facing action result. */
    fun toActionResult(): ActionResult = ActionResult(
        success = success,
        message = message,
        resultCode = resultCode ?: when {
            status == "unverified" -> ActionResultCode.REQUEST_UNVERIFIED
            success -> ActionResultCode.JSON_CONFIRMED
            else -> null
        },
        diagnostic = diagnostic,
        reasonCode = reasonCode,
        detail = detail,
    )

    fun applyTo(context: TemplateContext): TemplateContext = context.copy(
        values = context.values + mapOf(
            "command.success" to if (status == "unverified") "" else success.toString(),
            "command.status" to status,
            "command.message" to message,
            "command.id" to id,
            "command.result" to message,
        ),
    )
}

/** Dispatches only parsed actions and replaces executor messages with payload-free outcomes. */
internal object JsonCommandExecution {
    suspend fun execute(
        input: String,
        expectedToken: String = "",
        createRule: (suspend (Automation) -> Unit)? = null,
        dispatch: suspend (ActionType, ActionParameters) -> ActionResult,
    ): CommandOutcome = when (val parsed = JsonCommandParser.parse(input)) {
        is JsonCommandParser.Result.Error -> CommandOutcome(
            false, "invalid_command", "Invalid or unsupported command",
            reasonCode = when (parsed.reason) {
                JsonCommandParser.ErrorReason.INVALID_JSON -> ReasonCode.JSON_PARSE_ERROR
                JsonCommandParser.ErrorReason.INPUT_TOO_LARGE -> ReasonCode.JSON_INPUT_TOO_LARGE
                JsonCommandParser.ErrorReason.INVALID_SCHEMA -> ReasonCode.JSON_INVALID_SCHEMA
                JsonCommandParser.ErrorReason.UNSUPPORTED_VERSION -> ReasonCode.JSON_UNSUPPORTED_VERSION
                JsonCommandParser.ErrorReason.UNSUPPORTED_ACTION -> ReasonCode.JSON_UNSUPPORTED_ACTION
                JsonCommandParser.ErrorReason.INVALID_PARAMETERS -> ReasonCode.JSON_INVALID_PARAMETERS
            },
            detail = "parser=" + parsed.reason.name + (parsed.field?.let { ", field=$it" } ?: ""),
        )
        is JsonCommandParser.Result.CreateRule -> when {
            !JsonCommandToken.isAuthorized(expectedToken, parsed.token) ->
                CommandOutcome(
                    false, "unauthorized", "Command not authorized", parsed.id.orEmpty(),
                    reasonCode = ReasonCode.JSON_UNAUTHORIZED,
                    detail = "nestedAction=CREATE_RULE, unauthorized=token_mismatch",
                )
            createRule == null -> CommandOutcome(false, "execution_failed", "Command execution failed", parsed.id.orEmpty(), ReasonCode.JSON_DISPATCH_FAILED, "nestedAction=CREATE_RULE")
            else -> try {
                createRule(parsed.rule.copy(enabled = false))
                CommandOutcome(true, "success", "Rule created (disabled)", parsed.id.orEmpty(), detail = "nestedAction=CREATE_RULE")
            } catch (ce: java.util.concurrent.CancellationException) {
                throw ce
            } catch (_: IllegalArgumentException) {
                CommandOutcome(false, "invalid_command", "Invalid or unsupported command", parsed.id.orEmpty(), ReasonCode.JSON_INVALID_PARAMETERS, "parser=INVALID_PARAMETERS, field=rule")
            } catch (e: Exception) {
                CommandOutcome(false, "execution_failed", "Command execution failed", parsed.id.orEmpty(), ReasonCode.JSON_DISPATCH_FAILED, "nestedAction=CREATE_RULE, exception=${e.javaClass.simpleName}")
            }
        }
        is JsonCommandParser.Result.Success -> if (!JsonCommandToken.isAuthorized(expectedToken, parsed.token)) {
            CommandOutcome(
                false, "unauthorized", "Command not authorized", parsed.id.orEmpty(),
                reasonCode = ReasonCode.JSON_UNAUTHORIZED,
                detail = "nestedAction=${parsed.action.name}, unauthorized=token_mismatch",
            )
        } else {
            val parameters = if (parsed.action == ActionType.RUN_TERMUX_COMMAND || parsed.action == ActionType.SET_RULE_ENABLED) {
                // The token check above passed. Blank expected tokens never grant Termux access.
                parsed.parameters.copy(termuxRemoteTokenMatched = expectedToken.isNotBlank())
            } else parsed.parameters
            val result = dispatch(parsed.action, parameters)
            val alreadyInState = result.success && (
                result.resultCode == ActionResultCode.ALREADY_IN_STATE ||
                    result.reasonCode == ReasonCode.ALREADY_IN_STATE
                )
            val status = when {
                result.success && result.resultCode == ActionResultCode.REQUEST_UNVERIFIED -> "unverified"
                result.success -> "success"
                result.resultCode == ActionResultCode.PERMISSION_REQUIRED || result.diagnostic?.reason in permissionDiagnostics -> "permission_required"
                else -> "execution_failed"
            }
            val message = when {
                !result.success && status == "permission_required" -> "Permission required"
                !result.success -> "Command execution failed"
                status == "unverified" -> "Request sent; outcome not verified"
                alreadyInState -> "Already in that state"
                else -> "Command completed"
            }
            val nestedReason = if (result.success) null else
                result.reasonCode ?: ReasonCode.derive(false, result.resultCode, result.diagnostic?.reason)
            val reason = when {
                alreadyInState -> ReasonCode.ALREADY_IN_STATE
                result.success && status == "unverified" -> ReasonCode.REQUEST_UNVERIFIED
                result.success -> null
                // Permission/runtime-capability causes stay specific so the suggested fix is actionable.
                nestedReason != null && nestedReason != ReasonCode.UNKNOWN -> nestedReason
                else -> ReasonCode.JSON_DISPATCH_FAILED
            }
            val safeNestedDetail = DiagnosticText.sanitize(result.detail, 120)
            val detailParts = buildList {
                add("nestedAction=${parsed.action.name}")
                if (!result.success) add("nestedReason=${(nestedReason ?: ReasonCode.UNKNOWN).name}")
                if (safeNestedDetail != null) add(safeNestedDetail)
            }
            val resultCode = when {
                alreadyInState -> ActionResultCode.ALREADY_IN_STATE
                status == "unverified" -> ActionResultCode.REQUEST_UNVERIFIED
                result.success -> ActionResultCode.JSON_CONFIRMED
                else -> null
            }
            CommandOutcome(
                result.success,
                status,
                message,
                parsed.id.orEmpty(),
                reason,
                detailParts.joinToString(", "),
                diagnostic = result.diagnostic,
                resultCode = resultCode,
            )
        }
    }

    private val permissionDiagnostics = setOf(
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
}
