package com.flowpilot.app.data

import androidx.datastore.preferences.core.edit
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.security.SecretCipher
import com.google.common.truth.Truth.assertThat
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class RulesCacheTest {
    private val context = RuntimeEnvironment.getApplication()
    private val repository = AutomationRepository(context)
    private val other = AutomationRepository(context)
    private lateinit var key: SecretKey

    @Before fun setUp() = runTest {
        key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        SecretCipher.secretKeyProvider = { key }
        repository.replaceAll(
            listOf(
                Automation(
                    id = "hook", name = "Hook", triggerEvent = TriggerEvent.CHARGER_CONNECTED,
                    action = ActionType.HTTP_WEBHOOK, webhookUrl = "https://example.com/secret", createdAt = 1L,
                ),
            ),
        )
        RulesCache.clear()
    }

    @After fun tearDown() = runTest {
        repository.rawDataStore.edit { it.clear() }
        SecretCipher.secretKeyProvider = null
        RulesCache.clear()
    }

    private suspend fun rule() = repository.automations.first().single()

    @Test fun manyReadsAndUnrelatedWritesDecodeAndDecryptOnce() = runTest {
        repeat(20) {
            assertThat(rule().webhookUrl).isEqualTo("https://example.com/secret")
            assertThat(other.automations.first()).hasSize(1)
        }
        repository.setAppTheme("dark")
        assertThat(rule().webhookUrl).isEqualTo("https://example.com/secret")
        assertThat(RulesCache.decryptCount).isEqualTo(1)
        assertThat(RulesCache.decodeCount).isEqualTo(1)
    }

    @Test fun editsDisableAndDeleteAreSeenByTheNextReadOfEveryInstance() = runTest {
        val before = rule()
        other.update(before.copy(webhookUrl = "https://example.com/new"))
        assertThat(rule().webhookUrl).isEqualTo("https://example.com/new")
        other.setEnabled("hook", false)
        assertThat(rule().enabled).isFalse()
        assertThat(repository.isExecutionAuthorized("hook", rule().executionRevision)).isFalse()
        other.delete("hook")
        assertThat(repository.automations.first()).isEmpty()
    }

    @Test fun anUndecryptableSecretIsNotRememberedAndRecovers() = runTest {
        SecretCipher.secretKeyProvider = { error("keystore locked") }
        val sealed = rule().webhookUrl
        assertThat(SecretCipher.isEncrypted(sealed)).isTrue()
        rule()
        assertThat(RulesCache.decryptCount).isEqualTo(2)

        SecretCipher.secretKeyProvider = { key }
        assertThat(rule().webhookUrl).isEqualTo("https://example.com/secret")
        rule()
        assertThat(RulesCache.decryptCount).isEqualTo(3)
    }
}
