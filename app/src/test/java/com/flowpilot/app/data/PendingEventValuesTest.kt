package com.flowpilot.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.flowpilot.app.actions.ActionParametersFactory
import com.flowpilot.app.actions.TemplateContext
import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.data.backup.ImportStrategy
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.RuleFlow
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.security.SecretCipher
import com.flowpilot.app.data.security.SecretDecryptionException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingEventValuesTest {

    private lateinit var context: Context
    private lateinit var repository: AutomationRepository
    private lateinit var testSecretKey: SecretKey
    private val keyCalls = AtomicInteger(0)
    private val pendingFlowKey = stringPreferencesKey("pending_rule_flows")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pendingListSerializer = ListSerializer(AutomationRepository.PendingFlow.serializer())

    @Before
    fun setup() {
        context = RuntimeEnvironment.getApplication()
        testSecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        keyCalls.set(0)
        SecretCipher.secretKeyProvider = {
            keyCalls.incrementAndGet()
            testSecretKey
        }
        repository = AutomationRepository(context)
    }

    @After
    fun tearDown() = runTest {
        repository.rawDataStore.edit { it.clear() }
        SecretCipher.secretKeyProvider = null
    }

    @Test
    fun capture_onlyReferencedValuesStored_includingElseAndWebhook() {
        val rule = Automation(
            id = "r1",
            name = "Wait and forward",
            triggerEvent = TriggerEvent.SMS_RECEIVED,
            action = ActionType.HTTP_WEBHOOK,
            actions = listOf(ActionType.HTTP_WEBHOOK),
            webhookUrl = "https://example.com/\${sms.otp}",
            webhookHeaders = "X-Sender: \${sms.sender}",
            webhookBody = "{\"text\":\"\${notification.text}\"}",
            flow = RuleFlow(
                waitSeconds = 30,
                elseActions = listOf(ActionType.SPEAK_TEXT),
            ),
            ttsText = "Caller \${call.state}",
            notificationBody = "Should NOT be captured: \${sms.body}",
            createdAt = 1L,
        )
        val eventContext = TemplateContext(
            trigger = "SMS_RECEIVED",
            smsSender = "+15551234567",
            smsBody = "Your secret code is 482910 and full body must not be stored",
            smsOtp = "482910",
            wifiSsid = "HomeWifi",
            values = mapOf(
                "sms.sender" to "+15551234567",
                "sms.body" to "Your secret code is 482910 and full body must not be stored",
                "sms.otp" to "482910",
                "notification.text" to "Hello from else-independent webhook body",
                "notification.bigText" to "Unused big text",
                "call.state" to "RINGING",
                "call.number" to "+15559990000",
            ),
        )

        val captured = PendingEventValues.capture(rule, eventContext)
        assertThat(captured).isNotNull()
        captured!!
        assertThat(captured.smsOtp).isEqualTo("482910")
        assertThat(captured.smsSender).isEqualTo("+15551234567")
        assertThat(captured.smsBody).isNull()
        assertThat(captured.wifiSsid).isNull()
        assertThat(captured.values).containsExactly(
            "notification.text", "Hello from else-independent webhook body",
            "call.state", "RINGING",
        )
        // toString must never leak plaintext.
        assertThat(captured.toString()).doesNotContain("482910")
        assertThat(captured.toString()).doesNotContain("+15551234567")
        assertThat(captured.toString()).doesNotContain("Hello from else-independent")
    }

    @Test
    fun capture_nothingReferenced_returnsNullAndNeverTouchesKeystore() {
        val rule = Automation(
            id = "r-static",
            name = "Static notification",
            triggerEvent = TriggerEvent.SMS_RECEIVED,
            action = ActionType.SHOW_NOTIFICATION,
            actions = listOf(ActionType.SHOW_NOTIFICATION),
            notificationTitle = "Reminder",
            notificationBody = "Literal \$\${sms.otp} escaped",
            flow = RuleFlow(waitSeconds = 10),
            createdAt = 1L,
        )
        val eventContext = TemplateContext(
            trigger = "SMS_RECEIVED",
            smsSender = "+15551234567",
            smsBody = "Code 999888",
            smsOtp = "999888",
        )

        assertThat(TemplateRenderer.referencedVariables(rule.notificationBody)).isEmpty()
        val captured = PendingEventValues.capture(rule, eventContext)
        assertThat(captured).isNull()
        assertThat(keyCalls.get()).isEqualTo(0)
    }

    @Test
    fun roundTrip_reachesActionParameters() {
        val rule = Automation(
            id = "r-rt",
            name = "OTP notification",
            triggerEvent = TriggerEvent.SMS_RECEIVED,
            action = ActionType.SHOW_NOTIFICATION,
            actions = listOf(ActionType.SHOW_NOTIFICATION),
            notificationTitle = "Code",
            notificationBody = "OTP is \${sms.otp}",
            flow = RuleFlow(waitSeconds = 15),
            createdAt = 1L,
        )
        val eventContext = TemplateContext(
            trigger = "SMS_RECEIVED",
            smsBody = "Use 731942 to sign in",
        )

        val captured = PendingEventValues.capture(rule, eventContext)!!
        val blob = PendingEventValues.encrypt(captured)
        assertThat(blob).startsWith("enc:v1:")
        assertThat(blob).doesNotContain("731942")

        val restored = PendingEventValues.decrypt(blob).toTemplateContext()
        val params = ActionParametersFactory.create(rule, restored)
        assertThat(params.notificationBody).isEqualTo("OTP is 731942")

        // PendingFlow.toString must not leak ciphertext blob.
        val flow = AutomationRepository.PendingFlow(rule.id, 1L, 1000L, 0, blob)
        assertThat(flow.toString()).doesNotContain(blob)
        assertThat(flow.toString()).contains("hasEventValues=true")
    }

    @Test
    fun encryptAlways_eventTextLookingLikeValidCiphertext_isReEncryptedAndRoundTrips() {
        val forgedBlob = SecretCipher.encrypt("forged-secret-inside-sms")
        assertThat(SecretCipher.isEncrypted(forgedBlob)).isTrue()

        val encrypted = SecretCipher.encryptAlways(forgedBlob)
        assertThat(encrypted).isNotEqualTo(forgedBlob)
        assertThat(SecretCipher.decryptRequired(encrypted)).isEqualTo(forgedBlob)

        val rule = Automation(
            id = "r-forged",
            name = "Echo SMS",
            triggerEvent = TriggerEvent.SMS_RECEIVED,
            action = ActionType.SHOW_NOTIFICATION,
            actions = listOf(ActionType.SHOW_NOTIFICATION),
            notificationBody = "\${sms.body}",
            flow = RuleFlow(waitSeconds = 5),
            createdAt = 1L,
        )
        val captured = PendingEventValues.capture(rule, TemplateContext(smsBody = forgedBlob))!!
        val blob = PendingEventValues.encrypt(captured)
        assertThat(blob).doesNotContain(forgedBlob)

        val params = ActionParametersFactory.create(rule, PendingEventValues.decrypt(blob).toTemplateContext())
        assertThat(params.notificationBody).isEqualTo(forgedBlob)
    }

    @Test
    fun decryptRequired_rejectsWrongKeyCorruptPlaintextAndEmpty() {
        val blob = PendingEventValues.encrypt(PendingEventValues(smsOtp = "123456"))

        // Plaintext without prefix must be rejected.
        assertThat(runCatching { SecretCipher.decryptRequired("plain-text") }.exceptionOrNull())
            .isInstanceOf(SecretDecryptionException::class.java)
        assertThat(runCatching { SecretCipher.decryptRequired("") }.exceptionOrNull())
            .isInstanceOf(SecretDecryptionException::class.java)

        // Wrong key must be rejected.
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        SecretCipher.secretKeyProvider = { otherKey }
        assertThat(runCatching { PendingEventValues.decrypt(blob) }.exceptionOrNull())
            .isInstanceOf(SecretDecryptionException::class.java)

        // Valid ciphertext carrying non-JSON payload must fail to decode.
        SecretCipher.secretKeyProvider = { testSecretKey }
        val nonJsonBlob = SecretCipher.encryptAlways("{not-valid-json")
        assertThat(runCatching { PendingEventValues.decrypt(nonJsonBlob) }.isFailure).isTrue()
    }

    @Test
    fun oldPendingFlowWithoutEventValuesField_decodesWithNull() {
        val legacyJson = """[{"id":"legacy","revision":3,"dueAt":5000,"triggerIndex":1}]"""
        val decoded = json.decodeFromString(pendingListSerializer, legacyJson)
        assertThat(decoded).hasSize(1)
        assertThat(decoded.single().id).isEqualTo("legacy")
        assertThat(decoded.single().revision).isEqualTo(3L)
        assertThat(decoded.single().dueAt).isEqualTo(5000L)
        assertThat(decoded.single().triggerIndex).isEqualTo(1)
        assertThat(decoded.single().eventValuesCiphertext).isNull()
    }

    @Test
    fun purge_onRunCancelRestartEditDisableDeleteDeleteManyImportAndReplaceAll() = runTest {
        val blob1 = PendingEventValues.encrypt(PendingEventValues(smsOtp = "111111"))
        val blob2 = PendingEventValues.encrypt(PendingEventValues(smsOtp = "222222"))

        // 1. Run (consumeDueFlowsIfRulesReadable) removes entry and blob.
        val rRun = addWaitingRule("run")
        repository.enqueueFlow(rRun.id, rRun.executionRevision, 100L, false, 0, blob1)
        val consumed = repository.consumeDueFlowsIfRulesReadable(100L)!!
        assertThat(consumed.second.single().eventValuesCiphertext).isEqualTo(blob1)
        assertThat(readStoredPending()).isEmpty()

        // 2. Cancel removes entry and blob.
        val rCancel = addWaitingRule("cancel")
        repository.enqueueFlow(rCancel.id, rCancel.executionRevision, 5000L, false, 0, blob1)
        repository.cancelPendingFlow(rCancel.id)
        assertThat(readStoredPending().none { it.id == rCancel.id }).isTrue()

        // 3. Restart replaces old blob with new blob.
        val rRestart = addWaitingRule("restart")
        repository.enqueueFlow(rRestart.id, rRestart.executionRevision, 5000L, false, 0, blob1)
        repository.enqueueFlow(rRestart.id, rRestart.executionRevision, 9000L, true, 0, blob2)
        assertThat(readStoredPending().single { it.id == rRestart.id }.eventValuesCiphertext).isEqualTo(blob2)

        // 4. Edit (revision change) purges blob immediately while keeping metadata-only entry.
        val rEdit = addWaitingRule("edit")
        repository.enqueueFlow(rEdit.id, rEdit.executionRevision, 5000L, false, 0, blob1)
        repository.update(rEdit.copy(name = "Edited"))
        assertThat(readStoredPending().single { it.id == rEdit.id }.eventValuesCiphertext).isNull()

        // 5. Disable purges blob immediately.
        val rDisable = addWaitingRule("disable")
        repository.enqueueFlow(rDisable.id, rDisable.executionRevision, 5000L, false, 0, blob1)
        repository.setEnabled(rDisable.id, false)
        assertThat(readStoredPending().single { it.id == rDisable.id }.eventValuesCiphertext).isNull()

        // 6. Delete purges blob immediately.
        val rDelete = addWaitingRule("delete")
        repository.enqueueFlow(rDelete.id, rDelete.executionRevision, 5000L, false, 0, blob1)
        repository.delete(rDelete.id)
        assertThat(readStoredPending().single { it.id == rDelete.id }.eventValuesCiphertext).isNull()

        // 7. deleteMany purges blob immediately.
        val rDeleteMany = addWaitingRule("delete-many")
        repository.enqueueFlow(rDeleteMany.id, rDeleteMany.executionRevision, 5000L, false, 0, blob1)
        repository.deleteMany(setOf(rDeleteMany.id))
        assertThat(readStoredPending().single { it.id == rDeleteMany.id }.eventValuesCiphertext).isNull()

        // 8. importAutomations(REPLACE_ALL) purges all stale blobs immediately.
        val rImport = addWaitingRule("import-victim")
        repository.enqueueFlow(rImport.id, rImport.executionRevision, 5000L, false, 0, blob1)
        repository.importAutomations(
            listOf(rImport.copy(id = "fresh-import", name = "Imported")),
            ImportStrategy.REPLACE_ALL,
        )
        assertThat(readStoredPending().single { it.id == rImport.id }.eventValuesCiphertext).isNull()

        // 9. replaceAll (restore) purges stale blobs immediately.
        val rRestore = addWaitingRule("restore-victim")
        repository.enqueueFlow(rRestore.id, rRestore.executionRevision, 5000L, false, 0, blob1)
        repository.replaceAll(listOf(rRestore.copy(name = "Restored")))
        assertThat(readStoredPending().single { it.id == rRestore.id }.eventValuesCiphertext).isNull()
    }

    private suspend fun addWaitingRule(id: String): Automation = repository.add(
        id = id,
        name = "Waiting $id",
        triggerEvent = TriggerEvent.SMS_RECEIVED,
        appPackage = "",
        appName = "",
        actions = listOf(ActionType.SHOW_NOTIFICATION),
        notificationBody = "OTP \${sms.otp}",
        flow = RuleFlow(waitSeconds = 30),
    )

    private suspend fun readStoredPending(): List<AutomationRepository.PendingFlow> {
        val raw = repository.rawDataStore.data.first()[pendingFlowKey] ?: return emptyList()
        return json.decodeFromString(pendingListSerializer, raw)
    }
}
