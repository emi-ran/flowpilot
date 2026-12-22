package com.flowpilot.app.data.backup

import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerDefinitions
import com.flowpilot.app.data.model.TriggerEvent
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportValidatorTest {

    private fun rule(
        id: String = "rule-1",
        trigger: TriggerEvent = TriggerEvent.NOTIFICATION_RECEIVED,
        triggerDefinitions: TriggerDefinitions? = null,
        ttsText: String = "",
        ttsAudioFileName: String = "",
        ttsSpeechRate: Float = 1.0f,
        actions: List<ActionType> = listOf(ActionType.SPEAK_TEXT),
    ) = Automation(
        id = id,
        name = "Speech rule",
        triggerEvent = trigger,
        triggerDefinitions = triggerDefinitions,
        actions = actions,
        action = actions.first(),
        ttsText = ttsText,
        ttsSpeechRate = ttsSpeechRate,
        ttsAudioFileName = ttsAudioFileName,
        createdAt = 1L,
    )

    private fun assertRejected(rule: Automation) {
        assertThrows(IllegalArgumentException::class.java) {
            ImportValidator.validate(listOf(rule))
        }
    }

    @Test fun intervalSchedulesAreValidatedAtImport() {
        val schedule = TriggerDefinition.Schedule(intervalMinutes = 15, windowStartMinute = 60, windowEndMinute = 120)
        fun intervalRule(value: TriggerDefinition.Schedule) = rule(triggerDefinitions = TriggerDefinitions(items = listOf(value)), actions = listOf(ActionType.NFC_ON))
        ImportValidator.validate(listOf(intervalRule(schedule)))
        assertRejected(intervalRule(schedule.copy(intervalMinutes = 1441)))
        assertRejected(intervalRule(schedule.copy(windowEndMinute = 60)))
        assertRejected(intervalRule(schedule.copy(windowEndMinute = null)))
    }

    @Test fun dismissNotificationRequiresNotificationTrigger() {
        val dismiss = listOf(ActionType.DISMISS_NOTIFICATION)
        ImportValidator.validate(listOf(rule(actions = dismiss)))
        ImportValidator.validate(
            listOf(rule(actions = dismiss).copy(dismissScope = com.flowpilot.app.data.model.NotificationDismissScope.ALL_FROM_PACKAGE)),
        )
        assertRejected(rule(trigger = TriggerEvent.CHARGER_CONNECTED, actions = dismiss))
    }

    @Test fun volumeFieldsAreValidatedIndependently() {
        val volumes = rule(actions = listOf(ActionType.SET_MEDIA_VOLUME, ActionType.SET_NOTIFICATION_VOLUME, ActionType.SET_ALARM_VOLUME))
            .copy(mediaVolumePercent = 20, notificationVolumePercent = 40, alarmVolumePercent = 80)
        ImportValidator.validate(listOf(volumes))
        ImportValidator.validate(listOf(volumes.copy(notificationVolumePercent = 0, alarmVolumePercent = 100)))
        assertRejected(volumes.copy(notificationVolumePercent = -1))
        assertRejected(volumes.copy(notificationVolumePercent = 101))
        assertRejected(volumes.copy(alarmVolumePercent = -1))
        assertRejected(volumes.copy(alarmVolumePercent = 101))
    }

    @Test fun legacyDeviceStateTriggerTargetsAreValidatedAtImport() {
        // A legacy rule whose stateValue is outside the device-state range used
        // to pass validation, get persisted, and then throw from
        // DeviceState.init on every normalizedTriggers() call (home list,
        // editor, engine), making the rule hard to even delete from the UI.
        val volume = rule(trigger = TriggerEvent.MEDIA_VOLUME, actions = listOf(ActionType.TORCH_ON))
        ImportValidator.validate(listOf(volume.copy(stateValue = 0)))
        ImportValidator.validate(listOf(volume.copy(stateValue = 50)))
        ImportValidator.validate(listOf(volume.copy(stateValue = 100)))
        assertRejected(volume.copy(stateValue = -1))
        assertRejected(volume.copy(stateValue = 101))
        assertRejected(volume.copy(stateValue = 999))

        val timeout = rule(trigger = TriggerEvent.SCREEN_TIMEOUT, actions = listOf(ActionType.TORCH_ON))
        ImportValidator.validate(listOf(timeout.copy(stateValue = 15)))
        ImportValidator.validate(listOf(timeout.copy(stateValue = 60)))
        ImportValidator.validate(listOf(timeout.copy(stateValue = 600)))
        assertRejected(timeout.copy(stateValue = 45))
        assertRejected(timeout.copy(stateValue = 0))

        // Multi-trigger DeviceState definitions are still rejected at the import boundary
        // even though DeviceState.init no longer throws for already-stored rules.
        assertRejected(
            volume.copy(
                triggerDefinitions = com.flowpilot.app.data.model.TriggerDefinitions(
                    items = listOf(com.flowpilot.app.data.model.TriggerDefinition.DeviceState(TriggerEvent.MEDIA_VOLUME, 999)),
                ),
            ),
        )
        assertRejected(
            timeout.copy(
                triggerDefinitions = com.flowpilot.app.data.model.TriggerDefinitions(
                    items = listOf(com.flowpilot.app.data.model.TriggerDefinition.DeviceState(TriggerEvent.SCREEN_TIMEOUT, 45)),
                ),
            ),
        )
        assertRejected(
            volume.copy(
                triggerDefinitions = com.flowpilot.app.data.model.TriggerDefinitions(
                    items = listOf(com.flowpilot.app.data.model.TriggerDefinition.DeviceState(TriggerEvent.CHARGER_CONNECTED, 30)),
                ),
            ),
        )
    }

    @Test
    fun alarmDaysAcceptCalendarValuesAndRejectOutOfRangeValues() {
        val alarm = rule(actions = listOf(ActionType.CREATE_ALARM))
        ImportValidator.validate(listOf(alarm))
        ImportValidator.validate(listOf(alarm.copy(alarmDays = listOf(1, 3, 7))))
        assertRejected(alarm.copy(alarmDays = listOf(0)))
        assertRejected(alarm.copy(alarmDays = listOf(8)))
    }

    @Test
    fun calendarTimesValidateDefaultsExplicitRangesAndOverflow() {
        val calendar = rule(actions = listOf(ActionType.CREATE_CALENDAR_EVENT))
        ImportValidator.validate(listOf(calendar))
        ImportValidator.validate(listOf(calendar.copy(calendarStartMillis = 100, calendarEndMillis = 200)))
        assertRejected(calendar.copy(calendarStartMillis = -1))
        assertRejected(calendar.copy(calendarEndMillis = -1))
        assertRejected(calendar.copy(calendarStartMillis = 200, calendarEndMillis = 200))
        assertRejected(calendar.copy(calendarStartMillis = 201, calendarEndMillis = 200))
        assertRejected(calendar.copy(calendarStartMillis = Long.MAX_VALUE))
    }

    @Test
    fun calendarSelectionAcceptsLegacyOrCompleteButRejectsPartial() {
        val calendar = rule(actions = listOf(ActionType.CREATE_CALENDAR_EVENT))
        ImportValidator.validate(listOf(calendar))
        ImportValidator.validate(listOf(calendar.copy(calendarAccountName = "account", calendarAccountType = "type", calendarName = "name")))
        assertRejected(calendar.copy(calendarAccountName = "account"))
        assertRejected(calendar.copy(calendarAccountName = "account", calendarAccountType = "type", calendarName = " "))
    }
    @Test
    fun musicImportRequiresMatchingServiceAndFields() {
        val search = rule(actions = listOf(ActionType.MUSIC_SEARCH)).copy(
            musicAppPackage = "com.spotify.music", musicQuery = "song",
        )
        ImportValidator.validate(listOf(search))
        assertRejected(search.copy(musicQuery = " "))
        assertRejected(search.copy(musicAppPackage = "unknown"))
        val link = search.copy(action = ActionType.MUSIC_PLAY_LINK, actions = listOf(ActionType.MUSIC_PLAY_LINK),
            musicLink = "https://open.spotify.com/track/abc?si=share")
        ImportValidator.validate(listOf(link))
        assertRejected(link.copy(musicAppPackage = "com.google.android.apps.youtube.music"))
        assertRejected(link.copy(musicLink = "https://open.spotify.com.evil.test/track/abc"))
    }

    @Test
    fun musicImportAcceptsValidTemplatesButRejectsMalformedOrEscapedExpressions() {
        val link = rule(actions = listOf(ActionType.MUSIC_PLAY_LINK)).copy(
            musicAppPackage = "com.spotify.music", musicLink = "\${notification.text|trim}",
        )
        ImportValidator.validate(listOf(link))
        ImportValidator.validate(listOf(link.copy(musicLink = "https://open.spotify.com/track/\${notification.title}")))
        assertRejected(link.copy(musicLink = "\$\${notification.text}"))
        assertRejected(link.copy(musicLink = "\${notification.text|badFilter}"))
        assertRejected(link.copy(musicLink = "\${notification.text"))
        assertRejected(link.copy(musicAppPackage = "unknown"))
    }


    @Test
    fun dynamicRuleWithoutAudioIsAccepted() {
        ImportValidator.validate(
            listOf(rule(ttsText = "\${notification.text|stripPrefix:\"tts\"|trim}")),
        )
    }

    @Test
    fun legacyRuleWithSafeFileNameIsAccepted() {
        ImportValidator.validate(
            listOf(rule(ttsText = "", ttsAudioFileName = "tts_rule-1_0123456789abcdef.wav")),
        )
    }

    @Test
    fun contentAddressedFileNameIsAcceptedWhenTextIsPresent() {
        val contentName = "tts_" + "a".repeat(32) + ".wav"
        ImportValidator.validate(
            listOf(rule(ttsText = "Battery is \${batteryPercent}", ttsAudioFileName = contentName)),
        )
    }

    @Test
    fun unsafeCacheNamesAreRejected() {
        assertRejected(rule(ttsAudioFileName = "../../tts_evil.wav"))
        assertRejected(rule(ttsAudioFileName = "tts_evil.wav"))
        assertRejected(rule(ttsText = "Hello", ttsAudioFileName = "tts_" + "A".repeat(32) + ".wav"))
    }

    @Test
    fun speechWithoutTextOrLegacyAudioIsRejected() {
        assertRejected(rule(ttsText = "", ttsAudioFileName = ""))
        assertRejected(rule(ttsText = "", ttsAudioFileName = "tts_" + "a".repeat(32) + ".wav"))
    }

    @Test
    fun oversizedTemplateIsRejected() {
        assertRejected(rule(ttsText = "a".repeat(TemplateRenderer.MAX_TEMPLATE_LENGTH + 1)))
    }

    @Test
    fun speechRateOutsideEditorRangeIsRejected() {
        assertRejected(rule(ttsText = "Hello", ttsSpeechRate = 0.1f))
        assertRejected(rule(ttsText = "Hello", ttsSpeechRate = 2.5f))
    }

    @Test
    fun unknownTtsVariableIsRejected() {
        assertRejected(rule(ttsText = "\${clipboard.text}"))
        assertRejected(rule(trigger = TriggerEvent.WIFI_CONNECTED, ttsText = "\${notification.text}"))
    }

    @Test
    fun malformedTtsExpressionIsRejected() {
        assertRejected(rule(ttsText = "\${notification.text"))
    }

    @Test
    fun multiTriggerRuleMayUseTheUnionOfEventVariables() {
        ImportValidator.validate(
            listOf(
                rule(
                    triggerDefinitions = TriggerDefinitions(
                        items = listOf(
                            TriggerDefinition.Notification(),
                            TriggerDefinition.WifiConnected(wifiSsid = "Home_5G"),
                        ),
                    ),
                    ttsText = "\${notification.text|trim} on \${wifi.ssid}",
                ),
            ),
        )
    }
}
