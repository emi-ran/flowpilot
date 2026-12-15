package com.flowpilot.app.engine

import android.content.Context
import com.flowpilot.app.actions.PendingRevert
import com.flowpilot.app.actions.PendingRevertStore
import com.flowpilot.app.actions.VariableStore
import com.flowpilot.app.data.AutomationRepository

/** Applies due "revert after N minutes" entries; called from the engine poll loop. */
class RevertProcessor(
    context: Context,
    private val reverts: PendingRevertStore = PendingRevertStore(context),
    private val variables: VariableStore = VariableStore(context),
    private val repository: AutomationRepository = AutomationRepository(context.applicationContext),
) {
    suspend fun runDue(nowMs: Long = System.currentTimeMillis()) {
        for (entry in reverts.takeDue(nowMs)) {
            when (entry.kind) {
                PendingRevert.Kind.VARIABLE ->
                    if (entry.previous == null) variables.remove(entry.target) else variables.set(entry.target, entry.previous)
                PendingRevert.Kind.RULE_ENABLED ->
                    repository.setEnabled(entry.target, entry.previous == "true")
            }
        }
    }
}
