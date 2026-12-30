package com.flowpilot.app.actions

import android.app.Activity
import android.app.ForegroundServiceStartNotAllowedException
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.diagnostics.ReasonCode
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal object TermuxAccess {
    const val PACKAGE = "com.termux"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"

    private const val RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val SERVICE = "com.termux.app.RunCommandService"

    enum class Status { NOT_INSTALLED, UNSUPPORTED, PERMISSION_MISSING, READY }

    fun commandIntent(): Intent = Intent(RUN_COMMAND).setClassName(PACKAGE, SERVICE)

    fun status(context: Context): Status {
        val packages = context.packageManager
        val app = try {
            packages.getApplicationInfo(PACKAGE, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return Status.NOT_INSTALLED
        }
        if (!app.enabled) return Status.NOT_INSTALLED

        val permission = try {
            packages.getPermissionInfo(PERMISSION, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return Status.UNSUPPORTED
        }
        if (permission.packageName != PACKAGE ||
            packages.resolveService(commandIntent(), 0)?.serviceInfo?.exported != true
        ) return Status.UNSUPPORTED

        return if (context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            Status.READY
        } else {
            Status.PERMISSION_MISSING
        }
    }
}

internal data class TermuxResult(val error: Int?, val exitCode: Int?) {
    fun toActionResult(): ActionResult = when {
        error != Activity.RESULT_OK || exitCode == null ->
            ActionResult(false, "Termux refused the request or could not start the command", reasonCode = ReasonCode.TERMUX_REFUSED)
        exitCode != 0 ->
            ActionResult(false, "Termux command exited with an error", reasonCode = ReasonCode.TERMUX_COMMAND_FAILED, detail = "exitCode=$exitCode")
        else -> ActionResult(true, "Termux command completed", resultCode = ActionResultCode.COMPLETED)
    }
}

/** Retry only when Android explicitly rejected the foreground start before dispatch. */
internal fun startTermuxService(context: Context, request: Intent): Boolean = try {
    context.startForegroundService(request) != null
} catch (e: IllegalStateException) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || e !is ForegroundServiceStartNotAllowedException) throw e
    context.startService(request) != null
}

/** Only transient, sanitized result codes cross this receiver. */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        val result = pending.remove(id) ?: return
        val codes = try {
            val bundle = intent.getBundleExtra("result")
            TermuxResult(
                bundle?.takeIf { it.containsKey("err") }?.getInt("err", Int.MIN_VALUE),
                bundle?.takeIf { it.containsKey("exitCode") }?.getInt("exitCode", Int.MIN_VALUE)
                    ?.takeUnless { it == Int.MIN_VALUE },
            )
        } catch (_: RuntimeException) {
            TermuxResult(null, null)
        }
        result.complete(codes)
    }

    companion object {
        internal val pending = ConcurrentHashMap<String, CompletableDeferred<TermuxResult>>()
    }
}

internal class TermuxExecutor(
    private val context: Context,
    private val preferences: suspend () -> TermuxPreferences = {
        AutomationRepository(context).termuxPreferences.first()
    },
) : ActionExecutor {
    override val supportedTypes = setOf(ActionType.RUN_TERMUX_COMMAND)

    override fun execute(action: ActionType, parameters: ActionParameters) =
        ActionResult(false, "Termux commands require asynchronous execution", reasonCode = ReasonCode.UNSUPPORTED_ACTION)

    override suspend fun executeAsync(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action !in supportedTypes) return execute(action, parameters)
        preferences().rejection(parameters.termuxRemoteTokenMatched)?.let {
            return ActionResult(false, it.description, reasonCode = it)
        }
        accessFailure()?.let { return it }
        val command = parameters.termux
        val arguments = parameters.termuxArguments
        if (arguments == null) {
            return ActionResult(false, "Invalid Termux command configuration", reasonCode = ReasonCode.INVALID_INPUT)
        }
        val id = UUID.randomUUID().toString()
        val receiver = Intent(context, TermuxResultReceiver::class.java)
            .setData(Uri.fromParts("flowpilot-termux-result", id, null))
        val flags = PendingIntent.FLAG_ONE_SHOT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val callback = PendingIntent.getBroadcast(context, 0, receiver, flags)
        val result = CompletableDeferred<TermuxResult>()
        TermuxResultReceiver.pending[id] = result
        try {
            val request = TermuxAccess.commandIntent()
                .putExtra("com.termux.RUN_COMMAND_PATH", TermuxArguments.executable(command))
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arguments.toTypedArray())
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", command.background)
                .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", callback)
            val workingDirectory = TermuxArguments.workingDirectory(command)
            if (workingDirectory.isNotEmpty()) {
                request.putExtra("com.termux.RUN_COMMAND_WORKDIR", workingDirectory)
            }
            if (!startTermuxService(context, request)) return refused()
            return withTimeoutOrNull(3_000) { result.await().toActionResult() }
                ?: ActionResult(true, "Termux accepted the request; completion unverified", ActionResultCode.REQUEST_UNVERIFIED)
        } catch (_: SecurityException) {
            return accessFailure() ?: refused()
        } catch (_: IllegalStateException) {
            return refused()
        } finally {
            TermuxResultReceiver.pending.remove(id)
            callback.cancel()
        }
    }

    private fun accessFailure(): ActionResult? {
        val reason = when (TermuxAccess.status(context)) {
            TermuxAccess.Status.NOT_INSTALLED -> ReasonCode.TERMUX_NOT_INSTALLED
            TermuxAccess.Status.UNSUPPORTED -> ReasonCode.TERMUX_UNSUPPORTED
            TermuxAccess.Status.PERMISSION_MISSING -> ReasonCode.TERMUX_PERMISSION_MISSING
            TermuxAccess.Status.READY -> return null
        }
        val resultCode = ActionResultCode.PERMISSION_REQUIRED.takeIf { reason == ReasonCode.TERMUX_PERMISSION_MISSING }
        return ActionResult(false, reason.description, resultCode, reasonCode = reason)
    }

    private fun refused() = ActionResult(false, "Termux did not accept the request", reasonCode = ReasonCode.TERMUX_REFUSED)
}
