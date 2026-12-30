package com.flowpilot.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class TermuxCommand(
    val path: String = "",
    val arguments: String = "",
    val workingDirectory: String = "",
    val background: Boolean = true,
    val command: String = "",
    val advanced: Boolean? = null,
) {
    // Older rules have no saved mode. A configured path selects Advanced for those rules.
    internal val usesAdvanced: Boolean get() = advanced ?: (path.isNotEmpty() && command.isEmpty())

    internal fun privateFields() = listOf(path, arguments, workingDirectory, command)

    internal fun mapPrivateFields(transform: (String) -> String) = copy(
        path = transform(path),
        arguments = transform(arguments),
        workingDirectory = transform(workingDirectory),
        command = transform(command),
    )
}
