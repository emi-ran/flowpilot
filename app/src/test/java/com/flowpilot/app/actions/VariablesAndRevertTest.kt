package com.flowpilot.app.actions

import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.engine.RevertProcessor
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.engine.LiveSystemState
import com.flowpilot.app.engine.RuleEvaluator
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VariablesAndRevertTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun variableStoreValidatesAndRoundTrips() {
        val store = VariableStore(context)
        assertThat(store.set("home mode", "x")).isFalse()
        assertThat(store.set("home_mode", "on")).isTrue()
        assertThat(store.get("home_mode")).isEqualTo("on")
        assertThat(store.all()).containsEntry("home_mode", "on")
        store.remove("home_mode")
        assertThat(store.get("home_mode")).isNull()
    }

    @Test fun setVariableSchedulesRevertToPreviousValue() {
        val store = VariableStore(context)
        val reverts = PendingRevertStore(context)
        store.set("mode", "day")
        var now = 1_000L
        val executor = VariableExecutor(context, store, reverts) { now }
        val result = executor.execute(ActionType.SET_VARIABLE, ActionParameters(variableName = "mode", variableValue = "night", revertAfterMinutes = 5))
        assertThat(result.success).isTrue()
        assertThat(store.get("mode")).isEqualTo("night")
        assertThat(reverts.takeDue(now + 299_999)).isEmpty()
        val due = reverts.takeDue(now + 300_000)
        assertThat(due).hasSize(1)
        assertThat(due.single().previous).isEqualTo("day")
    }

    @Test fun secondRevertKeepsOriginalPreviousValue() {
        val reverts = PendingRevertStore(context)
        reverts.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "v", "orig", 10))
        reverts.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "v", "mid", 20))
        val all = reverts.all()
        assertThat(all).hasSize(1)
        assertThat(all.single().previous).isEqualTo("orig")
        assertThat(all.single().dueAtMs).isEqualTo(20)
    }

    @Test fun invalidVariableIsRejected() {
        val result = VariableExecutor(context).execute(ActionType.SET_VARIABLE, ActionParameters(variableName = "bad name", variableValue = "x"))
        assertThat(result.success).isFalse()
    }

    @Test fun variableEqualsCondition() {
        val c = RuleCondition(ConditionType.VARIABLE_EQUALS, variableName = "mode", variableValue = "night")
        fun m(vars: Map<String, String>?) = RuleEvaluator.matchesConditions(listOf(c), LiveSystemState(variables = vars))
        assertThat(m(mapOf("mode" to "night"))).isTrue()
        assertThat(m(mapOf("mode" to "day"))).isFalse()
        assertThat(m(emptyMap())).isFalse()
        assertThat(m(null)).isFalse()
    }

    @Test fun appInForegroundCondition() {
        val c = RuleCondition(ConditionType.APP_IN_FOREGROUND, appPackage = "com.example.app")
        fun m(pkg: String?) = RuleEvaluator.matchesConditions(listOf(c), LiveSystemState(foregroundPackage = pkg))
        assertThat(m("com.example.app")).isTrue()
        assertThat(m("com.other")).isFalse()
        assertThat(m(null)).isFalse()
        assertThat(RuleEvaluator.matchesConditions(listOf(RuleCondition(ConditionType.APP_IN_FOREGROUND)), LiveSystemState(foregroundPackage = ""))).isFalse()
    }

    @Test fun jsonParsesVariableAndRuleCommands() {
        val v = JsonCommandParser.parse("""{"version":1,"action":"SET_VARIABLE","params":{"name":"mode","value":"night","revertAfterMinutes":30}}""")
        val ok = v as JsonCommandParser.Result.Success
        assertThat(ok.parameters.variableName).isEqualTo("mode")
        assertThat(ok.parameters.revertAfterMinutes).isEqualTo(30)
        val r = JsonCommandParser.parse("""{"version":1,"action":"SET_RULE_ENABLED","params":{"ruleName":"Night","enabled":false}}""") as JsonCommandParser.Result.Success
        assertThat(r.parameters.targetRuleEnabled).isFalse()
        assertThat(JsonCommandParser.parse("""{"version":1,"action":"SET_RULE_ENABLED","params":{"ruleName":"Night","enabled":"no"}}""")).isInstanceOf(JsonCommandParser.Result.Error::class.java)
        assertThat(JsonCommandParser.parse("""{"version":1,"action":"SET_VARIABLE","params":{"name":"bad name","value":"x"}}""")).isInstanceOf(JsonCommandParser.Result.Error::class.java)
    }

    @Test fun explainSkipReportsCooldownOrFirstFailingConditionWithoutValues() {
        val coolingRule = com.flowpilot.app.data.model.Automation(
            id = "r1", name = "Cool", createdAt = 1,
            cooldownMinutes = 10, lastTriggeredAt = 1_000L,
        )
        val cooldownSkip = RuleEvaluator.explainSkip(coolingRule, LiveSystemState(), nowMs = 2_000L)
        assertThat(cooldownSkip?.reason).isEqualTo(com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_COOLDOWN)
        assertThat(cooldownSkip?.conditionType).isNull()

        val condRule = com.flowpilot.app.data.model.Automation(
            id = "r2", name = "Wifi rule", createdAt = 1,
            conditions = listOf(
                RuleCondition(ConditionType.SCREEN_ON),
                RuleCondition(ConditionType.WIFI_CONNECTED, wifiSsid = "SuperSecretWifi"),
            ),
        )
        val condSkip = RuleEvaluator.explainSkip(condRule, LiveSystemState(isScreenOn = true, connectedWifiSsid = "OtherWifi"), nowMs = 2_000L)
        assertThat(condSkip?.reason).isEqualTo(com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_CONDITION_NOT_MET)
        assertThat(condSkip?.conditionType).isEqualTo(ConditionType.WIFI_CONNECTED)
        assertThat(condSkip?.conditionIndex).isEqualTo(2)
        assertThat(condSkip.toString()).doesNotContain("SuperSecretWifi")
        assertThat(condSkip.toString()).doesNotContain("OtherWifi")
    }

    @Test fun revertProcessorRecordsHistoryWithoutVariableValue() = kotlinx.coroutines.runBlocking {
        val store = VariableStore(context)
        val reverts = PendingRevertStore(context)
        val repo = com.flowpilot.app.data.AutomationRepository(context)
        store.set("secret_mode", "current")
        reverts.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "secret_mode", "top-secret-value", 1_000L))

        com.flowpilot.app.engine.RevertProcessor(context, reverts, store, repo).runDue(2_000L)

        assertThat(store.get("secret_mode")).isEqualTo("top-secret-value")
        val history = repo.executionHistory.first()
        val entry = history.first { it.trigger == "REVERT" }
        assertThat(entry.status).isEqualTo(com.flowpilot.app.data.model.ExecutionStatus.SUCCESS)
        assertThat(entry.detail).contains("revertKind=VARIABLE")
        assertThat(entry.detail).contains("target=secret_mode")
        assertThat(entry.detail).doesNotContain("top-secret-value")
        assertThat(entry.ruleName).doesNotContain("top-secret-value")
    }

    private suspend fun withRevertRule(
        action: ActionType,
        test: suspend (AutomationRepository, PendingRevertStore, Automation) -> Unit,
    ) {
        val repo = AutomationRepository(context)
        val original = repo.termuxPreferences.first()
        val history = repo.executionHistory.first()
        val reverts = PendingRevertStore(context)
        val prefs = context.getSharedPreferences("flowpilot_reverts", android.content.Context.MODE_PRIVATE)
        val originalReverts = prefs.getString("pending", null)
        val name = "Termux revert test ${java.util.UUID.randomUUID()}"
        try {
            prefs.edit().remove("pending").commit()
            val rule = repo.add(name, TriggerEvent.SCREEN_OFF, "", "", listOf(action))
            test(repo, reverts, rule)
        } finally {
            repo.deleteMany(repo.automations.first().filter { it.name == name }.map { it.id }.toSet())
            repo.clearHistory()
            for (entry in history.asReversed()) repo.appendHistory(entry)
            prefs.edit().putString("pending", originalReverts).commit()
            repo.setTermuxEnabled(original.enabled)
            repo.setTermuxRemoteEnabled(original.remote)
        }
    }

    @Test fun remoteRuleControlChecksTermuxAtEnableAndAgainAtRevert() = runBlocking {
        withRevertRule(ActionType.RUN_TERMUX_COMMAND) { repo, reverts, target ->
            val executor = RuleControlExecutor(context, repo, reverts) { 1_000L }
            repo.setEnabled(target.id, false)
            repo.setTermuxEnabled(true)
            repo.setTermuxRemoteEnabled(true)

            suspend fun set(enabled: Boolean, matched: Boolean, minutes: Int = 0) =
                executor.executeAsync(ActionType.SET_RULE_ENABLED, ActionParameters(
                    targetRuleName = target.name,
                    targetRuleEnabled = enabled,
                    revertAfterMinutes = minutes,
                    termuxRemoteTokenMatched = matched,
                ))

            assertThat(set(true, false).reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.TERMUX_REMOTE_DENIED)
            assertThat(set(true, true).success).isTrue()
            assertThat(set(false, false, 1).reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.TERMUX_REMOTE_DENIED)
            assertThat(set(false, true, 1).success).isTrue()
            repo.setTermuxRemoteEnabled(false)
            RevertProcessor(context, reverts, VariableStore(context), repo).runDue(61_000L)

            assertThat(repo.automations.first().single { it.id == target.id }.enabled).isFalse()
            assertThat(repo.executionHistory.first().first { it.trigger == "REVERT" }.reasonCode)
                .isEqualTo("TERMUX_REMOTE_DENIED")
        }
    }

    @Test fun localTemporaryDisableRevertsWithTermuxOff() = runBlocking {
        for (action in listOf(ActionType.RUN_TERMUX_COMMAND, ActionType.EXECUTE_JSON_COMMAND)) {
            withRevertRule(action) { repo, reverts, target ->
                repo.setTermuxEnabled(false)
                repo.setEnabled(target.id, true)
                val executor = RuleControlExecutor(context, repo, reverts) { 1_000L }
                val result = executor.executeAsync(ActionType.SET_RULE_ENABLED, ActionParameters(
                    targetRuleName = target.name,
                    targetRuleEnabled = false,
                    revertAfterMinutes = 1,
                ))

                assertThat(result.success).isTrue()
                assertThat(repo.automations.first().single { it.id == target.id }.enabled).isFalse()
                assertThat(PendingRevertStore(context).all().single { it.target == target.id }.termuxRemoteTokenMatched)
                    .isNull()
                RevertProcessor(context, reverts, VariableStore(context), repo).runDue(61_000L)
                assertThat(repo.automations.first().single { it.id == target.id }.enabled).isTrue()
            }
        }
    }

    @Test fun legacyRuleRevertWithoutAuthorizationKeyStillRestoresState() = runBlocking {
        withRevertRule(ActionType.RUN_TERMUX_COMMAND) { repo, reverts, target ->
            repo.setTermuxEnabled(false)
            repo.setEnabled(target.id, false)
            val prefs = context.getSharedPreferences("flowpilot_reverts", android.content.Context.MODE_PRIVATE)
            val pending = JSONArray(prefs.getString("pending", "[]") ?: "[]")
            pending.put(JSONObject().put("k", "RULE_ENABLED").put("t", target.id).put("p", "true").put("d", 1_000L))
            prefs.edit().putString("pending", pending.toString()).commit()

            assertThat(reverts.all().single { it.target == target.id }.termuxRemoteTokenMatched).isNull()
            RevertProcessor(context, reverts, VariableStore(context), repo).runDue(1_000L)
            assertThat(repo.automations.first().single { it.id == target.id }.enabled).isTrue()
        }
    }

    @Test fun replacingRevertKeepsRemoteGateAndOriginalTargetState() = runBlocking {
        withRevertRule(ActionType.RUN_TERMUX_COMMAND) { _, reverts, target ->
            val original = PendingRevert(PendingRevert.Kind.RULE_ENABLED, target.id, "true", 100L)
            reverts.schedule(original)
            reverts.schedule(original.copy(previous = "false", dueAtMs = 200L, termuxRemoteTokenMatched = false))
            reverts.schedule(original.copy(previous = "false", dueAtMs = 300L))
            val restored = PendingRevertStore(context).all().single { it.target == target.id }
            assertThat(restored.previous).isEqualTo("true")
            assertThat(restored.termuxRemoteTokenMatched).isFalse()
            assertThat(restored.dueAtMs).isEqualTo(300L)
        }
    }

    private class RecordingStartContext(base: android.content.Context, private val foregroundDenied: Boolean) : ContextWrapper(base) {
        val starts = mutableListOf<Pair<String, Intent>>()
        private val component = ComponentName("com.termux", "com.termux.app.RunCommandService")

        override fun startForegroundService(service: Intent): ComponentName {
            starts += "foreground" to service
            if (foregroundDenied) throw ForegroundServiceStartNotAllowedException("Test restriction")
            return component
        }

        override fun startService(service: Intent): ComponentName {
            starts += "regular" to service
            return component
        }
    }

    @Test fun startsTermuxThroughForegroundServiceOnce() {
        val recording = RecordingStartContext(context, foregroundDenied = false)
        val request = Intent("com.termux.RUN_COMMAND")
        assertThat(startTermuxService(recording, request)).isTrue()
        assertThat(recording.starts).containsExactly("foreground" to request)
    }

    @Test fun fallsBackOnceWhenAndroidRejectsForegroundStart() {
        val recording = RecordingStartContext(context, foregroundDenied = true)
        val request = Intent("com.termux.RUN_COMMAND")
        assertThat(startTermuxService(recording, request)).isTrue()
        assertThat(recording.starts).containsExactly("foreground" to request, "regular" to request).inOrder()
    }

    @Test fun rejectsDisabledTermuxBeforeDispatchingToAndroid() = kotlinx.coroutines.runBlocking {
        val executor = TermuxExecutor(context) { TermuxPreferences() }
        val result = executor.executeAsync(ActionType.RUN_TERMUX_COMMAND, ActionParameters())
        assertThat(result.reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.TERMUX_DISABLED)
    }

    @Test fun pendingRevertStoreCacheReflectsWritesAndExternalPreferenceUpdates() {
        val store = PendingRevertStore(context)
        val prefs = context.getSharedPreferences("flowpilot_reverts", android.content.Context.MODE_PRIVATE)
        prefs.edit().remove("pending").commit()

        assertThat(store.all()).isEmpty()
        assertThat(store.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "a", "1", 100L))).isTrue()
        assertThat(store.all()).hasSize(1)
        assertThat(store.all()).isSameInstanceAs(store.all())

        // External write to SharedPreferences must invalidate the cached list.
        val other = PendingRevertStore(context)
        other.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "b", "2", 200L))
        assertThat(store.all().map { it.target }).containsExactly("a", "b")

        store.cancel(PendingRevert.Kind.VARIABLE, "a")
        store.cancel(PendingRevert.Kind.VARIABLE, "b")
        assertThat(store.all()).isEmpty()
    }
}
