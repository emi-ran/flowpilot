package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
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
