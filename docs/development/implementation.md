# FlowPilot — Implementation Plan

Rule flows wait `RuleFlow.totalWaitSeconds` (`waitMinutes` plus the optional `waitSeconds`) and persist delayed continuations in DataStore using rule ID, execution revision, trigger index, deadline, and an optional `eventValuesCiphertext` blob. When post-wait actions (`effectiveActions` or `flow.elseActions`) reference event template values (or need the triggering notification key / SMS sender fallback), only those referenced values are captured into `PendingEventValues` and encrypted unconditionally with Android Keystore AES-GCM (`SecretCipher.encryptAlways`); nothing is stored and the Keystore is not touched when nothing is referenced. Stored blobs are decrypted with `SecretCipher.decryptRequired` off the main thread; decryption/decode failure at runtime cancels the flow and records `EVENT_VALUES_CRYPTO_FAILED` with a payload-free detail instead of running with empty values, and encryption failure at enqueue time skips scheduling and records the same reason code. Blobs are purged immediately when a flow runs, is cancelled, restarted, or its rule is edited (revision change), disabled, deleted, or replaced by import/restore (metadata-only entries remain until deadline so `EXECUTION_REVOKED` history is still recorded). Due entries are consumed atomically before dispatch (`consumeDueFlowsIfRulesReadable`), and authorization and cooldown are checked again. Branches use current readings; unavailable readings prevent either branch from dispatching. Hotspot and torch holds reset after a lost reading or intervening callback change and do not survive an engine restart. Manual runs bypass waits and require sufficient state to evaluate a branch.

The editor mirrors the engine order: trigger (and hold), rule conditions, wait, branch, then `effectiveActions` or `elseActions`. `ConditionTree.kt` holds the pure list/sentence helpers and `ConditionList.kt` the single editor used for rule conditions, the branch and nested groups; stored condition structure is rewritten only when the user edits it. `AutomationConflictAnalyzer` looks at `effectiveActions` only.

Real native Android automation app. Kotlin, Jetpack Compose, Material 3, Gradle Kotlin DSL.
Builds on a proven toolchain: Gradle 9.5.0, AGP 9.3.2, Kotlin 2.2.10, compileSdk 36 (Android 16),
minSdk 26, JDK 17.

## Feature set

Automation rules: WHEN [app opened | app closed | charger connected | charger disconnected | battery below |
battery above | screen on | screen off | scheduled time | Wi-Fi connected | Wi-Fi disconnected | Bluetooth device connected | Bluetooth device disconnected | NFC tag scanned | notification received | SMS received | phone call ringing | phone call answered | phone call outgoing | phone call ended | device flipped face down | device flipped face up | device shaken | ambient light below | ambient light above | geofence enter | geofence exit] (optional conditions: flat AND list or nested AND/OR/NOT tree over battery, charger, screen, Wi-Fi, time window, days of week) DO one or more [Bluetooth on | Bluetooth off | NFC on | NFC off | Battery Saver on |
Battery Saver off | Dark theme on | Dark theme off | Auto-rotate on | Auto-rotate off | Do Not Disturb on | Do Not Disturb off | Sound profile normal/vibrate/silent | Wi-Fi on/off | Mobile data on/off | Airplane mode on/off | Wi-Fi hotspot on/off (Android 16+) | Location on/off | Flashlight on/off/toggle | set screen brightness | auto-brightness on/off | lock screen | force stop app | Open dialer | Dial number | Call number | send SMS | prepare SMS draft | create alarm | start timer | Send HTTP webhook | show notification | vibrate | play sound | set media volume | launch app | open URL | Speak text (offline TTS)] actions. Rules may also be manually test-run from Edit automation; this bypasses trigger and conditions without changing rule state. Schedules support daily, weekdays, or selected days. Engine detects foreground apps via
UsageStatsManager, Wi-Fi transitions via ConnectivityManager/NetworkCallback, notification arrivals via NotificationListenerService, phone call transitions via TelephonyCallback / PhoneStateListener, device orientation transitions via Proximity and Accelerometer/Gravity sensors, and charger/battery transitions via Android broadcasts, evaluates enabled rules and conditions, executes
each schedule occurrence once, and restarts on boot/app update when the engine-startup preference is enabled.

Additional media triggers cover playing, paused, and track changes; actions include media playback controls and Spotify/YouTube Music search and song links. See Media automation below for permission and playback limitations.

The current enum surface spans **70 triggers**, **64 conditions**, and **82 actions** (including recurring interval schedules, headset/ringer/DND, device-state triggers/conditions added in PR #111, clipboard, dismiss notification, screen timeout, screenshot, take photo, calendar, SMS, variables, rule control, and `soundStopOnUnlock`).

Actions can have a per-action pre-execution delay of 0-300 seconds. Configured actions can be reordered in Create and Edit screens using Move Up / Move Down controls (`ReorderableActionList`). Actions execute strictly sequentially in the configured order; each action waits for its own configured delay before executing. Engine stop cancels any pending delay and records cancellation in execution history.

Rules support a cooldown from `0` to `1440` minutes (default presets: `0`, `1`, `5`, `15`, or `60`; stored values clamp to `0..1440`). Cooldown applies to all automatic trigger evaluators after a successful run updates `lastTriggeredAt`; manual test runs bypass it. A future `lastTriggeredAt` blocks safely until wall clock catches up.

Before save or enable, `AutomationConflictAnalyzer` compares the candidate once against enabled rules outside Compose list rendering. It reports explainable opposing state actions for exact trigger targets with certain/possible confidence. Known disjoint screen/charger conditions suppress warnings; other arbitrary condition/time-window relationships remain honestly "possible" rather than claiming proof. Warning is non-blocking, exposes conflicting rule inspection, and needs an explicit override. Conflict output contains IDs, enum actions, reason, and confidence only; no notification, phone, webhook, or raw argument data.

Home list overflow duplication copies the complete rule configuration into a new disabled rule and opens Edit for immediate review. Repository cloning assigns a new UUID and creation timestamp, clears `lastTriggeredAt`, leaves source/history/geofence diagnostics untouched, and decrypts then re-encrypts webhook fields so source and clone never share ciphertext. Dynamic TTS clones keep the template and drop the cache reference; legacy clones with blank text receive an independent cache copy, and a missing source file yields a clone without audio. Existing sanitized export and encrypted backup paths are unchanged.

Wi-Fi rules persist only user-selected SSIDs. Users may type an SSID or request a one-shot nearby-network scan; scan results are transient, deduplicated, and never persisted. Android throttles scan frequency and may return cached results. The tracker reads SSID from Wi-Fi-specific `NetworkCallback` capabilities instead of `activeNetwork`, so Xiaomi can detect Wi-Fi transitions even when cellular remains the default data network.
## JSON commands and notification filters

`JsonCommandParser` parses a bounded version-1 envelope and maps all normal actions into existing action parameters; nested `EXECUTE_JSON_COMMAND` is rejected. `JsonCommandExecution` dispatches through the normal executor, preserving action permission and capability checks, and maps outcomes to safe per-run `command.*` template values without storing command payload or ID in history. The receiver does not authenticate senders: matching input can cause SMS or calls (with possible charges), network changes, or device locking, so source selection and restrictive filters matter. The source template is Keystore-encrypted; normal exports clear it and require re-entry after import, while encrypted exports preserve it. Subsequent webhook or SMS actions can use the outcome; music intent dispatch does not prove playback. Notification title and message filters are independent and AND with the package filter; legacy keyword matching retains OR semantics. See [JSON_COMMANDS.md](../../skills/flowpilot-json-command/references/json-commands.md) and the [agent skill](../../skills/flowpilot-json-command/SKILL.md) for the detailed schema, limits, examples and trust boundaries. The 2026-11-14 JDK 17 release gate passed; physical-device coverage is partial.


## Termux commands

FlowPilot sends an explicit `RUN_COMMAND` intent to Termux. Command mode sends `/data/data/com.termux/files/usr/bin/bash` with the two arguments `-c` and the unchanged command text, using `/data/data/com.termux/files/home` as the working directory. Advanced mode sends the configured executable directly with one argument per line and an optional working directory. Only Advanced arguments use FlowPilot templates. Older rules with an executable path open in Advanced mode. FlowPilot starts the Termux foreground service first and retries with a regular service start only if Android refuses the foreground start. A one-shot callback carries the result. FlowPilot waits up to three seconds for the exit code and records an unverified request if the result has not arrived. Termux continues running the command. The two opt-ins are local preferences. JSON rule control checks authorization when enabling or re-enabling a rule that directly runs Termux. For rules that only run a JSON relay, the token check applies when both Termux switches are on. [Termux RUN_COMMAND contract](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent)

## Volume actions

Media, notification and alarm volume actions keep separate per-rule percentages from 0 to 100. `MediaVolumeExecutor` maps each percentage to the nearest integer step of the stream's device-specific maximum (`STREAM_MUSIC`, `STREAM_NOTIFICATION`, or `STREAM_ALARM`). On Android 9 and later it checks the reported stream minimum; on older versions it uses zero. A request mapping below the minimum fails before changing the volume. After setting a valid level, the executor reads the stream back and reports unavailable or mismatched state as failure; permission restrictions can also prevent the change. Steps and minimums vary by device, and notification and ring volumes may be linked.

## Media automation

Media controls comprise `MEDIA_PLAY`, `MEDIA_PAUSE`, `MEDIA_TOGGLE`, `MEDIA_NEXT` and `MEDIA_PREVIOUS`, with an optional target media app. Media session events comprise `MEDIA_PLAYING`, `MEDIA_PAUSED` and `MEDIA_TRACK_CHANGED`, with an optional app filter. Android notification access is needed for media session access; the media listener is active only when enabled rules require it. Sessions already present when the tracker starts are silently seeded without emitting events. After startup, a newly observed session that is already playing emits `MEDIA_PLAYING`. Player capabilities and active sessions determine whether a requested control can be handled.
Song search sends a playback-from-search request to the selected Spotify or YouTube Music app without guaranteeing playback. Song-link actions hand a supported service-specific link to the selected app; playback and background activity launch are controlled by the player and Android, and are not guaranteed by FlowPilot.
Music search and song links support trigger-context templates. Link templates are resolved at execution and the resulting URL must pass the selected service's link validator; manual tests do not have a notification event's values.
YouTube Music links are trimmed at both ends before validation and launch; internal whitespace remains invalid.
The editor checks whether each music app is installed and enabled, refreshing on resume. Saving and manual execution require the selected app to be available; existing and imported rules are preserved. An unavailable activity produces an actionable failure without switching apps.


The event's `${media.title}` and `${media.artist}` are transient template context, not log or execution-history fields. A user-configured template action can deliberately display or transmit these values; this is distinct from persisting the raw metadata in logs or history. Media behavior and permission-denied paths have not been claimed as device-verified.

## Multiple OR triggers (#5)

Create/Edit supports one to five ordered, heterogeneous triggers. ANY matching definition executes the same ordered actions once, subject to the rule conditions and one shared per-rule cooldown. A null `Automation.triggerDefinitions` retains the exact legacy trigger fields and omits the new key from JSON. The optional `TriggerDefinitions(version = 1, items = ...)` wrapper contains sealed `TriggerDefinition` payloads: one concrete class/object per event, with only that event's matching data. `normalizedTriggers()` presents legacy rules as one-item lists without changing their wire format. Load/import normalizes the legacy primary projection for old readers; non-null definitions remain authoritative. Imports reject unsupported versions, empty or >5 lists, and invalid per-type payloads before mutation.

Evaluators inspect ordered isolated trigger views and deduplicate by parent rule ID; the first matching definition supplies the source enum and one-based index. History stores these safe identifiers only. `${trigger}` expands the matched event enum and `${trigger.index}` the one-based definition position; no trigger payload is copied into history. The existing durable execution reservation atomically checks rule revision, enabled state, cooldown and the shared lease before any side effect. Thus simultaneous sources cannot bypass cooldown or run concurrently. Failed/cancelled runs retain the existing cooldown rollback behavior. A bounded in-memory gate additionally suppresses repeated exact callback IDs for two minutes and coalesces state-only callbacks from the same source for one second. Stateful tracker reducers suppress duplicate state callbacks; notification and SMS intake keep their existing source deduplication. Different trigger sources are not debounced against one another when cooldown is zero.

`TriggerListenerDemand` unions every enabled definition and state-dependent condition. Sensors listen at the softest configured shake threshold; flip screen-off opt-in is unioned. App observation, battery/charger/screen, ringer-mode and Do Not Disturb, Wi-Fi and Bluetooth/call receivers are reconciled on rule-store emissions (including save, toggle, import and delete). Notification/SMS event intake requires enabled demand; Android owns the user-authorized notification service binding, so FlowPilot does not revoke that permission when demand disappears. NFC ReaderMode requires enabled NFC demand or an active NFC editor capture; the background-confirmation trust boundary is unchanged. Schedule polling skips matching without schedule demand. Geofences get per-definition revision-scoped registration IDs, and stale/disabled/deleted request IDs are discarded before queueing; separate locations never overwrite each other.
On engine process restart, geofence reconciliation removes the PendingIntent registration set once before rebuilding current demand, including removal of revision IDs that survived the old process. Queued callbacks retain their authorizing rule revision, so edits invalidate already-queued per-definition events too. One callback batch cannot execute a parent rule twice when overlapping fences match. Engine disable also removes late asynchronous registration completions.

Unit tests cover legacy normalization and omitted-null JSON, heterogeneous matching and source labels, shared cooldown/deduplication, listener union, import bounds and portable backup round trips. No build, test or physical-device result is claimed here. Xiaomi app-opened + Wi-Fi smoke tests, including engine restart and disabled-rule paths, remain required.


## Presets

`AutomationPresets.all` holds the ready-to-use templates, ordered by everyday usefulness, rendered by `PresetsBottomSheet`. Each template is a normal `Automation` the editor copies on selection. Rules that switch something on also switch it off with `flow.branch` and `elseActions`; none has a cooldown. `TIME_BETWEEN` includes its end minute, so those ranges end one minute before the second schedule. Forgotten flashlight and hotspot use `flow.holdMinutes`. Battery Saver Emergency intentionally leaves flat conditions empty and expresses "not charging" as a negated group, so a reader that ignores the tree keeps the older unguarded behaviour instead of inverting it.

A preset may leave one value for the user (`PresetChoice`: home Wi-Fi, SMS sender, app, Bluetooth device). The editor opens that trigger after applying it and blocks Save while the value is empty; one picked app fills both triggers and the condition. The requirement lives only in the editor and ends when those triggers are removed or replaced, so "any" stays valid in hand-made, saved and imported rules.

App foreground state: the live read reports an empty package when usage events show no app in front (screen off), and unknown only when there are no events. `ACTIVITY_STOPPED` is ignored because an earlier screen of an app stops after its next one resumed.

## Tutorial

First launch opens a six-step interactive tour over Home. `TutorialOverlay` is mounted once from `App.kt` at the root `Box` level, above the page crossfade and bottom bar, and renders only while `tutorialVisible && page == HOME`. The steps are a private enum: `WELCOME` and `DONE` carry no anchor; `PRESETS`, `CREATE`, `STATUS`, and `SETTINGS` point at `home_presets`, `home_empty_create`, `home_status_card`, and `home_bottom_settings`.

Anchors live in `ui/tutorial/TutorialAnchors.kt`. `TutorialAnchors` owns a `SnapshotStateMap<String, Rect>`; `App.kt` creates one instance, provides it through `LocalTutorialAnchors` around the page content, and Home composables tag their controls with `Modifier.tutorialAnchor(key)`. The modifier is `composed`, reads the nearest provider (nullable outside it) and records `onGloballyPositioned` `boundsInRoot()`, so stored rects are already in root coordinates. No provider means no work.

`TutorialOverlay` measures its container and the card with `onSizeChanged` and draws a full-screen `Canvas` using `CompositingStrategy.Offscreen`. The canvas paints `Color.Black.copy(alpha = 0.62f)`, clears an 8 dp-inset, 16 dp-rounded rect over the active anchor with `BlendMode.Clear`, then strokes that hole with a 2 dp primary outline. The card is a `Surface` (surfaceContainerHigh, 24 dp side margins, at most 360 dp wide) animated 200 ms toward a target offset: centered horizontally on the anchor and clamped to a 24 dp edge margin, placed 16 dp below the anchor when its center is in the top half of the screen and above it otherwise. Without a registered rect the card is centered.

Steps whose anchor is not registered are skipped by Next and Back and excluded from the progress count, while the active step still renders its card centered. This is how `CREATE` disappears once the rule list is non-empty: the empty-state button is not composed, so `home_empty_create` never reports bounds. A `BackHandler` enabled while visible steps back and finishes on the first step; tapping the scrim or card advances one step except on `DONE`. Skip, Back from the first step, and Finish all call `finishTutorial`, which hides the overlay and writes `tutorial_completed = true` via `AutomationRepository.setTutorialCompleted`. The `DONE` primary action calls `requestTutorialPresets`, which finishes the tour and emits on `tutorialPresetsRequested`; `HomeScreen` collects that flow and opens `PresetsBottomSheet`.

`AutomationRepository` stores the flag as `booleanPreferencesKey("tutorial_completed")` and exposes `tutorialCompleted: Flow<Boolean>` defaulting to false. `AppViewModel.init` reads the first value and shows the overlay only when it is false, so the tour opens automatically once. `startTutorial()` shows it again from Settings (Replay tutorial); `App.kt` returns the active page to `HOME` whenever the overlay becomes visible, so replay always starts from Home. The step index is `rememberSaveable`, so a restored process can compose the saved step for one frame before the visible effect resets it to `WELCOME`.

## Capability matrix (verified against Android 16 / HyperOS constraints)

| Action            | Plain app           | ADB (WRITE_SECURE_SETTINGS) | Shizuku             | Root    |
|-------------------|---------------------|------------------------------|---------------------|---------|
| Detect app        | Yes (Usage Access)  | -                            | -                   | -       |
| Detect call state | YES (READ_PHONE_STATE) | -                         | -                   | -       |
| Detect flip state | YES (SensorManager) | -                            | -                   | -       |
| Open dialer / Dial | YES (Standard ACTION_DIAL intent) | -             | -                   | -       |
| Direct phone call | YES (CALL_PHONE runtime permission) | -            | -                   | -       |
| Flashlight (Torch)| YES (CameraManager.setTorchMode) | -             | -                   | -       |
| Auto-rotate       | YES (WRITE_SETTINGS special access) | -                    | -                   | -       |
| Do Not Disturb    | YES (Notification Policy Access) | -                | -                   | -       |
| Sound Profile     | YES (Notification Policy Access) | -                | -                   | -       |
| Alarm / Timer     | YES (Standard Clock intents / SET_ALARM) | -        | -                   | -       |
| Dark Theme        | NO                  | NO (needs system uimode)     | YES (`cmd uimode night yes\|no`) | YES |
| Battery Saver     | NO                  | YES (`pm grant` + write global low_power) | YES (`settings put global low_power`) | YES |
| NFC               | NO (API 29+ removed NfcAdapter.enable) | NO (needs shell uid) | YES (`svc nfc enable\|disable`) | YES |
| Bluetooth on/off  | NO (modern Android restriction) | NO | YES: Shizuku `svc bluetooth enable\|disable` + bounded `BluetoothAdapter.isEnabled` readback; Xiaomi smoke test passed | YES |
| Wi-Fi on/off      | NO (modern Android restriction) | NO | YES: Shizuku `svc wifi enable\|disable` + bounded `WifiManager.isWifiEnabled` readback | YES |
| Mobile Data on/off| NO (modern Android restriction) | NO | YES: Shizuku `svc data enable\|disable` + `Settings.Global.mobile_data` readback | YES |
| Airplane mode     | NO (modern Android restriction) | NO | YES: Shizuku `cmd connectivity airplane-mode enable\|disable` + `Settings.Global` readback | YES |
| Wi-Fi hotspot     | NO | NO | YES (Android 16+ only): Shizuku `newProcess` + `app_process` `HotspotBridge` registers as `com.android.shell` and calls public `TetheringManager.startTethering`/`stopTethering`; exit code 0 after `onTetheringStarted`/`onTetheringStopped` | VERIFIED on Xiaomi 15T Pro (Android 16), including screen-off and full app path |

Each on/off pair above (and Do Not Disturb, Dark theme, auto-rotate, auto-brightness, Location) also has a `*_TOGGLE` action: it reads the current state, then runs the same on or off path. An unreadable state is never treated as off. Hotspot state comes from one `TetheringEventCallback` delivery (2 s timeout).

- Do Not Disturb and Sound Profile toggling require user-grantable Notification Policy Access
  special access checked via `NotificationManager.isNotificationPolicyAccessGranted` and opened with
  `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`.
- Alarm creation and timer start dispatch Android's `AlarmClock` intents with `FLAG_ACTIVITY_NEW_TASK` and request `EXTRA_SKIP_UI`; the receiving Clock app controls its UI and actual scheduling. Alarm requests optionally include repeat weekdays and a rendered label; Android exposes no independent post-dismissal deletion switch. Its contract recommends removing a non-repeating skip-UI alarm after dismissal, except when reusing an identical existing alarm.
- NFC toggling is a privileged action on Android 10+; `NfcAdapter.enable()/disable()` exist but are
  restricted to system/DPC. Normal apps can only redirect the user to NFC settings. On Xiaomi 15T Pro /
  HyperOS 3, FlowPilot uses Shizuku to run `svc nfc enable|disable` as shell. `cmd nfc` crashed the target
  device NFC service during testing and is not used.
- Battery Saver is gated by `android.permission.WRITE_SECURE_SETTINGS` (development-level, grantable with
  `adb shell pm grant`, or obtained via Shizuku). FlowPilot writes `Settings.Global.low_power` when the
  app itself holds the permission, or uses Shizuku `cmd power set-mode <0|1>` with settings fallback.
- Dark theme toggling uses Shizuku to execute `cmd uimode night yes` (dark theme on) or `cmd uimode night no`
  (dark theme off). The executor reads `Settings.Secure.ui_night_mode` (2 for dark, 1 for light) to verify
  the resulting state so success is never falsely reported.

Root is never required anywhere.

Shizuku actions normally run through a non-daemon `UserService` (`CommandUserService`) that enforces the fixed command allowlist. Some Android 16 ROMs crash that service while Shizuku starts it (`NullPointerException` in `LoadedApk.makeApplicationInner`, Shizuku issue #2541). `ShizukuShell` now detects the failed bind and sends the same allowlisted command through Shizuku's `IShizukuService.newProcess` instead, with the same 10-second timeout, merged stdout/stderr and exit code. The fallback is used only when no UserService binder exists; the app retries the normal path after a binder restart or 60 seconds, and unlisted commands are rejected before either path runs.

Bluetooth trigger configuration stores selected bonded device address plus cached display name. `BLUETOOTH_CONNECT` is required on Android 12+ for bonded-device access and ACL broadcast device metadata. FlowPilot never starts discovery, pairs devices, or persists device-list history. `BluetoothDevice.ACTION_ACL_CONNECTED` / `ACTION_ACL_DISCONNECTED` broadcasts are dynamically registered only while engine runs; tracker does not query or replay current connections at startup and dedupes consecutive state per address.

## Architecture (plain, readable)

```
app/src/main/java/com/flowpilot/app/
  FlowPilotApp.kt                    Application class, notification channel
  MainActivity.kt                    Edge-to-edge Compose host
  ui/
    App.kt                          Compose root: page crossfade, bottom bar, tutorial anchors and overlay host
    AppViewModel.kt                 repository-backed UI state, update checks, and tutorial visibility
    tutorial/
      TutorialAnchors.kt            root-coordinate Rect registry, LocalTutorialAnchors, Modifier.tutorialAnchor
      TutorialOverlay.kt            offscreen scrim with cleared spotlight hole, card placement, steps, BackHandler
    theme/                          Color/Theme (dark-first, neutral M3)
    screens/
      HomeScreen.kt                  list + FAB
      CreateScreen.kt                WHEN -> DO flow, app picker, and IME-safe form scrolling
      DetailScreen.kt                rule detail, manual run test action, delete, and IME-safe form scrolling
      ConditionTree.kt / ConditionList.kt  condition sentences, list edits and the condition editor
      PermissionsScreen.kt           setup wizard and background location guide
      SettingsScreen.kt
      HistoryScreen.kt               execution history, status/rule filters, single-cause failure grouping, action/template diagnostics
    components/                      toggle, cards, picker controls, action reordering, conflict warning dialog, focus-gated bring-into-view modifier
      PickerGroups.kt                subject rows for trigger/condition/action pickers and their search
      TemplateTextField.kt           shared template action field backed by the trigger-aware variable picker
  analysis/
    AutomationConflictAnalyzer.kt    opposing-action analysis aligned with runtime trigger matching
  data/
    backup/
      BackupManager.kt               plain JSON export and v2 AES-256-GCM encrypted backup/restore
      ImportValidator.kt             pre-mutation validation of imported rules, triggers, trees, and bounds
    model/Automation.kt              kotlinx.serialization data model with encrypted secret mapping
    security/SecretCipher.kt         Android Keystore AES-256-GCM authenticated encryption at rest
    AutomationRepository.kt          DataStore persistence (Flow) with automatic crypto migration
  diagnostics/
    DiagnosticText.kt                localized diagnostic label mapping
    ReasonCode.kt                    stable reason codes for run history details
    RuleDiagnostics.kt               per-rule diagnostic helpers
    RunReportFormatter.kt            sanitized Markdown run report formatter
  engine/
    AutomationEngine.kt              foreground/charger/battery/schedule evaluate -> execute loop + dedupe
    LocationFetcher.kt               multi-tier live GPS lock (5s timeout) with cached fallback
    RuleEvaluator.kt                 pure logic (unit-testable)
    ScheduleEvaluator.kt             pure schedule matching
    ForegroundReducer.kt             foreground transition batch reduction
    ForegroundAppTracker.kt          UsageStatsManager polling
    ChargerStateTracker.kt           power connected/disconnected broadcasts
    BatteryLevelTracker.kt           battery level transitions
    ScreenStateTracker.kt            screen on/off broadcasts
    WifiStateTracker.kt              Wi-Fi NetworkCallback state + SSID transition reducer
    BluetoothDeviceTracker.kt        bonded-device ACL broadcasts + per-device transition reducer
    HeadsetDeviceTracker.kt          AudioDeviceCallback output-device tracking (wired, USB, Bluetooth); transition reducer, registered only while headset rules need it
    DeviceFlipState.kt               pure flip orientation models and debounce state reducer
    DeviceFlipTracker.kt             motion sensor listener with dynamic lifecycle and battery-saving unregistering
    ShakeReducer.kt                  pure threshold + hysteresis shake detector
    DeviceShakeTracker.kt            accelerometer listener with live-adjustable shake force
    NfcTagHandoff.kt                 transient platform-reader tag UID queue and UI capture state
    NfcTagUtils.kt                   pure tag UID normalization and validation
    NfcBackgroundConfirmationGate.kt holds untrusted background UID until explicit confirmation
    NfcIntentSession.kt              blocks ReaderMode bypass during NFC-intent handling
    EventExecutionAuthorization.kt   freshness and engine-state authorization for sensitive events
    TriggerTargetMatcher.kt          shared runtime/conflict trigger-target matching
    FlowPilotNotificationListener.kt transient notification listener, dedupe, bind recovery, and engine watchdog
    GeofenceState.kt                 pure geofence models, config validation, registration diff, and prerequisites evaluator
    GeofenceTracker.kt               Google Play Services GeofencingClient hardware geofence synchronizer with process-local registration state
    GeofenceBroadcastReceiver.kt     system broadcast receiver with DataStore persistent event queue and FGS engine reconciliation
    AutomationService.kt             foreground service (specialUse|location, stopWithTask="false", onTaskRemoved resilience)
    BootReceiver.kt                  restart on boot and quickboot
  actions/
    ActionExecutor.kt                interface + dispatch
    NfcExecutor.kt                   Shizuku `svc nfc enable|disable`
    BluetoothExecutor.kt             Shizuku `svc bluetooth enable|disable` + adapter readback
    WifiExecutor.kt                  Shizuku `svc wifi enable|disable` + WifiManager readback
    MobileDataExecutor.kt            Shizuku `svc data enable|disable` + Telephony/Global readback
    AirplaneModeExecutor.kt          Shizuku `cmd connectivity airplane-mode` + Settings.Global readback
    HotspotExecutor.kt               Android 16+ Shizuku `newProcess` -> `HotspotBridge` (public TetheringManager)
    HotspotBridge.java               shell-UID app_process entry point; `TetheringManager` start/stop with completion callback
    TorchExecutor.kt                 CameraManager.setTorchMode native camera flash toggle
    DarkThemeExecutor.kt             Shizuku `cmd uimode night yes|no`
    PowerSaverExecutor.kt            WRITE_SECURE_SETTINGS direct OR Shizuku `cmd power set-mode`
    AutoRotateExecutor.kt            WRITE_SETTINGS direct write to Settings.System.ACCELEROMETER_ROTATION
    DndExecutor.kt                   NotificationManager.setInterruptionFilter (Notification Policy Access)
    SoundProfileExecutor.kt          AudioManager.ringerMode (Notification Policy Access)
    ClipboardExecutor.kt             ClipboardManager.setPrimaryClip for COPY_TO_CLIPBOARD; marks clip EXTRA_IS_SENSITIVE; text never logged or stored
    DismissNotificationExecutor.kt   FlowPilotNotificationListener.cancelNotification(s) for THIS or ALL_FROM_PACKAGE scope; removal is requested, not verified
    ClockExecutor.kt                 AlarmClock.ACTION_SET_ALARM and ACTION_SET_TIMER intent dispatch
    NotificationExecutor.kt           visible user-configured automation alerts
    VibrationExecutor.kt              configurable waveform vibration
    SoundExecutor.kt                  selected system/custom sound playback with bounded duration
    MediaVolumeExecutor.kt            percentage-to-media/notification/alarm-stream volume mapping
    LaunchExecutor.kt                 selected app or validated HTTP(S) URL activity launch
    WebhookExecutor.kt                outbound HTTP/HTTPS webhook request with bounded timeout, secret redaction, and pre-rendered header/body values
    ActionParametersFactory.kt        builds one transient template context per action from the trigger, payload, and live state
    TemplateDiagnostics.kt            content-free per-action template and notification field state diagnostics
    MusicExecutor.kt                  Spotify and YouTube Music search/link intents, strict link validation, and non-content link diagnostics
    TemplateRenderer.kt               quote-aware `${...}` parser, safe filters, strict/permissive rendering
    VariableCatalog.kt                trigger-aware template variables, descriptions, and sample contexts for the picker
    TtsManager.kt                     offline voice discovery, strict rendering, on-demand synthesis, and content-addressed cache management
    TtsExecutor.kt                    on-demand or legacy cached TTS playback
    ShizukuShell.kt                  Shizuku connection, safe permission check, non-daemon UserService, allowlisted `newProcess` fallback when the UserService cannot start, and the fixed-argument `HotspotBridge` process launch
  permission/
    CapabilityManager.kt             per-action and setup checks
  places/
    GoogleWire.kt                    Maps link redirect and wire parsing
    MapPreview.kt                    preview metadata extraction
    MapsInput.kt                     shared/pasted Google Maps link parsing
    PlaceLookup.kt                   keyless Android Geocoder + Photon search
  quicksettings/
    FlowPilotTileService.kt          Quick Settings tile service
  shortcut/
    RuleShortcutActivity.kt          per-rule pinned shortcut confirmation activity
    RuleShortcutManager.kt           ShortcutManagerCompat pin helper and MIUI permission check
  update/
    AppVersion.kt                    semantic version parsing and comparison
    GitHubReleaseClient.kt           bounded GitHub Releases API client
    UpdateDownloader.kt              DownloadManager APK download helper
    UpdateDownloadReceiver.kt        download completion and install prompt receiver
    UpdateNotesFormatter.kt          release notes formatting
    UpdatePolicy.kt                  24-hour check throttle, skip, and reminder policy
    UpdateRelease.kt                 release metadata model
  widget/
    FlowPilotWidgetProvider.kt       AppWidgetProvider (RemoteViews) home screen widget
    FlowPilotWidgetToggleReceiver.kt widget pause/resume toggle broadcast receiver
tests (Robolectric + Truth) for rule/charger/battery/schedule matching, foreground reduction, encrypted persistence, webhook templates, manual execution summaries, action executors, geofence queue persistence, diff calculation, config validation, prerequisites evaluation, and evaluator.
```

## Engine loop

1. AutomationEngine polls foreground events, queued charger/battery broadcasts, confirmed NFC tags, authorized notifications/SMS, geofence transitions, and schedules every 500 ms.
2. Sensitive notification and SMS events are accepted only while the engine is enabled, kept in bounded freshness-limited queues, and reauthorized immediately before evaluation.
3. On foreground package change, report `AppOpened(pkg)` / `AppClosed(pkg)` event.
4. RuleEvaluator matches enabled rules whose event, target, live conditions, and cooldown all match.
5. Before execution, repository-backed leases atomically reserve the current rule revision; rule edits, disablement, deletion, and engine stop revoke queued work.
6. Execute actions through capability-aware executors. If at least one action succeeds, persist `lastTriggeredAt`; always release the execution lease. Suppressed or revoked runs do not create misleading history.

ChargerStateTracker registers while the engine runs and enabled rules need charger events. It queues `ACTION_POWER_CONNECTED` and
`ACTION_POWER_DISCONNECTED`, dedupes consecutive identical states, and does not query current charger state
at startup. This prevents an existing cable connection from replaying an action after service restart.

BatteryLevelTracker seeds current percentage from sticky `ACTION_BATTERY_CHANGED` when enabled rules require it, without
queuing an event. It evaluates only later percentage crossings: above to at-or-below a below-threshold, or
below to at-or-above an above-threshold. A level remaining beyond threshold cannot retrigger an action.

ScreenStateTracker registers `ACTION_SCREEN_ON` and `ACTION_SCREEN_OFF` while the engine runs and enabled rules need screen events,
dedupes consecutive events, and does not read or replay current screen state when it starts.

WifiStateTracker seeds the connected SSID when enabled rules require it, without replaying it. Subsequent Wi-Fi-specific
`NetworkCallback` capability changes emit deduplicated connected/disconnected transitions. It does not use
the default network to derive an SSID because Xiaomi may retain cellular as default while Wi-Fi is connected.
SSID scans are user-initiated only; their results remain transient. Location permission, device Location, and
on Android 13+ Nearby devices access are required for reliable SSID reading/scanning.

FlowPilotNotificationListener receives notification posts only after the user grants Notification Listener
access. It creates an in-memory event with package, title, and text only long enough to match the selected
package and optional keyword, dedupes by post key/time, and never persists or logs notification content.
Access permission and the listener's in-process connection callback are separate states. A rebind request is only a request, not proof of connection; Android or an OEM can leave the service unbound. The permission screen offers user-controlled notification access settings, and missed notifications are not replayed.

Android can leave an allowed listener unbound after an in-place update or an OEM process kill, so rule
reconciliation calls `FlowPilotNotificationListener.ensureBound` whenever notification or media demand exists,
and `onListenerDisconnected` schedules a retry after roughly one second on a companion-level scope (so an
instance's `onDestroy` does not cancel it). `NotificationListenerConnectionTracker` tracks active listener
instances by identity so an older instance's `onDestroy` cannot clear `isConnected` after a replacement
instance connects. `NotificationListenerRebindGate` backs off repeated requests from 30 seconds up to 5 minutes
while disconnected, resets on connect, and allows an immediate retry (with a 2-second cooldown) when permission
status refreshes on resume while disconnected; on Android 11+, opening notification listener settings while
access is granted deep-links to FlowPilot's detail screen first. Two package families are
dropped before queueing: FlowPilot's own release and debug-sibling packages, and HyperOS `com.miui.misound`
volume/headphone UI notifications. The misound check is an exact package match, so other `com.miui.*`
packages are matched normally.

BluetoothDeviceTracker dynamically receives public ACL connection broadcasts only after Android 12+ `BLUETOOTH_CONNECT` is granted. On Android 13+, it uses an exported dynamic receiver because Bluetooth stack broadcasts originate outside the system UID. It matches configured bonded-device MAC addresses without discovery or pairing, stores no device-list history, ignores duplicate consecutive state broadcasts, and does not seed current connections when engine starts. Selected device later unpaired remains visible in saved rule but produces no matching event until changed. Xiaomi 15T Pro / HyperOS 3 smoke testing confirmed selected-device connection triggers execute configured Battery Saver actions.

BluetoothExecutor runs only exact allowlisted `svc bluetooth enable` or `svc bluetooth disable` through Shizuku. It returns failure when adapter, `BLUETOOTH_CONNECT`, Shizuku, command, or state readback is unavailable/mismatched, polling adapter state for up to 5 seconds after command completion. Xiaomi 15T Pro / HyperOS 3 smoke testing confirmed Bluetooth turns on and off successfully.

MainActivity enables `NfcAdapter.ReaderMode` while resumed. Its Android NFC-stack `ReaderCallback` extracts only a physical tag UID and hands its normalized value to in-memory `NfcTagHandoff`, preserving foreground automatic NFC rules. Manifest `TAG_DISCOVERED` and `TECH_DISCOVERED` filters keep Android background tag discovery available, but their intent data is untrusted: `NfcBackgroundConfirmationGate` holds only the UID until the visible Compose confirmation is accepted. Dismissal drops it; no intent-derived UID reaches the engine before confirmation. `NfcIntentSession` blocks ReaderMode registration and callback emission for that NFC-intent activity session, so confirmation, dismissal, or a queued callback cannot bypass the gate after resume. Rule matching uses selected UID only. No NDEF payload or technology data is retained. Create/Edit screens can capture a tag UID while open.

Phone call triggers (`CALL_RINGING`, `CALL_ANSWERED`, `CALL_OUTGOING`, `CALL_ENDED`) evaluate state transitions without phone-number filtering. Android 12+ / HyperOS does not expose outgoing numbers to apps without the default-dialer role; call triggers match every call of that state. Legacy filter-configured rules operate as state-only / any-number rules. Device validation for this removal has not been run on device. Direct call and dial actions (`CALL_NUMBER`, `DIAL_NUMBER`) preserve phone number inputs and normalization/masking safeguards.

DeviceFlipTracker tracks device physical placement and orientation changes using Sensor.TYPE_PROXIMITY and Sensor.TYPE_GRAVITY / Sensor.TYPE_ACCELEROMETER. DeviceFlipReducer verifies both proximity coverage (isNear) and earth-gravity Z-axis pull (Z <= -6.5 m/s^2 with lateral horizontal stability <= 6.0 m/s^2) to classify DEVICE_FLIPPED_DOWN, and reverse orientation with clear proximity to classify DEVICE_FLIPPED_UP. DEVICE_FLIPPED_UP fires on the first settled face-up position after face down, even if the phone settled tilted in between. A 500ms debounce stability window avoids false triggers during casual hand movements. The tracker uses a demand-driven lifecycle: sensors are unmounted when no active flip rules exist, automatically unregistered when screen turns off (unless flipScreenOffDetection is enabled), and sample at low-power SENSOR_DELAY_NORMAL (~5Hz). Unit tests and Xiaomi 15T Pro / HyperOS 3 device smoke testing passed.

GeofenceTracker integrates with Google Play Services GeofencingClient to register, synchronize, and tear down circular hardware geofences. Geofencing is completely event-driven with zero idle CPU wake-locks. GeofenceState provides pure domain logic for config validation (isValidGeofenceConfig: latitude in -90..90, longitude in -180..180, excluding 0.0,0.0; radius in 50..1000m), registration diff calculation (calculateGeofenceDiff), and location prerequisites evaluation (evaluateGeofencePrerequisites: ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION "Allow all the time", and system location enabled). Update synchronization unregisters modified or removed geofences first, waiting for unregister completion before re-registering modified rules to prevent request ID collisions in Google Play Services. When a boundary is crossed, Google Play Services delivers ACTION_GEOFENCE_TRANSITION to GeofenceBroadcastReceiver via explicit PendingIntent, exempting the app from API 31+ background foreground service start restrictions. GeofenceBroadcastReceiver extracts transitions, enqueues them into DataStore (geofence_event_queue, capped at 50 entries to prevent unbounded storage), updates diagnostics, and calls AutomationService.reconcileEnabled. Transitions older than 2 hours are discarded on drain. RuleEvaluator.evaluateGeofence matches rules on automation ID, trigger event (GEOFENCE_ENTER vs GEOFENCE_EXIT), cooldown, and conditions. On engine shutdown, if the engine remains enabled, geofences stay active in the OS to wake the service upon arrival; geofences are fully unregistered from Google Play Services only when the engine is explicitly turned off. Live registration diagnostics (REGISTERED, UNREGISTERED, TRANSITION_ENTER, TRANSITION_EXIT, REGISTRATION_FAILED, RECEIVER_ERROR) are published to DataStore and displayed on Home and Detail screens.

The geofence editor stages Android text shares in memory and applies a selected point in one trigger update. MapsLinks ignores camera coordinates and restricts HTTPS redirect destinations. Shared links are handled separately from typed text. For typed text, try the Android geocoder and optionally bias the search locally. When no matching name is available or the user requests another search, send only the search text to Photon. Keep the provider name and point together. Never synthesize a venue from text input, a unit number or a plus code. Only user-selected results enter the editor.

Wi-Fi radio transitions use a separate demand-driven receiver. Stable switch states seed once without replay, independent of SSID access. Conditional area checks use a recent cached fix on demand. Import and export use Android document contracts. Export prepares content before opening the picker and retains only that document in the ViewModel during rotation. No password is saved in the instance state.

Queue retention and coordinate freshness are independent. The receiver persists the triggering location fix time separately from event receipt time; legacy events without a fix time are untrusted. For each location-template action, after its delay, fixes less than 60 seconds old are reused. Stale, future, missing, or invalid fixes require a fresh lookup; if unavailable, location template values remain empty. A geofence target is never substituted for device coordinates.

AutoRotateExecutor writes `Settings.System.ACCELEROMETER_ROTATION` to `1` (free rotation) or `0`
(portrait lock), then reads back the value. It requires `android.permission.WRITE_SETTINGS` checked via
`Settings.System.canWrite(context)` and returns explicit honest failures for permission blocks or write mismatches.

DeviceShakeTracker listens to Sensor.TYPE_ACCELEROMETER only while an enabled DEVICE_SHAKE rule exists and the screen is on. Each rule stores its own required force (`Automation.shakeThreshold`, 6..60 m/s^2 above gravity, default 20); the tracker listens at the softest enabled value (clamped), emits `ShakeEvent(timestampMs, magnitude)`, and `RuleEvaluator.evaluateShake` executes only rules whose threshold is at or below the measured magnitude. The detector disarms after a trigger and re-arms only when the signal falls below 50% of the listening threshold, so one continuous shake produces a single event; an 800ms debounce additionally separates distinct shakes. Rule edits are picked up by the engine's rule-collection policy loop, which resets the detector when the listening threshold changes. The editor's shake test (`ShakeTest`, `ShakeStrengthEditor`) reads the same tracker's raw samples and runs them through `ShakeReducer` with the edited strength; it runs no actions, ignores samples during its own feedback vibration, and stops on collapse, pause or 30 s without a shake. It does not pause the engine, so a saved, enabled shake rule still fires during a test.

`DoubleTapTracker` feeds accelerometer and gyroscope (200 Hz, 100 ms maximum report latency) into the pure `DoubleTapDetector`, only while an enabled `BACK_DOUBLE_TAP` rule exists and the screen is on. The detector works on sensor timestamps: high-passed acceleration, two positive z spikes 0.12–0.32 s apart and of similar strength, quiet before, between and after, and gyroscope limits for a turning or a resting phone; below 100 Hz it detects nothing. It listens at the softest enabled `tapStrength`, and detections reach the engine through a channel rather than the 500 ms poll, so an action starts roughly 0.3–0.45 s after the second tap. `DoubleTapRecordingsTest` replays local recordings when `FLOWPILOT_TAP_RECORDINGS` is set.

DndExecutor sets `NotificationManager.setInterruptionFilter` to `INTERRUPTION_FILTER_NONE` (total silence) or
`INTERRUPTION_FILTER_ALL` (all interruptions), then verifies `currentInterruptionFilter`. It requires
`android.permission.ACCESS_NOTIFICATION_POLICY` checked via `NotificationManager.isNotificationPolicyAccessGranted`
and fails with clear messages if permission is missing, state mismatches, or system throws.

ClockExecutor dispatches `AlarmClock.ACTION_SET_ALARM` with hour, minute, optional rendered message and repeat days, plus `EXTRA_SKIP_UI = true`; an empty day list requests a one-time alarm.
It sends `ACTION_SET_TIMER` with length (1s–24h), optional message and `EXTRA_SKIP_UI = true`. Both use `FLAG_ACTIVITY_NEW_TASK` and resolve the handler before starting. Success means the request was dispatched, not that the Clock app scheduled it or skipped its UI.

Calendar event creation requires calendar read/write permissions and an explicit writable calendar selection. It inserts the configured start/end and rendered title, description and location into the calendar provider; provider synchronization is separate from local insertion.
Optional daily, weekly, monthly or yearly recurrence creates a series without an end date; preset or custom reminders up to four weeks before are provided through the calendar provider. Each action execution creates a new event or series, so repeated triggers can produce duplicates; actual reminder delivery depends on the calendar app and device settings.
Unencrypted exports omit calendar account and calendar identifiers; imported rules without a selection require the user to select a calendar again. Encrypted backups retain the selection, which must still resolve to one writable calendar on the destination device.
The editor reports invalid or equal explicit endpoints and blocks save and manual execution. A dynamic start with an explicit end must be future at editing time; execution validates it again because time may have passed.

NotificationExecutor posts title/body configured on the rule to `automation_alerts_v2` at high importance.
Android preserves channel importance after creation, so channel IDs are versioned when alert behavior changes.
Android 13+ notification permission is required; OEM notification settings can still suppress banners.

LaunchExecutor uses a selected package's launcher intent or `ACTION_VIEW` for an absolute `http` or `https`
URL. Both intents carry `FLAG_ACTIVITY_NEW_TASK` because the automation engine runs outside an activity.
Launch failure is logged and returned to the engine; target app removal, missing URL resolver, and OEM
background-activity restrictions remain explicit failure cases.

- WebhookExecutor dispatches HTTPS requests through `PinnedHttpsTransport`, pinning the initial connection to a prevalidated public IP while preserving TLS hostname verification. It validates strict `https` URLs with a host, enforces bounded timeouts (1-60s), sends pre-rendered header/body values, and considers strictly HTTP 2xx status codes as success. Templates support global values, trigger payloads, location aliases, and safe filters. Use `urlencode` for values inserted into URL paths or queries. Unknown and malformed tokens are preserved for non-speech fields and rendering is non-recursive. Location coordinates are obtained live via `LocationFetcher` which checks for fresh cache (<60s, <50m accuracy), triggers an active GPS/network fix with 5-second timeout, and falls back to best cached coordinates. Sensitive headers (`Authorization`, `Cookie`, tokens, secrets) and sensitive parameter values are redacted from log entries and execution failure messages to prevent credential leakage.

Manual editor test runs execute the current form's effective actions, including unsaved edits, on `Dispatchers.IO`, bypassing triggers and conditions without altering a saved rule's `enabled` or `lastTriggeredAt`. The manual webhook context uses `MANUAL` as its trigger and reads current battery, charger, Wi-Fi state, and live GPS coordinates via `LocationFetcher`; result summaries redact sensitive error values before reaching UI.

Per-rule home-screen shortcuts are pinned with `ShortcutManagerCompat` from Edit → Advanced. The shortcut intent carries only the rule id and targets the exported `RuleShortcutActivity`, which reloads the rule from DataStore and shows a confirmation dialog. Missing rules finish with a message, disabled rules offer to open FlowPilot, and enabled rules call the same `ManualRuleRunner` used by editor test runs. The runner bypasses trigger, condition, and cooldown evaluation, ignores the engine pause state, keeps `enabled` and `lastTriggeredAt` unchanged, and appends a redacted `MANUAL` history entry. HyperOS silently rejects pin requests when MIUI app-op 10017 (Home screen shortcuts) is ignored; the manager checks that op through the numeric hidden `AppOpsManager` overload and the editor opens the MIUI permission editor with the package extra instead of reporting a launcher failure. Shortcut labels use the current rule name at pin time; renaming a rule does not rewrite an already pinned shortcut label, but the activity always loads the current name.

Per-rule Quick Settings tiles use a fixed pool of 10 `TileService` subclasses (`RuleTile1`..`RuleTile10`), all `android:enabled="false"` in the manifest. `RuleTileSlots` maps slot to rule id in the `rule_tiles` preferences (not part of backups) and enables a component only while its slot is assigned, so unused slots are not offered by the system editor. Assigning when all slots are taken asks which one to replace. Deleting a rule (or a restore/import that drops it) frees its slot; unreadable rule storage frees nothing. Android 13+ uses `StatusBarManager.requestAddTileService`; otherwise, or when the request is not confirmed, the user adds the tile manually. A tap opens the invisible, non-exported `RuleTileRunActivity` (the system unlocks and closes the shade first), which runs the rule through `ManualRuleRunner` without a confirmation; disabled and missing rules only show a toast. Home-screen shortcuts keep their confirmation because `RuleShortcutActivity` is exported. Each slot stores an icon key; `RuleTileIcons` renders the Compose Material vector to a bitmap (Quick Settings tints it, so icons are single-colour).

Geofence prerequisite and registration failures retry with bounded exponential backoff (10 seconds base, 60 seconds maximum); desired configuration or prerequisite changes trigger an immediate retry. This prevents rapid retry, DataStore, and UI loops while keeping recovery responsive.

Execution history persists `ActionResultCode` plus safe arguments for new records, separating locale-neutral outcome data from display text. History renders known success, state, notification, SMS, permission, and cancellation results through current app-language resources. SMS arguments are masked before persistence; technical failures retain only redacted fallback text. Legacy successful records resolve from their action type for localization. Blank automatic rule names use the saved English or Turkish app language; custom names remain untouched. Persisted app language also drives background components (foreground engine notification, notification channels, and startup-failure alerts) across service restarts, task removals, process recreation, and boot. Switching language refreshes ongoing notification text and channel metadata immediately.


### Diagnostics & troubleshooting

- **Execution history, failure grouping, and structured action diagnostics:** Execution history persists the last 100 runs (`MAX_HISTORY_ENTRIES`) and only records rules that reach execution. `ActionResult` and `ActionExecutionRecord` carry an optional `ActionDiagnostic` payload (defaulting to `null` for legacy JSON compatibility) with 29 non-content `ActionDiagnosticReason` enum values (`MALFORMED_LINK`, `INVALID_LINK_COMPONENTS`, `UNSUPPORTED_LINK_HOST`, `INVALID_LINK_PATH`, `MISSING_VIDEO_ID`, `MULTIPLE_VIDEO_IDS`, `INVALID_VIDEO_ID_LENGTH`, `INVALID_VIDEO_ID_CHARACTERS`, `SHIZUKU_NOT_RUNNING`, `SHIZUKU_PERMISSION_REQUIRED`, `BLUETOOTH_PERMISSION_REQUIRED`, `SETTINGS_PERMISSION_REQUIRED`, `DND_PERMISSION_REQUIRED`, `VOLUME_PERMISSION_REQUIRED`, `VOLUME_BELOW_MINIMUM`, `SYSTEM_COMMAND_FAILED`, `STATE_UNAVAILABLE`, `STATE_MISMATCH`, `TARGET_APP_UNAVAILABLE`, `INVALID_INPUT`, `HANDLER_UNAVAILABLE`, `NOTIFICATION_PERMISSION_REQUIRED`, `PHONE_PERMISSION_REQUIRED`, `SMS_PERMISSION_REQUIRED`, `MEDIA_SESSION_UNAVAILABLE`, `NOT_NOTIFICATION_TRIGGER`, `NOTIFICATION_LISTENER_DISCONNECTED`, `NETWORK_TIMEOUT`, `NETWORK_FAILURE`) and bounded numeric metadata (`0..1000`, such as expected 11-character vs. observed video ID lengths from `MusicLinkValidator.diagnoseInvalidLink`). `HistoryScreen` groups repeated non-successful runs by `(ruleId, actionType, reason)` only when the entry has a non-blank `ruleId` and exactly one failed action with a non-null `ActionDiagnostic`; entries with multiple failed actions remain ungrouped so a combined failure is never attributed to a single cause. Raw URLs, notification bodies, phone numbers, credentials, and exception strings are never stored.
- **Additional observed action failures:** Selected executor branches attach safe reason enums for Shizuku availability or authorization, relevant Android permissions, failed system commands, unavailable or mismatched readback, unavailable target apps or handlers, invalid input, unavailable media sessions, and network timeouts or failures. Reasons describe only the branch actually observed; unclassified exceptions and failures remain generic rather than being assigned a speculative cause. Legacy records without diagnostics remain readable. The 2026-11-14 JDK 17 release gate passed; physical-device coverage remains partial.
- **Webhook HTTP status:** History extracts only a three-digit 300–599 status from an exact recognized webhook failure message for failed webhook actions, including the known legacy format. It never renders the stored message itself; unrecognized or modified messages remain generic.
- **Safe per-action template diagnostics:** Because notification keyword matching checks combined `text` and `bigText` while `${notification.text}` resolves only the primary `EXTRA_TEXT`, a rule can match on `bigText` while `${notification.text}` evaluates empty. During both `AutomationEngine` and `ManualRuleRunner` dispatch, `TemplateDiagnostics.forAction` inspects only the template fields consumed by the executed action (`NOTIFICATION_TITLE`, `NOTIFICATION_BODY`, `MUSIC_QUERY`, `MUSIC_LINK`, `URL`, `TTS_TEXT`, `ALARM_MESSAGE`, `TIMER_MESSAGE`, `WEBHOOK_URL`, `WEBHOOK_HEADERS`, `WEBHOOK_BODY`, `PHONE_NUMBER`, `SMS_RECIPIENT`, `SMS_MESSAGE`, `CALENDAR_TITLE`, `CALENDAR_DESCRIPTION`, `CALENDAR_LOCATION`, `CLIPBOARD_TEXT`; the JSON command source is not included) using `TemplateRenderer` in strict mode with a side-effect-free time provider. Each `ActionExecutionRecord` stores `templateDiagnostics: List<ActionTemplateDiagnostic>` (defaulting to empty for legacy records), recording whether `notification.text` and `notification.bigText` were `MISSING`, `EMPTY`, or `PRESENT` alongside `hasParseErrors`, `hasUnknownVariables`, `analysisFailed`, and `renderedEmpty`, without retaining raw templates, event values, or rendered strings.

Normal JSON export/share leaves out phone numbers, SMS sender filters, webhook details, JSON command source, Termux command settings, and calendar accounts; normal imports disable rules. Encrypted full backup uses format version `2` with a portable AES-256-GCM envelope, PBKDF2-HMAC-SHA256 (`600,000` iterations), random 16-byte salt, random 12-byte IV, and an `8`-character minimum password. Legacy format version `1` backups (`100,000` iterations, `6`-character minimum password) remain restorable. It preserves full rule data, including secret fields and enabled state. Format/version/KDF bounds, password, and GCM authentication are verified before import mutation; imported secrets are re-encrypted with the target device's Android Keystore. Execution history, geofence queue/diagnostics, engine state, Android permissions, Shizuku state, and TTS cache are excluded.

Volume actions use the corresponding Android audio stream without showing a system volume overlay; the
minimum check, discrete-step conversion and readback behavior are described under Volume actions above.

SoundExecutor plays the device's current notification, alarm, ringtone, or a persistently permitted
document-picker audio URI. Create and edit screens show source duration when metadata is available,
then preview and execute only the configured first 1-60 seconds. Preview owns one active player: a new
preview stops the old one, Stop preview releases it, and Compose disposal stops it when leaving the screen.

The action editor renders notification, URL, alarm, timer, webhook, phone, and SMS text through
`TemplateTextField`, which opens the same trigger-aware picker as the speech editor and inserts the
chosen token at the cursor. The picker groups come from `VariableCatalog.availableFor`, so only global
variables and the rule's actual trigger payloads are offered; no per-action shortcut list diverges from
the runtime rendering contract.

TtsManager filters TextToSpeech voice inventory for offline-ready voices (`isNetworkConnectionRequired = false`). During rule creation/editing, the user writes a speech template, chooses an offline voice, and sets the rate. An unset voice follows the phone's default TTS voice when it is offline, falling back to the best offline voice for the same language; the picker exposes **System default** to restore it. The editor preview renders a demo sentence in the selected voice's language (with an English fallback for unsupported demo languages), matching Android's accessibility TTS preview behavior. The editor also compares the raw template with the rule's current trigger union: when the speech text still references variables from a trigger that is no longer selected, it lists those tokens next to the preview result through `tts_template_trigger_mismatch` instead of leaving Save disabled without explanation, and the warning disappears once the template is edited or a matching trigger returns. That comparison reads only the current editor state and stores or logs nothing. At execution, `ActionParametersFactory` creates a transient context from the accepted trigger payload and live state; `TemplateRenderer` renders speech strictly, failing on unknown variables, malformed expressions, or empty text while other action fields preserve unknown tokens. Rendered speech is synthesized on demand into a content-addressed WAV under the app-private `files/tts_cache` directory and reused across rules. Writes use a unique temporary file plus atomic replacement; playback touches the file so cleanup cannot evict active audio. Cache entries expire after 7 days or 50 MB (LRU eviction), skip files modified in the last 10 minutes, and are cleaned when rules change and periodically after synthesis. Settings exposes an explicit "Clear TTS cache" action. Legacy rules with blank speech text keep their previously generated cache file and play it directly. The picker filters by voice name, BCP-47 locale, and localized language name; reopening scrolls to the selected voice. A preview action synthesizes and plays the rendered text with the selected voice without changing the selected voice, and disposal stops preview playback.

## Update checks

`GitHubReleaseClient` reads `https://api.github.com/repos/emi-ran/flowpilot/releases/latest` on `Dispatchers.IO` with 10-second connect/read timeouts and a 512 KiB response cap. It parses the tag as an `AppVersion` and returns `null` unless the release is newer than `BuildConfig.VERSION_NAME`. Accepted release and asset URLs must be HTTPS on `github.com` under `/emi-ran/flowpilot/releases/`; no redirects are followed. `UpdatePolicy` permits an automatic check at most once every 24 hours, honors a skipped tag and a 24-hour reminder deadline, and makes manual checks ignore skip/reminder state. Preferences live in DataStore with automatic checks enabled by default; the switch writes `setUpdateAutoCheck` and stops future automatic requests.

`AppViewModel` combines the repository preference flow with one in-flight check guard. It records the check attempt, exposes the available release, dialog visibility, banner-dismissed state, and manual-check status, then clears the release on skip or remind. The Home banner and Settings rows are neutral surfaces; the dialog renders the release notes in a bounded scroll area and offers Download & Install only when a trusted APK asset exists, otherwise the release page. Download & Install starts a DownloadManager request to app-specific external storage with the APK MIME type and a sanitized filename. If unknown-app installation is disabled, the request stops before enqueue and opens the per-app settings page.

`UpdateDownloadReceiver` accepts only `ACTION_DOWNLOAD_COMPLETE`, matches the extra download id against the id saved before enqueueing, requires `STATUS_SUCCESSFUL`, and clears the stored request. If installation permission is still disabled, it posts a permission notification; otherwise it posts a tap-to-install notification and attempts the install intent once. The system installer remains the final confirmation, so no unattended install path exists.

Debug builds create no release client, skip automatic and manual checks, and hide the Updates settings card. A release APK is signed with the maintainer key, so a debug-signed package cannot be updated with it; exposing the release channel in development would only offer an install the system must reject.

## Battery / reliability

- Engine runs in a special-use foreground service with an ongoing notification
  (explains why it is running).
- BootReceiver restarts engine after reboot / app update.
- Foreground detection and schedule matching use a 500 ms polling interval. No partial wake lock is held.
- Battery-optimization exemption and HyperOS Autostart setup are needed for reliable scheduled execution.

## Build / verify

- `.\gradlew.bat assembleDebug --no-daemon` -> APK at app/build/outputs/apk/debug/app-debug.apk. Debug builds use `applicationIdSuffix = ".debug"`, so the package is `com.flowpilot.app.debug`, the launcher label is "FlowPilot Dev", and `versionName` ends with `-dev`; release stays `com.flowpilot.app`.
- `.\gradlew.bat testDebugUnitTest --no-daemon` (Robolectric) and `.\gradlew.bat lintDebug --no-daemon`.
- There is no instrumentation/androidTest package and no connected-device Gradle step: the build gate is the unit suites, lint, and the debug/release assembles, plus the SDK-free `scripts/*.py` contract checks. Device and OEM behavior is verified by hand on the target phone.
- Per `AGENTS.md`, the primary agent runs Gradle verification; after a successful build it installs the debug APK on the connected target and launches `com.flowpilot.app.debug`. Subagents do not compile, test, build, install, or launch.
- No TODO placeholders for core paths; compile is the completion gate.

### Import trust boundary

- ImportValidator checks semantic ranges, references, IDs, and list/string sizes at the repository boundary before DataStore edits. Normal import disables rules; encrypted restore retains enabled flags. Both import strategies assign fresh IDs and revoke execution leases. Dynamic speech rules keep their template and synthesize on first play; legacy rules with blank speech text copy verified device-local audio to a fresh cache name when available. Missing legacy audio is cleared and reported without blocking the import; copied files are removed on failure. Speech templates are validated against the rule's trigger union, and malformed or unknown speech variables reject the file. Document input is limited to 8 MiB, decrypted plaintext to 3 MiB, rules to 1,000, actions/conditions/delays to 100 each, and strings to 64 Ki UTF-16 units. Encrypted salt and IV sizes are 16 and 12 bytes. Imported condition trees are limited to 4 group nesting levels and 32 leaves; empty groups and out-of-range leaf values are rejected before mutation. `Automation.conditionTree` supersedes the legacy flat `Automation.conditions` list during evaluation, while rules without a tree keep the original flat-AND semantics. The editor keeps `conditions` as a flattened leaf list whenever a tree is edited so older readers still see the configured conditions. Trees deeper than 4 levels evaluate to false defensively. Imported trigger lists are limited to five typed definitions and each definition's own payload is re-validated for its trigger type before mutation.

## Supply chain

- Gradle dependency verification is driven by `gradle/verification-metadata.xml`. The maintainer generates it with `./gradlew --write-verification-metadata sha256 help`, extends it over the app compile/test closure (`assembleDebug testDebugUnitTest assembleRelease -PreleaseSigningRequired=false`), reviews the XML, and commits it. Gradle's default strict mode then fails local and CI builds on a missing or mismatched checksum for artifacts, metadata, and plugins. Dependency lockfiles are intentionally not used; the rationale is in `docs/security/supply-chain.md`.
- Repositories are centralised in `settings.gradle.kts` with `FAIL_ON_PROJECT_REPOS`. `google()` is content-filtered to `com.android.*`, `com.google.*`, and `androidx.*` in both `pluginManagement` and dependency resolution; `mavenCentral()` is deliberately unfiltered. The Gradle distribution is pinned by `distributionSha256Sum` in `gradle/wrapper/gradle-wrapper.properties`.
- Every `uses:` in `.github/workflows/` is pinned to a full commit SHA. The release job creates a GitHub build provenance attestation for the signed APK with `actions/attest-build-provenance` (commit `4d101475d8b20a2381f78447822ac1eab6504dd8`, v4.2.2) after packaging, identity, signer-digest, and SHA-256 checks and before upload; the job grants `id-token: write` and `attestations: write`, and the step is not allowed to fail soft.
- Users verify a download with `gh attestation verify FlowPilot-vX.Y.Z.apk --repo emi-ran/flowpilot`, `apksigner verify --print-certs` (expected signer digest `f1e45d3a669954ddfb858d5d3a964a2fa7ba3d00bcb0e65b5ced1ca6d5a79f2b`), and `sha256sum` against the published `.sha256`. Full procedure: `docs/security/supply-chain.md`.

## Recurring interval trigger core (#91)

`TriggerDefinition.Schedule` supports an optional `intervalMinutes` (1–1440), paired nullable `windowStartMinute`/`windowEndMinute` (0–1439), and `scheduledDays` (ISO Monday=1, Sunday=7; empty means every day). The two endpoints are inclusive; equal endpoints are invalid. An overnight window belongs to its starting day. Without a window, cadence starts at local midnight. Cadence starts at the local window start and advances in elapsed time, with each candidate checked in the device time zone. DST gaps produce no nonexistent local times, and a window start inside a gap begins at the first real instant after it (a window entirely inside the gap has no occurrence that day); repeated hours retain elapsed cadence. `nextIntervalOccurrence` returns the first instant strictly after the supplied instant.

Engine startup and restart do not replay previous occurrences. Following a delay the engine claims at most one occurrence per trigger, no more than five minutes old. In-memory instant watermarks suppress repeat execution after clock rollback; changing time zone primes the scheduler again. Like existing schedules this is best effort while the foreground engine runs: Android sleep, process and battery restrictions can delay or prevent execution. It is not a reliable wake-up alarm. No extra alarm, wake lock or permission is used. Editor UI is shipped (v2.4.0); screen-off/background verification remains pending.

## Device-state observations

Enabled rules request only their watched settings. The first valid sample seeds each trigger. A missing reading clears the previous sample. Hotspot on Android 16+ observes tethered Wi-Fi interfaces, independent of client Wi-Fi. New triggers keep independent targets in typed definitions. Maps accepts selected markers and can offer one explicitly labelled Android address match. Physical device testing is pending.

### Mobile network type changes

The engine registers the active-data-subscription callback and one subscription-scoped display-info callback on Android 12+ only while an enabled rule needs them. The first settled reading seeds the reducer. Unknown readings (no service, IWLAN) keep the last known type, so a handoff across a coverage gap still fires. Swapping data SIMs discards pending changes and reseeds. The two-second settlement window suppresses short oscillations. LTE with an NR NSA/advanced override maps to NSA. Raw NR maps to SA. A carrier can display NSA when NR is available even without an active NR bearer. The trigger requires READ_PHONE_STATE and reuses the existing Shizuku hotspot dispatcher.

## Take photo

`photoMirror` affects only FlowPilot's front camera. Android mirrors that preview by itself, so with the switch off the preview view is flipped back and the camera's JPEG is saved untouched. With it on the preview is left alone and the JPEG is decoded, turned upright from its EXIF orientation, flipped and re-encoded at quality 95; the rewritten file has no EXIF metadata. Running out of memory fails the action instead of saving a reduced or unmirrored photo.

`PhotoExecutor` runs one photo at a time. Phone camera method: resolve the system camera package, note the files in `/sdcard/DCIM` changed in the last three minutes, `am start` the still camera, wait for that package to be in front, settle 1.5 s, check again, `input keyevent 27`, then poll up to 10 s for a new file. No key is sent unless the camera is in front, and Home is pressed only if that camera is still in front and was not before. All shell commands are fixed strings in the `CommandUserService` allowlist; the package name is pattern checked. Automatic falls back to `PhotoCaptureActivity` only after that wait, and never when the folder could not be read after the key.

`PhotoCaptureActivity` needs Camera and Display over other apps (a background start is otherwise blocked without an error). It shows a 4:3 preview, waits up to 1.2 s for exposure, rotates the JPEG to how the phone is held, saves through MediaStore to `Pictures/FlowPilot` and always closes.

## Engine idle cost

`RulesCache` memoises the last decoded and last decrypted rules by the stored text, shared by all `AutomationRepository` instances. A read that finds an undecryptable secret is not remembered, so it retries. Every DataStore read still happens, so reads are as fresh as before. Write paths decode strictly and are not cached.

The engine loops run every 500 ms while the screen is on. With the screen off, `engineMayIdle` allows a wait of up to 5 s that `EngineWake.wake()` ends (after a 250 ms settle). It does not allow this with app open/close, time schedule, mobile network type or device state triggers, a pending wait or revert, or a needed but disconnected notification listener: a long wait after deep sleep could outlast a short wake-up. **A new event source must call `EngineWake.wake()` after queueing its event.**

The Shizuku user service implements `destroy()` (transaction 16777114) and its version is the app's install time.
