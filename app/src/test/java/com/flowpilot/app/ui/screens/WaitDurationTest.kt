package com.flowpilot.app.ui.screens

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.backup.ImportValidator
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.RuleFlow
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.security.SecretCipher
import com.flowpilot.app.ui.components.applyEditedRuleJson
import com.flowpilot.app.ui.components.exportForEditing
import com.google.common.truth.Truth.assertThat
import javax.crypto.KeyGenerator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class WaitDurationTest {
    private val rule = Automation(
        id = "rule-1",
        name = "Rule",
        createdAt = 123L,
        triggerEvent = TriggerEvent.SCREEN_ON,
        actions = listOf(ActionType.TORCH_ON),
    )

    @Test fun secondsCarryIntoMinutesAndTheTotalIsCapped() {
        assertThat(normalizedFlow(RuleFlow(waitMinutes = 2, waitSeconds = 150)))
            .isEqualTo(RuleFlow(waitMinutes = 4, waitSeconds = 30))
        assertThat(RuleFlow(waitMinutes = 4, waitSeconds = 30).totalWaitSeconds).isEqualTo(270)
        assertThat(normalizedFlow(RuleFlow(waitMinutes = 1440, waitSeconds = 30))).isEqualTo(RuleFlow(waitMinutes = 1440))
        assertThat(normalizedFlow(RuleFlow(waitSeconds = 30))).isEqualTo(RuleFlow(waitSeconds = 30))
        assertThat(normalizedFlow(RuleFlow())).isNull()
    }

    @Test fun summaryLeavesOutZeroParts() {
        fun text(seconds: Long) = waitDuration(seconds, "%1\$d min", "%1\$d sec")
        assertThat(text(630)).isEqualTo("10 min 30 sec")
        assertThat(text(600)).isEqualTo("10 min")
        assertThat(text(30)).isEqualTo("30 sec")
        assertThat(text(0)).isEmpty()
    }

    @Test fun secondsOnlyWaitIsQueuedUntilItsDueTime() = runTest {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        SecretCipher.secretKeyProvider = { key }
        val context: Context = RuntimeEnvironment.getApplication()
        val repository = AutomationRepository(context)
        try {
            val saved = repository.add(
                name = "Wait", triggerEvent = TriggerEvent.SCREEN_ON, appPackage = "", appName = "",
                actions = listOf(ActionType.TORCH_ON), id = "wait",
            )
            val dueAt = RuleFlow(waitSeconds = 30).waitDueAt(1_000)!!
            assertThat(dueAt).isEqualTo(31_000)
            repository.enqueueFlow(saved.id, saved.executionRevision, dueAt, false, 0)
            assertThat(repository.consumeDueFlows(30_999)).isEmpty()
            assertThat(repository.consumeDueFlows(31_000).map { it.id }).containsExactly("wait")
            assertThat(RuleFlow().waitDueAt(1_000)).isNull()
        } finally {
            repository.rawDataStore.edit { it.clear() }
            SecretCipher.secretKeyProvider = null
        }
    }

    @Test fun boundsAreValidated() {
        fun check(flow: RuleFlow) = ImportValidator.validate(listOf(rule.copy(flow = flow)))
        check(RuleFlow(waitSeconds = 59))
        check(RuleFlow(waitMinutes = 1439, waitSeconds = 59))
        check(RuleFlow(waitMinutes = 1440))
        listOf(RuleFlow(waitSeconds = 60), RuleFlow(waitSeconds = -1), RuleFlow(waitMinutes = 1440, waitSeconds = 1)).forEach {
            assertThrows(IllegalArgumentException::class.java) { check(it) }
        }
    }

    @Test fun oldJsonLoadsAndSecondsRoundTrip() {
        val json = Json { encodeDefaults = true }
        val old = """{"waitMinutes":5}"""
        assertThat(json.decodeFromString(RuleFlow.serializer(), old)).isEqualTo(RuleFlow(waitMinutes = 5))
        assertThat(json.encodeToString(RuleFlow.serializer(), RuleFlow(waitMinutes = 5))).doesNotContain("waitSeconds")
        val draft = rule.copy(flow = RuleFlow(waitSeconds = 30))
        assertThat(applyEditedRuleJson(draft, exportForEditing(draft)).flow).isEqualTo(draft.flow)
    }
}
