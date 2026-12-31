package com.flowpilot.app.data.model

import androidx.annotation.StringRes
import com.flowpilot.app.R
import com.flowpilot.app.actions.JsonCommandToken

/**
 * Predefined automation preset categories for UI filtering.
 */
enum class PresetCategory(val label: String) {
    ROUTINE("Routines"),
    BATTERY("Battery & Power"),
    GESTURES("Sensors & Gestures"),
    SAFETY_LOCATION("Safety & Location"),
    CONNECTIVITY("Network & Connectivity"),
}

/** Something a preset leaves empty on purpose: the user has to pick it before the first save. */
enum class PresetChoice { WIFI, SMS_SENDER, APP, BLUETOOTH }

/**
 * The pending [PresetChoice] of an applied preset, limited to the trigger types the preset added.
 * Only the editor knows about it: "any" stays valid in hand-made, saved and imported rules.
 */
data class PresetRequirement(val choice: PresetChoice, val events: Set<TriggerEvent>) {
    fun isMissing(definition: TriggerDefinition): Boolean = definition.event in events && when (definition) {
        is TriggerDefinition.WifiConnected -> definition.wifiSsid.isBlank()
        is TriggerDefinition.WifiDisconnected -> definition.wifiSsid.isBlank()
        is TriggerDefinition.Sms -> definition.smsSenderFilter.isBlank()
        is TriggerDefinition.AppOpened -> definition.appPackage.isBlank()
        is TriggerDefinition.AppClosed -> definition.appPackage.isBlank()
        is TriggerDefinition.BluetoothConnected -> definition.bluetoothDeviceAddress.isBlank()
        else -> false
    }

    /** False once the user removed or replaced every trigger the requirement was about. */
    fun appliesTo(triggers: List<TriggerDefinition>): Boolean = triggers.any { it.event in events }
}

/** The app just picked on one app trigger, as (package, name); null when no app changed. */
internal fun pickedApp(previous: List<TriggerDefinition>, updated: List<TriggerDefinition>): Pair<String, String>? =
    updated.filterIndexed { index, definition -> definition != previous.getOrNull(index) }
        .firstNotNullOfOrNull { definition ->
            when (definition) {
                is TriggerDefinition.AppOpened -> definition.appPackage to definition.appName
                is TriggerDefinition.AppClosed -> definition.appPackage to definition.appName
                else -> null
            }?.takeIf { it.first.isNotBlank() }
        }

internal fun List<TriggerDefinition>.withApp(app: Pair<String, String>): List<TriggerDefinition> = map {
    when (it) {
        is TriggerDefinition.AppOpened -> TriggerDefinition.AppOpened(app.first, app.second)
        is TriggerDefinition.AppClosed -> TriggerDefinition.AppClosed(app.first, app.second)
        else -> it
    }
}

internal fun ConditionNode.Group.withApp(app: Pair<String, String>): ConditionNode.Group = copy(
    children = children.map { node ->
        when (node) {
            is ConditionNode.Group -> node.withApp(app)
            is ConditionNode.Leaf ->
                if (node.condition.type != ConditionType.APP_IN_FOREGROUND) node
                else ConditionNode.Leaf(node.condition.copy(appPackage = app.first, appName = app.second))
        }
    },
)

/**
 * A ready-to-use automation template that can be applied to the creation form with a single tap.
 */
data class AutomationPreset(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val category: PresetCategory,
    val iconName: String,
    val template: Automation,
    val requiredChoice: PresetChoice? = null,
    val generateCommandToken: Boolean = false,
) {
    fun instantiate(): Automation {
        if (!generateCommandToken) return template
        val source = JsonCommandToken.compose(JsonCommandToken.generate(), template.jsonCommandSource)
        return template.copy(jsonCommandSource = source)
    }

    val requirement: PresetRequirement?
        get() = requiredChoice?.let { choice ->
            PresetRequirement(choice, template.normalizedTriggers().map { it.event }.toSet())
        }
}

object AutomationPresets {

    private val everyDay = setOf(1, 2, 3, 4, 5, 6, 7)
    private val weekdays = setOf(1, 2, 3, 4, 5)

    private fun template(
        name: String,
        triggers: List<TriggerDefinition>,
        actions: List<ActionType>,
        delays: List<Int> = actions.map { 0 },
    ): Automation = Automation(id = "", name = name, createdAt = 0, actions = actions, actionDelays = delays)
        .withTrigger(triggers.first())
        .copy(triggerDefinitions = TriggerDefinitions(items = triggers))

    private fun at(hour: Int, days: Set<Int>) = TriggerDefinition.Schedule(scheduledMinute = hour * 60, scheduledDays = days)

    /** Run the rule's actions while [condition] holds, [otherwise] when it does not. */
    private fun Automation.either(condition: RuleCondition, otherwise: List<ActionType>) = copy(
        flow = RuleFlow(
            branch = ConditionNode.Group(children = listOf(ConditionNode.Leaf(condition))),
            elseActions = otherwise,
        ),
    )

    /** [TIME_BETWEEN][ConditionType.TIME_BETWEEN] includes its end minute, so stop one minute early. */
    private fun between(startHour: Int, endHour: Int) = RuleCondition(
        type = ConditionType.TIME_BETWEEN,
        startMinute = startHour * 60,
        endMinute = endHour * 60 - 1,
    )

    private fun stillOnFor(event: TriggerEvent, minutes: Int, name: String, off: ActionType) =
        template(name, listOf(TriggerDefinition.DeviceState(event)), listOf(off))
            .copy(flow = RuleFlow(holdMinutes = listOf(minutes)))

    /** Ordered by everyday usefulness. */
    val all: List<AutomationPreset> = listOf(
        AutomationPreset(
            id = "preset_night_mode",
            titleRes = R.string.preset_night_mode_title,
            descriptionRes = R.string.preset_night_mode_desc,
            category = PresetCategory.ROUTINE,
            iconName = "Bedtime",
            template = template(
                "Night mode",
                listOf(at(23, everyDay), at(7, everyDay)),
                listOf(ActionType.DND_ON, ActionType.SOUND_PROFILE_SILENT),
            ).either(between(23, 7), listOf(ActionType.DND_OFF, ActionType.SOUND_PROFILE_NORMAL)),
        ),
        AutomationPreset(
            id = "preset_flip_silence",
            titleRes = R.string.preset_flip_silence_title,
            descriptionRes = R.string.preset_flip_silence_desc,
            category = PresetCategory.GESTURES,
            iconName = "DoNotDisturb",
            // Screen-off detection: a phone lying face down has its screen off when it is picked up.
            template = template(
                "Flip to silence",
                listOf(
                    TriggerDefinition.FlipDown(flipScreenOffDetection = true),
                    TriggerDefinition.FlipUp(flipScreenOffDetection = true),
                ),
                listOf(ActionType.DND_ON, ActionType.VIBRATE),
            ).copy(vibrationPattern = VibrationPattern.PULSE, vibrationDurationMs = 150)
                .either(RuleCondition(ConditionType.FACE_DOWN), listOf(ActionType.DND_OFF)),
        ),
        AutomationPreset(
            id = "preset_headphones",
            titleRes = R.string.preset_headphones_title,
            descriptionRes = R.string.preset_headphones_desc,
            category = PresetCategory.CONNECTIVITY,
            iconName = "Headphones",
            template = template(
                "Headphones",
                listOf(TriggerDefinition.HeadsetConnected, TriggerDefinition.HeadsetDisconnected),
                listOf(ActionType.MEDIA_PLAY),
            ).either(RuleCondition(ConditionType.HEADSET_CONNECTED), listOf(ActionType.MEDIA_PAUSE)),
        ),
        AutomationPreset(
            id = "preset_in_car",
            titleRes = R.string.preset_in_car_title,
            descriptionRes = R.string.preset_in_car_desc,
            category = PresetCategory.CONNECTIVITY,
            iconName = "DirectionsCar",
            requiredChoice = PresetChoice.BLUETOOTH,
            template = template(
                "In the car",
                listOf(TriggerDefinition.BluetoothConnected()),
                listOf(ActionType.SET_MEDIA_VOLUME, ActionType.MEDIA_PLAY),
            ).copy(mediaVolumePercent = 80),
        ),
        AutomationPreset(
            id = "preset_focus_mode",
            titleRes = R.string.preset_focus_title,
            descriptionRes = R.string.preset_focus_desc,
            category = PresetCategory.ROUTINE,
            iconName = "Work",
            template = template(
                "Focus",
                listOf(at(9, weekdays), at(18, weekdays)),
                listOf(ActionType.DND_ON, ActionType.SOUND_PROFILE_VIBRATE),
            ).either(between(9, 18), listOf(ActionType.DND_OFF, ActionType.SOUND_PROFILE_NORMAL)),
        ),
        AutomationPreset(
            id = "preset_leaving_home",
            titleRes = R.string.preset_leaving_home_title,
            descriptionRes = R.string.preset_leaving_home_desc,
            category = PresetCategory.CONNECTIVITY,
            iconName = "Logout",
            requiredChoice = PresetChoice.WIFI,
            template = template(
                "Leaving home",
                listOf(TriggerDefinition.WifiDisconnected()),
                listOf(ActionType.MOBILE_DATA_ON, ActionType.SOUND_PROFILE_NORMAL, ActionType.SET_MEDIA_VOLUME),
            ).copy(mediaVolumePercent = 80),
        ),
        AutomationPreset(
            id = "preset_welcome_home",
            titleRes = R.string.preset_welcome_home_title,
            descriptionRes = R.string.preset_welcome_home_desc,
            category = PresetCategory.CONNECTIVITY,
            iconName = "Home",
            requiredChoice = PresetChoice.WIFI,
            template = template(
                "Arriving home",
                listOf(TriggerDefinition.WifiConnected()),
                listOf(ActionType.MOBILE_DATA_OFF, ActionType.SET_SCREEN_BRIGHTNESS),
            ).copy(screenBrightnessPercent = 50),
        ),
        AutomationPreset(
            id = "preset_rotate_video",
            titleRes = R.string.preset_rotate_video_title,
            descriptionRes = R.string.preset_rotate_video_desc,
            category = PresetCategory.ROUTINE,
            iconName = "ScreenRotation",
            requiredChoice = PresetChoice.APP,
            template = template(
                "Rotate in video app",
                listOf(TriggerDefinition.AppOpened(), TriggerDefinition.AppClosed()),
                listOf(ActionType.AUTO_ROTATE_ON),
            ).either(RuleCondition(ConditionType.APP_IN_FOREGROUND), listOf(ActionType.AUTO_ROTATE_OFF)),
        ),
        AutomationPreset(
            id = "preset_forgotten_flashlight",
            titleRes = R.string.preset_forgotten_flashlight_title,
            descriptionRes = R.string.preset_forgotten_flashlight_desc,
            category = PresetCategory.BATTERY,
            iconName = "FlashlightOff",
            template = stillOnFor(TriggerEvent.TORCH_ON, 10, "Forgotten flashlight", ActionType.TORCH_OFF),
        ),
        AutomationPreset(
            id = "preset_shake_torch",
            titleRes = R.string.preset_shake_torch_title,
            descriptionRes = R.string.preset_shake_torch_desc,
            category = PresetCategory.GESTURES,
            iconName = "FlashlightOn",
            template = template(
                "Shake for flashlight",
                listOf(TriggerDefinition.Shake(Automation.DEFAULT_SHAKE_THRESHOLD)),
                listOf(ActionType.TORCH_TOGGLE, ActionType.VIBRATE),
            ).copy(vibrationPattern = VibrationPattern.DOUBLE_TAP, vibrationDurationMs = 180),
        ),
        AutomationPreset(
            id = "preset_back_tap_screenshot",
            titleRes = R.string.preset_back_tap_screenshot_title,
            descriptionRes = R.string.preset_back_tap_screenshot_desc,
            category = PresetCategory.GESTURES,
            iconName = "Screenshot",
            template = template(
                "Back tap screenshot",
                listOf(TriggerDefinition.BackDoubleTap()),
                listOf(ActionType.TAKE_SCREENSHOT),
            ),
        ),
        AutomationPreset(
            id = "preset_battery_emergency",
            titleRes = R.string.preset_battery_emergency_title,
            descriptionRes = R.string.preset_battery_emergency_desc,
            category = PresetCategory.BATTERY,
            iconName = "BatteryAlert",
            template = Automation(
                id = "",
                name = "Pil azalınca tasarrufa geç",
                triggerEvent = TriggerEvent.BATTERY_BELOW,
                batteryLevel = 15,
                // Below 15% while charging usually recovers on its own, so only act unplugged.
                // `conditions` stays empty: a reader that ignores the tree keeps the old
                // behaviour instead of applying an inverted flat list.
                conditionTree = ConditionNode.Group(
                    combinator = ConditionCombinator.AND,
                    negate = true,
                    children = listOf(
                        ConditionNode.Leaf(RuleCondition(type = ConditionType.CHARGER_CONNECTED))
                    ),
                ),
                actions = listOf(
                    ActionType.BATTERY_SAVER_ON,
                    ActionType.SET_SCREEN_BRIGHTNESS,
                    ActionType.BLUETOOTH_OFF,
                    ActionType.DARK_THEME_ON,
                ),
                actionDelays = listOf(0, 0, 0, 0),
                screenBrightnessPercent = 15,
                createdAt = 0,
            ),
        ),
        AutomationPreset(
            id = "preset_full_battery",
            titleRes = R.string.preset_full_battery_title,
            descriptionRes = R.string.preset_full_battery_desc,
            category = PresetCategory.BATTERY,
            iconName = "BatteryFull",
            template = template(
                "Battery full",
                listOf(TriggerDefinition.BatteryAbove(100)),
                listOf(ActionType.SHOW_NOTIFICATION, ActionType.PLAY_SOUND),
            ).copy(
                conditions = listOf(RuleCondition(ConditionType.CHARGER_CONNECTED)),
                soundPreset = SoundPreset.NOTIFICATION,
            ),
        ),
        AutomationPreset(
            id = "preset_forgotten_hotspot",
            titleRes = R.string.preset_forgotten_hotspot_title,
            descriptionRes = R.string.preset_forgotten_hotspot_desc,
            category = PresetCategory.BATTERY,
            iconName = "WifiTetheringOff",
            template = stillOnFor(TriggerEvent.HOTSPOT_ON, 60, "Forgotten hotspot", ActionType.HOTSPOT_OFF),
        ),
        AutomationPreset(
            id = "preset_find_phone",
            titleRes = R.string.preset_find_phone_title,
            descriptionRes = R.string.preset_find_phone_desc,
            category = PresetCategory.SAFETY_LOCATION,
            iconName = "NotificationsActive",
            template = template(
                "Find my phone",
                listOf(TriggerDefinition.Sms("", SmsMatchMode.CONTAINS, "FINDMYPHONE")),
                listOf(ActionType.SET_ALARM_VOLUME, ActionType.PLAY_SOUND, ActionType.TORCH_ON),
            ).copy(
                alarmVolumePercent = 100,
                soundPreset = SoundPreset.ALARM,
                soundDurationMs = 30_000,
                soundStopOnUnlock = true,
            ),
        ),
        AutomationPreset(
            id = "preset_sms_location_responder",
            titleRes = R.string.preset_sms_location_title,
            descriptionRes = R.string.preset_sms_location_desc,
            category = PresetCategory.SAFETY_LOCATION,
            iconName = "MyLocation",
            requiredChoice = PresetChoice.SMS_SENDER,
            template = template(
                "SMS location reply",
                listOf(TriggerDefinition.Sms("", SmsMatchMode.CONTAINS, "NEREDESIN")),
                listOf(ActionType.LOCATION_ON, ActionType.SEND_SMS),
                delays = listOf(0, 5),
            ).copy(
                smsRecipient = "\${sms.sender}",
                smsMessage = "Şu anki konumum: \${location.maps_url} (Pil: %\${batteryPercent})",
            ),
        ),
        AutomationPreset(
            id = "preset_ntfy_control",
            titleRes = R.string.preset_ntfy_control_title,
            descriptionRes = R.string.preset_ntfy_control_desc,
            category = PresetCategory.CONNECTIVITY,
            iconName = "Code",
            template = template(
                "Control phone with ntfy",
                listOf(
                    TriggerDefinition.Notification(
                        notificationAppPackage = "io.heckel.ntfy",
                        notificationAppName = "ntfy",
                        notificationMessageFilter = "\"token\"",
                    ),
                ),
                listOf(ActionType.EXECUTE_JSON_COMMAND),
            ).copy(jsonCommandSource = "\${notification.text}"),
            generateCommandToken = true,
        ),
    )
}
