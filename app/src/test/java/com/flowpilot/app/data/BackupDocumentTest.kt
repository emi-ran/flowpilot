package com.flowpilot.app.data

import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.model.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class BackupDocumentTest {
    @Test fun bothDocumentTypesRoundTripAndKeepRadioRules() {
        val rule = Automation(id = "sample", name = "Wi-Fi ✓", enabled = true, createdAt = 1,
            triggerEvent = TriggerEvent.WIFI_ENABLED,
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.WifiEnabled, TriggerDefinition.WifiDisabled)),
            conditions = listOf(RuleCondition(ConditionType.HEADSET_DISCONNECTED)),
            phoneNumber = "+15550102030", smsRecipient = "\${sms.sender}")
        fun roundTrip(content: String): String {
            val out = ByteArrayOutputStream()
            BackupManager.writeDocument(out, content)
            return BackupManager.readImportDocument(out.toByteArray().inputStream())
        }
        val plain = BackupManager.parseImport(roundTrip(BackupManager.exportToString(listOf(rule)))).getOrThrow().single()
        assertEquals("[REDACTED]", plain.phoneNumber)
        assertEquals(rule.smsRecipient, plain.smsRecipient)
        assertEquals(rule.normalizedTriggers(), plain.normalizedTriggers())
        assertFalse(plain.enabled)
        val encrypted = roundTrip(BackupManager.exportEncryptedToString(listOf(rule), "unit-test-only"))
        assertEquals(rule, BackupManager.parseEncryptedImport(encrypted, "unit-test-only").getOrThrow().single())
    }

    @Test(expected = IOException::class) fun missingStreamCannotReportSuccess() {
        BackupManager.writeDocument(null, "{}")
    }
}
