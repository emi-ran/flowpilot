package com.flowpilot.app.data.model

import com.flowpilot.app.actions.JsonCommandToken
import com.flowpilot.app.data.backup.ImportValidator
import com.flowpilot.app.engine.FlipOrientation
import com.flowpilot.app.engine.LiveSystemState
import com.flowpilot.app.engine.RuleEvaluator
import com.flowpilot.app.engine.TransientNotificationEvent
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AutomationPresetsTest {

    private fun preset(id: String) = AutomationPresets.all.first { it.id == "preset_$id" }

    /** What the user picks in the editor before a preset with a required choice can be saved. */
    private fun filled(preset: AutomationPreset): Automation {
        val template = preset.template
        if (preset.requiredChoice == null) return template
        val app = "com.example.video" to "Video"
        val triggers = template.normalizedTriggers().map {
            when (it) {
                is TriggerDefinition.WifiConnected -> it.copy(wifiSsid = "Home")
                is TriggerDefinition.WifiDisconnected -> it.copy(wifiSsid = "Home")
                is TriggerDefinition.Sms -> it.copy(smsSenderFilter = "+905551112233")
                is TriggerDefinition.BluetoothConnected -> it.copy(bluetoothDeviceAddress = "00:11:22:33:44:55")
                else -> it
            }
        }.withApp(app)
        return template.copy(
            triggerDefinitions = TriggerDefinitions(items = triggers),
            flow = template.flow?.let { flow -> flow.copy(branch = flow.branch?.withApp(app)) },
        )
    }

    private fun at(time: String) = LocalDate.of(2026, 3, 4).atTime(LocalTime.parse(time))
        .atZone(ZoneId.of("Europe/Istanbul")).toInstant().toEpochMilli()

    private fun thenRuns(id: String, state: LiveSystemState = LiveSystemState(), time: String = "12:00"): Boolean? {
        val branch = preset(id).template.flow!!.branch!!
        val condition = branch.flattenConditions().single()
        return if (condition.type == ConditionType.TIME_BETWEEN) {
            RuleEvaluator.matchesConditions(listOf(condition), state, at(time), ZoneId.of("Europe/Istanbul"))
        } else {
            RuleEvaluator.evaluateFlowBranch(branch, state)
        }
    }

    @Test
    fun `presets are listed by everyday usefulness with distinct ids and icons`() {
        assertEquals(
            listOf(
                "night_mode", "flip_silence", "headphones", "in_car", "focus_mode", "leaving_home", "welcome_home",
                "rotate_video", "forgotten_flashlight", "shake_torch", "back_tap_screenshot", "battery_emergency", "full_battery",
                "forgotten_hotspot", "find_phone", "sms_location_responder", "ntfy_control",
            ),
            AutomationPresets.all.map { it.id.removePrefix("preset_") },
        )
        assertEquals(17, AutomationPresets.all.map { it.iconName }.toSet().size)
        assertEquals(PresetCategory.entries.toSet(), AutomationPresets.all.map { it.category }.toSet())
    }

    @Test
    fun `every preset is valid once its required choice is filled`() {
        for (preset in AutomationPresets.all) {
            val rule = filled(preset)
            assertTrue(preset.id, rule.normalizedTriggers().all { it.isValidTriggerDefinition() })
            assertEquals(preset.id, rule.effectiveActions.size, rule.effectiveActionDelays.size)
            assertEquals(preset.id, 0, rule.cooldownMinutes)
        }
        ImportValidator.validate(AutomationPresets.all.mapIndexed { index, preset -> filled(preset).copy(id = "rule$index") })
    }

    @Test
    fun `ntfy preset preselects its app and generates a fresh token on each application`() {
        val preset = preset("ntfy_control")
        val template = "\${notification.text}"
        assertEquals(PresetCategory.CONNECTIVITY, preset.category)
        assertNull(preset.requirement)
        assertEquals(template, preset.template.jsonCommandSource)

        val first = preset.instantiate()
        assertEquals(
            listOf(
                TriggerDefinition.Notification(
                    notificationAppPackage = "io.heckel.ntfy",
                    notificationAppName = "ntfy",
                    notificationMessageFilter = "\"token\"",
                ),
            ),
            first.normalizedTriggers(),
        )
        assertEquals(listOf(ActionType.EXECUTE_JSON_COMMAND), first.effectiveActions)
        val (firstToken, firstSource) = JsonCommandToken.split(first.jsonCommandSource)
        val (secondToken, secondSource) = JsonCommandToken.split(preset.instantiate().jsonCommandSource)
        assertEquals(template, firstSource)
        assertEquals(template, secondSource)
        assertTrue(firstToken.isNotEmpty() && JsonCommandToken.isValidToken(firstToken))
        assertTrue(secondToken.isNotEmpty() && JsonCommandToken.isValidToken(secondToken))
        assertNotEquals(firstToken, secondToken)
        assertEquals(template, preset.template.jsonCommandSource)
        assertEquals("", preset("rotate_video").instantiate().jsonCommandSource)
    }

    @Test
    fun ntfyPresetMatchesCommandAndSkipsSubscriptionStatus() {
        val rule = preset("ntfy_control").instantiate().copy(enabled = true)
        val status = TransientNotificationEvent(
            packageName = "io.heckel.ntfy",
            postTime = 1L,
            key = "status",
            title = "Listening for incoming notifications",
            text = "Subscribed to phone-control topic",
        )
        val (token, _) = JsonCommandToken.split(rule.jsonCommandSource)
        val command = status.copy(
            key = "command",
            title = "phone-control",
            text = """{"version":1,"token" : "$token","action":"TORCH_TOGGLE","params":{}}""",
        )

        assertTrue(RuleEvaluator.evaluateNotification(listOf(rule), status).isEmpty())
        assertEquals(1, RuleEvaluator.evaluateNotification(listOf(rule), command).size)
    }

    @Test
    fun `required choices block until filled and are dropped with their trigger`() {
        val choices = AutomationPresets.all.filter { it.requiredChoice != null }
        assertEquals(
            listOf("in_car", "leaving_home", "welcome_home", "rotate_video", "sms_location_responder"),
            choices.map { it.id.removePrefix("preset_") },
        )
        for (preset in choices) {
            val requirement = preset.requirement!!
            val empty = preset.template.normalizedTriggers()
            assertTrue(preset.id, empty.all(requirement::isMissing))
            assertFalse(preset.id, filled(preset).normalizedTriggers().any(requirement::isMissing))
            assertTrue(preset.id, requirement.appliesTo(empty))
            assertFalse(preset.id, requirement.appliesTo(listOf(TriggerDefinition.ScreenOn)))
        }
        assertNull(preset("night_mode").requirement)
        // Leaving home is about one direction only; replacing it with the other drops the requirement.
        val leaving = preset("leaving_home").requirement!!
        assertFalse(leaving.appliesTo(listOf(TriggerDefinition.WifiConnected())))
        assertFalse(leaving.isMissing(TriggerDefinition.WifiConnected()))
    }

    @Test
    fun `one picked app fills both triggers and the condition`() {
        val template = preset("rotate_video").template
        val before = template.normalizedTriggers()
        val picked = listOf(TriggerDefinition.AppOpened("com.example.video", "Video"), before[1])
        val app = pickedApp(before, picked)!!
        assertEquals(
            listOf(TriggerDefinition.AppOpened(app.first, app.second), TriggerDefinition.AppClosed(app.first, app.second)),
            picked.withApp(app),
        )
        assertEquals(app.first, template.flow!!.branch!!.withApp(app).flattenConditions().single().appPackage)
        assertNull(pickedApp(before, before))
    }

    @Test
    fun `night mode and focus switch over exactly on the hour`() {
        assertEquals(true, thenRuns("night_mode", time = "23:00"))
        assertEquals(true, thenRuns("night_mode", time = "00:00"))
        assertEquals(true, thenRuns("night_mode", time = "06:59"))
        assertEquals(false, thenRuns("night_mode", time = "07:00"))
        assertEquals(false, thenRuns("night_mode", time = "22:59"))
        assertEquals(true, thenRuns("focus_mode", time = "09:00"))
        assertEquals(true, thenRuns("focus_mode", time = "17:59"))
        assertEquals(false, thenRuns("focus_mode", time = "18:00"))
        assertEquals(listOf(23 * 60, 7 * 60), preset("night_mode").template.normalizedTriggers()
            .map { (it as TriggerDefinition.Schedule).scheduledMinute })
        assertEquals(listOf(9 * 60, 18 * 60), preset("focus_mode").template.normalizedTriggers()
            .map { (it as TriggerDefinition.Schedule).scheduledMinute })
    }

    @Test
    fun `flip headphones and rotate presets undo through otherwise`() {
        assertEquals(true, thenRuns("flip_silence", LiveSystemState(orientation = FlipOrientation.FACE_DOWN)))
        assertEquals(false, thenRuns("flip_silence", LiveSystemState(orientation = FlipOrientation.FACE_UP)))
        assertEquals(listOf(ActionType.DND_OFF), preset("flip_silence").template.flow!!.elseActions)
        assertEquals(true, thenRuns("headphones", LiveSystemState(isHeadsetConnected = true)))
        assertEquals(false, thenRuns("headphones", LiveSystemState(isHeadsetConnected = false)))
        assertEquals(listOf(ActionType.MEDIA_PAUSE), preset("headphones").template.flow!!.elseActions)

        val app = "com.example.video" to "Video"
        val branch = preset("rotate_video").template.flow!!.branch!!.withApp(app)
        fun rotate(foreground: String?) = RuleEvaluator.evaluateFlowBranch(branch, LiveSystemState(foregroundPackage = foreground))
        assertEquals(true, rotate(app.first))
        assertEquals(false, rotate("com.example.launcher"))
        assertEquals("No app in front, e.g. screen off", false, rotate(""))
        assertNull("Unreadable usage access runs neither side", rotate(null))
    }

    @Test
    fun `forgotten switches turn off after their hold time`() {
        val flashlight = preset("forgotten_flashlight").template
        assertEquals(TriggerEvent.TORCH_ON, flashlight.triggerEvent)
        assertEquals(listOf(10), flashlight.flow!!.holdMinutes)
        assertEquals(listOf(ActionType.TORCH_OFF), flashlight.effectiveActions)
        val hotspot = preset("forgotten_hotspot").template
        assertEquals(TriggerEvent.HOTSPOT_ON, hotspot.triggerEvent)
        assertEquals(listOf(60), hotspot.flow!!.holdMinutes)
        assertEquals(listOf(ActionType.HOTSPOT_OFF), hotspot.effectiveActions)
    }

    @Test
    fun `remaining presets keep their behaviour`() {
        val emergency = preset("battery_emergency").template
        assertTrue("Flat conditions must stay empty for older readers", emergency.conditions.isEmpty())
        assertTrue((emergency.conditionTree as ConditionNode.Group).negate)

        assertEquals(100, preset("full_battery").template.batteryLevel)

        val sms = preset("sms_location_responder").template
        assertEquals(listOf(ActionType.LOCATION_ON, ActionType.SEND_SMS), sms.effectiveActions)
        assertEquals(listOf(0, 5), sms.effectiveActionDelays)
        assertTrue(sms.smsRecipient.contains("\${sms.sender}"))
        assertTrue(sms.smsMessage.contains("\${location.maps_url}"))

        val find = preset("find_phone").template
        assertEquals(100, find.alarmVolumePercent)
        assertTrue(find.soundStopOnUnlock)
    }
}
