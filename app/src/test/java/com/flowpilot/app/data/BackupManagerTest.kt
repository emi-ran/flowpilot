package com.flowpilot.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.backup.FlowPilotBackup
import com.flowpilot.app.data.backup.FlowPilotEncryptedBackup
import com.flowpilot.app.data.backup.ImportStrategy
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.data.model.NotificationMatchMode
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerDefinitions
import com.flowpilot.app.data.model.normalizedTriggers
import com.flowpilot.app.data.security.SecretCipher
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupManagerTest {

    private lateinit var context: Context
    private lateinit var repository: AutomationRepository
    private lateinit var testSecretKey: SecretKey

    @Before
    fun setup() {
        context = RuntimeEnvironment.getApplication()
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256)
        testSecretKey = keyGen.generateKey()
        SecretCipher.secretKeyProvider = { testSecretKey }
        repository = AutomationRepository(context)
    }

    @After
    fun tearDown() = runTest {
        repository.rawDataStore.edit { it.clear() }
        SecretCipher.secretKeyProvider = null
    }

    private fun createSampleRule(id: String, name: String, webhookSecret: String = ""): Automation {
        return Automation(
            id = id,
            name = name,
            enabled = true,
            triggerEvent = TriggerEvent.BATTERY_BELOW,
            batteryLevel = 25,
            actions = listOf(ActionType.BATTERY_SAVER_ON),
            webhookUrl = webhookSecret,
            createdAt = 1000L,
        )
    }

    @Test
    fun jsonSourceIsEncryptedAtRestAndOmittedFromPlainExports() = runTest {
        val source = "private-json-source"
        val rule = createSampleRule("json-secret", "JSON").copy(
            actions = listOf(ActionType.EXECUTE_JSON_COMMAND), jsonCommandSource = source,
        )
        repository.replaceAll(listOf(rule))
        val raw = repository.rawDataStore.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("rules")]!!
        assertThat(raw).doesNotContain(source)
        assertThat(repository.automations.first().single().jsonCommandSource).isEqualTo(source)
        val stored = rule.withEncryptedSecrets()
        for (export in listOf(BackupManager.exportToString(listOf(stored)), BackupManager.exportSingleToString(stored))) {
            assertThat(export).doesNotContain(source)
            assertThat(BackupManager.parseImport(export).getOrThrow().single().jsonCommandSource).isEmpty()
        }
        val encrypted = BackupManager.exportEncryptedToString(listOf(stored), "password")
        assertThat(encrypted).doesNotContain(source)
        assertThat(BackupManager.parseEncryptedImport(encrypted, "password").getOrThrow().single().jsonCommandSource).isEqualTo(source)
    }

    @Test
    fun notificationFilters_surviveBackupAndLegacyImport() {
        val notification = TriggerDefinition.Notification(notificationAppPackage = "com.notify",
            notificationKeyword = "legacy", notificationTitleFilter = "topic",
            notificationTitleMatchMode = NotificationMatchMode.EXACT,
            notificationMessageFilter = "play", notificationMessageMatchMode = NotificationMatchMode.CONTAINS)
        val rule = createSampleRule("notify", "Notify").copy(triggerDefinitions = TriggerDefinitions(items = listOf(
            TriggerDefinition.WifiConnected("Home"), notification)))
        val restored = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow().single()
        assertThat(restored.normalizedTriggers()).containsExactlyElementsIn(rule.normalizedTriggers()).inOrder()
        val legacy = createSampleRule("legacy", "Legacy").copy(triggerEvent = TriggerEvent.NOTIFICATION_RECEIVED,
            notificationKeyword = "word")
        val imported = BackupManager.parseImport(BackupManager.exportSingleToString(legacy)).getOrThrow().single()
        assertThat(imported.normalizedTriggers()).containsExactly(TriggerDefinition.Notification(notificationKeyword = "word"))
    }

    @Test
    fun alarmDays_roundTripAndLegacyImport() {
        val rule = createSampleRule("alarm", "Alarm").copy(
            action = ActionType.CREATE_ALARM,
            actions = listOf(ActionType.CREATE_ALARM),
            alarmDays = listOf(1, 2, 7),
        )
        val restored = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow().single()
        assertThat(restored.alarmDays).containsExactly(1, 2, 7).inOrder()

        val legacy = kotlinx.serialization.json.Json { encodeDefaults = false }.encodeToString(Automation.serializer(), rule.copy(alarmDays = emptyList()))
        assertThat(legacy).doesNotContain("alarmDays")
        assertThat(BackupManager.parseImport(legacy).getOrThrow().single().alarmDays).isEmpty()
        assertThat(BackupManager.parseImport(BackupManager.exportToString(listOf(rule.copy(alarmDays = listOf(8))))).isFailure).isTrue()
    }

    @Test
    fun calendarFieldsRoundTripAndLegacyDefaults() {
        val rule = createSampleRule("calendar", "Calendar").copy(action = ActionType.CREATE_CALENDAR_EVENT,
            actions = listOf(ActionType.CREATE_CALENDAR_EVENT), calendarTitle = "Title",
            calendarDescription = "Description", calendarLocation = "Location",
            calendarStartMillis = 100L, calendarEndMillis = 200L, calendarRepeat = "MONTHLY", calendarReminderMinutes = 30)
        val restored = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow().single()
        assertThat(restored.calendarTitle).isEqualTo("Title")
        assertThat(restored.calendarDescription).isEqualTo("Description")
        assertThat(restored.calendarLocation).isEqualTo("Location")
        assertThat(restored.calendarStartMillis).isEqualTo(100L)
        assertThat(restored.calendarEndMillis).isEqualTo(200L)
        assertThat(restored.calendarRepeat).isEqualTo("MONTHLY")
        assertThat(restored.calendarReminderMinutes).isEqualTo(30)
        val legacy = kotlinx.serialization.json.Json { encodeDefaults = false }.encodeToString(Automation.serializer(), createSampleRule("legacy", "Legacy"))
        val old = BackupManager.parseImport(legacy).getOrThrow().single()
        assertThat(old.calendarTitle).isEmpty()
        assertThat(old.calendarStartMillis).isEqualTo(0L)
        assertThat(old.calendarEndMillis).isEqualTo(0L)
        assertThat(old.calendarRepeat).isEqualTo("NONE")
        assertThat(old.calendarReminderMinutes).isEqualTo(-1)
        for (invalid in listOf(rule.copy(calendarRepeat = "weekly"), rule.copy(calendarReminderMinutes = -2), rule.copy(calendarReminderMinutes = 40_321))) {
            assertThat(BackupManager.parseImport(BackupManager.exportToString(listOf(invalid))).isFailure).isTrue()
        }
    }

    @Test
    fun calendarSelectionIsRemovedFromPlainExportsButRetainedEncrypted() {
        val rule = createSampleRule("calendar-private", "Calendar").copy(
            action = ActionType.CREATE_CALENDAR_EVENT, actions = listOf(ActionType.CREATE_CALENDAR_EVENT),
            calendarAccountName = "private-account", calendarAccountType = "private-type", calendarName = "private-calendar",
        )
        for (json in listOf(BackupManager.exportToString(listOf(rule)), BackupManager.exportSingleToString(rule))) {
            assertThat(json).doesNotContain("private-account")
            assertThat(json).doesNotContain("private-type")
            assertThat(json).doesNotContain("private-calendar")
            val restored = BackupManager.parseImport(json).getOrThrow().single()
            assertThat(restored.calendarAccountName).isEmpty()
            assertThat(restored.calendarAccountType).isEmpty()
            assertThat(restored.calendarName).isEmpty()
        }
        val encrypted = BackupManager.exportEncryptedToString(listOf(rule), "password")
        val restored = BackupManager.parseEncryptedImport(encrypted, "password").getOrThrow().single()
        assertThat(restored.calendarAccountName).isEqualTo("private-account")
        assertThat(restored.calendarAccountType).isEqualTo("private-type")
        assertThat(restored.calendarName).isEqualTo("private-calendar")
    }

    @Test
    fun exportToString_createsValidJsonWithBackupMetadata() {
        val rules = listOf(
            createSampleRule("r1", "Low Battery Mode"),
            createSampleRule("r2", "Night Routine")
        )

        val json = BackupManager.exportToString(rules)
        assertThat(json).contains("\"version\":")
        assertThat(json).contains("\"automations\":")
        assertThat(json).contains("Low Battery Mode")
        assertThat(json).contains("Night Routine")

        val parsedResult = BackupManager.parseImport(json)
        assertThat(parsedResult.isSuccess).isTrue()
        val parsedRules = parsedResult.getOrNull()
        assertThat(parsedRules).isNotNull()
        assertThat(parsedRules).hasSize(2)
        assertThat(parsedRules!![0].name).isEqualTo("Low Battery Mode")
        assertThat(parsedRules[1].name).isEqualTo("Night Routine")
    }

    @Test
    fun exportToString_omitsWebhookSecrets() {
        val rule = createSampleRule("r-secret", "Secret Rule", "https://secret.example")
            .copy(webhookHeaders = "Authorization: Bearer secret", webhookBody = "secret body")

        val json = BackupManager.exportToString(listOf(rule))

        assertThat(json).doesNotContain("https://secret.example")
        assertThat(json).doesNotContain("Authorization: Bearer secret")
        assertThat(json).doesNotContain("secret body")
        assertThat(BackupManager.parseImport(json).getOrThrow().single().webhookUrl).isEmpty()
    }

    @Test
    fun exportSingleToString_omitsWebhookSecrets() {
        val rule = createSampleRule("r-single-secret", "Single Secret", "https://secret.example")
            .copy(webhookHeaders = "X-Secret: value", webhookBody = "secret body")

        val json = BackupManager.exportSingleToString(rule)

        assertThat(json).doesNotContain("https://secret.example")
        assertThat(json).doesNotContain("X-Secret: value")
        assertThat(json).doesNotContain("secret body")
    }

    @Test
    fun parseImport_disablesRulesFromFullBackupRawListAndSingleRule() {
        val enabledRule = createSampleRule("r-import", "Imported", "secret")
        val fullBackup = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotBackup.serializer(), FlowPilotBackup(automations = listOf(enabledRule))
        )
        val rawList = kotlinx.serialization.json.Json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(Automation.serializer()), listOf(enabledRule)
        )
        val single = kotlinx.serialization.json.Json.encodeToString(Automation.serializer(), enabledRule)

        assertThat(BackupManager.parseImport(fullBackup).getOrThrow().single().enabled).isFalse()
        assertThat(BackupManager.parseImport(rawList).getOrThrow().single().enabled).isFalse()
        assertThat(BackupManager.parseImport(single).getOrThrow().single().enabled).isFalse()
    }

    @Test
    fun exportSingleToString_serializesSingleRule() {
        val rule = createSampleRule("r-single", "Single Test")
        val json = BackupManager.exportSingleToString(rule)

        assertThat(json).contains("\"id\": \"r-single\"")
        assertThat(json).contains("\"name\": \"Single Test\"")

        val parsed = BackupManager.parseImport(json)
        assertThat(parsed.isSuccess).isTrue()
        assertThat(parsed.getOrNull()).hasSize(1)
        assertThat(parsed.getOrNull()!!.first().id).isEqualTo("r-single")
    }

    @Test
    fun parseImport_acceptsRawListFormat() {
        val rules = listOf(createSampleRule("r-list", "Raw List Rule"))
        val plainListJson = kotlinx.serialization.json.Json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(Automation.serializer()),
            rules
        )

        val parsed = BackupManager.parseImport(plainListJson)
        assertThat(parsed.isSuccess).isTrue()
        assertThat(parsed.getOrNull()).hasSize(1)
        assertThat(parsed.getOrNull()!!.first().name).isEqualTo("Raw List Rule")
    }

    private fun nestedGroups(depth: Int, leaf: ConditionNode): ConditionNode =
        if (depth == 0) leaf else ConditionNode.Group(children = listOf(nestedGroups(depth - 1, leaf)))

    @Test
    fun exportToString_omitsNullConditionTree() {
        val rule = createSampleRule("r-flat", "Flat Rule").copy(
            conditions = listOf(RuleCondition(ConditionType.CHARGER_CONNECTED)),
        )

        val exported = BackupManager.exportToString(listOf(rule))

        assertThat(exported).doesNotContain("conditionTree")
    }

    @Test
    fun exportImport_roundTripPreservesConditionTree() {
        val tree = ConditionNode.Group(
            combinator = ConditionCombinator.AND,
            children = listOf(
                ConditionNode.Leaf(RuleCondition(ConditionType.BATTERY_BELOW, batteryLevel = 30)),
                ConditionNode.Group(
                    combinator = ConditionCombinator.OR,
                    negate = true,
                    children = listOf(
                        ConditionNode.Leaf(RuleCondition(ConditionType.CHARGER_CONNECTED)),
                        ConditionNode.Leaf(RuleCondition(ConditionType.SCREEN_ON)),
                    ),
                ),
            ),
        )
        val rule = createSampleRule("r-tree", "Tree Rule").copy(
            conditions = tree.flattenConditions(),
            conditionTree = tree,
        )

        val parsed = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow().single()

        assertThat(parsed.conditionTree).isEqualTo(tree)
        assertThat(parsed.conditions).containsExactly(
            RuleCondition(ConditionType.BATTERY_BELOW, batteryLevel = 30),
            RuleCondition(ConditionType.CHARGER_CONNECTED),
            RuleCondition(ConditionType.SCREEN_ON),
        ).inOrder()
    }

    @Test
    fun parseImport_acceptsLegacyPayloadWithoutConditionTree() {
        val flatCondition = RuleCondition(ConditionType.CHARGER_CONNECTED)
        val rule = createSampleRule("r-legacy", "Legacy Rule").copy(conditions = listOf(flatCondition))
        val legacyJson = kotlinx.serialization.json.Json { encodeDefaults = false }
            .encodeToString(Automation.serializer(), rule)
        assertThat(legacyJson).doesNotContain("conditionTree")

        val parsed = BackupManager.parseImport(legacyJson).getOrThrow().single()

        assertThat(parsed.conditionTree).isNull()
        assertThat(parsed.conditions).containsExactly(flatCondition)
    }

    @Test
    fun parseImport_acceptsConditionTreeAtMaximumDepth() {
        val rule = createSampleRule("r-depth-ok", "Depth OK").copy(
            conditionTree = nestedGroups(4, ConditionNode.Leaf(RuleCondition(ConditionType.SCREEN_ON))),
        )

        val parsed = BackupManager.parseImport(BackupManager.exportToString(listOf(rule)))

        assertThat(parsed.isSuccess).isTrue()
    }

    @Test
    fun parseImport_rejectsConditionTreeDeeperThanMaximum() {
        val rule = createSampleRule("r-depth-bad", "Depth Bad").copy(
            conditionTree = nestedGroups(5, ConditionNode.Leaf(RuleCondition(ConditionType.SCREEN_ON))),
        )

        val parsed = BackupManager.parseImport(BackupManager.exportToString(listOf(rule)))

        assertThat(parsed.isFailure).isTrue()
        assertThat(parsed.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(parsed.exceptionOrNull()?.message).contains("Condition tree too deep")
    }

    @Test
    fun parseImport_rejectsConditionTreeWithTooManyLeaves() {
        val leaf = ConditionNode.Leaf(RuleCondition(ConditionType.SCREEN_ON))
        val tooMany = createSampleRule("r-leaves-bad", "Leaves Bad").copy(
            conditionTree = ConditionNode.Group(children = List(33) { leaf }),
        )

        val result = BackupManager.parseImport(BackupManager.exportToString(listOf(tooMany)))

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Too many condition leaves")
    }

    @Test
    fun parseImport_rejectsInvalidLeafConditionInsideTree() {
        val invalidTimeLeaf = ConditionNode.Leaf(
            RuleCondition(ConditionType.TIME_BETWEEN, startMinute = 2000, endMinute = 60),
        )
        val rule = createSampleRule("r-leaf-bad", "Leaf Bad").copy(
            conditionTree = ConditionNode.Group(children = listOf(invalidTimeLeaf)),
        )

        val result = BackupManager.parseImport(BackupManager.exportToString(listOf(rule)))

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Invalid time condition")
    }

    @Test
    fun parseImport_rejectsEmptyConditionGroup() {
        val rule = createSampleRule("r-empty-group", "Empty Group").copy(
            conditionTree = ConditionNode.Group(children = emptyList()),
        )

        val result = BackupManager.parseImport(BackupManager.exportToString(listOf(rule)))

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Empty condition group")
    }

    @Test
    fun parseImport_rejectsCorruptedOrEmptyJson() {
        val emptyResult = BackupManager.parseImport("   ")
        assertThat(emptyResult.isFailure).isTrue()

        val invalidResult = BackupManager.parseImport("{ not valid json at all")
        assertThat(invalidResult.isFailure).isTrue()
    }

    @Test
    fun importAutomations_mergeStrategy_appendsAndAssignsNewIds() = runTest {
        // Initial rule in repo
        repository.add(
            name = "Existing Rule",
            triggerEvent = TriggerEvent.DEVICE_SHAKE,
            appPackage = "",
            appName = "",
            actions = listOf(ActionType.TORCH_ON),
            id = "existing-1",
        )

        val importedRules = listOf(
            createSampleRule("imported-1", "Imported Rule A"),
            createSampleRule("imported-2", "Imported Rule B"),
        )

        val count = repository.importAutomations(importedRules, ImportStrategy.MERGE)
        assertThat(count.count).isEqualTo(2)

        val current = repository.automations.first()
        assertThat(current).hasSize(3)
        // Original rule still exists with original id
        assertThat(current.any { it.id == "existing-1" }).isTrue()
        // Imported rules exist with distinct generated IDs
        val importedA = current.find { it.name == "Imported Rule A" }
        assertThat(importedA).isNotNull()
        assertThat(importedA!!.id).isNotEqualTo("imported-1") // ID remapped
    }

    @Test
    fun importAutomations_replaceAllStrategy_overwritesAllRules() = runTest {
        // Initial rule in repo
        repository.add(
            name = "Old Existing Rule",
            triggerEvent = TriggerEvent.DEVICE_SHAKE,
            appPackage = "",
            appName = "",
            actions = listOf(ActionType.TORCH_ON),
            id = "old-1",
        )

        val importedRules = listOf(
            createSampleRule("new-1", "Brand New Rule"),
        )

        val count = repository.importAutomations(importedRules, ImportStrategy.REPLACE_ALL)
        assertThat(count.count).isEqualTo(1)

        val current = repository.automations.first()
        assertThat(current).hasSize(1)
        assertThat(current.first().name).isEqualTo("Brand New Rule")
        assertThat(current.first().id).isNotEqualTo("new-1")
        assertThat(current.none { it.name == "Old Existing Rule" }).isTrue()
    }

    @Test
    fun rejectedImportsLeaveSentinelUnchanged() = runTest {
        repository.add(name = "Sentinel", triggerEvent = TriggerEvent.DEVICE_SHAKE,
            appPackage = "", appName = "", actions = listOf(ActionType.TORCH_ON), id = "sentinel")
        val before = repository.automations.first()
        val valid = createSampleRule("one", "Rule")
        val bad = listOf(listOf(valid, valid), listOf(valid.copy(id = "")),
            listOf(valid.copy(triggerEvent = TriggerEvent.BATTERY_BELOW, batteryLevel = 101)), listOf(valid.copy(ttsAudioFileName = "../evil.wav")),
            listOf(valid.copy(name = "x".repeat(65537))))
        for (rules in bad) {
            for (strategy in ImportStrategy.entries) {
                assertThat(runCatching { repository.importAutomations(rules, strategy) }.isFailure).isTrue()
                assertThat(repository.automations.first()).isEqualTo(before)
            }
            val normal = BackupManager.exportToString(rules)
            assertThat(BackupManager.parseImport(normal).isFailure).isTrue()
            val encrypted = BackupManager.exportEncryptedToString(rules, "password")
            assertThat(BackupManager.parseEncryptedImport(encrypted, "password").isFailure).isTrue()
            assertThat(repository.automations.first()).isEqualTo(before)
        }
        assertThat(BackupManager.parseImport("x".repeat(BackupManager.MAX_DOCUMENT_BYTES + 1)).isFailure).isTrue()
        assertThat(BackupManager.parseEncryptedImport("x".repeat(BackupManager.MAX_DOCUMENT_BYTES + 1), "password").isFailure).isTrue()
        assertThat(repository.automations.first()).isEqualTo(before)
    }

    @Test
    fun importedIdsSupportIndependentEditEnableAndDelete() = runTest {
        val rules = listOf(createSampleRule("a", "A"), createSampleRule("b", "B"))
        repository.importAutomations(rules, ImportStrategy.REPLACE_ALL)
        val initial = repository.automations.first()
        val first = initial.first()
        val second = initial.last()
        assertThat(first.id).isNotEqualTo("a")
        assertThat(first.id).isNotEqualTo(second.id)
        repository.setEnabled(first.id, false)
        repository.update(repository.automations.first().first { it.id == first.id }.copy(name = "Edited"))
        assertThat(repository.automations.first().first { it.id == second.id }.name).isEqualTo("B")
        assertThat(repository.automations.first().first { it.id == second.id }.enabled).isTrue()
        repository.delete(first.id)
        assertThat(repository.automations.first().single().id).isEqualTo(second.id)
    }

    @Test
    fun importLegacyTtsCopiesLocalCacheAndReportsMissing() = runTest {
        val tts = com.flowpilot.app.actions.TtsManager(context)
        val base = createSampleRule("tts-source", "Speech").copy(actions = listOf(ActionType.SPEAK_TEXT), ttsText = "", ttsVoiceName = "voice")
        val fileName = tts.computeCacheFileName(base.id, base.ttsText, base.ttsVoiceName, base.ttsSpeechRate)
        val source = requireNotNull(tts.getCacheFile(fileName))
        source.writeBytes(byteArrayOf(1, 2, 3))
        try {
            repository.importAutomations(listOf(base.copy(ttsAudioFileName = fileName)), ImportStrategy.REPLACE_ALL)
            val imported = repository.automations.first().single()
            assertThat(imported.id).isNotEqualTo(base.id)
            assertThat(imported.ttsAudioFileName).isEqualTo(tts.computeCacheFileName(imported.id, base.ttsText, base.ttsVoiceName, base.ttsSpeechRate))
            assertThat(requireNotNull(tts.getCacheFile(imported.ttsAudioFileName)).readBytes()).isEqualTo(byteArrayOf(1, 2, 3))
            val missing = base.copy(id = "missing", ttsAudioFileName = tts.computeCacheFileName("missing", base.ttsText, base.ttsVoiceName, base.ttsSpeechRate))
            val result = repository.importAutomations(listOf(missing), ImportStrategy.REPLACE_ALL)
            assertThat(result.missingTtsCount).isEqualTo(1)
            assertThat(repository.automations.first().single().ttsAudioFileName).isEmpty()
        } finally { source.delete() }
    }

    @Test
    fun importDynamicTtsKeepsTemplateAndDropsAudioReference() = runTest {
        val rule = createSampleRule("dynamic-source", "Dynamic speech").copy(
            triggerEvent = TriggerEvent.NOTIFICATION_RECEIVED,
            actions = listOf(ActionType.SPEAK_TEXT),
            ttsText = "\${notification.text}",
            ttsVoiceName = "voice",
            ttsAudioFileName = "tts_0123456789abcdef0123456789abcdef.wav",
        )

        repository.importAutomations(listOf(rule), ImportStrategy.REPLACE_ALL)

        val imported = repository.automations.first().single()
        assertThat(imported.ttsText).isEqualTo("\${notification.text}")
        assertThat(imported.ttsAudioFileName).isEmpty()
    }

    @Test
    fun missingTtsIsReportedForBothBackupFormatsAndStrategies() = runTest {
        val tts = com.flowpilot.app.actions.TtsManager(context)
        val rule = createSampleRule("portable", "Speech").copy(actions = listOf(ActionType.SPEAK_TEXT), ttsText = "")
        val original = rule.copy(ttsAudioFileName = tts.computeCacheFileName(rule.id, rule.ttsText, rule.ttsVoiceName, rule.ttsSpeechRate))
        val normal = BackupManager.parseImport(BackupManager.exportToString(listOf(original))).getOrThrow()
        val encrypted = BackupManager.parseEncryptedImport(BackupManager.exportEncryptedToString(listOf(original), "password"), "password").getOrThrow()
        for (strategy in ImportStrategy.entries) {
            for ((rules, enabled) in listOf(normal to false, encrypted to true)) {
                val result = repository.importAutomations(rules, strategy)
                assertThat(result.missingTtsCount).isEqualTo(1)
                val imported = repository.automations.first().last()
                assertThat(imported.enabled).isEqualTo(enabled)
                assertThat(imported.ttsAudioFileName).isEmpty()
            }
        }
    }

    @Test
    fun failedImportRemovesTtsCopiesAndPreservesRules() = runTest {
        val tts = com.flowpilot.app.actions.TtsManager(context)
        val base = createSampleRule("source", "Speech").copy(actions = listOf(ActionType.SPEAK_TEXT), ttsText = "")
        val fileName = tts.computeCacheFileName(base.id, base.ttsText, base.ttsVoiceName, base.ttsSpeechRate)
        val source = requireNotNull(tts.getCacheFile(fileName))
        source.writeBytes(byteArrayOf(1, 2, 3))
        try {
            val before = repository.automations.first()
            val directory = source.parentFile!!
            val filesBefore = directory.listFiles()!!.map { it.name }.toSet()
            val invalid = base.copy(id = "other", ttsAudioFileName = "../evil.wav")
            assertThat(runCatching { repository.importAutomations(listOf(base.copy(ttsAudioFileName = fileName), invalid), ImportStrategy.REPLACE_ALL) }.isFailure).isTrue()
            assertThat(repository.automations.first()).isEqualTo(before)
            assertThat(directory.listFiles()!!.map { it.name }.toSet()).isEqualTo(filesBefore)
        } finally { source.delete() }
    }

    @Test
    fun headWebhookAndLegacyEmptySecretsRemainImportable() = runTest {
        val rule = createSampleRule("head", "HEAD").copy(actions = listOf(ActionType.HTTP_WEBHOOK),
            webhookMethod = "HEAD", webhookUrl = "https://example.com/hook")
        val normal = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow()
        assertThat(normal.single().enabled).isFalse()
        assertThat(normal.single().webhookUrl).isEmpty()
        val encrypted = BackupManager.parseEncryptedImport(BackupManager.exportEncryptedToString(listOf(rule), "password"), "password").getOrThrow()
        assertThat(encrypted.single().enabled).isTrue()
        assertThat(encrypted.single().webhookMethod).isEqualTo("HEAD")
        repository.importAutomations(encrypted, ImportStrategy.REPLACE_ALL)
        assertThat(repository.automations.first().single().webhookMethod).isEqualTo("HEAD")
    }

    @Test
    fun unusedFieldsAndWildcardNotificationRemainImportable() = runTest {
        val rule = createSampleRule("legacy", "Legacy").copy(
            triggerEvent = TriggerEvent.NOTIFICATION_RECEIVED, notificationAppPackage = "",
            batteryLevel = 101, alarmHour = 99, webhookMethod = "obsolete",
        )
        val parsed = BackupManager.parseImport(BackupManager.exportToString(listOf(rule))).getOrThrow()
        repository.importAutomations(parsed, ImportStrategy.REPLACE_ALL)
        assertThat(repository.automations.first().single().notificationAppPackage).isEmpty()
    }

    @Test
    fun enumDependentInvalidReferencesRejectBeforeMutation() = runTest {
        repository.add(name = "Sentinel", triggerEvent = TriggerEvent.DEVICE_SHAKE, appPackage = "", appName = "", actions = listOf(ActionType.TORCH_ON), id = "sentinel")
        val before = repository.automations.first()
        val rule = createSampleRule("rule", "Rule")
        val invalid = listOf(
            rule.copy(triggerEvent = TriggerEvent.APP_OPENED, appPackage = "../bad"),
            rule.copy(triggerEvent = TriggerEvent.BLUETOOTH_CONNECTED, bluetoothDeviceAddress = "bad"),
            rule.copy(triggerEvent = TriggerEvent.NFC_TAG_SCANNED, nfcTagId = "XYZ"),
            rule.copy(actions = listOf(ActionType.FORCE_STOP_APP), forceStopPackage = "bad;command"),
            rule.copy(actions = listOf(ActionType.OPEN_URL), url = "file:///data/private"),
            rule.copy(actions = listOf(ActionType.PLAY_SOUND), soundPreset = com.flowpilot.app.data.model.SoundPreset.CUSTOM, soundUri = "file:///data/private"),
            rule.copy(actions = listOf(ActionType.HTTP_WEBHOOK), webhookUrl = "http://example.com"),
            rule.copy(triggerEvent = TriggerEvent.SMS_RECEIVED, smsMatchMode = com.flowpilot.app.data.model.SmsMatchMode.REGEX, smsKeyword = "["),
        )
        for (item in invalid) {
            assertThat(runCatching { repository.importAutomations(listOf(item), ImportStrategy.REPLACE_ALL) }.isFailure).isTrue()
            assertThat(repository.automations.first()).isEqualTo(before)
        }
    }

    @Test
    fun generateFileNames_producesSafeFormattedNames() {
        val backupName = BackupManager.generateBackupFileName()
        assertThat(backupName).startsWith("flowpilot_backup_")
        assertThat(backupName).endsWith(".json")

        val ruleName = BackupManager.generateRuleFileName("My Rule: Ultra / Power!")
        assertThat(ruleName).startsWith("flowpilot_My_Rule__Ultra___P")
        assertThat(ruleName).endsWith(".json")

        val encBackupName = BackupManager.generateEncryptedBackupFileName()
        assertThat(encBackupName).startsWith("flowpilot_encrypted_backup_")
        assertThat(encBackupName).endsWith(".json")

        val encRuleName = BackupManager.generateEncryptedRuleFileName("My Rule: Ultra / Power!")
        assertThat(encRuleName).startsWith("flowpilot_encrypted_My_Rule__Ultra___P")
        assertThat(encRuleName).endsWith(".json")
    }

    @Test
    fun exportEncryptedToString_fullSecretRoundtrip_preservesEnabledStateAndAllSecrets() {
        val rule1 = Automation(
            id = "rule-webhook",
            name = "Webhook Alert",
            enabled = true,
            triggerEvent = TriggerEvent.APP_OPENED,
            appPackage = "com.test.app",
            webhookUrl = "https://custom-webhook.example/endpoint?token=abc-123",
            webhookHeaders = "Authorization: Bearer secret-auth-token\nX-Header: custom",
            webhookBody = "{\"event\": \"triggered\", \"key\": 999}",
            phoneNumber = "+15550190001",
            smsSenderFilter = "+15550190002",
            smsRecipient = "+15550190003",
            smsMessage = "Verification PIN: 654321",
            wifiSsid = "Confidential-Office-Net",
            bluetoothDeviceAddress = "11:22:33:44:55:66",
            nfcTagId = "AABB0011",
            url = "https://example.com/target",
            createdAt = 1000L,
        )
        val rule2 = Automation(
            id = "rule-disabled",
            name = "Disabled Battery Rule",
            enabled = false,
            triggerEvent = TriggerEvent.BATTERY_BELOW,
            batteryLevel = 10,
            actions = listOf(ActionType.BATTERY_SAVER_ON),
            createdAt = 2000L,
        )

        val password = "Strong#Password_2026"
        val encryptedJson = BackupManager.exportEncryptedToString(listOf(rule1, rule2), password)

        // Verify valid envelope structure
        assertThat(BackupManager.isEncryptedBackup(encryptedJson)).isTrue()
        assertThat(encryptedJson).contains("\"format\": \"flowpilot_encrypted_backup\"")
        assertThat(encryptedJson).contains("\"version\": 2")

        // Decrypt
        val restoreResult = BackupManager.parseEncryptedImport(encryptedJson, password)
        assertThat(restoreResult.isSuccess).isTrue()
        val restoredRules = restoreResult.getOrThrow()
        assertThat(restoredRules).hasSize(2)

        val restored1 = restoredRules[0]
        assertThat(restored1.id).isEqualTo("rule-webhook")
        assertThat(restored1.name).isEqualTo("Webhook Alert")
        assertThat(restored1.enabled).isTrue() // Enabled preserved
        assertThat(restored1.webhookUrl).isEqualTo("https://custom-webhook.example/endpoint?token=abc-123")
        assertThat(restored1.webhookHeaders).isEqualTo("Authorization: Bearer secret-auth-token\nX-Header: custom")
        assertThat(restored1.webhookBody).isEqualTo("{\"event\": \"triggered\", \"key\": 999}")
        assertThat(restored1.phoneNumber).isEqualTo("+15550190001")
        assertThat(restored1.smsSenderFilter).isEqualTo("+15550190002")
        assertThat(restored1.smsRecipient).isEqualTo("+15550190003")
        assertThat(restored1.smsMessage).isEqualTo("Verification PIN: 654321")
        assertThat(restored1.wifiSsid).isEqualTo("Confidential-Office-Net")
        assertThat(restored1.bluetoothDeviceAddress).isEqualTo("11:22:33:44:55:66")
        assertThat(restored1.nfcTagId).isEqualTo("AABB0011")

        val restored2 = restoredRules[1]
        assertThat(restored2.id).isEqualTo("rule-disabled")
        assertThat(restored2.enabled).isFalse() // Disabled preserved
    }

    @Test
    fun exportEncryptedToString_noPlaintextLeakageInCiphertextOrEnvelope() {
        val sensitiveRule = Automation(
            id = "secret-id-99",
            name = "Confidential Workflow",
            enabled = true,
            triggerEvent = TriggerEvent.APP_OPENED,
            appPackage = "com.test.app",
            webhookUrl = "https://leak-check.example/webhook-secret-url",
            webhookHeaders = "X-Secret-Auth: super_secret_token_12345",
            webhookBody = "leak_check_payload_xyz",
            phoneNumber = "+15550189999",
            smsSenderFilter = "+15550188888",
            smsRecipient = "+15550187777",
            smsMessage = "Super confidential SMS message 45678",
            wifiSsid = "Secret-Corporate-SSID",
            createdAt = 1234L,
        )

        val encryptedJson = BackupManager.exportEncryptedToString(listOf(sensitiveRule), "ValidPass123")

        assertThat(encryptedJson).doesNotContain("leak-check.example")
        assertThat(encryptedJson).doesNotContain("webhook-secret-url")
        assertThat(encryptedJson).doesNotContain("super_secret_token_12345")
        assertThat(encryptedJson).doesNotContain("leak_check_payload_xyz")
        assertThat(encryptedJson).doesNotContain("+15550189999")
        assertThat(encryptedJson).doesNotContain("+15550188888")
        assertThat(encryptedJson).doesNotContain("+15550187777")
        assertThat(encryptedJson).doesNotContain("Super confidential SMS message")
        assertThat(encryptedJson).doesNotContain("Secret-Corporate-SSID")
        assertThat(encryptedJson).doesNotContain("Confidential Workflow")
        assertThat(encryptedJson).doesNotContain("secret-id-99")
    }

    @Test
    fun parseEncryptedImport_wrongPassword_returnsSafeSecurityException() {
        val rule = createSampleRule("r-safe", "Safe Rule")
        val encryptedJson = BackupManager.exportEncryptedToString(listOf(rule), "CorrectPassword123")

        val result = BackupManager.parseEncryptedImport(encryptedJson, "WrongPassword456")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun parseEncryptedImport_tamperedData_returnsSafeFailure() {
        val rule = createSampleRule("r-tamper", "Tamper Test")
        val validJson = BackupManager.exportEncryptedToString(listOf(rule), "Password123")

        val envelope = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString(FlowPilotEncryptedBackup.serializer(), validJson)

        // 1. Tamper ciphertext
        val tamperedCipher = if (envelope.ciphertext.startsWith("A")) "B" + envelope.ciphertext.drop(1) else "A" + envelope.ciphertext.drop(1)
        val tamperedCipherJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(ciphertext = tamperedCipher, data = tamperedCipher)
        )
        assertThat(BackupManager.parseEncryptedImport(tamperedCipherJson, "Password123").isFailure).isTrue()

        // 2. Tamper IV
        val tamperedIv = if (envelope.iv.startsWith("A")) "B" + envelope.iv.drop(1) else "A" + envelope.iv.drop(1)
        val tamperedIvJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(iv = tamperedIv)
        )
        assertThat(BackupManager.parseEncryptedImport(tamperedIvJson, "Password123").isFailure).isTrue()

        // 3. Tamper Salt
        val tamperedSalt = if (envelope.salt.startsWith("A")) "B" + envelope.salt.drop(1) else "A" + envelope.salt.drop(1)
        val tamperedSaltJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(salt = tamperedSalt)
        )
        assertThat(BackupManager.parseEncryptedImport(tamperedSaltJson, "Password123").isFailure).isTrue()
    }

    @Test
    fun parseEncryptedImport_rejectsUnsupportedVersionOrFormatOrIterations() {
        val rule = createSampleRule("r-meta", "Metadata Test")
        val validJson = BackupManager.exportEncryptedToString(listOf(rule), "Password123")
        val envelope = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString(FlowPilotEncryptedBackup.serializer(), validJson)

        // Unsupported format
        val badFormatJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(format = "unsupported_foreign_format")
        )
        val badFormatResult = BackupManager.parseEncryptedImport(badFormatJson, "Password123")
        assertThat(badFormatResult.isFailure).isTrue()
        assertThat(badFormatResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(badFormatResult.exceptionOrNull()?.message).contains("Unsupported backup format")

        // Unsupported version
        val badVersionJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(version = 3)
        )
        val badVersionResult = BackupManager.parseEncryptedImport(badVersionJson, "Password123")
        assertThat(badVersionResult.isFailure).isTrue()
        assertThat(badVersionResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(badVersionResult.exceptionOrNull()?.message).contains("Unsupported backup version")

        // Invalid iterations
        val zeroIterationsJson = kotlinx.serialization.json.Json.encodeToString(
            FlowPilotEncryptedBackup.serializer(),
            envelope.copy(iterations = 0)
        )
        val zeroIterationsResult = BackupManager.parseEncryptedImport(zeroIterationsJson, "Password123")
        assertThat(zeroIterationsResult.isFailure).isTrue()
        assertThat(zeroIterationsResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(zeroIterationsResult.exceptionOrNull()?.message).contains("Iteration count out of allowed range")
    }

    @Test
    fun exportEncryptedSingleToString_roundtripSingleRule_preservesSecretsAndEnabledState() {
        val singleRule = Automation(
            id = "single-rule-1",
            name = "Single Encrypted Rule",
            enabled = true,
            triggerEvent = TriggerEvent.CHARGER_CONNECTED,
            webhookUrl = "https://api.single.example/hook",
            webhookHeaders = "X-Auth: secret-value",
            webhookBody = "{\"ping\": true}",
            createdAt = 500L,
        )

        val password = "SinglePassword!1"
        val encryptedJson = BackupManager.exportEncryptedSingleToString(singleRule, password)

        assertThat(BackupManager.isEncryptedBackup(encryptedJson)).isTrue()
        assertThat(encryptedJson).doesNotContain("https://api.single.example/hook")
        assertThat(encryptedJson).doesNotContain("secret-value")

        val result = BackupManager.parseEncryptedImport(encryptedJson, password)
        assertThat(result.isSuccess).isTrue()
        val rules = result.getOrThrow()
        assertThat(rules).hasSize(1)
        val restored = rules.first()
        assertThat(restored.id).isEqualTo("single-rule-1")
        assertThat(restored.name).isEqualTo("Single Encrypted Rule")
        assertThat(restored.enabled).isTrue()
        assertThat(restored.webhookUrl).isEqualTo("https://api.single.example/hook")
        assertThat(restored.webhookHeaders).isEqualTo("X-Auth: secret-value")
        assertThat(restored.webhookBody).isEqualTo("{\"ping\": true}")
    }

    @Test
    fun passwordValidation_enforcesEightCharacterMinimum_anyCharactersAllowed() {
        assertThat(BackupManager.isValidPassword("1234567")).isFalse()
        assertThat(BackupManager.isValidPassword("")).isFalse()
        assertThat(BackupManager.isValidPassword(null as String?)).isFalse()

        assertThat(BackupManager.isValidPassword("12345678")).isTrue()
        assertThat(BackupManager.isValidPassword("  a!    ")).isTrue()
        assertThat(BackupManager.isValidPassword("密碼123456")).isTrue()

        val rule = createSampleRule("r-pass", "Pass Rule")

        // Under 8 chars throws on export
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.exportEncryptedToString(listOf(rule), "1234567")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.exportEncryptedSingleToString(rule, "1234567")
        }

        // Under 8 chars fails on parse import
        val validJson = BackupManager.exportEncryptedToString(listOf(rule), "12345678")
        val shortResult = BackupManager.parseEncryptedImport(validJson, "1234567")
        assertThat(shortResult.isFailure).isTrue()
        assertThat(shortResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun importRejectsShakeThresholdOutsideSupportedRange() {
        val shakeRule = Automation(
            id = "r-shake",
            name = "Shake Rule",
            triggerEvent = TriggerEvent.DEVICE_SHAKE,
            createdAt = 100L,
        )

        val tooFirm = BackupManager.parseImport(
            BackupManager.exportToString(listOf(shakeRule.copy(shakeThreshold = 61f))),
        )
        assertThat(tooFirm.isFailure).isTrue()
        assertThat(tooFirm.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)

        val tooSoft = BackupManager.parseImport(
            BackupManager.exportToString(listOf(shakeRule.copy(shakeThreshold = 0.5f))),
        )
        assertThat(tooSoft.isFailure).isTrue()

        val valid = BackupManager.parseImport(
            BackupManager.exportToString(listOf(shakeRule.copy(shakeThreshold = 12f))),
        )
        assertThat(valid.isSuccess).isTrue()
        assertThat(valid.getOrThrow().single().shakeThreshold).isEqualTo(12f)
    }

    @Test
    fun regularExport_regressionPreserved_omitsSecretsAndForcesDisabled() {
        val sensitiveRule = Automation(
            id = "r-reg",
            name = "Regression Rule",
            enabled = true,
            triggerEvent = TriggerEvent.BATTERY_BELOW,
            webhookUrl = "https://sensitive.example/reg",
            webhookHeaders = "Bearer secret",
            webhookBody = "secret body",
            createdAt = 100L,
        )

        // Regular export omits webhook secrets
        val regularFull = BackupManager.exportToString(listOf(sensitiveRule))
        assertThat(regularFull).doesNotContain("https://sensitive.example/reg")
        assertThat(regularFull).doesNotContain("secret body")

        // Regular import forces enabled = false
        val importedList = BackupManager.parseImport(regularFull).getOrThrow()
        assertThat(importedList.single().enabled).isFalse()

        // Regular import safely rejects encrypted backup
        val encryptedJson = BackupManager.exportEncryptedToString(listOf(sensitiveRule), "Password123")
        val rejectResult = BackupManager.parseImport(encryptedJson)
        assertThat(rejectResult.isFailure).isTrue()
        assertThat(rejectResult.exceptionOrNull()?.message).contains("Backup is encrypted")
    }

    @Test
    fun encryptedBackup_restoresAcrossDevices_reEncryptsWithLocalKeystore() = runTest {
        // Device 1: Rule has webhook secrets encrypted with Device 1's Keystore
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256)
        val device1Key = keyGen.generateKey()
        SecretCipher.secretKeyProvider = { device1Key }

        val originalRule = Automation(
            id = "cross-dev-rule",
            name = "Cross Device Rule",
            enabled = true,
            triggerEvent = TriggerEvent.BATTERY_BELOW,
            webhookUrl = "https://cross-device.example/hook?key=xyz",
            webhookHeaders = "Authorization: Token dev1-token",
            webhookBody = "{\"cross_device\": true}",
            createdAt = 1000L,
        )
        // Store on Device 1 in repository (which calls withEncryptedSecrets())
        repository.replaceAll(listOf(originalRule))
        val storedRaw = repository.rawDataStore.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("rules")]!!
        assertThat(storedRaw).contains("enc:v1:")

        // Export encrypted backup from Device 1 (using rule from repository flow or model)
        val loadedFromDev1 = repository.automations.first()
        val backupJson = BackupManager.exportEncryptedToString(loadedFromDev1, "SharedBackupPass123")

        // Device 2: Reset SecretCipher key to Device 2's key (device 1's key is not accessible)
        val device2Key = keyGen.generateKey()
        SecretCipher.secretKeyProvider = { device2Key }

        // Decrypt backup on Device 2 using password only (standard PBKDF2/AES-GCM, no AndroidKeystore needed)
        val decryptedResult = BackupManager.parseEncryptedImport(backupJson, "SharedBackupPass123")
        assertThat(decryptedResult.isSuccess).isTrue()
        val importedRules = decryptedResult.getOrThrow()
        assertThat(importedRules).hasSize(1)
        val importedRule = importedRules.first()
        assertThat(importedRule.webhookUrl).isEqualTo("https://cross-device.example/hook?key=xyz")
        assertThat(importedRule.enabled).isTrue()

        // Import into Device 2 repository
        repository.rawDataStore.edit { it.clear() }
        repository.importAutomations(importedRules, ImportStrategy.REPLACE_ALL)

        // Verify Device 2 re-encrypted secrets with Device 2's key
        val dev2StoredRaw = repository.rawDataStore.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("rules")]!!
        assertThat(dev2StoredRaw).contains("enc:v1:")
        assertThat(dev2StoredRaw).doesNotContain("https://cross-device.example")

        // Verify Device 2 runtime flow emits decrypted cleartext correctly
        val dev2Loaded = repository.automations.first().first()
        assertThat(dev2Loaded.webhookUrl).isEqualTo("https://cross-device.example/hook?key=xyz")
        assertThat(dev2Loaded.webhookHeaders).isEqualTo("Authorization: Token dev1-token")
        assertThat(dev2Loaded.webhookBody).isEqualTo("{\"cross_device\": true}")
        assertThat(dev2Loaded.enabled).isTrue()
    }

    @Test
    fun encryptedBackupFileNames_andPasswordValidation_followContracts() {
        val backupName = BackupManager.generateEncryptedBackupFileName()
        assertThat(backupName).startsWith("flowpilot_encrypted_backup_")
        assertThat(backupName).endsWith(".json")

        val ruleName = BackupManager.generateEncryptedRuleFileName("My Rule: Ultra / Power!")
        assertThat(ruleName).startsWith("flowpilot_encrypted_My_Rule__Ultra___P")
        assertThat(ruleName).endsWith(".json")

        assertThat(BackupManager.isValidPassword(null as CharSequence?)).isFalse()
        assertThat(BackupManager.isValidPassword("")).isFalse()
        assertThat(BackupManager.isValidPassword("1234567")).isFalse()
        assertThat(BackupManager.isValidPassword("12345678")).isTrue()
        assertThat(BackupManager.isValidPassword("secure-password-!@#$")).isTrue()
    }

    @Test
    fun parseEncryptedImport_rejectsOutOfRangeIterations_beforeDeriveKey() {
        val rule = createSampleRule("r-iter", "Iteration Test")
        val validJson = BackupManager.exportEncryptedToString(listOf(rule), "ValidPass123")

        // Reject iterations below MIN_PBKDF2_ITERATIONS (including zero and negative)
        val tooLowJson = validJson.replace(
            "\"iterations\": 600000",
            "\"iterations\": 9999"
        )
        val lowResult = BackupManager.parseEncryptedImport(tooLowJson, "ValidPass123")
        assertThat(lowResult.isFailure).isTrue()
        assertThat(lowResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(lowResult.exceptionOrNull()?.message).contains("Iteration count out of allowed range")

        val negativeJson = validJson.replace(
            "\"iterations\": 600000",
            "\"iterations\": -1"
        )
        val negResult = BackupManager.parseEncryptedImport(negativeJson, "ValidPass123")
        assertThat(negResult.isFailure).isTrue()
        assertThat(negResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(negResult.exceptionOrNull()?.message).contains("Iteration count out of allowed range")

        // Reject iterations above MAX_PBKDF2_ITERATIONS to prevent CPU DoS
        val tooHighJson = validJson.replace(
            "\"iterations\": 600000",
            "\"iterations\": 1000001"
        )
        val highResult = BackupManager.parseEncryptedImport(tooHighJson, "ValidPass123")
        assertThat(highResult.isFailure).isTrue()
        assertThat(highResult.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(highResult.exceptionOrNull()?.message).contains("Iteration count out of allowed range")
    }

    @Test
    fun encryptedExport_usesCurrentVersionAndIterations_roundTrips() {
        val rule = createSampleRule("r-v2", "V2 Rule")
        val json = BackupManager.exportEncryptedToString(listOf(rule), "ValidPass123")
        assertThat(json).contains("\"version\": 2")
        assertThat(json).contains("\"iterations\": 600000")
        val result = BackupManager.parseEncryptedImport(json, "ValidPass123")
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrThrow().single().id).isEqualTo("r-v2")
    }

    @Test
    fun legacyEncryptedBackup_version1With100kIterationsAnd6CharPassword_stillDecrypts() {
        val rule = createSampleRule("r-legacy", "Legacy Rule")
        val legacyJson = legacyEncrypt(rule, "legacy", 100_000)
        val result = BackupManager.parseEncryptedImport(legacyJson, "legacy")
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrThrow().single().id).isEqualTo("r-legacy")
        // Wrong password still fails
        assertThat(BackupManager.parseEncryptedImport(legacyJson, "wrong1").isFailure).isTrue()
    }

    @Test
    fun currentVersionBackup_rejectsPasswordUnderEightCharacters_beforeKeyDerivation() {
        val rule = createSampleRule("r-short", "Short")
        val json = BackupManager.exportEncryptedToString(listOf(rule), "ValidPass123")
        val result = BackupManager.parseEncryptedImport(json, "sixsix")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("at least 8")
    }

    @Test
    fun legacyEncryptedBackup_rejectsIterationsAboveLegacyMax() {
        val rule = createSampleRule("r-legacy-hi", "Legacy")
        val json = legacyEncrypt(rule, "legacy", 100_000)
            .replace("\"iterations\": 100000", "\"iterations\": 600000")
        val result = BackupManager.parseEncryptedImport(json, "legacy")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("Iteration count out of allowed range")
    }

    private fun legacyEncrypt(rule: Automation, password: String, iterations: Int): String {
        val plaintext = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(
            FlowPilotBackup.serializer(),
            FlowPilotBackup(automations = listOf(rule)),
        )
        val random = java.security.SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val key = javax.crypto.spec.SecretKeySpec(
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        val ct = java.util.Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
        val enc = java.util.Base64.getEncoder()
        return """{
  "format": "flowpilot_encrypted_backup",
  "version": 1,
  "iterations": $iterations,
  "salt": "${enc.encodeToString(salt)}",
  "iv": "${enc.encodeToString(iv)}",
  "ciphertext": "$ct",
  "data": "$ct",
  "exportedAt": 1,
  "appVersion": "0"
}"""
    }

    @Test
    fun isEncryptedBackup_distinguishesPlainAndEncryptedEnvelopes() {
        val plainJson = BackupManager.exportToString(listOf(createSampleRule("r1", "Plain")))
        assertThat(BackupManager.isEncryptedBackup(plainJson)).isFalse()

        val encryptedJson = BackupManager.exportEncryptedToString(
            listOf(createSampleRule("r2", "Encrypted")),
            "secret123"
        )
        assertThat(BackupManager.isEncryptedBackup(encryptedJson)).isTrue()
        assertThat(BackupManager.isEncryptedBackup("not json")).isFalse()
    }

    private fun multiTriggerRule() = createSampleRule("multi", "App or Wi-Fi").copy(
        triggerDefinitions = com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(
            com.flowpilot.app.data.model.TriggerDefinition.AppOpened("com.example", "Example"),
            com.flowpilot.app.data.model.TriggerDefinition.WifiConnected("Home"),
        )),
        actions = listOf(ActionType.SOUND_PROFILE_NORMAL, ActionType.VIBRATE),
        actionDelays = listOf(0, 2),
    )

    @Test fun multiTrigger_normalExportShareAndEncryptedRestore_preserveDefinitionsAndActionOrder() = runTest {
        val original = multiTriggerRule()
        val normal = BackupManager.parseImport(BackupManager.exportToString(listOf(original))).getOrThrow().single()
        val shared = BackupManager.parseImport(BackupManager.exportSingleToString(original)).getOrThrow().single()
        val encrypted = BackupManager.exportEncryptedToString(listOf(original), "ValidPass123")
        val restored = BackupManager.parseEncryptedImport(encrypted, "ValidPass123").getOrThrow().single()
        listOf(normal, shared, restored).forEach { parsed ->
            assertThat(parsed.triggerDefinitions).isEqualTo(original.triggerDefinitions)
            assertThat(parsed.effectiveActions).containsExactlyElementsIn(original.effectiveActions).inOrder()
            assertThat(parsed.effectiveActionDelays).containsExactly(0, 2).inOrder()
            assertThat(parsed.triggerEvent).isEqualTo(TriggerEvent.APP_OPENED)
            assertThat(parsed.appPackage).isEqualTo("com.example")
        }
        assertThat(normal.enabled).isFalse()
        assertThat(shared.enabled).isFalse()
        assertThat(restored.enabled).isTrue()
        repository.importAutomations(listOf(restored), ImportStrategy.REPLACE_ALL)
        val loaded = repository.automations.first().single()
        assertThat(loaded.id).isNotEqualTo(original.id)
        assertThat(loaded.triggerDefinitions).isEqualTo(original.triggerDefinitions)
        assertThat(loaded.enabled).isTrue()
        assertThat(loaded.effectiveActionDelays).containsExactly(0, 2).inOrder()
    }

    @Test fun invalidMultiTriggerImports_areRejectedBeforeRepositoryMutation() = runTest {
        val valid = multiTriggerRule()
        repository.replaceAll(listOf(createSampleRule("existing", "Existing")))
        val before = repository.automations.first()
        val invalidLists = listOf(
            com.flowpilot.app.data.model.TriggerDefinitions(items = emptyList()),
            com.flowpilot.app.data.model.TriggerDefinitions(items = List(6) { com.flowpilot.app.data.model.TriggerDefinition.ScreenOn }),
            com.flowpilot.app.data.model.TriggerDefinitions(version = 2, items = valid.triggerDefinitions!!.items),
            com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(com.flowpilot.app.data.model.TriggerDefinition.AppOpened(""))),
            com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(com.flowpilot.app.data.model.TriggerDefinition.WifiConnected("Home"), com.flowpilot.app.data.model.TriggerDefinition.BatteryBelow(101))),
            com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(com.flowpilot.app.data.model.TriggerDefinition.Schedule(1440))),
            com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(com.flowpilot.app.data.model.TriggerDefinition.Shake(Float.NaN))),
            com.flowpilot.app.data.model.TriggerDefinitions(items = listOf(com.flowpilot.app.data.model.TriggerDefinition.GeofenceEnter(geofenceLatitude = 91.0))),
        )
        invalidLists.forEach { definitions ->
            val bad = valid.copy(triggerDefinitions = definitions)
            if (definitions.items.none { it is com.flowpilot.app.data.model.TriggerDefinition.Shake && !it.shakeThreshold.isFinite() }) {
                assertThat(BackupManager.parseImport(BackupManager.exportSingleToString(bad)).isFailure).isTrue()
            }
            var rejected = false
            try { repository.importAutomations(listOf(bad), ImportStrategy.REPLACE_ALL) }
            catch (_: IllegalArgumentException) { rejected = true }
            assertThat(rejected).isTrue()
            assertThat(repository.automations.first()).isEqualTo(before)
        }
    }

    @Test fun resolveShareFile_acceptsPlainFileNameAndRejectsTraversal() {
        val shareDir = createTempDir(prefix = "share_dir_test")
        try {
            val valid = BackupManager.resolveShareFile(shareDir, "flowpilot_backup.json")
            assertThat(valid.parentFile).isEqualTo(shareDir.canonicalFile)
            assertThat(valid.name).isEqualTo("flowpilot_backup.json")

            for (bad in listOf("", " ", ".", "..", "../secret.json", "..\\secret.json", "sub/file.json", "sub\\file.json")) {
                assertThat(runCatching { BackupManager.resolveShareFile(shareDir, bad) }.exceptionOrNull())
                    .isInstanceOf(IllegalArgumentException::class.java)
            }
        } finally {
            shareDir.deleteRecursively()
        }
    }
}
