package com.flowpilot.app.ui.components

import android.content.Context
import androidx.annotation.StringRes
import com.flowpilot.app.R
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.ui.util.labelRes
import java.util.Locale

/** A variant inside a subject row. A null [labelRes] uses the part after ':' in the value's own label. */
internal data class PickerVariant(val value: Any, @StringRes val labelRes: Int?)

/** One segmented control. [either] offers both of its two triggers at once. */
internal data class PickerSegment(val variants: List<PickerVariant>, val either: Boolean = false)

/** Picker entries that are variants of one thing and therefore share a row. */
internal data class PickerSubject(val id: String, @StringRes val titleRes: Int, val segments: List<PickerSegment>) {
    val variants: List<PickerVariant> = segments.flatMap { it.variants }

    fun optionLabel(context: Context, value: Any): String {
        val res = variants.first { it.value == value }.labelRes
        return if (res != null) {
            context.getString(res)
        } else {
            context.getString((value as ActionType).labelRes).substringAfter(": ")
        }
    }
}

private fun segment(vararg variants: Pair<Any, Int?>, either: Boolean = false) =
    PickerSegment(variants.map { PickerVariant(it.first, it.second) }, either)

private fun subject(id: String, @StringRes titleRes: Int, vararg variants: Pair<Any, Int?>) =
    PickerSubject(id, titleRes, listOf(segment(*variants)))

private fun subject(id: String, @StringRes titleRes: Int, vararg segments: PickerSegment) =
    PickerSubject(id, titleRes, segments.toList())

/** Two opposite triggers, which can also be chosen together. */
private fun triggerPair(first: Pair<TriggerEvent, Int>, second: Pair<TriggerEvent, Int>) =
    segment(first, second, either = true)

private fun pairSubject(id: String, @StringRes titleRes: Int, first: Pair<TriggerEvent, Int>, second: Pair<TriggerEvent, Int>) =
    subject(id, titleRes, triggerPair(first, second))

/** `X_ON` / `X_OFF` / `X_TOGGLE` actions. */
private fun switchActions(id: String, @StringRes titleRes: Int, on: ActionType, off: ActionType, toggle: ActionType) =
    subject(id, titleRes, on to R.string.pick_opt_turn_on, off to R.string.pick_opt_turn_off, toggle to R.string.pick_opt_toggle)

/** Triggers fired by a switch changing. */
private fun switchPair(on: TriggerEvent, off: TriggerEvent) =
    triggerPair(on to R.string.pick_opt_turned_on, off to R.string.pick_opt_turned_off)

private fun switchTriggers(id: String, @StringRes titleRes: Int, on: TriggerEvent, off: TriggerEvent) =
    subject(id, titleRes, switchPair(on, off))

/** Conditions checking a switch's current state. */
private fun switchConditions(id: String, @StringRes titleRes: Int, on: ConditionType, off: ConditionType) =
    subject(id, titleRes, on to R.string.pick_opt_on, off to R.string.pick_opt_off)

private val triggerSubjects = listOf(
    pairSubject("t_app", R.string.pick_subject_app, TriggerEvent.APP_OPENED to R.string.pick_opt_opened, TriggerEvent.APP_CLOSED to R.string.pick_opt_closed),
    subject(
        "t_media", R.string.pick_subject_media,
        TriggerEvent.MEDIA_PLAYING to R.string.pick_opt_starts_playing,
        TriggerEvent.MEDIA_PAUSED to R.string.pick_opt_on_pause,
        TriggerEvent.MEDIA_TRACK_CHANGED to R.string.pick_opt_track_changed,
    ),
    subject(
        "t_ringer", R.string.pick_subject_ringer,
        TriggerEvent.RINGER_NORMAL to R.string.pick_opt_normal,
        TriggerEvent.RINGER_VIBRATE to R.string.pick_opt_vibrate,
        TriggerEvent.RINGER_SILENT to R.string.pick_opt_silent,
    ),
    switchTriggers("t_dnd", R.string.pick_subject_dnd, TriggerEvent.DND_ENABLED, TriggerEvent.DND_DISABLED),
    switchTriggers("t_battery_saver", R.string.pick_subject_battery_saver, TriggerEvent.BATTERY_SAVER_ON, TriggerEvent.BATTERY_SAVER_OFF),
    pairSubject("t_charger", R.string.pick_subject_charger, TriggerEvent.CHARGER_CONNECTED to R.string.pick_opt_on_connect, TriggerEvent.CHARGER_DISCONNECTED to R.string.pick_opt_on_disconnect),
    subject("t_battery_level", R.string.pick_subject_battery_level, TriggerEvent.BATTERY_BELOW to R.string.pick_opt_drops_below, TriggerEvent.BATTERY_ABOVE to R.string.pick_opt_rises_above),
    subject(
        "t_bluetooth", R.string.pick_subject_bluetooth,
        switchPair(TriggerEvent.BLUETOOTH_ON, TriggerEvent.BLUETOOTH_OFF),
        triggerPair(TriggerEvent.BLUETOOTH_CONNECTED to R.string.pick_opt_on_connect, TriggerEvent.BLUETOOTH_DISCONNECTED to R.string.pick_opt_on_disconnect),
    ),
    pairSubject("t_headset", R.string.pick_subject_headset, TriggerEvent.HEADSET_CONNECTED to R.string.pick_opt_on_connect, TriggerEvent.HEADSET_DISCONNECTED to R.string.pick_opt_on_disconnect),
    switchTriggers("t_nfc", R.string.pick_subject_nfc, TriggerEvent.NFC_ON, TriggerEvent.NFC_OFF),
    switchTriggers("t_dark_theme", R.string.pick_subject_dark_theme, TriggerEvent.DARK_THEME_ON, TriggerEvent.DARK_THEME_OFF),
    switchTriggers("t_auto_rotate", R.string.pick_subject_auto_rotate, TriggerEvent.AUTO_ROTATE_ON, TriggerEvent.AUTO_ROTATE_OFF),
    switchTriggers("t_auto_brightness", R.string.pick_subject_auto_brightness, TriggerEvent.AUTO_BRIGHTNESS_ON, TriggerEvent.AUTO_BRIGHTNESS_OFF),
    switchTriggers("t_torch", R.string.pick_subject_torch, TriggerEvent.TORCH_ON, TriggerEvent.TORCH_OFF),
    pairSubject("t_screen", R.string.pick_subject_screen, TriggerEvent.SCREEN_ON to R.string.pick_opt_turned_on, TriggerEvent.SCREEN_OFF to R.string.pick_opt_turned_off),
    pairSubject("t_lock", R.string.pick_subject_lock, TriggerEvent.DEVICE_LOCKED to R.string.pick_opt_on_lock, TriggerEvent.DEVICE_UNLOCKED to R.string.pick_opt_on_unlock),
    subject("t_light", R.string.pick_subject_light, TriggerEvent.LIGHT_BELOW to R.string.pick_opt_drops_below, TriggerEvent.LIGHT_ABOVE to R.string.pick_opt_rises_above),
    switchTriggers("t_hotspot", R.string.pick_subject_hotspot, TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_OFF),
    switchTriggers("t_airplane", R.string.pick_subject_airplane, TriggerEvent.AIRPLANE_MODE_ON, TriggerEvent.AIRPLANE_MODE_OFF),
    switchTriggers("t_mobile_data", R.string.pick_subject_mobile_data, TriggerEvent.MOBILE_DATA_ON, TriggerEvent.MOBILE_DATA_OFF),
    subject(
        "t_wifi", R.string.pick_subject_wifi,
        switchPair(TriggerEvent.WIFI_ENABLED, TriggerEvent.WIFI_DISABLED),
        triggerPair(TriggerEvent.WIFI_CONNECTED to R.string.pick_opt_on_connect, TriggerEvent.WIFI_DISCONNECTED to R.string.pick_opt_on_disconnect),
    ),
    pairSubject("t_orientation", R.string.pick_subject_orientation, TriggerEvent.DEVICE_FLIPPED_UP to R.string.pick_opt_face_up, TriggerEvent.DEVICE_FLIPPED_DOWN to R.string.pick_opt_face_down),
    subject(
        "t_call", R.string.pick_subject_call,
        TriggerEvent.CALL_RINGING to R.string.pick_opt_incoming,
        TriggerEvent.CALL_ANSWERED to R.string.pick_opt_answered,
        TriggerEvent.CALL_OUTGOING to R.string.pick_opt_outgoing,
        TriggerEvent.CALL_ENDED to R.string.pick_opt_ended,
    ),
    switchTriggers("t_location", R.string.pick_subject_location, TriggerEvent.LOCATION_ON, TriggerEvent.LOCATION_OFF),
    pairSubject("t_area", R.string.pick_subject_area, TriggerEvent.GEOFENCE_ENTER to R.string.pick_opt_enter, TriggerEvent.GEOFENCE_EXIT to R.string.pick_opt_exit),
)

private val actionSubjects = listOf(
    subject(
        "a_media_control", R.string.pick_subject_media_control,
        ActionType.MEDIA_PLAY to R.string.pick_opt_play,
        ActionType.MEDIA_PAUSE to R.string.pick_opt_pause,
        ActionType.MEDIA_TOGGLE to R.string.pick_opt_play_pause,
        ActionType.MEDIA_NEXT to R.string.pick_opt_next,
        ActionType.MEDIA_PREVIOUS to R.string.pick_opt_previous,
    ),
    subject(
        "a_ringer", R.string.pick_subject_ringer,
        ActionType.SOUND_PROFILE_NORMAL to R.string.pick_opt_normal,
        ActionType.SOUND_PROFILE_VIBRATE to R.string.pick_opt_vibrate,
        ActionType.SOUND_PROFILE_SILENT to R.string.pick_opt_silent,
    ),
    switchActions("a_dnd", R.string.pick_subject_dnd, ActionType.DND_ON, ActionType.DND_OFF, ActionType.DND_TOGGLE),
    switchActions("a_dark_theme", R.string.pick_subject_dark_theme, ActionType.DARK_THEME_ON, ActionType.DARK_THEME_OFF, ActionType.DARK_THEME_TOGGLE),
    switchActions("a_auto_rotate", R.string.pick_subject_auto_rotate, ActionType.AUTO_ROTATE_ON, ActionType.AUTO_ROTATE_OFF, ActionType.AUTO_ROTATE_TOGGLE),
    switchActions("a_auto_brightness", R.string.pick_subject_auto_brightness, ActionType.AUTO_BRIGHTNESS_ON, ActionType.AUTO_BRIGHTNESS_OFF, ActionType.AUTO_BRIGHTNESS_TOGGLE),
    subject(
        "a_screen_timeout", R.string.action_screen_timeout_group,
        ActionType.SCREEN_TIMEOUT_15S to null,
        ActionType.SCREEN_TIMEOUT_30S to null,
        ActionType.SCREEN_TIMEOUT_1M to null,
        ActionType.SCREEN_TIMEOUT_5M to null,
        ActionType.SCREEN_TIMEOUT_10M to null,
    ),
    switchActions("a_torch", R.string.pick_subject_torch, ActionType.TORCH_ON, ActionType.TORCH_OFF, ActionType.TORCH_TOGGLE),
    switchActions("a_battery_saver", R.string.pick_subject_battery_saver, ActionType.BATTERY_SAVER_ON, ActionType.BATTERY_SAVER_OFF, ActionType.BATTERY_SAVER_TOGGLE),
    switchActions("a_bluetooth", R.string.pick_subject_bluetooth, ActionType.BLUETOOTH_ON, ActionType.BLUETOOTH_OFF, ActionType.BLUETOOTH_TOGGLE),
    switchActions("a_wifi", R.string.pick_subject_wifi, ActionType.WIFI_ON, ActionType.WIFI_OFF, ActionType.WIFI_TOGGLE),
    switchActions("a_hotspot", R.string.pick_subject_hotspot, ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF, ActionType.HOTSPOT_TOGGLE),
    switchActions("a_mobile_data", R.string.pick_subject_mobile_data, ActionType.MOBILE_DATA_ON, ActionType.MOBILE_DATA_OFF, ActionType.MOBILE_DATA_TOGGLE),
    switchActions("a_airplane", R.string.pick_subject_airplane, ActionType.AIRPLANE_MODE_ON, ActionType.AIRPLANE_MODE_OFF, ActionType.AIRPLANE_MODE_TOGGLE),
    switchActions("a_location", R.string.pick_subject_location, ActionType.LOCATION_ON, ActionType.LOCATION_OFF, ActionType.LOCATION_TOGGLE),
    switchActions("a_nfc", R.string.pick_subject_nfc, ActionType.NFC_ON, ActionType.NFC_OFF, ActionType.NFC_TOGGLE),
)

private val conditionSubjects = listOf(
    switchConditions("c_battery_saver", R.string.pick_subject_battery_saver, ConditionType.BATTERY_SAVER_ON, ConditionType.BATTERY_SAVER_OFF),
    subject("c_battery_level", R.string.pick_subject_battery_level, ConditionType.BATTERY_BELOW to R.string.pick_opt_below, ConditionType.BATTERY_ABOVE to R.string.pick_opt_above),
    subject("c_charger", R.string.pick_subject_charger, ConditionType.CHARGER_CONNECTED to R.string.pick_opt_connected, ConditionType.CHARGER_DISCONNECTED to R.string.pick_opt_disconnected),
    switchConditions("c_dark_theme", R.string.pick_subject_dark_theme, ConditionType.DARK_THEME_ON, ConditionType.DARK_THEME_OFF),
    switchConditions("c_auto_rotate", R.string.pick_subject_auto_rotate, ConditionType.AUTO_ROTATE_ON, ConditionType.AUTO_ROTATE_OFF),
    switchConditions("c_auto_brightness", R.string.pick_subject_auto_brightness, ConditionType.AUTO_BRIGHTNESS_ON, ConditionType.AUTO_BRIGHTNESS_OFF),
    switchConditions("c_torch", R.string.pick_subject_torch, ConditionType.TORCH_ON, ConditionType.TORCH_OFF),
    subject("c_lock", R.string.pick_subject_lock, ConditionType.DEVICE_LOCKED to R.string.pick_opt_locked, ConditionType.DEVICE_UNLOCKED to R.string.pick_opt_unlocked),
    subject("c_light", R.string.pick_subject_light, ConditionType.LIGHT_BELOW to R.string.pick_opt_below, ConditionType.LIGHT_ABOVE to R.string.pick_opt_above),
    subject("c_orientation", R.string.pick_subject_orientation, ConditionType.FACE_UP to R.string.pick_opt_face_up, ConditionType.FACE_DOWN to R.string.pick_opt_face_down),
    switchConditions("c_screen", R.string.pick_subject_screen, ConditionType.SCREEN_ON, ConditionType.SCREEN_OFF),
    switchConditions("c_hotspot", R.string.pick_subject_hotspot, ConditionType.HOTSPOT_ON, ConditionType.HOTSPOT_OFF),
    switchConditions("c_nfc", R.string.pick_subject_nfc, ConditionType.NFC_ON, ConditionType.NFC_OFF),
    subject(
        "c_wifi", R.string.pick_subject_wifi,
        segment(ConditionType.WIFI_ENABLED to R.string.pick_opt_on, ConditionType.WIFI_DISABLED to R.string.pick_opt_off),
        segment(ConditionType.WIFI_CONNECTED to R.string.pick_opt_connected, ConditionType.WIFI_DISCONNECTED to R.string.pick_opt_disconnected),
    ),
    switchConditions("c_airplane", R.string.pick_subject_airplane, ConditionType.AIRPLANE_MODE_ON, ConditionType.AIRPLANE_MODE_OFF),
    switchConditions("c_location", R.string.pick_subject_location, ConditionType.LOCATION_ON, ConditionType.LOCATION_OFF),
    switchConditions("c_mobile_data", R.string.pick_subject_mobile_data, ConditionType.MOBILE_DATA_ON, ConditionType.MOBILE_DATA_OFF),
    subject("c_app", R.string.pick_subject_app, ConditionType.APP_IN_FOREGROUND to R.string.pick_opt_foreground, ConditionType.APP_NOT_IN_FOREGROUND to R.string.pick_opt_background),
    subject(
        "c_bluetooth", R.string.pick_subject_bluetooth,
        segment(ConditionType.BLUETOOTH_ON to R.string.pick_opt_on, ConditionType.BLUETOOTH_OFF to R.string.pick_opt_off),
        segment(ConditionType.BLUETOOTH_DEVICE_CONNECTED to R.string.pick_opt_connected, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED to R.string.pick_opt_disconnected),
    ),
    switchConditions("c_dnd", R.string.pick_subject_dnd, ConditionType.DND_ON, ConditionType.DND_OFF),
    subject("c_headset", R.string.pick_subject_headset, ConditionType.HEADSET_CONNECTED to R.string.pick_opt_connected, ConditionType.HEADSET_DISCONNECTED to R.string.pick_opt_disconnected),
    subject(
        "c_call", R.string.pick_subject_call,
        ConditionType.CALL_RINGING to R.string.pick_opt_ringing,
        ConditionType.CALL_ACTIVE to R.string.pick_opt_active,
        ConditionType.CALL_IDLE to R.string.pick_opt_idle,
    ),
    subject("c_media", R.string.pick_subject_media, ConditionType.MEDIA_PLAYING to R.string.pick_opt_playing, ConditionType.MEDIA_PAUSED to R.string.pick_opt_paused),
    subject("c_area", R.string.pick_subject_area, ConditionType.INSIDE_AREA to R.string.pick_opt_inside, ConditionType.OUTSIDE_AREA to R.string.pick_opt_outside),
)

internal val pickerSubjects: List<PickerSubject> = triggerSubjects + actionSubjects + conditionSubjects

private val subjectByValue: Map<Any, PickerSubject> =
    pickerSubjects.flatMap { subject -> subject.variants.map { it.value to subject } }.toMap()

/** One list row: a subject with its variants, or a single card when [subject] is null. */
internal data class PickerRow<T>(val subject: PickerSubject?, val items: List<PickerItem<T>>)

internal data class PickerSection<T>(val group: PickerCategoryGroup<T>, val rows: List<PickerRow<T>>)

/** Lower is better. Description-only hits rank last so they never compete with a named variant. */
private const val NO_MATCH = Int.MAX_VALUE
private const val DESCRIPTION_MATCH = 4

private fun normalize(text: String): String = text.lowercase(Locale.getDefault()).replace("-", "").trim()

private fun String.words(): List<String> = split(' ', '/', '(', ')', '\'', '’', ':').filter { it.isNotEmpty() }

private fun <T> matchRank(context: Context, category: String, item: PickerItem<T>, query: String): Int {
    val value: Any = item.value as Any
    val subject = subjectByValue[value]
    val names = buildList {
        add(normalize(item.displayTitle(context)))
        if (subject != null) add(normalize(context.getString(subject.titleRes)))
    }
    val option = subject?.let { normalize(it.optionLabel(context, value)) }.orEmpty()
    val keywords = item.keywords.map(::normalize)
    val description = normalize(item.displaySubtitle(context)) + " " + normalize(item.subtitle)
    if (names.any { it.startsWith(query) } || category.startsWith(query)) return 0
    if (names.any { name -> name.words().any { it.startsWith(query) } }) return 1
    if (keywords.any { keyword -> keyword.words().any { it.startsWith(query) } }) return 2
    val tokens = query.split(' ').filter { it.isNotEmpty() }
    if (tokens.size > 1) {
        val strong = (names + option + category + keywords).flatMap { it.words() }
        // Very short words ("on", "aç") must match whole, or "on" would match "only".
        fun List<String>.has(token: String) = any { if (token.length <= 2) it == token else it.startsWith(token) }
        if (tokens.all { strong.has(it) }) return 2
        val weak = strong + description.words()
        if (tokens.all { weak.has(it) }) return DESCRIPTION_MATCH
    }
    val anywhere = category.contains(query) || names.any { it.contains(query) } || keywords.any { it.contains(query) }
    return when {
        anywhere -> 3
        description.contains(query) -> DESCRIPTION_MATCH
        else -> NO_MATCH
    }
}

/**
 * Filters [groups] by [query] and folds variants into subject rows. A query that names exactly one
 * variant of a subject ("wifi off") yields that variant's own card; otherwise the whole subject.
 */
internal fun <T> pickerResults(context: Context, groups: List<PickerCategoryGroup<T>>, query: String): List<PickerSection<T>> {
    val needle = normalize(query)
    val sections = groups.mapNotNull { group ->
        val category = normalize(group.displayLabel(context))
        val rows = group.items
            .groupBy { subjectByValue[it.value as Any]?.id ?: (it.value as Any).toString() }
            .values
            .mapNotNull { members ->
                val subject = subjectByValue[members.first().value as Any]
                val ordered = if (subject == null) {
                    members
                } else {
                    members.sortedBy { member -> subject.variants.indexOfFirst { it.value == member.value } }
                }
                val ranks = if (needle.isEmpty()) ordered.map { 0 } else ordered.map { matchRank(context, category, it, needle) }
                val best = ranks.min()
                if (best == NO_MATCH) return@mapNotNull null
                val hits = ordered.filterIndexed { index, _ -> ranks[index] == best }
                val row = when {
                    ordered.size == 1 -> PickerRow(null, ordered)
                    needle.isNotEmpty() && hits.size == 1 -> PickerRow(null, hits)
                    else -> PickerRow(subject, ordered)
                }
                best to row
            }
            .sortedBy { it.first }
        if (rows.isEmpty()) null else rows.first().first to PickerSection(group, rows.map { it.second })
    }
    return sections.sortedBy { it.first }.map { it.second }
}
