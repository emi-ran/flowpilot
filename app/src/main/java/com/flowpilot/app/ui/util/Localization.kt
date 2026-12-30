package com.flowpilot.app.ui.util

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.flowpilot.app.R
import com.flowpilot.app.data.model.*

@get:StringRes
val TriggerEvent.labelRes: Int
    get() = when (this) {
        TriggerEvent.APP_OPENED -> R.string.trigger_app_opened
        TriggerEvent.APP_CLOSED -> R.string.trigger_app_closed
        TriggerEvent.CHARGER_CONNECTED -> R.string.trigger_charger_connected
        TriggerEvent.CHARGER_DISCONNECTED -> R.string.trigger_charger_disconnected
        TriggerEvent.BATTERY_BELOW -> R.string.trigger_battery_below
        TriggerEvent.BATTERY_ABOVE -> R.string.trigger_battery_above
        TriggerEvent.SCREEN_ON -> R.string.trigger_screen_on
        TriggerEvent.SCREEN_OFF -> R.string.trigger_screen_off
        TriggerEvent.TIME_SCHEDULE -> R.string.trigger_time_schedule
        TriggerEvent.WIFI_ENABLED -> R.string.trigger_wifi_enabled
        TriggerEvent.WIFI_DISABLED -> R.string.trigger_wifi_disabled
        TriggerEvent.HOTSPOT_ON -> R.string.when_hotspot_on
        TriggerEvent.HOTSPOT_OFF -> R.string.when_hotspot_off
        TriggerEvent.BLUETOOTH_ON -> R.string.when_bluetooth_on
        TriggerEvent.BLUETOOTH_OFF -> R.string.when_bluetooth_off
        TriggerEvent.NFC_ON -> R.string.when_nfc_on
        TriggerEvent.NFC_OFF -> R.string.when_nfc_off
        TriggerEvent.BATTERY_SAVER_ON -> R.string.when_battery_saver_on
        TriggerEvent.BATTERY_SAVER_OFF -> R.string.when_battery_saver_off
        TriggerEvent.DARK_THEME_ON -> R.string.when_dark_theme_on
        TriggerEvent.DARK_THEME_OFF -> R.string.when_dark_theme_off
        TriggerEvent.AUTO_ROTATE_ON -> R.string.when_auto_rotate_on
        TriggerEvent.AUTO_ROTATE_OFF -> R.string.when_auto_rotate_off
        TriggerEvent.AUTO_BRIGHTNESS_ON -> R.string.when_auto_brightness_on
        TriggerEvent.AUTO_BRIGHTNESS_OFF -> R.string.when_auto_brightness_off
        TriggerEvent.TORCH_ON -> R.string.when_torch_on
        TriggerEvent.TORCH_OFF -> R.string.when_torch_off
        TriggerEvent.AIRPLANE_MODE_ON -> R.string.when_airplane_mode_on
        TriggerEvent.AIRPLANE_MODE_OFF -> R.string.when_airplane_mode_off
        TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> R.string.trigger_mobile_network_changed
        TriggerEvent.MOBILE_DATA_ON -> R.string.when_mobile_data_on
        TriggerEvent.MOBILE_DATA_OFF -> R.string.when_mobile_data_off
        TriggerEvent.LOCATION_ON -> R.string.when_location_on
        TriggerEvent.LOCATION_OFF -> R.string.when_location_off
        TriggerEvent.DEVICE_LOCKED -> R.string.when_device_locked
        TriggerEvent.MEDIA_VOLUME -> R.string.when_media_volume
        TriggerEvent.NOTIFICATION_VOLUME -> R.string.when_notification_volume
        TriggerEvent.ALARM_VOLUME -> R.string.when_alarm_volume
        TriggerEvent.SCREEN_BRIGHTNESS -> R.string.when_screen_brightness
        TriggerEvent.SCREEN_TIMEOUT -> R.string.when_screen_timeout
        TriggerEvent.WIFI_CONNECTED -> R.string.trigger_wifi_connected
        TriggerEvent.WIFI_DISCONNECTED -> R.string.trigger_wifi_disconnected
        TriggerEvent.BLUETOOTH_CONNECTED -> R.string.trigger_bluetooth_connected
        TriggerEvent.BLUETOOTH_DISCONNECTED -> R.string.trigger_bluetooth_disconnected
        TriggerEvent.NFC_TAG_SCANNED -> R.string.trigger_nfc_tag_scanned
        TriggerEvent.NOTIFICATION_RECEIVED -> R.string.trigger_notification_received
        TriggerEvent.CALL_RINGING -> R.string.trigger_call_ringing
        TriggerEvent.CALL_ANSWERED -> R.string.trigger_call_answered
        TriggerEvent.CALL_OUTGOING -> R.string.trigger_call_outgoing
        TriggerEvent.CALL_ENDED -> R.string.trigger_call_ended
        TriggerEvent.DEVICE_FLIPPED_DOWN -> R.string.trigger_device_flipped_down
        TriggerEvent.DEVICE_FLIPPED_UP -> R.string.trigger_device_flipped_up
        TriggerEvent.DEVICE_SHAKE -> R.string.trigger_device_shake
        TriggerEvent.BACK_DOUBLE_TAP -> R.string.trigger_back_double_tap
        TriggerEvent.DEVICE_UNLOCKED -> R.string.trigger_device_unlocked
        TriggerEvent.LIGHT_BELOW -> R.string.trigger_light_below
        TriggerEvent.LIGHT_ABOVE -> R.string.trigger_light_above
        TriggerEvent.SMS_RECEIVED -> R.string.trigger_sms_received
        TriggerEvent.GEOFENCE_ENTER -> R.string.trigger_geofence_enter
        TriggerEvent.GEOFENCE_EXIT -> R.string.trigger_geofence_exit
        TriggerEvent.MEDIA_PLAYING -> R.string.trigger_media_playing
        TriggerEvent.MEDIA_PAUSED -> R.string.trigger_media_paused
        TriggerEvent.MEDIA_TRACK_CHANGED -> R.string.trigger_media_track_changed
        TriggerEvent.RINGER_NORMAL -> R.string.trigger_ringer_normal
        TriggerEvent.RINGER_VIBRATE -> R.string.trigger_ringer_vibrate
        TriggerEvent.RINGER_SILENT -> R.string.trigger_ringer_silent
        TriggerEvent.DND_ENABLED -> R.string.trigger_dnd_enabled
        TriggerEvent.DND_DISABLED -> R.string.trigger_dnd_disabled
        TriggerEvent.HEADSET_CONNECTED -> R.string.trigger_headset_connected
        TriggerEvent.HEADSET_DISCONNECTED -> R.string.trigger_headset_disconnected
    }

@get:StringRes
val ActionType.labelRes: Int
    get() = when (this) {
        ActionType.BLUETOOTH_ON -> R.string.action_bluetooth_on
        ActionType.BLUETOOTH_OFF -> R.string.action_bluetooth_off
        ActionType.BLUETOOTH_TOGGLE -> R.string.action_bluetooth_toggle
        ActionType.NFC_ON -> R.string.action_nfc_on
        ActionType.NFC_OFF -> R.string.action_nfc_off
        ActionType.NFC_TOGGLE -> R.string.action_nfc_toggle
        ActionType.BATTERY_SAVER_ON -> R.string.action_battery_saver_on
        ActionType.BATTERY_SAVER_OFF -> R.string.action_battery_saver_off
        ActionType.BATTERY_SAVER_TOGGLE -> R.string.action_battery_saver_toggle
        ActionType.DARK_THEME_ON -> R.string.action_dark_theme_on
        ActionType.DARK_THEME_OFF -> R.string.action_dark_theme_off
        ActionType.DARK_THEME_TOGGLE -> R.string.action_dark_theme_toggle
        ActionType.AUTO_ROTATE_ON -> R.string.action_auto_rotate_on
        ActionType.AUTO_ROTATE_OFF -> R.string.action_auto_rotate_off
        ActionType.AUTO_ROTATE_TOGGLE -> R.string.action_auto_rotate_toggle
        ActionType.SHOW_NOTIFICATION -> R.string.action_show_notification
        ActionType.DND_ON -> R.string.action_dnd_on
        ActionType.DND_OFF -> R.string.action_dnd_off
        ActionType.DND_TOGGLE -> R.string.action_dnd_toggle
        ActionType.VIBRATE -> R.string.action_vibrate
        ActionType.SOUND_PROFILE_NORMAL -> R.string.action_sound_profile_normal
        ActionType.SOUND_PROFILE_VIBRATE -> R.string.action_sound_profile_vibrate
        ActionType.SOUND_PROFILE_SILENT -> R.string.action_sound_profile_silent
        ActionType.PLAY_SOUND -> R.string.action_play_sound
        ActionType.SET_MEDIA_VOLUME -> R.string.action_set_media_volume
        ActionType.SET_NOTIFICATION_VOLUME -> R.string.action_set_notification_volume
        ActionType.SET_ALARM_VOLUME -> R.string.action_set_alarm_volume
        ActionType.MEDIA_PLAY -> R.string.action_media_play
        ActionType.MEDIA_PAUSE -> R.string.action_media_pause
        ActionType.MEDIA_TOGGLE -> R.string.action_media_toggle
        ActionType.MEDIA_NEXT -> R.string.action_media_next
        ActionType.MEDIA_PREVIOUS -> R.string.action_media_previous
        ActionType.DISMISS_NOTIFICATION -> R.string.action_dismiss_notification
        ActionType.MUSIC_SEARCH -> R.string.action_music_search
        ActionType.MUSIC_PLAY_LINK -> R.string.action_music_play_link
        ActionType.SPEAK_TEXT -> R.string.action_speak_text
        ActionType.CREATE_ALARM -> R.string.action_create_alarm
        ActionType.CREATE_CALENDAR_EVENT -> R.string.action_create_calendar_event
        ActionType.START_TIMER -> R.string.action_start_timer
        ActionType.LAUNCH_APP -> R.string.action_launch_app
        ActionType.OPEN_URL -> R.string.action_open_url
        ActionType.COPY_TO_CLIPBOARD -> R.string.action_copy_to_clipboard
        ActionType.RUN_TERMUX_COMMAND -> R.string.action_run_termux
        ActionType.HTTP_WEBHOOK -> R.string.action_http_webhook
        ActionType.EXECUTE_JSON_COMMAND -> R.string.action_execute_json_command
        ActionType.OPEN_DIALER -> R.string.action_open_dialer
        ActionType.DIAL_NUMBER -> R.string.action_dial_number
        ActionType.CALL_NUMBER -> R.string.action_call_number
        ActionType.SEND_SMS -> R.string.action_send_sms
        ActionType.DRAFT_SMS -> R.string.action_draft_sms
        ActionType.MOBILE_DATA_ON -> R.string.action_mobile_data_on
        ActionType.MOBILE_DATA_OFF -> R.string.action_mobile_data_off
        ActionType.MOBILE_DATA_TOGGLE -> R.string.action_mobile_data_toggle
        ActionType.WIFI_ON -> R.string.action_wifi_on
        ActionType.WIFI_OFF -> R.string.action_wifi_off
        ActionType.WIFI_TOGGLE -> R.string.action_wifi_toggle
        ActionType.HOTSPOT_ON -> R.string.action_hotspot_on
        ActionType.HOTSPOT_OFF -> R.string.action_hotspot_off
        ActionType.HOTSPOT_TOGGLE -> R.string.action_hotspot_toggle
        ActionType.AIRPLANE_MODE_ON -> R.string.action_airplane_mode_on
        ActionType.AIRPLANE_MODE_OFF -> R.string.action_airplane_mode_off
        ActionType.AIRPLANE_MODE_TOGGLE -> R.string.action_airplane_mode_toggle
        ActionType.TORCH_ON -> R.string.action_torch_on
        ActionType.TORCH_OFF -> R.string.action_torch_off
        ActionType.TORCH_TOGGLE -> R.string.action_torch_toggle
        ActionType.SET_SCREEN_BRIGHTNESS -> R.string.action_set_screen_brightness
        ActionType.AUTO_BRIGHTNESS_ON -> R.string.action_auto_brightness_on
        ActionType.AUTO_BRIGHTNESS_OFF -> R.string.action_auto_brightness_off
        ActionType.AUTO_BRIGHTNESS_TOGGLE -> R.string.action_auto_brightness_toggle
        ActionType.LOCK_SCREEN -> R.string.action_lock_screen
        ActionType.SCREEN_TIMEOUT_15S -> R.string.action_screen_timeout_15s
        ActionType.SCREEN_TIMEOUT_30S -> R.string.action_screen_timeout_30s
        ActionType.SCREEN_TIMEOUT_1M -> R.string.action_screen_timeout_1m
        ActionType.SCREEN_TIMEOUT_5M -> R.string.action_screen_timeout_5m
        ActionType.SCREEN_TIMEOUT_10M -> R.string.action_screen_timeout_10m
        ActionType.TAKE_SCREENSHOT -> R.string.action_take_screenshot
        ActionType.TAKE_PHOTO -> R.string.action_take_photo
        ActionType.SET_VARIABLE -> R.string.action_set_variable
        ActionType.SET_RULE_ENABLED -> R.string.action_set_rule_enabled
        ActionType.FORCE_STOP_APP -> R.string.action_force_stop_app
        ActionType.LOCATION_ON -> R.string.action_location_on
        ActionType.LOCATION_OFF -> R.string.action_location_off
        ActionType.LOCATION_TOGGLE -> R.string.action_location_toggle
    }

@get:StringRes
val ConditionType.labelRes: Int
    get() = when (this) {
        ConditionType.BATTERY_BELOW -> R.string.cond_battery_below
        ConditionType.BATTERY_ABOVE -> R.string.cond_battery_above
        ConditionType.CHARGER_CONNECTED -> R.string.cond_charger_connected
        ConditionType.CHARGER_DISCONNECTED -> R.string.cond_charger_disconnected
        ConditionType.SCREEN_ON -> R.string.cond_screen_on
        ConditionType.SCREEN_OFF -> R.string.cond_screen_off
        ConditionType.WIFI_CONNECTED -> R.string.cond_wifi_connected
        ConditionType.WIFI_DISCONNECTED -> R.string.cond_wifi_disconnected
        ConditionType.TIME_BETWEEN -> R.string.cond_time_between
        ConditionType.DAYS_OF_WEEK -> R.string.cond_days_of_week
        ConditionType.BLUETOOTH_DEVICE_CONNECTED -> R.string.cond_bluetooth_device_connected
        ConditionType.HEADSET_CONNECTED -> R.string.cond_headset_connected
        ConditionType.DND_ON -> R.string.cond_dnd_on
        ConditionType.RINGER_MODE -> R.string.cond_ringer_mode
        ConditionType.AIRPLANE_MODE_ON -> R.string.cond_airplane_mode_on
        ConditionType.MOBILE_DATA_ON -> R.string.cond_mobile_data_on
        ConditionType.WIFI_ENABLED -> R.string.cond_wifi_enabled
        ConditionType.LOCATION_ON -> R.string.cond_location_on
        ConditionType.CHARGER_TYPE -> R.string.cond_charger_type
        ConditionType.VARIABLE_EQUALS -> R.string.cond_variable_equals
        ConditionType.APP_IN_FOREGROUND -> R.string.cond_app_foreground
        ConditionType.WIFI_DISABLED -> R.string.state_wifi_disabled
        ConditionType.HOTSPOT_ON -> R.string.check_hotspot_on
        ConditionType.HOTSPOT_OFF -> R.string.check_hotspot_off
        ConditionType.BLUETOOTH_ON -> R.string.check_bluetooth_on
        ConditionType.BLUETOOTH_OFF -> R.string.check_bluetooth_off
        ConditionType.NFC_ON -> R.string.check_nfc_on
        ConditionType.NFC_OFF -> R.string.check_nfc_off
        ConditionType.BATTERY_SAVER_ON -> R.string.check_battery_saver_on
        ConditionType.BATTERY_SAVER_OFF -> R.string.check_battery_saver_off
        ConditionType.DARK_THEME_ON -> R.string.check_dark_theme_on
        ConditionType.DARK_THEME_OFF -> R.string.check_dark_theme_off
        ConditionType.AUTO_ROTATE_ON -> R.string.check_auto_rotate_on
        ConditionType.AUTO_ROTATE_OFF -> R.string.check_auto_rotate_off
        ConditionType.AUTO_BRIGHTNESS_ON -> R.string.check_auto_brightness_on
        ConditionType.AUTO_BRIGHTNESS_OFF -> R.string.check_auto_brightness_off
        ConditionType.TORCH_ON -> R.string.check_torch_on
        ConditionType.TORCH_OFF -> R.string.check_torch_off
        ConditionType.MEDIA_VOLUME -> R.string.check_media_volume
        ConditionType.NOTIFICATION_VOLUME -> R.string.check_notification_volume
        ConditionType.ALARM_VOLUME -> R.string.check_alarm_volume
        ConditionType.SCREEN_BRIGHTNESS -> R.string.check_screen_brightness
        ConditionType.SCREEN_TIMEOUT -> R.string.check_screen_timeout
        ConditionType.BLUETOOTH_DEVICE_DISCONNECTED -> R.string.state_bluetooth_device_disconnected
        ConditionType.HEADSET_DISCONNECTED -> R.string.state_headset_disconnected
        ConditionType.DND_OFF -> R.string.state_dnd_off
        ConditionType.AIRPLANE_MODE_OFF -> R.string.state_airplane_mode_off
        ConditionType.LOCATION_OFF -> R.string.state_location_off
        ConditionType.MOBILE_DATA_OFF -> R.string.state_mobile_data_off
        ConditionType.APP_NOT_IN_FOREGROUND -> R.string.state_app_not_in_foreground
        ConditionType.DEVICE_UNLOCKED -> R.string.state_device_unlocked
        ConditionType.DEVICE_LOCKED -> R.string.state_device_locked
        ConditionType.LIGHT_BELOW -> R.string.state_light_below
        ConditionType.LIGHT_ABOVE -> R.string.state_light_above
        ConditionType.FACE_UP -> R.string.state_face_up
        ConditionType.FACE_DOWN -> R.string.state_face_down
        ConditionType.CALL_RINGING -> R.string.state_call_ringing
        ConditionType.CALL_ACTIVE -> R.string.state_call_active
        ConditionType.CALL_IDLE -> R.string.state_call_idle
        ConditionType.MEDIA_PLAYING -> R.string.state_media_playing
        ConditionType.MEDIA_PAUSED -> R.string.state_media_paused
        ConditionType.INSIDE_AREA -> R.string.state_inside_area
        ConditionType.OUTSIDE_AREA -> R.string.state_outside_area
        ConditionType.BATTERY_TEMPERATURE_ABOVE -> R.string.cond_battery_temperature_above
    }

@get:StringRes
val TriggerCategory.labelRes: Int
    get() = when (this) {
        TriggerCategory.APP -> R.string.cat_app
        TriggerCategory.POWER -> R.string.cat_power
        TriggerCategory.DISPLAY -> R.string.cat_display
        TriggerCategory.TIME -> R.string.cat_time
        TriggerCategory.NETWORK -> R.string.cat_network
        TriggerCategory.BLUETOOTH -> R.string.cat_bluetooth
        TriggerCategory.NFC_TAG -> R.string.cat_nfc
        TriggerCategory.NOTIFICATION -> R.string.cat_notification
        TriggerCategory.PHONE -> R.string.cat_phone
        TriggerCategory.SMS -> R.string.cat_sms
        TriggerCategory.MOTION -> R.string.cat_motion
        TriggerCategory.LOCATION -> R.string.cat_location
        TriggerCategory.MEDIA -> R.string.cat_media
        TriggerCategory.SOUND -> R.string.cat_sound
        TriggerCategory.AUDIO -> R.string.cat_audio
    }

@get:StringRes
val ActionCategory.labelRes: Int
    get() = when (this) {
        ActionCategory.CONNECTIVITY -> R.string.cat_connectivity
        ActionCategory.NFC -> R.string.cat_nfc
        ActionCategory.BATTERY -> R.string.cat_battery
        ActionCategory.DISPLAY -> R.string.cat_display
        ActionCategory.ALERTS -> R.string.cat_alerts
        ActionCategory.AUDIO -> R.string.cat_audio
        ActionCategory.APPS_LINKS -> R.string.cat_apps_links
        ActionCategory.CLOCK -> R.string.cat_clock
        ActionCategory.PHONE -> R.string.cat_phone
        ActionCategory.SMS -> R.string.cat_sms
    }

@get:StringRes
val PresetCategory.labelRes: Int
    get() = when (this) {
        PresetCategory.ROUTINE -> R.string.preset_cat_routine
        PresetCategory.BATTERY -> R.string.preset_cat_battery
        PresetCategory.GESTURES -> R.string.preset_cat_gestures
        PresetCategory.SAFETY_LOCATION -> R.string.preset_cat_safety
        PresetCategory.CONNECTIVITY -> R.string.preset_cat_connectivity
    }

@get:StringRes
val SmsMatchMode.labelRes: Int
    get() = when (this) {
        SmsMatchMode.CONTAINS -> R.string.sms_mode_contains
        SmsMatchMode.EQUALS -> R.string.sms_mode_equals
        SmsMatchMode.STARTS_WITH -> R.string.sms_mode_starts_with
        SmsMatchMode.REGEX -> R.string.sms_mode_regex
        SmsMatchMode.ANY -> R.string.sms_mode_any
    }

@get:StringRes
val VibrationPattern.labelRes: Int
    get() = when (this) {
        VibrationPattern.PULSE -> R.string.vib_pulse
        VibrationPattern.DOUBLE_TAP -> R.string.vib_double_tap
        VibrationPattern.ALERT -> R.string.vib_alert
        VibrationPattern.HEARTBEAT -> R.string.vib_heartbeat
        VibrationPattern.TRIPLE_TAP -> R.string.vib_triple_tap
        VibrationPattern.SOS -> R.string.vib_sos
    }

@get:StringRes
val SoundPreset.labelRes: Int
    get() = when (this) {
        SoundPreset.NOTIFICATION -> R.string.sound_preset_notif
        SoundPreset.ALARM -> R.string.sound_preset_alarm
        SoundPreset.RINGTONE -> R.string.sound_preset_ringtone
        SoundPreset.CUSTOM -> R.string.sound_preset_custom
    }

@get:StringRes
val TriggerEvent.descriptionRes: Int
    get() = when (this) {
        TriggerEvent.APP_OPENED -> R.string.trigger_app_opened_desc
        TriggerEvent.APP_CLOSED -> R.string.trigger_app_closed_desc
        TriggerEvent.CHARGER_CONNECTED -> R.string.trigger_charger_connected_desc
        TriggerEvent.CHARGER_DISCONNECTED -> R.string.trigger_charger_disconnected_desc
        TriggerEvent.BATTERY_BELOW -> R.string.trigger_battery_below_desc
        TriggerEvent.BATTERY_ABOVE -> R.string.trigger_battery_above_desc
        TriggerEvent.SCREEN_ON -> R.string.trigger_screen_on_desc
        TriggerEvent.SCREEN_OFF -> R.string.trigger_screen_off_desc
        TriggerEvent.TIME_SCHEDULE -> R.string.trigger_time_schedule_desc
        TriggerEvent.WIFI_ENABLED -> R.string.trigger_wifi_enabled_desc
        TriggerEvent.WIFI_DISABLED -> R.string.trigger_wifi_disabled_desc
        TriggerEvent.HOTSPOT_ON -> R.string.watch_hotspot_on
        TriggerEvent.HOTSPOT_OFF -> R.string.watch_hotspot_off
        TriggerEvent.BLUETOOTH_ON -> R.string.watch_bluetooth_on
        TriggerEvent.BLUETOOTH_OFF -> R.string.watch_bluetooth_off
        TriggerEvent.NFC_ON -> R.string.watch_nfc_on
        TriggerEvent.NFC_OFF -> R.string.watch_nfc_off
        TriggerEvent.BATTERY_SAVER_ON -> R.string.watch_battery_saver_on
        TriggerEvent.BATTERY_SAVER_OFF -> R.string.watch_battery_saver_off
        TriggerEvent.DARK_THEME_ON -> R.string.watch_dark_theme_on
        TriggerEvent.DARK_THEME_OFF -> R.string.watch_dark_theme_off
        TriggerEvent.AUTO_ROTATE_ON -> R.string.watch_auto_rotate_on
        TriggerEvent.AUTO_ROTATE_OFF -> R.string.watch_auto_rotate_off
        TriggerEvent.AUTO_BRIGHTNESS_ON -> R.string.watch_auto_brightness_on
        TriggerEvent.AUTO_BRIGHTNESS_OFF -> R.string.watch_auto_brightness_off
        TriggerEvent.TORCH_ON -> R.string.watch_torch_on
        TriggerEvent.TORCH_OFF -> R.string.watch_torch_off
        TriggerEvent.AIRPLANE_MODE_ON -> R.string.watch_airplane_mode_on
        TriggerEvent.AIRPLANE_MODE_OFF -> R.string.watch_airplane_mode_off
        TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> R.string.trigger_mobile_network_changed_desc
        TriggerEvent.MOBILE_DATA_ON -> R.string.watch_mobile_data_on
        TriggerEvent.MOBILE_DATA_OFF -> R.string.watch_mobile_data_off
        TriggerEvent.LOCATION_ON -> R.string.watch_location_on
        TriggerEvent.LOCATION_OFF -> R.string.watch_location_off
        TriggerEvent.DEVICE_LOCKED -> R.string.watch_device_locked
        TriggerEvent.MEDIA_VOLUME -> R.string.watch_media_volume
        TriggerEvent.NOTIFICATION_VOLUME -> R.string.watch_notification_volume
        TriggerEvent.ALARM_VOLUME -> R.string.watch_alarm_volume
        TriggerEvent.SCREEN_BRIGHTNESS -> R.string.watch_screen_brightness
        TriggerEvent.SCREEN_TIMEOUT -> R.string.watch_screen_timeout
        TriggerEvent.WIFI_CONNECTED -> R.string.trigger_wifi_connected_desc
        TriggerEvent.WIFI_DISCONNECTED -> R.string.trigger_wifi_disconnected_desc
        TriggerEvent.BLUETOOTH_CONNECTED -> R.string.trigger_bluetooth_connected_desc
        TriggerEvent.BLUETOOTH_DISCONNECTED -> R.string.trigger_bluetooth_disconnected_desc
        TriggerEvent.NFC_TAG_SCANNED -> R.string.trigger_nfc_tag_scanned_desc
        TriggerEvent.NOTIFICATION_RECEIVED -> R.string.trigger_notification_received_desc
        TriggerEvent.CALL_RINGING -> R.string.trigger_call_ringing_desc
        TriggerEvent.CALL_ANSWERED -> R.string.trigger_call_answered_desc
        TriggerEvent.CALL_OUTGOING -> R.string.trigger_call_outgoing_desc
        TriggerEvent.CALL_ENDED -> R.string.trigger_call_ended_desc
        TriggerEvent.DEVICE_FLIPPED_DOWN -> R.string.trigger_device_flipped_down_desc
        TriggerEvent.DEVICE_FLIPPED_UP -> R.string.trigger_device_flipped_up_desc
        TriggerEvent.DEVICE_SHAKE -> R.string.trigger_device_shake_desc
        TriggerEvent.BACK_DOUBLE_TAP -> R.string.trigger_back_double_tap_desc
        TriggerEvent.DEVICE_UNLOCKED -> R.string.trigger_device_unlocked_desc
        TriggerEvent.LIGHT_BELOW -> R.string.trigger_light_below_desc
        TriggerEvent.LIGHT_ABOVE -> R.string.trigger_light_above_desc
        TriggerEvent.SMS_RECEIVED -> R.string.trigger_sms_received_desc
        TriggerEvent.GEOFENCE_ENTER -> R.string.trigger_geofence_enter_desc
        TriggerEvent.GEOFENCE_EXIT -> R.string.trigger_geofence_exit_desc
        TriggerEvent.MEDIA_PLAYING -> R.string.trigger_media_playing_desc
        TriggerEvent.MEDIA_PAUSED -> R.string.trigger_media_paused_desc
        TriggerEvent.MEDIA_TRACK_CHANGED -> R.string.trigger_media_track_changed_desc
        TriggerEvent.RINGER_NORMAL -> R.string.trigger_ringer_normal_desc
        TriggerEvent.RINGER_VIBRATE -> R.string.trigger_ringer_vibrate_desc
        TriggerEvent.RINGER_SILENT -> R.string.trigger_ringer_silent_desc
        TriggerEvent.DND_ENABLED -> R.string.trigger_dnd_enabled_desc
        TriggerEvent.DND_DISABLED -> R.string.trigger_dnd_disabled_desc
        TriggerEvent.HEADSET_CONNECTED -> R.string.trigger_headset_connected_desc
        TriggerEvent.HEADSET_DISCONNECTED -> R.string.trigger_headset_disconnected_desc
    }

@get:StringRes
val ActionType.descriptionRes: Int
    get() = when (this) {
        ActionType.BLUETOOTH_ON -> R.string.action_bluetooth_on_desc
        ActionType.BLUETOOTH_OFF -> R.string.action_bluetooth_off_desc
        ActionType.BLUETOOTH_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.NFC_ON -> R.string.action_nfc_on_desc
        ActionType.NFC_OFF -> R.string.action_nfc_off_desc
        ActionType.NFC_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.BATTERY_SAVER_ON -> R.string.action_battery_saver_on_desc
        ActionType.BATTERY_SAVER_OFF -> R.string.action_battery_saver_off_desc
        ActionType.BATTERY_SAVER_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.DARK_THEME_ON -> R.string.action_dark_theme_on_desc
        ActionType.DARK_THEME_OFF -> R.string.action_dark_theme_off_desc
        ActionType.DARK_THEME_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.AUTO_ROTATE_ON -> R.string.action_auto_rotate_on_desc
        ActionType.AUTO_ROTATE_OFF -> R.string.action_auto_rotate_off_desc
        ActionType.AUTO_ROTATE_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.SHOW_NOTIFICATION -> R.string.action_show_notification_desc
        ActionType.DND_ON -> R.string.action_dnd_on_desc
        ActionType.DND_OFF -> R.string.action_dnd_off_desc
        ActionType.DND_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.VIBRATE -> R.string.action_vibrate_desc
        ActionType.SOUND_PROFILE_NORMAL -> R.string.action_sound_profile_normal_desc
        ActionType.SOUND_PROFILE_VIBRATE -> R.string.action_sound_profile_vibrate_desc
        ActionType.SOUND_PROFILE_SILENT -> R.string.action_sound_profile_silent_desc
        ActionType.PLAY_SOUND -> R.string.action_play_sound_desc
        ActionType.SET_MEDIA_VOLUME -> R.string.action_set_media_volume_desc
        ActionType.SET_NOTIFICATION_VOLUME -> R.string.action_set_notification_volume_desc
        ActionType.SET_ALARM_VOLUME -> R.string.action_set_alarm_volume_desc
        ActionType.MEDIA_PLAY -> R.string.action_media_play_desc
        ActionType.MEDIA_PAUSE -> R.string.action_media_pause_desc
        ActionType.MEDIA_TOGGLE -> R.string.action_media_toggle_desc
        ActionType.MEDIA_NEXT -> R.string.action_media_next_desc
        ActionType.MEDIA_PREVIOUS -> R.string.action_media_previous_desc
        ActionType.DISMISS_NOTIFICATION -> R.string.action_dismiss_notification_desc
        ActionType.MUSIC_SEARCH -> R.string.action_music_search_desc
        ActionType.MUSIC_PLAY_LINK -> R.string.action_music_play_link_desc
        ActionType.SPEAK_TEXT -> R.string.action_speak_text_desc
        ActionType.CREATE_ALARM -> R.string.action_create_alarm_desc
        ActionType.CREATE_CALENDAR_EVENT -> R.string.action_create_calendar_event_desc
        ActionType.START_TIMER -> R.string.action_start_timer_desc
        ActionType.LAUNCH_APP -> R.string.action_launch_app_desc
        ActionType.OPEN_URL -> R.string.action_open_url_desc
        ActionType.COPY_TO_CLIPBOARD -> R.string.action_copy_to_clipboard_desc
        ActionType.RUN_TERMUX_COMMAND -> R.string.action_run_termux_desc
        ActionType.HTTP_WEBHOOK -> R.string.action_http_webhook_desc
        ActionType.EXECUTE_JSON_COMMAND -> R.string.action_execute_json_command_desc
        ActionType.OPEN_DIALER -> R.string.action_open_dialer_desc
        ActionType.DIAL_NUMBER -> R.string.action_dial_number_desc
        ActionType.CALL_NUMBER -> R.string.action_call_number_desc
        ActionType.SEND_SMS -> R.string.action_send_sms_desc
        ActionType.DRAFT_SMS -> R.string.action_draft_sms_desc
        ActionType.MOBILE_DATA_ON -> R.string.action_mobile_data_on_desc
        ActionType.MOBILE_DATA_OFF -> R.string.action_mobile_data_off_desc
        ActionType.MOBILE_DATA_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.WIFI_ON -> R.string.action_wifi_on_desc
        ActionType.WIFI_OFF -> R.string.action_wifi_off_desc
        ActionType.WIFI_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.HOTSPOT_ON -> R.string.action_hotspot_on_desc
        ActionType.HOTSPOT_OFF -> R.string.action_hotspot_off_desc
        ActionType.HOTSPOT_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.AIRPLANE_MODE_ON -> R.string.action_airplane_mode_on_desc
        ActionType.AIRPLANE_MODE_OFF -> R.string.action_airplane_mode_off_desc
        ActionType.AIRPLANE_MODE_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.TORCH_ON -> R.string.action_torch_on_desc
        ActionType.TORCH_OFF -> R.string.action_torch_off_desc
        ActionType.TORCH_TOGGLE -> R.string.action_torch_toggle_desc
        ActionType.SET_SCREEN_BRIGHTNESS -> R.string.action_set_screen_brightness_desc
        ActionType.AUTO_BRIGHTNESS_ON -> R.string.action_auto_brightness_on_desc
        ActionType.AUTO_BRIGHTNESS_OFF -> R.string.action_auto_brightness_off_desc
        ActionType.AUTO_BRIGHTNESS_TOGGLE -> R.string.action_state_toggle_desc
        ActionType.LOCK_SCREEN -> R.string.action_lock_screen_desc
        ActionType.SCREEN_TIMEOUT_15S, ActionType.SCREEN_TIMEOUT_30S, ActionType.SCREEN_TIMEOUT_1M,
        ActionType.SCREEN_TIMEOUT_5M, ActionType.SCREEN_TIMEOUT_10M -> R.string.action_screen_timeout_desc
        ActionType.TAKE_SCREENSHOT -> R.string.action_take_screenshot_desc
        ActionType.TAKE_PHOTO -> R.string.action_take_photo_desc
        ActionType.SET_VARIABLE -> R.string.action_set_variable_desc
        ActionType.SET_RULE_ENABLED -> R.string.action_set_rule_enabled_desc
        ActionType.FORCE_STOP_APP -> R.string.action_force_stop_app_desc
        ActionType.LOCATION_ON -> R.string.action_location_on_desc
        ActionType.LOCATION_OFF -> R.string.action_location_off_desc
        ActionType.LOCATION_TOGGLE -> R.string.action_state_toggle_desc
    }

@get:StringRes
val ConditionType.descriptionRes: Int
    get() = when (this) {
        ConditionType.BATTERY_BELOW -> R.string.cond_battery_below_desc
        ConditionType.BATTERY_ABOVE -> R.string.cond_battery_above_desc
        ConditionType.CHARGER_CONNECTED -> R.string.cond_charger_connected_desc
        ConditionType.CHARGER_DISCONNECTED -> R.string.cond_charger_disconnected_desc
        ConditionType.SCREEN_ON -> R.string.cond_screen_on_desc
        ConditionType.SCREEN_OFF -> R.string.cond_screen_off_desc
        ConditionType.WIFI_CONNECTED -> R.string.cond_wifi_connected_desc
        ConditionType.WIFI_DISCONNECTED -> R.string.cond_wifi_disconnected_desc
        ConditionType.TIME_BETWEEN -> R.string.cond_time_between_desc
        ConditionType.DAYS_OF_WEEK -> R.string.cond_days_of_week_desc
        ConditionType.BLUETOOTH_DEVICE_CONNECTED -> R.string.cond_bluetooth_device_connected_desc
        ConditionType.HEADSET_CONNECTED -> R.string.cond_headset_connected_desc
        ConditionType.DND_ON -> R.string.cond_dnd_on_desc
        ConditionType.RINGER_MODE -> R.string.cond_ringer_mode_desc
        ConditionType.AIRPLANE_MODE_ON -> R.string.cond_airplane_mode_on_desc
        ConditionType.MOBILE_DATA_ON -> R.string.cond_mobile_data_on_desc
        ConditionType.WIFI_ENABLED -> R.string.cond_wifi_enabled_desc
        ConditionType.LOCATION_ON -> R.string.cond_location_on_desc
        ConditionType.CHARGER_TYPE -> R.string.cond_charger_type_desc
        ConditionType.VARIABLE_EQUALS -> R.string.cond_variable_equals_desc
        ConditionType.APP_IN_FOREGROUND -> R.string.cond_app_foreground_desc
        ConditionType.WIFI_DISABLED -> R.string.state_wifi_disabled_desc
        ConditionType.HOTSPOT_ON -> R.string.check_hotspot_on_desc
        ConditionType.HOTSPOT_OFF -> R.string.check_hotspot_off_desc
        ConditionType.BLUETOOTH_ON -> R.string.check_bluetooth_on_desc
        ConditionType.BLUETOOTH_OFF -> R.string.check_bluetooth_off_desc
        ConditionType.NFC_ON -> R.string.check_nfc_on_desc
        ConditionType.NFC_OFF -> R.string.check_nfc_off_desc
        ConditionType.BATTERY_SAVER_ON -> R.string.check_battery_saver_on_desc
        ConditionType.BATTERY_SAVER_OFF -> R.string.check_battery_saver_off_desc
        ConditionType.DARK_THEME_ON -> R.string.check_dark_theme_on_desc
        ConditionType.DARK_THEME_OFF -> R.string.check_dark_theme_off_desc
        ConditionType.AUTO_ROTATE_ON -> R.string.check_auto_rotate_on_desc
        ConditionType.AUTO_ROTATE_OFF -> R.string.check_auto_rotate_off_desc
        ConditionType.AUTO_BRIGHTNESS_ON -> R.string.check_auto_brightness_on_desc
        ConditionType.AUTO_BRIGHTNESS_OFF -> R.string.check_auto_brightness_off_desc
        ConditionType.TORCH_ON -> R.string.check_torch_on_desc
        ConditionType.TORCH_OFF -> R.string.check_torch_off_desc
        ConditionType.MEDIA_VOLUME -> R.string.check_media_volume_desc
        ConditionType.NOTIFICATION_VOLUME -> R.string.check_notification_volume_desc
        ConditionType.ALARM_VOLUME -> R.string.check_alarm_volume_desc
        ConditionType.SCREEN_BRIGHTNESS -> R.string.check_screen_brightness_desc
        ConditionType.SCREEN_TIMEOUT -> R.string.check_screen_timeout_desc
        ConditionType.BLUETOOTH_DEVICE_DISCONNECTED -> R.string.state_bluetooth_device_disconnected_desc
        ConditionType.HEADSET_DISCONNECTED -> R.string.state_headset_disconnected_desc
        ConditionType.DND_OFF -> R.string.state_dnd_off_desc
        ConditionType.AIRPLANE_MODE_OFF -> R.string.state_airplane_mode_off_desc
        ConditionType.LOCATION_OFF -> R.string.state_location_off_desc
        ConditionType.MOBILE_DATA_OFF -> R.string.state_mobile_data_off_desc
        ConditionType.APP_NOT_IN_FOREGROUND -> R.string.state_app_not_in_foreground_desc
        ConditionType.DEVICE_UNLOCKED -> R.string.state_device_unlocked_desc
        ConditionType.DEVICE_LOCKED -> R.string.state_device_locked_desc
        ConditionType.LIGHT_BELOW -> R.string.state_light_below_desc
        ConditionType.LIGHT_ABOVE -> R.string.state_light_above_desc
        ConditionType.FACE_UP -> R.string.state_face_up_desc
        ConditionType.FACE_DOWN -> R.string.state_face_down_desc
        ConditionType.CALL_RINGING -> R.string.state_call_ringing_desc
        ConditionType.CALL_ACTIVE -> R.string.state_call_active_desc
        ConditionType.CALL_IDLE -> R.string.state_call_idle_desc
        ConditionType.MEDIA_PLAYING -> R.string.state_media_playing_desc
        ConditionType.MEDIA_PAUSED -> R.string.state_media_paused_desc
        ConditionType.INSIDE_AREA -> R.string.state_inside_area_desc
        ConditionType.OUTSIDE_AREA -> R.string.state_outside_area_desc
        ConditionType.BATTERY_TEMPERATURE_ABOVE -> R.string.cond_battery_temperature_above_desc
    }

@get:StringRes
val com.flowpilot.app.permission.CapabilityStatus.labelRes: Int
    get() = when (this) {
        com.flowpilot.app.permission.CapabilityStatus.AVAILABLE -> R.string.capability_available
        com.flowpilot.app.permission.CapabilityStatus.PERMISSION_REQUIRED -> R.string.capability_permission_required
        com.flowpilot.app.permission.CapabilityStatus.LISTENER_DISCONNECTED -> R.string.capability_listener_disconnected
        com.flowpilot.app.permission.CapabilityStatus.SHIZUKU_REQUIRED -> R.string.capability_shizuku_required
        com.flowpilot.app.permission.CapabilityStatus.UNSUPPORTED -> R.string.capability_unsupported
    }

@get:StringRes
val ExecutionStatus.labelRes: Int
    get() = when (this) {
        ExecutionStatus.SUCCESS -> R.string.status_success
        ExecutionStatus.PARTIAL -> R.string.status_partial
        ExecutionStatus.FAILURE -> R.string.status_failed
    }

@Composable
fun TriggerEvent.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun TriggerEvent.localizedDescription(): String = stringResource(this.descriptionRes)

@Composable
fun ActionType.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun ActionType.localizedDescription(): String = stringResource(this.descriptionRes)

@Composable
fun ConditionType.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun ConditionType.localizedDescription(): String = stringResource(this.descriptionRes)

@Composable
fun TriggerCategory.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun ActionCategory.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun PresetCategory.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun SmsMatchMode.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun VibrationPattern.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun SoundPreset.localizedLabel(): String = stringResource(this.labelRes)

@Composable
fun Automation.localizedActionSummary(): String {
    val delays = effectiveActionDelays
    return effectiveActions.mapIndexed { idx, act ->
        val delaySec = delays.getOrElse(idx) { 0 }
        val label = act.localizedLabel()
        if (delaySec > 0) "$label (+${delaySec}s)" else label
    }.joinToString(" + ")
}

fun formatIntervalScheduleSummary(
    context: android.content.Context,
    intervalMinutes: Int,
    windowStartMinute: Int?,
    windowEndMinute: Int?,
): String {
    val intervalPart = if (intervalMinutes % 60 == 0) {
        context.getString(R.string.schedule_every_hr, intervalMinutes / 60)
    } else {
        context.getString(R.string.schedule_every_min, intervalMinutes)
    }
    return if (windowStartMinute != null && windowEndMinute != null && windowStartMinute != windowEndMinute) {
        val windowPart = "%02d:%02d–%02d:%02d".format(
            windowStartMinute / 60,
            windowStartMinute % 60,
            windowEndMinute / 60,
            windowEndMinute % 60,
        )
        "$intervalPart · $windowPart"
    } else {
        intervalPart
    }
}

fun formatNextIntervalRun(
    context: android.content.Context,
    next: java.time.Instant,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
): String {
    val nowDate = java.time.Instant.now().atZone(zone).toLocalDate()
    val nextZdt = next.atZone(zone)
    val nextDate = nextZdt.toLocalDate()
    val timeText = "%02d:%02d".format(nextZdt.hour, nextZdt.minute)
    val formatted = when {
        nextDate == nowDate -> timeText
        nextDate == nowDate.plusDays(1) -> context.getString(R.string.schedule_next_run_tomorrow, timeText)
        else -> {
            val locale = context.resources.configuration.locales.let {
                if (!it.isEmpty) it.get(0) else java.util.Locale.getDefault()
            }
            val dayText = nextZdt.format(java.time.format.DateTimeFormatter.ofPattern("EEE", locale))
            "$dayText $timeText"
        }
    }
    return context.getString(R.string.schedule_next_run, formatted)
}

class LocalizedContextWrapper(
    base: android.content.Context,
    private val localizedConfig: android.content.res.Configuration,
) : android.content.ContextWrapper(base),
    androidx.activity.result.ActivityResultRegistryOwner,
    androidx.activity.OnBackPressedDispatcherOwner,
    androidx.lifecycle.LifecycleOwner,
    androidx.savedstate.SavedStateRegistryOwner {

    private val localizedContext by lazy {
        base.createConfigurationContext(localizedConfig)
    }

    override fun getResources(): android.content.res.Resources {
        return localizedContext.resources
    }

    override val activityResultRegistry: androidx.activity.result.ActivityResultRegistry
        get() = (baseContext as? androidx.activity.result.ActivityResultRegistryOwner)?.activityResultRegistry
            ?: (baseContext.applicationContext as? androidx.activity.result.ActivityResultRegistryOwner)?.activityResultRegistry
            ?: error("No ActivityResultRegistry found in base context")

    override val onBackPressedDispatcher: androidx.activity.OnBackPressedDispatcher
        get() = (baseContext as? androidx.activity.OnBackPressedDispatcherOwner)?.onBackPressedDispatcher
            ?: error("No OnBackPressedDispatcher found in base context")

    override val lifecycle: androidx.lifecycle.Lifecycle
        get() = (baseContext as? androidx.lifecycle.LifecycleOwner)?.lifecycle
            ?: error("No Lifecycle found in base context")

    override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
        get() = (baseContext as? androidx.savedstate.SavedStateRegistryOwner)?.savedStateRegistry
            ?: error("No SavedStateRegistry found in base context")
}

fun resolveLocaleLanguage(language: String?): String = when (language?.lowercase()) {
    "tr" -> "tr"
    "en" -> "en"
    else -> "system"
}

fun systemResourcesLocale(): java.util.Locale = runCatching {
    val locales = android.content.res.Resources.getSystem().configuration.locales
    if (!locales.isEmpty) locales.get(0) else null
}.getOrNull() ?: java.util.Locale.getDefault()

fun targetLocaleForLanguage(
    language: String,
    defaultLocale: java.util.Locale = systemResourcesLocale(),
): java.util.Locale = when (resolveLocaleLanguage(language)) {
    "tr" -> java.util.Locale.forLanguageTag("tr")
    "en" -> java.util.Locale.forLanguageTag("en")
    else -> defaultLocale
}

fun applyAppLocale(context: android.content.Context, language: String) {
    val targetTag = resolveLocaleLanguage(language)
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(android.app.LocaleManager::class.java)
        val desiredList = when (targetTag) {
            "tr" -> android.os.LocaleList.forLanguageTags("tr")
            "en" -> android.os.LocaleList.forLanguageTags("en")
            else -> android.os.LocaleList.getEmptyLocaleList()
        }
        try {
            if (localeManager != null && localeManager.applicationLocales != desiredList) {
                localeManager.applicationLocales = desiredList
            }
        } catch (_: Throwable) {}
    }
    when (targetTag) {
        "tr" -> java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"))
        "en" -> java.util.Locale.setDefault(java.util.Locale.forLanguageTag("en"))
        else -> java.util.Locale.setDefault(systemResourcesLocale())
    }
}

fun android.content.Context.localizedForAppLanguage(language: String): android.content.Context {
    val targetTag = resolveLocaleLanguage(language)
    if (targetTag == "system") return this
    val locale = targetLocaleForLanguage(targetTag)
    return createConfigurationContext(android.content.res.Configuration(resources.configuration).apply {
        setLocale(locale)
    })
}

fun android.content.Context.selectedLocaleContext(): android.content.Context {
    val language = com.flowpilot.app.data.AutomationRepository.getPersistedLanguage(this)
    return localizedForAppLanguage(language)
}

@Composable
fun AppLocaleProvider(
    language: String,
    content: @Composable () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val activityResultRegistryOwner = androidx.activity.compose.LocalActivityResultRegistryOwner.current
        ?: (context as? androidx.activity.result.ActivityResultRegistryOwner)

    val targetLocale = androidx.compose.runtime.remember(language) {
        targetLocaleForLanguage(language)
    }

    val localizedConfiguration = androidx.compose.runtime.remember(configuration, targetLocale) {
        android.content.res.Configuration(configuration).apply {
            setLocale(targetLocale)
        }
    }

    val localizedContext = androidx.compose.runtime.remember(context, targetLocale) {
        LocalizedContextWrapper(context, localizedConfiguration)
    }

    androidx.compose.runtime.LaunchedEffect(language) {
        applyAppLocale(context, language)
    }

    if (activityResultRegistryOwner != null) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalConfiguration provides localizedConfiguration,
            androidx.compose.ui.platform.LocalContext provides localizedContext,
            androidx.activity.compose.LocalActivityResultRegistryOwner provides activityResultRegistryOwner,
            content = content,
        )
    } else {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalConfiguration provides localizedConfiguration,
            androidx.compose.ui.platform.LocalContext provides localizedContext,
            content = content,
        )
    }
}

