package com.flowpilot.app.engine

import android.content.Context
import com.flowpilot.app.actions.PendingRevert
import com.flowpilot.app.actions.PendingRevertStore
import com.flowpilot.app.actions.VariableStore
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.ExecutionHistoryEntry
import com.flowpilot.app.data.model.ExecutionStatus
import com.flowpilot.app.diagnostics.ReasonCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Applies due "revert after N minutes" entries; called from the engine poll loop. */
class RevertProcessor(
    context: Context,
    private val reverts: PendingRevertStore = PendingRevertStore(context),
    private val variables: VariableStore = VariableStore(context),
    private val repository: AutomationRepository = AutomationRepository(context.applicationContext),
) {
    suspend fun runDue(nowMs: Long = System.currentTimeMillis()) {
        val due = reverts.takeDue(nowMs)
        if (due.isEmpty()) return
        for (entry in due) {
            when (entry.kind) {
                PendingRevert.Kind.VARIABLE -> {
                    val baseDetail = "revertKind=VARIABLE, target=${entry.target}"
                    val entryOutcome = try {
                        val ok = if (entry.previous == null) {
                            variables.remove(entry.target)
                            true
                        } else {
                            variables.set(entry.target, entry.previous)
                        }
                        if (ok) {
                            ExecutionHistoryEntry.create(
                                ruleId = "revert:variable:${entry.target}",
                                ruleName = "Revert · Variable",
                                trigger = "REVERT",
                                timestamp = nowMs,
                                actions = emptyList(),
                                detail = baseDetail,
                                statusOverride = ExecutionStatus.SUCCESS,
                            )
                        } else {
                            ExecutionHistoryEntry.create(
                                ruleId = "revert:variable:${entry.target}",
                                ruleName = "Revert · Variable",
                                trigger = "REVERT",
                                timestamp = nowMs,
                                actions = emptyList(),
                                reasonCode = ReasonCode.SYSTEM_COMMAND_FAILED.name,
                                detail = baseDetail,
                                statusOverride = ExecutionStatus.FAILURE,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        ExecutionHistoryEntry.create(
                            ruleId = "revert:variable:${entry.target}",
                            ruleName = "Revert · Variable",
                            trigger = "REVERT",
                            timestamp = nowMs,
                            actions = emptyList(),
                            reasonCode = ReasonCode.UNEXPECTED_EXCEPTION.name,
                            detail = "$baseDetail, exception=${e.javaClass.simpleName}",
                            statusOverride = ExecutionStatus.FAILURE,
                        )
                    }
                    repository.appendHistory(entryOutcome)
                }
                PendingRevert.Kind.RULE_ENABLED -> {
                    val targetEnabled = entry.previous == "true"
                    val baseDetail = "revertKind=RULE_ENABLED, enabled=$targetEnabled"
                    val ruleName = try {
                        repository.automations.first().firstOrNull { it.id == entry.target }?.normalizedName
                    } catch (_: Exception) {
                        null
                    }
                    val displayName = if (ruleName.isNullOrBlank()) "Revert · Rule" else "Revert · $ruleName"
                    val entryOutcome = try {
                        val applied = repository.setEnabledChecked(entry.target, targetEnabled, entry.termuxRemoteTokenMatched)
                        ExecutionHistoryEntry.create(
                            ruleId = entry.target,
                            ruleName = displayName,
                            trigger = "REVERT",
                            timestamp = nowMs,
                            actions = emptyList(),
                            detail = baseDetail,
                            reasonCode = if (applied) null else ReasonCode.TERMUX_REMOTE_DENIED.name,
                            statusOverride = if (applied) ExecutionStatus.SUCCESS else ExecutionStatus.FAILURE,
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        ExecutionHistoryEntry.create(
                            ruleId = entry.target,
                            ruleName = displayName,
                            trigger = "REVERT",
                            timestamp = nowMs,
                            actions = emptyList(),
                            reasonCode = ReasonCode.UNEXPECTED_EXCEPTION.name,
                            detail = "$baseDetail, exception=${e.javaClass.simpleName}",
                            statusOverride = ExecutionStatus.FAILURE,
                        )
                    }
                    repository.appendHistory(entryOutcome)
                }
            }
        }
    }
}
