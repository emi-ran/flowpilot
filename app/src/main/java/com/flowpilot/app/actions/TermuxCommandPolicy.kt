package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TermuxCommand
import com.flowpilot.app.diagnostics.ReasonCode

internal data class TermuxPreferences(val enabled: Boolean = false, val remote: Boolean = false) {
    fun rejection(remoteTokenMatched: Boolean?): ReasonCode? = when {
        !enabled -> ReasonCode.TERMUX_DISABLED
        remoteTokenMatched != null && (!remote || !remoteTokenMatched) -> ReasonCode.TERMUX_REMOTE_DENIED
        else -> null
    }

    fun rejectsRuleEnable(rule: Automation, remoteTokenMatched: Boolean): Boolean {
        val actions = rule.effectiveActions + rule.flow?.elseActions.orEmpty()
        if (ActionType.RUN_TERMUX_COMMAND in actions) return rejection(remoteTokenMatched) != null
        // A JSON action can dispatch Termux later from its own template and token.
        return enabled && remote && !remoteTokenMatched && ActionType.EXECUTE_JSON_COMMAND in actions
    }
}

internal object TermuxArguments {
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"
    private const val MAX_PATH = 1024
    private const val MAX_ARGUMENTS = 64
    private const val MAX_RENDERED_LENGTH = 16_384

    private fun validPath(path: String): Boolean =
        path.length in 1..MAX_PATH &&
            (path.startsWith("/") || path.startsWith("~/") || path.startsWith("\$PREFIX/")) &&
            !path.contains("\${") && path.none { it.isISOControl() }

    private fun lines(arguments: String): List<String> =
        if (arguments.isEmpty()) emptyList() else arguments.lines().let { lines ->
            if (lines.last().isEmpty()) lines.dropLast(1) else lines
        }

    fun executable(command: TermuxCommand): String = if (command.usesAdvanced) command.path else BASH

    fun workingDirectory(command: TermuxCommand): String =
        if (command.usesAdvanced) command.workingDirectory else TERMUX_HOME

    fun isValid(command: TermuxCommand): Boolean =
        command.command.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH &&
            command.arguments.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH &&
            command.path.length <= MAX_PATH && command.workingDirectory.length <= MAX_PATH &&
            command.privateFields().none { '\u0000' in it } &&
            if (command.usesAdvanced) {
                validPath(command.path) &&
                    (command.workingDirectory.isEmpty() || validPath(command.workingDirectory)) &&
                    lines(command.arguments).size <= MAX_ARGUMENTS
            } else {
                command.command.isNotBlank()
            }

    fun resolve(command: TermuxCommand, render: (String) -> String = { it }): List<String>? {
        if (!isValid(command)) return null
        if (!command.usesAdvanced) return listOf("-c", command.command)
        return lines(command.arguments).map(render).takeIf { args ->
            args.sumOf { it.length } <= MAX_RENDERED_LENGTH &&
                args.all { it.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH && '\u0000' !in it }
        }
    }
}
