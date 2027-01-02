<div align="center">

# ⚡ FlowPilot

### The private, battery-first Android automation engine — without root.

Automate your device with event-driven triggers, privileged system actions via Shizuku, and a fluid Material 3 interface. No telemetry or cloud accounts, with battery-efficient demand-driven listeners.

<br/>

[![GitHub Release](https://img.shields.io/github/v/release/emi-ran/flowpilot?color=4285F4&label=Release&logo=github)](https://github.com/emi-ran/flowpilot/releases)
[![GitHub Downloads](https://img.shields.io/github/downloads/emi-ran/flowpilot/total?color=2EA44F&label=Downloads&logo=github)](https://github.com/emi-ran/flowpilot/releases)
[![Android Compatibility](https://img.shields.io/badge/Android-8.0%2B-34A853?logo=android&logoColor=white)](https://developer.android.com)
[![Shizuku Supported](https://img.shields.io/badge/Shizuku-Supported-FB8C00)](https://shizuku.rikka.app)
[![Privacy](https://img.shields.io/badge/Telemetry-Zero-00C853)](#-privacy--zero-trust-promise)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)

<br/>

<p align="center">
  <a href="https://github.com/emi-ran/flowpilot/releases/latest">
    <img src="https://img.shields.io/badge/📥%20Download-Latest%20APK-4285F4?style=for-the-badge" alt="Download APK" />
  </a>
</p>

[**🇺🇸 English**](README.md) · [**🇹🇷 Türkçe**](README.tr.md) · [How it works](#-how-flowpilot-works) · [Presets](#-1-tap-ready-presets) · [Shizuku Guide](#-shizuku-setup-guide)

</div>

---

> [!NOTE]
> **📱 Device Compatibility & Community Testing Notice**
> FlowPilot is an independent open-source project, primarily tested on **Xiaomi HyperOS (Xiaomi 15T Pro)**. When Android or build inputs change, CI runs JVM unit suites, Android lint, debug/release builds, and the SDK-free `scripts/` checks; other changes can pass the required check without those steps. Device and OEM behavior is verified by hand and through community reports.
>
> Because OEM skins (Samsung One UI, Google Pixel, Motorola, OxygenOS, etc.) implement background process limits differently, your test reports, feedback, and pull requests are warmly welcomed!

---

## 🌟 Why FlowPilot?

Most Android automation tools force you to choose between steep complexity, heavy battery drain, or intrusive cloud logins. **FlowPilot was built to fix this.**

<table>
  <tr>
    <td width="50%">
      <h3>🔋 Battery-First &amp; Event-Driven</h3>
      <p>The running engine periodically processes events. Hardware sensors and relevant broadcast receivers register <b>only when enabled rules need them</b> and unregister when no longer needed.</p>
    </td>
    <td width="50%">
      <h3>🔒 Private by Design</h3>
      <p>No analytics, telemetry, or remote accounts. Release builds check GitHub for updates by default; this can be disabled in Settings. Webhook and SMS actions send the data you configure.</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <h3>🛡️ Rootless System Superpowers</h3>
      <p>Harness the power of <b>Shizuku</b> to toggle Mobile Data, Airplane Mode, GPS, Dark Mode, and Force Stop apps using elevated ADB permissions—without rooting or voiding warranties.</p>
    </td>
    <td width="50%">
      <h3>🎨 Modern Material 3 &amp; Compose</h3>
      <p>Crafted completely in native <b>Jetpack Compose</b>. Experience fluid 60/120 FPS transitions, dynamic Material You theming, haptic feedback, and glanceable Home Screen widgets.</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <h3>🔊 Offline Text-to-Speech (TTS)</h3>
      <p>Let your phone speak notification text, SMS codes, caller names, battery levels, and other trigger data with on-device TTS. Messages synthesize on demand and are cached offline—zero internet required.</p>
    </td>
    <td width="50%">
      <h3>🔐 JSON Export &amp; Encrypted Backups</h3>
      <p>Basic (plain JSON) exports leave out phone numbers, SMS sender filters, webhook details, JSON command source, Termux command settings, and calendar accounts; SMS text, Wi-Fi names, and locations stay in the file, so review before sharing. Protect full backups with <b>AES-256-GCM password encryption</b> (PBKDF2 with 600,000 iterations, 8+ character password).</p>
    </td>
  </tr>
</table>

---

## 📸 Screenshots

<div align="center">
  <table>
    <tr>
      <td align="center" width="20%"><b>Home Screen</b></td>
      <td align="center" width="20%"><b>Ready Presets</b></td>
      <td align="center" width="20%"><b>Rule Builder</b></td>
      <td align="center" width="20%"><b>Settings &amp; Backup</b></td>
      <td align="center" width="20%"><b>About Dialog</b></td>
    </tr>
    <tr>
      <td><img src="assets/screenshots/en/home_screen.png" alt="Home Screen" width="100%"/></td>
      <td><img src="assets/screenshots/en/presets_screen.png" alt="Ready Presets" width="100%"/></td>
      <td><img src="assets/screenshots/en/create_screen.png" alt="Rule Builder" width="100%"/></td>
      <td><img src="assets/screenshots/en/settings_screen.png" alt="Settings &amp; Backup" width="100%"/></td>
      <td><img src="assets/screenshots/en/about_dialog.png" alt="About Dialog" width="100%"/></td>
    </tr>
  </table>
</div>

---

## 💡 How FlowPilot Works

FlowPilot follows a clear, intuitive 3-step mental model:

```mermaid
flowchart LR
    A["1. TRIGGER<br/>When this happens<br/><i>e.g., Arrive at Work</i>"] --> B["2. CONDITIONS<br/>Only if matching<br/><i>e.g., Weekdays Only</i>"] --> C["3. ACTIONS<br/>Do this in order<br/><i>Silent + Turn on Wi-Fi</i>"]
```

### Relatable Examples:
- 🌙 **Silent at Night:** *When* the clock strikes 23:00 ➔ *Turn on* Do Not Disturb and Silent Mode, and turn both off again at 07:00.
- 🔋 **Full Charge Alert:** *When* battery reaches 100% while charging ➔ *Show* a notification and play a chime.
- 🔕 **Flip to Silence:** *When* phone is placed face-down on a desk ➔ *Immediately* enable Do Not Disturb with a subtle confirmation pulse.

---

## ⚡ 1-Tap Ready Presets

Start automating instantly with built-in recipes designed for everyday life:

| Preset | Trigger | Key Actions |
| :--- | :--- | :--- |
| 🌙 **Silent at Night** | 23:00 and 07:00 | DND and silent at night; both off in the morning |
| 🔕 **Flip to Silence** | Phone turned face down or face up | DND on with a short buzz; off when turned face up |
| 🎧 **Play Music with Headphones** | Headset connected or disconnected | Plays on connect, pauses on disconnect |
| 🚗 **Play Music in the Car** | Chosen Bluetooth device connects | Media volume 80% and play |
| 🎯 **Quiet During Work Hours** | Weekdays 09:00 and 18:00 | DND and vibrate during work; normal sound afterwards |
| 🚪 **Leaving Home** | Chosen Wi-Fi disconnects | Mobile data on (Shizuku), normal sound, media volume 80% |
| 🏠 **Arriving Home** | Chosen Wi-Fi connects | Mobile data off (Shizuku), brightness 50% |
| 🔄 **Rotate Screen for Videos** | Chosen app opened or closed | Auto-rotate on in the app, off outside it |
| 🔦 **Turn Off Forgotten Flashlight** | Flashlight on for 10 minutes | Turns the flashlight off |
| 🔦 **Shake for Flashlight** | Firm phone shake | Toggles the flashlight with a double tap buzz |
| 📸 **Double Tap Back for Screenshot** | Two taps on the back of the phone | Takes a screenshot (Shizuku) |
| ⚡ **Save Power on Low Battery** | Battery below 15% while unplugged | Battery Saver and Dark Theme on, brightness 15%, Bluetooth off |
| 🔋 **Full Battery Alert** | Battery reaches 100% while charging | Shows a notification and plays a sound |
| 📶 **Turn Off Forgotten Hotspot** | Hotspot on for 60 minutes | Turns the hotspot off (Shizuku) |
| 🆘 **Find My Phone by SMS** | SMS containing FINDMYPHONE | Alarm at full volume until unlocked, flashlight on |
| 📍 **Send My Location by SMS** | Keyword SMS from a sender you choose | Enables location and replies with a location link if a fix is available; a fix is not guaranteed |
| 📲 **Control phone with ntfy** | Notification from the ntfy app (changeable) | Runs commands in the notification text with a token generated for the rule |

---

## 🎛️ Feature Matrix

### 1. Triggers (Events)
FlowPilot listens to a rich spectrum of hardware, radio, and system events:

A rule can combine up to five independently configured triggers with OR semantics (for example App opened OR Wi-Fi connected). Add and remove them in Create/Edit. All sources share one rule cooldown and execute the same ordered actions; history identifies the matched source. Existing single-trigger rules and JSON stay compatible.

- 📱 **App Lifecycle:** App launched or closed (lightweight `UsageStatsManager` transitions).
- 🔌 **Power & Battery:** Charger plugged in / unplugged, battery level rises above or drops below custom percentage.
- 🔔 **Sound:** Ringer set to normal, vibrate or silent; Do Not Disturb turned on or off (changes made by FlowPilot's own actions are ignored to prevent loops).
- 💡 **Screen & State:** Screen turned on/off, device unlocked.
- ⏰ **Schedule & Time:** Daily, weekdays, weekends, or specific days and exact times, or repeating every N minutes/hours with an optional time window.
- 📶 **Connectivity:** Wi-Fi connected/disconnected (any or target SSID), Bluetooth device connected/disconnected.
  - **Mobile network type changed (Android 12+):** choose From and To (2G, 3G, LTE, 5G NSA, 5G SA or either 5G mode). Tracks the active data SIM with Phone permission; settled changes can trigger Android 16+ Shizuku hotspot actions. Carrier display policy may report NSA even when the secondary NR channel is idle.
  - **Device states** can be used as triggers and conditions (including Wi-Fi, mobile data, airplane mode, hotspot on Android 16+, NFC, Battery Saver, auto-brightness, dark theme, auto-rotate, location, volume, brightness, screen timeout, and locking). For example, choose Hotspot turned on, check Wi-Fi is on, then turn Wi-Fi off. Hotspot monitoring uses Android 16+ Wi-Fi tethering events. Changing the hotspot needs Shizuku. Volume and brightness use the closest supported step. Opening the engine does not replay current settings.
  - **Named Maps links** use selected markers, structured place metadata or a unique Android address match. Check any result marked as an address match before saving.
  - **Wi-Fi turned on/off** follows the switch even if no network connects. In a new automation, choose a trigger and action yourself or select a preset. The conditions picker hides matching trigger states, unless the triggers cover both sides of one. Area conditions need a recent accurate location fix.
  - **Grouped pickers:** variants of one setting or event (on/off/toggle, connected/disconnected, ringer modes) share one row; tap it to choose. For two-sided triggers, **Either** adds both. Search for `wifi off` to jump to a single variant.
- 🎧 **Headset:** Headset connected/disconnected for wired, USB and Bluetooth audio outputs. Fires when the first headset output appears and when the last one is removed (extra devices and the built-in speaker are ignored); no permission needed and nothing is replayed at startup.
- 🔄 **Sensors & Motion:**
  - **Device Flip:** Face-down on table or turned face-up (Proximity + Gravity Z-axis with 500ms debounce).
  - **Double tap on back:** Two quick taps on the back of the phone, with a strength slider and a **Test** button; listens only while the screen is on and needs a gyroscope.
  - **Shake:** Shake detection with a per-rule strength slider (6–60 m/s²) under the trigger settings, and a **Test** button that shows live whether your shake is strong enough before saving; one shake produces one trigger.
  - **Ambient Light:** Lux drops below or rises above target threshold.
- 📍 **Hardware Geofencing:** Enter or exit defined geographical zones using Google Play Services `GeofencingClient`. Uses no idle CPU wake-lock, keeps up to 50 queued events across engine restarts, and reuses recent transition coordinates for location template variables. Older coordinates trigger a fresh lookup or leave location values empty.
  - Tap **Find a place** to search by address, prioritize nearby results, or paste a Google Maps pin. For a shared link, choose FlowPilot in the Android share sheet, open an entry or exit trigger and tap **Use shared Maps link**. Select a result before saving. Manual coordinates still work.
- 🏷️ **NFC Tags:** Instant hex UID matching on physical scans. Foreground ReaderMode scans run matching rules automatically; background Android discovery opens FlowPilot and requires explicit confirmation before any matching NFC automation runs.
- 📞 **Phone & SMS:** Call ringing, answered, outgoing dialed, call ended; SMS received with keyword, prefix, regex, or exact sender matching.
- 🔔 **Notifications:** Incoming notifications from selected apps with keyword filtering. FlowPilot's own status notifications and HyperOS volume/headphone UI notifications are ignored, and notification rules ask the system to rebind the listener if Android leaves it unbound after an in-place update or OEM process kill.
  Notification access alone does not guarantee the listener is connected. If FlowPilot reports it disconnected, try turning its notification access off and back on in Android settings. Reconnection is controlled by Android and missed notifications are not replayed.
- 🎵 **Media:** Playback starts, pauses, or the track changes, optionally filtered by media app. These triggers need notification access and are monitored only while enabled rules need them. Sessions already present when the tracker starts are silently seeded, without startup events; a newly observed session that is already playing after startup produces a playing event. `${media.title}` and `${media.artist}` are transient event values; they are not written to logs or execution history. Template-enabled actions can explicitly send or display them.

---

### 2. Conditions (Logic Gates)
Rules execute only when their conditions pass. Combine them with AND or OR, nest groups, and negate any group with NOT:

- ⏳ **Time Window:** Run only between specific hours (e.g., 23:00 to 07:00), with full midnight-crossing support.
- 📅 **Days of the Week:** Restrict to weekdays, weekends, or custom individual days.
- 🔋 **Battery Level:** Require battery to be $\ge$ or $\le$ a specific threshold.
- ⚡ **Charging State:** Require device to be currently charging or discharging.
- 📲 **Screen State:** Require screen to be on or off.
- 📶 **Wi-Fi Network:** Require connection to a specific Wi-Fi network (SSID).
- 🎧 **Bluetooth Device / Headset:** Require a chosen (or any) Bluetooth device, or wired/USB/Bluetooth headphones, to be connected.
- 🔕 **Do Not Disturb, Ringer Mode, Airplane Mode:** Require DND to be on, the ringer to be normal/vibrate/silent, or Airplane mode to be on.
- 🌐 **Radios and Location:** Require Mobile data, the Wi-Fi radio, Location, NFC, Battery Saver, or Auto-brightness to be on.
- 🔌 **Charger Type / Battery Temperature:** Require AC, USB or wireless charging, or the battery to be at or above a temperature.
- 🏷️ **Labels:** Tag rules and filter the home list by label.
- 📱 **App in foreground:** Run only while a chosen app is on screen (Usage Access).
- 🏷️ **Variable equals:** Match a persistent variable that a JSON command set (for example a mode flag).
- 🧩 **Nested Logic:** Group conditions with per-group AND/OR, negate a group, and nest up to four levels.

---

### 3. Actions (Executors)
Chain multiple actions in any custom sequence with drag-and-drop ordering and individual delays (0–300s):

When a rule is incomplete, Save points to the invalid trigger or action and explains what to correct.

- 🌐 **Connectivity (via Shizuku):** Toggle Wi-Fi, Mobile Data, Airplane Mode, Bluetooth, GPS Location, and Wi-Fi Hotspot (Android 16+).
- 🖥️ **Display & Device:** Toggle Flashlight (Torch), Dark Theme (Shizuku), Auto-rotate, Auto-brightness, Brightness level, Lock Screen (Shizuku), Battery Saver (Shizuku or `WRITE_SECURE_SETTINGS`), NFC (Shizuku), and Force Stop App (Shizuku).
- 🔊 **Sound & Alerts:** Do Not Disturb (DND) toggle, Sound Profiles (Normal / Vibrate / Silent), Media, Notification and Alarm Volume (0–100%), Play Sound (Notification, Alarm on the alarm stream, Ringtone, or Custom audio; 1–60s duration, optional stop when unlocked), Haptic Patterns (Pulse, Double Tap, Alert, Heartbeat, Triple Tap, SOS), and Rich Notifications. Each volume action has its own saved percentage per rule. The device's minimum and discrete volume steps limit achievable levels; a request below the minimum or a failed system readback is reported as a failure. Notification and ringtone volumes may be linked by the device.
- 🔁 **State toggles:** Wi-Fi, Bluetooth, NFC, mobile data, Airplane mode, hotspot, Location, Dark theme, Auto-rotate, Auto-brightness, Battery Saver and Do Not Disturb can also be toggled: off if on, on if off. If the current state cannot be read, nothing is changed.
- 🎵 **Media Controls:** Play, pause, play/pause toggle, next track, or previous track, optionally targeting a selected media app. Notification access is required to access media sessions; availability depends on the player.
- 🔔 **Dismiss Notification:** For rules triggered by a received notification, dismiss that notification or every active notification from the same app. Needs notification access and a connected listener; the notification key is never logged or exported, and is only kept encrypted in the waiting-flow entry if a rule waits before dismissing it. Removal is requested but not verified. Rules using it must have a Notification received trigger.
- 🎵 **Find or open a song:** Search Spotify or YouTube Music by title, or open a supported song link in the selected app. Both fields support trigger variables such as `${notification.text}`; a resolved link must match the selected service. YouTube Music links are trimmed at both ends before validation. Automatic playback is not guaranteed and depends on the player, account and Android background-launch restrictions.
  The editor marks missing or disabled music apps; saving and manual execution require the selected app to be installed and enabled.
- 📸 **Screen timeout and screenshot:** Set the screen timeout (15 s to 10 min) or take a screenshot (Shizuku; completion is not verifiable).
- 📷 **Take photo:** Back or front camera. **Automatic** uses the phone's camera app through Shizuku and otherwise, or if no new photo appears, FlowPilot's own camera; either method can also be chosen alone. FlowPilot's camera needs Camera and Display over other apps, always shows a preview while it works and saves to `Pictures/FlowPilot`. The phone needs to be unlocked. The phone camera method looks for the new photo in `DCIM` on internal storage. With FlowPilot's front camera, a Mirror switch (off by default) decides whether preview and saved photo are mirrored.
- 🗣️ **Offline Speech (TTS):** Speak custom messages using Android's on-device TTS engine with speech rate control. The voice picker includes **System default** (the phone's offline TTS voice, or the best offline fallback) and previews sample text in the selected voice's language. Templates can include trigger data such as `${notification.text|stripPrefix:"tts"|trim}`, `${sms.otp}`, `${call.state}`, and `${batteryPercent}`; audio is synthesized on demand and cached.
- ⏱️ **Clock & Timers:** Request a system alarm with an optional templated label and selected repeat days, or start a timer (1s–24h). The Clock app controls confirmation, actual scheduling, and post-dismissal deletion.
- 📅 **Calendar event:** Create an event directly in a selected writable calendar with templated details, optional daily, weekly, monthly or yearly recurrence and a preset or custom reminder up to four weeks before. Each trigger creates a new event or series; the calendar provider controls reminders and synchronization. Calendar permissions and an explicit selection are required.
- 🚀 **Apps & Web:** Launch installed app or open web URL.
- 💬 **Phone & SMS:** Open dialer, place direct phone call, send automated background SMS, or prepare SMS draft.
- **Run Termux command:** Install Termux from [F-Droid](https://f-droid.org/packages/com.termux/) or [GitHub](https://github.com/termux/termux-app/releases). Back up Termux’s files before uninstalling to switch sources. Enable the action under **Settings → Advanced** and follow the setup checklist. Type a command as you would in Termux, for example `python ~/bot.py`. Use **Advanced** to enter an executable path, one argument per line and an optional working directory. FlowPilot variables work only in Advanced arguments. Messages also require a separate setting and a matching rule token. Root and Shizuku are unnecessary.
  - To clean up old APKs, run `termux-setup-storage` once in Termux, then use `find ~/storage/downloads -name '*.apk' -mtime +30 -delete`. This permanently deletes matching files.
- 🔗 **HTTPS Webhook:** Send outbound HTTP requests (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`) with custom headers, JSON body, AES-256-GCM Keystore encrypted secrets, and dynamic template variables.
- 📋 **Copy to clipboard:** Copy rendered text, such as an SMS OTP via `${sms.otp}`, to the clipboard. Copied text is never logged or stored in history, and Android 13+ hides it in clipboard previews.
- 🧾 **JSON commands:** Run a bounded, versioned command from a notification, SMS, or another template source. All normal actions are supported; nested `EXECUTE_JSON_COMMAND` is rejected. Existing action permissions and capability checks still apply. To require a shared secret, fill the optional **Token** field or tap **Generate token**. Each message must include the same token. **Copy example command** gives you a ready-to-send flashlight toggle. Without a token, matching content can trigger SMS or calls (potentially incurring charges), network changes, or device locking. Use trusted sources and restrictive filters. Subsequent webhook or SMS actions can report the result; notification title and message filters are independent. See the [command contract](skills/flowpilot-json-command/references/json-commands.md) and [installable agent skill](skills/flowpilot-json-command/SKILL.md) for the detailed schema and safety guidance. `SET_VARIABLE` and `SET_RULE_ENABLED` store variables and turn other rules on or off, optionally reverting after N minutes. An agent can also send a `CREATE_RULE` command with a complete rule; it always creates the rule disabled (the shared token applies only if you configured one), so you review permissions and turn it on yourself. You can also import a `CREATE_RULE` JSON directly from the **Create automation** screen via **Import JSON**: paste the text or pick a `.json` file with **Choose JSON file** (there is also a one-tap **Copy AI prompt** button). `SET_VARIABLE` and `SET_RULE_ENABLED` are JSON-only. Most of these paths are covered by unit tests only.
- 📲 **ntfy control:** The **Control phone with ntfy** preset runs token-protected commands from ntfy notifications. Turn off battery optimization for FlowPilot so commands arrive in the background.
- 🧩 **Template Variables:** Use `${...}` in speech, notification, webhook, SMS, phone, URL, alarm, and timer text. Every template-capable action field opens the same trigger-aware picker with filters (`trim`, `stripPrefix`, `drop`, `truncate`, `lower`, `upper`, `default`, `urlencode`, `jsonescape`). Global values include `${trigger}`, `${trigger.index}`, `${batteryPercent}`, `${isCharging}`, `${wifiSsid}`, `${time}`, `${timestamp}`, and `${rule.name}`.

---

### 4. Smart Productivity & Controls
- **Quick Settings Tile & Engine Notification:** Toggle the automation engine or inspect live status directly from Android's notification shade. Engine status and startup-failure notifications follow FlowPilot's English, Turkish, or system-language setting even after a background restart.
- **Material 3 Home Screen Widget:** Native `AppWidgetProvider` (RemoteViews) widget displaying active rule counts with a one-tap pause/resume button.
- **In-App Live Test Run:** Test any rule action directly inside the editor before saving to verify parameters.
- **Per-Rule Home-Screen Shortcuts:** Pin a launcher shortcut from Edit → Advanced. Tapping it reloads the rule and asks before running, with disabled or deleted rules blocked; no silent execution. On HyperOS, FlowPilot opens the Home screen shortcuts permission page when that permission is denied.
- **Per-Rule Quick Settings Tiles:** Add up to 10 automations as separate Quick Settings tiles, each with its own icon, from the create screen or Edit → Advanced. Android 13+ offers a system add dialog; on older versions drag the tile in from the Quick Settings editor. A tap runs the rule immediately; a locked device must be unlocked first.
- **Safe Rule Duplication:** Clone any rule into an immediately editable disabled copy with freshly encrypted webhook credentials.
- **Execution Run History & Troubleshooting:** Local persistent audit trail of the last 100 executions with masked sensitive details, repeated-failure grouping (when a failed run has a single failed action with a structured `ActionDiagnosticReason`), structured music-link failure reasons (including bounded expected/observed video ID lengths), and content-free per-action template diagnostics (`notification.text` / `notification.bigText` missing/empty/present state, syntax or unknown-variable flags, and empty rendered output). Raw provider errors, private URIs, local paths, URLs, credentials, notification text, and phone numbers are never persisted. History does not record events that never execute a rule.
  Where an action can identify the cause, history also shows safe reasons for Shizuku, permissions, system commands, state readback, target apps or handlers, media sessions, invalid input, and network failures. It does not infer an unobserved cause: other failures remain generic, and older records remain readable.
  Activity launch requests can be blocked without an error; history labels their outcome unverified. Older JSON command records are also unverified because the nested action was not retained.
  For recognized webhook failures, history also displays the HTTP response status without displaying the stored message; unrecognized messages stay generic.
  Each history card opens a details view (status meaning, trigger, timing, per-action attempt, observed result, reason code and suggested fix) and can copy a sanitized Markdown report (app and Android version, device model, rule structure, per-action results and reason codes) to paste into a bug report or to an AI agent. Reports and stored diagnostics never contain phone numbers, SMS or notification text, webhook URL/headers/body, JSON command text, tokens or network identifiers.
- **Conflict Warnings:** Automatic non-blocking analysis warning you when opposite state actions target the same trigger.
- **First-Launch Guided Tour:** A six-step spotlight walkthrough (welcome, presets, create, engine status, settings, done) highlights each area on first launch and skips the create step when rules already exist. Skip it at any time; completion is remembered on the device and the tour can be replayed from Settings → Replay tutorial.

---

## 🛡️ Shizuku Setup Guide

FlowPilot uses **Shizuku** to perform elevated actions (Mobile Data, Airplane Mode, GPS, Dark Mode, App Killing) safely without needing root.

1. **Install Shizuku:** Get it from [Google Play](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) or [GitHub](https://shizuku.rikka.app/).
2. **Start Shizuku Service:**
   - **On Android 11+ (Wireless Debugging):** Start directly on your phone using Developer Options > Wireless Debugging (no PC required).
   - **Via PC (ADB):** Run the following command:
     ```bash
     adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
     ```
3. **Authorize FlowPilot:** Open FlowPilot and tap **Grant** when prompted for Shizuku access.
4. Authorized elevated actions can be used when supported by the device and system; authorization does not guarantee success.

---

## 🔒 Privacy & Zero-Trust Promise

FlowPilot is engineered with an uncompromised commitment to user privacy:

- 🚫 **Zero Telemetry:** No Firebase Analytics, no Sentry, no remote crash reporters, and zero tracking SDKs.
- **Place search** uses Android suggestions and checks [OpenStreetMap](https://www.openstreetmap.org/copyright) through Photon when no name matches or you request more results. Photon receives search text without your nearby location. Android can use an optional nearby area. Pins are parsed locally and unresolved Maps links are checked with Google. If only an address is available, the venue name stays empty. No API key is required.
- 🔄 **Optional Update Checks:** Release builds automatically check the public GitHub Releases API by default, at most once a day, without sending an account or device identifier. Disable automatic checks in Settings; manual checks remain available. Debug builds do not check.
- 📵 **No Cloud Synchronization:** FlowPilot does not automatically synchronize rules, logs, or secrets to a cloud account. User-configured actions can send selected data to external recipients.
- 🛡️ **Android Keystore Protection:** Webhook secrets, tokens, and sensitive headers are encrypted with AES-256-GCM using Android Keystore keys, hardware-backed when supported by the device. For rules with a **Wait** before their actions, only the event template values actually referenced by the post-wait actions are kept until the wait finishes, encrypted with the same Keystore AES-GCM protection (and purged immediately when the flow runs, is cancelled, restarted, or the rule is edited, disabled, deleted, or replaced). Nothing is stored when actions do not reference event values, and these values are never written to history, run reports, logs, UI, or backups.
- 🙈 **Log & Diagnostic Sanitization:** Execution history and logs mask or exclude sensitive content; persistent diagnostics store non-content enums and bounded numeric metadata. Configured values, including phone numbers and webhook fields, can remain visible in the editor; basic (non-encrypted) exports leave out phone numbers, SMS sender filters, webhook details, JSON command source, and calendar accounts.

### Transparent Permission Disclosures
FlowPilot declares sensitive permissions solely to power explicit automation features:
- `QUERY_ALL_PACKAGES`: Required to list installed apps in the App Trigger and App Launcher pickers on Android 11+.
- `SYSTEM_ALERT_WINDOW`: Optional special access that may allow background automations to open other apps. It also permits drawing over other apps; Android or device restrictions can still block launches, and playback is not guaranteed.
- `CAMERA` (and `WRITE_EXTERNAL_STORAGE` up to Android 9): requested only for Take photo with FlowPilot's camera, which also requires `SYSTEM_ALERT_WINDOW`. No hidden capture.
- **Notification access:** Required for notification triggers and media-session triggers and controls; enable FlowPilot in Android's notification access settings.
- `com.termux.permission.RUN_COMMAND`: Requested for rules that use Termux. Termux must allow external apps.
- `RECEIVE_SMS` & `SEND_SMS`: Used exclusively by the SMS trigger and direct SMS responder actions.
- `ACCESS_BACKGROUND_LOCATION`: Supports Google Play Services geofencing (`GeofencingClient`) and location values in user-configured automations; power use depends on device and conditions.
- `FOREGROUND_SERVICE_LOCATION`: Required by Android 14+ to keep geofencing and active location tasks compliant while running in the background.
- `REQUEST_INSTALL_PACKAGES`: Used only to open Android's installer for an APK downloaded from the official FlowPilot GitHub release after the user taps Download &amp; Install. FlowPilot never downloads or installs unattended.

*Note: FlowPilot does not seek Google Play approval because these uncompromised permissions are essential for core automation functionality. Download verified APKs directly from GitHub Releases.*

---

## 🔐 Verify a Release APK

Releases built by GitHub Actions publish a build provenance attestation for the signed APK. Verify the artifact you downloaded against this repository:

```bash
gh attestation verify FlowPilot-vX.Y.Z.apk --repo emi-ran/flowpilot
apksigner verify --print-certs FlowPilot-vX.Y.Z.apk
sha256sum FlowPilot-vX.Y.Z.apk
```

- `gh attestation verify` (GitHub CLI 2.49+) confirms that this repository's release workflow attested the APK digest, and prints the source commit. Releases published before the attestation step was added have no attestation.
- `apksigner verify --print-certs` must report `Signer #1 certificate SHA-256 digest: f1e45d3a669954ddfb858d5d3a964a2fa7ba3d00bcb0e65b5ced1ca6d5a79f2b`.
- `sha256sum` must match the published `.sha256` asset and the checksum in the release notes.

If any check fails, do not install the APK. Gradle dependency checksums, repository filters, and the complete procedure are documented in [`docs/security/supply-chain.md`](docs/security/supply-chain.md).

---

## 📦 Backup & Recovery

| Mode | Format | Security | Ideal For |
| :--- | :--- | :--- | :--- |
| **Basic backup** | Plain JSON | Leaves out phone numbers, SMS sender filters, webhook details, JSON command source, Termux command settings, and calendar accounts; SMS text, Wi-Fi names, and locations remain | Export after reviewing remaining content before sharing |
| **Full backup with password** | Encrypted Container | **AES-256-GCM + PBKDF2** (600k iterations, salt + IV, 8+ character password) | Full backup including secrets, phone numbers, and enabled states |

Restoring is effortless: choose your file, enter your password, and select **Merge** or **Replace**. Secrets are automatically re-encrypted with your new device's local Android Keystore.

Imported plain JSON rules are disabled; encrypted restores retain their enabled state. TTS audio is not included in backups. Speech templates are portable and synthesize on first play; legacy rules with no text need a new message after import.

---

## 🛠️ Tech Stack & Architecture

FlowPilot follows modern Android architecture guidelines:

```
FlowPilot
├── app/src/main/java/com/flowpilot/app/
│   ├── actions/          # Executors: Shizuku, Audio, TTS, Webhook, SMS, System
│   ├── analysis/         # AutomationConflictAnalyzer and logic checks
│   ├── data/             # Models, JSON Serialization, DataStore Repositories, Backups
│   ├── diagnostics/      # ReasonCode, DiagnosticText, RuleDiagnostics, RunReportFormatter
│   ├── engine/           # Foreground AutomationService, Receivers, Sensor Trackers
│   ├── permission/       # Capability checks and setup state
│   ├── places/           # Keyless place search (Android Geocoder + Photon) and Maps link parsing
│   ├── quicksettings/    # System Quick Settings Tile Service
│   ├── shortcut/         # Per-rule home-screen shortcuts
│   ├── ui/               # Jetpack Compose UI (Material 3 Theme, Screens, Components, Tutorial Overlay)
│   ├── update/           # In-app update check, download, and install flow
│   └── widget/           # Home Screen widget (AppWidgetProvider + RemoteViews)
└── app/src/test/         # Deterministic JUnit unit test suites
```

- **Language:** Kotlin 2.2.10
- **UI Toolkit:** Jetpack Compose & Material 3
- **Async Runtime:** Kotlin Coroutines & StateFlow
- **Storage:** Jetpack DataStore (Preferences & JSON)
- **Encryption:** Android Keystore (AES-256-GCM)
- **Privileged Bridge:** Shizuku AIDL IPC
- **Widgets:** Native AppWidget (`AppWidgetProvider` + `RemoteViews`)
- **Target SDK:** Android 16 (API 36) &bull; **Min SDK:** Android 8.0 (API 26)

---

## 📥 Build from Source

### Prerequisites
- JDK 17 (OpenJDK or Eclipse Temurin)
- Android SDK (Platform 36, Build-Tools 36.0.0+)
- Python 3 (for the SDK-free contract checks)
- Git

```bash
# Clone the repository
git clone https://github.com/emi-ran/flowpilot.git
cd flowpilot

# Run unit tests
./gradlew testDebugUnitTest

# Run all SDK-free contract checks
for script in scripts/*.py; do python "$script" || exit 1; done

# Assemble debug APK
./gradlew assembleDebug
```

Compiled APK output:
```text
app/build/outputs/apk/debug/app-debug.apk
```

Install directly to your connected device:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug builds install as **FlowPilot Dev** with application ID `com.flowpilot.app.debug`; the release app keeps `com.flowpilot.app`, so both can stay installed side by side. Grant Shizuku, notification access, and any other privileged permission to the debug app separately. Debug builds skip release update checks.

---

## 🤝 Contributing

Contributions, bug reports, and ideas are welcome!
- Check out [CONTRIBUTING.md](CONTRIBUTING.md) to get started.
- Found a bug? Open a [Bug Report](https://github.com/emi-ran/flowpilot/issues/new?template=bug_report.md).
- Want to propose a new trigger or action? Submit a [Feature Request](https://github.com/emi-ran/flowpilot/issues/new?template=feature_request.md).

---

## 📄 License

FlowPilot is free and open-source software licensed under the **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**.

<div align="center">
  <br/>
  <b>Made with ❤️ for Android Power Users</b>
</div>

In the editor’s **Do** section, **Wait** pauses for minutes and seconds before continuing and can start over if the trigger happens again, and **If / else** checks conditions then and runs the **Then** or **Otherwise** actions. An action used on both sides shares one set of settings. Hotspot and flashlight triggers have a sustained duration on their own card; changing triggers resets it. Pending flows can be cancelled from history.

Existing rules can be reviewed and edited as JSON from the rule details. Action delays are measured after the preceding action finishes and accumulate. The variable picker groups available placeholders by source.
