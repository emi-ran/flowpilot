# FlowPilot Roadmap — Xiaomi 15T Pro / HyperOS 3

## Scope

Current implementation target: **Xiaomi 15T Pro running HyperOS 3**.

System controls below are not claimed as generic Android behavior. Every feature must be implemented, built, installed, and tested on this target device before next feature starts.

## Delivery Rules

For each item:

1. Define trigger/action model and persistence migration needs.
2. Add unit tests for rule matching, dedupe, and failure behavior.
3. Add device capability check and clear unsupported/permission state.
4. Build debug APK and run unit tests.
5. Install with ADB on Xiaomi 15T Pro / HyperOS 3.
6. Run device smoke test for success, repeated trigger, and reversal/failure path.
7. Record device command, permission, latency, and limitation in README or feature docs.

Do not bundle unrelated features. One feature family at a time.

## Planned Triggers

### Phase 1 — Framework-safe signals

1. **Time schedule** (complete)
    - At a chosen time every day
    - Weekdays
    - Selected days of week
    - Polls every 500 ms, executes once per matching minute, and does not replay missed occurrences after engine start
2. **Charger state** (complete)
    - Charger connected
    - Charger disconnected
    - Android power broadcasts while the engine runs and enabled rules need charger events; duplicate states are deduped and existing charger state is not replayed on registration
3. **Battery threshold** (complete)
    - Below selected percentage, such as 20%
    - Above selected percentage, such as 80%
    - Edge-triggered; must not fire repeatedly while remaining past threshold
    - Current level seeds when enabled rules require the tracker, without replay; later battery broadcasts trigger only a threshold crossing
4. **Screen state** (complete; Xiaomi device smoke test passed)
   - Screen on
   - Screen off
   - Dynamic broadcasts while the engine runs and enabled rules need screen events; duplicate events deduped and no registration replay
5. **Headset state** (implemented; `HEADSET_CONNECTED`/`HEADSET_DISCONNECTED` triggers and `HEADSET_CONNECTED` condition; JVM-tested, device validation pending)
   - Wired, USB and Bluetooth audio output connected/disconnected, via `AudioDeviceCallback` registered only while enabled rules need it
   - Bluetooth audio device connected/disconnected is covered by the Bluetooth device state item below

### Phase 2 — Network/device context

6. **Wi-Fi network state** (complete; Xiaomi device smoke test passed)
    - Connected to selected SSID
    - Disconnected from selected SSID
    - Manual SSID entry or user-initiated nearby-network picker; results remain transient and Android scan throttling can return cached results
    - Wi-Fi callback uses transport-specific SSID data, including when cellular remains default data network
7. **Notification received** (complete; Xiaomi device smoke test passed)
   - Selected app package matching
   - Optional case-insensitive title/text keyword filtering
   - NotificationListenerService lifecycle and duplicate post suppression
   - 2.2.1 rebind after in-place update or OEM process kill and HyperOS volume-notification filtering: device validation pending
   - Zero content logging or persistence
8. **Bluetooth device state** (complete; Xiaomi device smoke test passed)
    - Selected Bluetooth device connected/disconnected
    - Selected bonded device MAC address matching; cached name for UI
    - Android public ACL broadcasts only while the engine runs and enabled rules need Bluetooth events; no discovery, pairing, scan history, or startup replay
    - Android 12+ `BLUETOOTH_CONNECT` runtime permission required
9. **NFC tag scanned** (complete; Xiaomi foreground and background-confirmation smoke tests passed)
     - Selected normalized tag UID matching, with no NDEF payload or tag-tech persistence
     - Tag UID capture in Create/Edit while FlowPilot is open
     - Foreground `NfcAdapter.ReaderCallback` handoff evaluates automatically; background discovery opens explicit confirmation before any matching rule runs

10. **Phone call triggers** (implementation complete; Xiaomi device smoke test pending)
    - Incoming call ringing (`CALL_RINGING`), answered (`CALL_ANSWERED`), outgoing call placed (`CALL_OUTGOING`), and call ended (`CALL_ENDED`).
    - State-only trigger matching every call of that state. Phone-number filtering removed because Android 12+ does not provide outgoing numbers to normal apps without default-dialer role; legacy filter-configured rules operate as state-only / any-number rules. Device validation for this removal has not been run on device.
    - Uses `TelephonyCallback` (API 31+) and `PhoneStateListener` (< 31) with edge transition deduplication and no startup replay.
    - Requires `android.permission.READ_PHONE_STATE`. Zero access to call logs or contacts.

11. **Device motion / flip triggers** (complete; Xiaomi device smoke test passed)
    - Phone placed face down on surface (`DEVICE_FLIPPED_DOWN`) and turned face up back to normal (`DEVICE_FLIPPED_UP`).
    - Dual physical verification: Proximity (NEAR) + Gravity/Accelerometer Z-axis ($Z \le -6.5 m/s^2$) + lateral horizontal stability ($\le 6.0 m/s^2$).
    - 500ms stability debounce prevents spurious triggers during hand rotation; startup seeding prevents immediate execution on engine start.
    - Dynamic sensor registration: sensors completely detached when no flip rules are enabled or when screen turns off (unless `flipScreenOffDetection = true`).
    - User-configurable screen-off detection with `SENSOR_DELAY_NORMAL` (~5Hz) and background battery-exemption notice.

12. **Location geofencing triggers** (implementation complete; unit tests passed; Xiaomi device smoke test pending)
    - Geographical area enter (`GEOFENCE_ENTER`) and exit (`GEOFENCE_EXIT`).
    - Hardware-assisted geofencing via Google Play Services `GeofencingClient` with zero idle CPU wake-locks.
    - DataStore queue (`geofence_event_queue`) can retain transitions across process restarts, but keeps only the latest 50 and discards events older than two hours; delivery is not guaranteed.
    - Dynamic diff synchronization (`calculateGeofenceDiff`): active rules added, disabled/deleted rules removed, and modified rules safely removed before re-adding to prevent request ID collisions.
    - Strict config bounds (lat: -90..90, lng: -180..180 excluding 0,0; radius: 50..1000m).
    - Location prerequisites gating: requires `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` ("Allow all the time"), and enabled system location services.
    - Event-driven battery behavior: location-template actions reuse transition coordinates only when their fix is less than 60 seconds old at dispatch; otherwise they request a fresh fix or leave location values empty.
    - Status & diagnostics UI: per-rule state indicators (`REGISTERED`, `UNREGISTERED`, `TRANSITION_ENTER`, `TRANSITION_EXIT`, `REGISTRATION_FAILED`) and receiver error banners.
    - Prerequisite/registration errors retry with bounded backoff (10s base, 60s maximum); a config or prerequisite change retries immediately.

13. **Media session events** (implemented; additional device validation pending)
    - Playing, paused, and track-changed triggers support an optional app filter and require notification access.
    - Existing sessions are seeded without replay when observation starts; a newly observed playing session can emit a playing event.

14. **Shipped v2.4.0 & v2.5.0 trigger expansions** (implemented; device validation partial/pending)
    - Repeating interval schedules (with optional daily/overnight window), ringer mode (normal/vibrate/silent), and Do Not Disturb (on/off) triggers shipped in `v2.4.0`.
    - Device-state triggers and conditions (PR #111, shipped in `v2.5.0`): Wi-Fi on/off, mobile data, airplane mode, Android 16+ hotspot sharing, NFC, Battery Saver, auto-brightness, dark theme, auto-rotate, location, volume, brightness, screen timeout, and lock state, plus keyless place search and Maps link import.

## Planned Actions

### Phase 1 — App-level actions

1. **HTTP webhook** (complete; Xiaomi device smoke test passed)
   - Home Assistant
   - ntfy
   - Discord webhook
   - Custom HTTP endpoint
   - Dynamic template variables and filters for headers and body, including trigger payloads and location aliases.
   - Requirements: method, headers, body, timeout, redacted secrets, explicit success/failure result
2. **Show notification** (complete)
    - Per-rule title and message
    - Android 13+ notification permission check and visible high-importance `automation_alerts_v2` channel
3. **Play sound** (complete; Xiaomi device smoke test passed)
   - Current notification, alarm, ringtone, or selected custom audio URI
   - Metadata duration display, 1-60 second playback limit, preview, and Stop preview
4. **Speak text / TTS** (dynamic rendering complete; notification speech, voice picker, System default, and language-aware preview verified on Xiaomi; SMS speech pending)
   - Offline voice filter (`isNetworkConnectionRequired = false`)
   - System default follows the phone's TTS voice; explicit offline voices preview sample text in their own language
   - Strict `${...}` speech templates from the accepted trigger payload plus live state
   - Trigger-aware searchable variable picker with safe filters
   - On-demand synthesis to a content-addressed app-private cache with atomic writes, 7-day TTL, 50 MB LRU cap, and periodic cleanup
   - Legacy pre-synthesized rules with blank text remain playable
5. **Vibrate** (complete; Xiaomi device smoke test passed)
6. **Launch app** (complete)
    - Selected launchable app, separate from app trigger picker
    - Verified from charger-connected and app-opened rules
7. **Open URL** (complete)
    - Validated `http` / `https` URLs through Android `ACTION_VIEW`
    - Verified on Xiaomi 15T Pro / HyperOS 3
8. **Create alarm or timer** (complete; Xiaomi device smoke test passed)
   - Alarm and timer intents request `AlarmClock.EXTRA_SKIP_UI = true`; the Clock app controls whether its UI appears and whether the request is completed.
9. **Set media volume** (complete; Xiaomi device smoke test passed)
    - Configurable 0-100% music-stream level
    - Uses `AudioManager.setStreamVolume` and verifies resulting level
10. **Phone call actions** (implementation complete; Xiaomi device smoke test pending)
    - Open dialer (`OPEN_DIALER` via `Intent.ACTION_DIAL`).
    - Prepare dialer with number (`DIAL_NUMBER` via `Intent.ACTION_DIAL` with `tel:URI`).
    - Direct phone call (`CALL_NUMBER` via `Intent.ACTION_CALL` with `tel:URI` and `android.permission.CALL_PHONE`).
    - Requires explicit user warning card and dialogs; phone numbers are masked in UI and omitted from logs, action results, and history.

11. **Manual test run** (complete; updated for in-progress action testing in both Create and Edit screens)
    - Available in both Create automation and Edit automation screens (TopAppBar Play icon and "Test" button beside Add action). Tests current on-screen form edits without saving first, with confirmation, trigger/condition bypass, unchanged saved rule state, direct-call warning, and secret redaction.
12. **Per-action delay** (complete; Xiaomi timing, ordering and stop-cancellation smoke tests passed)
    - Optional 0-300 second delay before each action
    - Actions remain sequential; engine stop cancels delay and records cancellation
13. **Per-rule cooldown** (complete; Xiaomi smoke test passed)
    - None, 1m, 5m, 15m, or 60m options
    - Applies after successful automatic runs across every trigger type; manual tests bypass it
14. **Action list reordering** (complete; unit tests passed)
    - Move Up / Move Down controls on action cards in Create and Edit automation screens (`ReorderableActionList`, `ActionCardItem`)
    - Execution sequence strictly honors reordered list, with each action awaiting its configured delay
    - Covered by pure unit tests in `ActionsReorderStateTest`
15. **Background Location & live GPS lock** (implementation complete; unit tests passed; device smoke test pending)
    - Multi-tier `LocationFetcher` (<60s cache -> 5s active GPS/network fix -> fallback to best available cache)
    - Background location permission card and system app settings redirection for "Allow all the time" (`ACCESS_BACKGROUND_LOCATION`)
    - Foreground service type `location` attached to `AutomationService` with `FOREGROUND_SERVICE_LOCATION`
    - Dynamic template variables (`${location.lat}`, `${location.lng}`, `${location.coords}`, `${location.maps_url}`) and test run injection

16. **Media controls and music search/link** (implemented; additional device validation pending)
    - Play, pause, toggle, next and previous can target a media app. Spotify and YouTube Music search and song links use the selected app; playback and background launch are not guaranteed.
    - Missing or disabled music apps block saving and manual runs; existing and imported rules remain intact.

17. **Shipped v2.4.0 & v2.5.0 action expansions** (implemented; device validation partial/pending)
    - Volume streams: Media, notification, and alarm volume (`0–100%`) with minimum-level checks and readback.
    - Screen timeout (`15 s–10 min`) and screenshot (Shizuku; unverified completion).
    - Clipboard (`COPY_TO_CLIPBOARD`, marked sensitive on Android 13+) and dismiss notification (`DISMISS_NOTIFICATION`, `THIS` / `ALL_FROM_PACKAGE`).
    - Calendar event creation (writable calendar, optional recurrence and reminder) and SMS sending/draft actions.
    - JSON commands: `CREATE_RULE` (always disabled), `SET_VARIABLE`, and `SET_RULE_ENABLED` (JSON-only, optional `revertAfterMinutes`), plus optional `@token` authentication.
    - Play sound (PR #107, shipped in `v2.5.0`): optional `soundStopOnUnlock` (`ACTION_USER_PRESENT` stop) and `ALARM` preset on `AudioAttributes.USAGE_ALARM`.

### Phase 2 — HyperOS 3 system controls

Each must expose its required permission or Shizuku state. Do not show success unless target device state changes.

1. **Wi-Fi on/off** (implementation complete; unit tests passed; device smoke test pending)
    - Shizuku `svc wifi enable|disable` with bounded `WifiManager.isWifiEnabled` readback verification
2. **Bluetooth on/off** (complete; Xiaomi device smoke test passed)
    - Shizuku-only `svc bluetooth enable|disable`, strict bridge allowlist, and bounded `BluetoothAdapter.isEnabled` readback
    - Requires Android 12+ `BLUETOOTH_CONNECT`; standard app path intentionally absent
3. **Mobile data on/off** (implementation complete; unit tests passed; device smoke test pending)
    - Shizuku `svc data enable|disable` with `Settings.Global.mobile_data` / `TelephonyManager.isDataEnabled` readback verification
4. **Airplane mode on/off** (implementation complete; unit tests passed; device smoke test pending)
    - Shizuku `cmd connectivity airplane-mode enable|disable` with `Settings.Global.AIRPLANE_MODE_ON` readback verification
5. **Location services on/off** (implemented; device validation not established here)
    - Shizuku `cmd location set-location-enabled true|false` with bounded `LocationManager` readback.
6. **Hotspot on/off** (complete on Android 16; Xiaomi device smoke test passed)
   - Shizuku `newProcess` runs `HotspotBridge` via `app_process` against the app APK; the bridge registers as the tethering owner (`com.android.shell`) and uses the public `TetheringManager.startTethering`/`stopTethering`.
   - Verified on Xiaomi 15T Pro (Android 16) with the screen off and through the full app → Shizuku → bridge path. Android 15 and older report the action as unsupported; `cmd tethering` remains unusable on Android 11+ / HyperOS 3.
7. **Do Not Disturb on/off** (complete; Xiaomi device smoke test passed)
   - `NotificationManager.setInterruptionFilter` (`INTERRUPTION_FILTER_NONE` / `INTERRUPTION_FILTER_ALL`)
   - Requires user-grantable `android.permission.ACCESS_NOTIFICATION_POLICY` special access
8. **Auto-rotate on/off** (complete; Xiaomi device smoke test passed)
    - `Settings.System.ACCELEROMETER_ROTATION` write (1 = on, 0 = off / portrait lock)
    - Requires user-grantable `android.permission.WRITE_SETTINGS` special access (`Settings.System.canWrite(context)`)
9. **Create alarm or timer** (complete; Xiaomi device smoke test passed)
    - `AlarmClock.ACTION_SET_ALARM` and `AlarmClock.ACTION_SET_TIMER` request `AlarmClock.EXTRA_SKIP_UI = true`; the Clock app controls UI and completion.
10. **Dark theme on/off** (complete; Xiaomi device smoke test passed)
    - Shizuku `cmd uimode night yes|no`; executor verifies `Settings.Secure.ui_night_mode` (2 = dark, 1 = light).
11. **Sound profile (Normal/Vibrate/Silent)** (basic Xiaomi smoke test passed; permission-denial path pending)
    - `AudioManager.ringerMode` (`RINGER_MODE_NORMAL` / `RINGER_MODE_VIBRATE` / `RINGER_MODE_SILENT`)
    - Requires user-grantable `android.permission.ACCESS_NOTIFICATION_POLICY` special access (`NotificationManager.isNotificationPolicyAccessGranted`)
12. **Flashlight (Torch) on/off/toggle** (implementation complete; unit tests passed; device smoke test pending)
    - Direct `CameraManager.setTorchMode` with rear camera flash hardware detection; requires zero permissions and no Shizuku.
    - `TORCH_TOGGLE` resolves the current state from `CameraManager.registerTorchCallback`; unobserved state is treated as off.

## Existing Device-specific Controls

- NFC: Xiaomi 15T Pro / HyperOS 3 path is `svc nfc enable|disable` through Shizuku. Do not use `cmd nfc`; it crashed the device NFC service during testing.
- Battery Saver: use direct `WRITE_SECURE_SETTINGS` write first when granted. Shizuku fallback uses `cmd power set-mode <0|1>` with settings fallback.
- NFC and Battery Saver action paths passed Xiaomi device smoke tests.

## Next validation

1. **Phone call automations device smoke test**
   - Place incoming test call to device; verify `CALL_RINGING` trigger fires (e.g. shows notification or vibrates).
   - Answer incoming call; verify `CALL_ANSWERED` trigger fires.
   - Hang up; verify `CALL_ENDED` trigger fires.
   - Test call triggers matching broadly on state regardless of incoming/outgoing number.
   - Test `OPEN_DIALER`, `DIAL_NUMBER`, and `CALL_NUMBER` actions on Xiaomi 15T Pro / HyperOS 3.
   - Verify permission denial path for `READ_PHONE_STATE` and `CALL_PHONE`.
    - Verify execution history records no phone numbers, raw or masked; summaries and home show state-only summaries for call triggers and masked numbers only for dial/call actions (`+905 •••• 567`).
2. **Sound profile permission denial smoke test**
     - Normal, Vibrate, and Silent passed basic Xiaomi smoke testing; Xiaomi maps Vibrate and Silent to the same observed ringer behavior. Do not generalize this result to other devices.
     - Deny access and verify an honest failure result.
3. **Permission denial paths**
     - Stop or deny Shizuku and confirm Dark theme reports failure instead of success.
     - Deny Modify system settings and Do Not Disturb access; confirm Auto-rotate and DND report failure instead of success.
4. **HyperOS 3 system controls**
     - One control at a time; device-state evidence required before marking complete.
5. **Bluetooth negative paths**
     - Deny `BLUETOOTH_CONNECT`; verify bonded-device picker and rules show permission-required state.
     - Restart engine while device remains connected; verify no replay.
     - Unpair selected device; verify no crash and no false match.
     - Stop/deny Shizuku and verify Bluetooth on/off failures remain explicit.
6. **NFC negative paths and action delay**
      - Background confirmation and foreground ReaderMode execution passed Xiaomi physical-device validation.
      - Scan a different tag UID with engine running; verify it does not fire.
      - Send forged `TAG_DISCOVERED` and `TECH_DISCOVERED` intents with configured UIDs; verify no action before confirmation and no action after dismissal.
      - Add a visible action after 5 seconds; verify timing, order, stop cancellation, and history.
7. **Action reordering and delay sequence validation**
     - Add multiple actions with distinct delays (e.g. Action A with 3s delay, Action B with 2s delay).
     - Use Move Up / Move Down controls to swap orders; verify execution timing proceeds strictly sequentially in configured order (A runs at 3s, then B runs at 5s total elapsed).
8. **Background location & GPS lock validation**
     - Configure webhook/notification rule using `${location.lat}`, `${location.lng}`, and `${location.maps_url}`.
     - Test rule execution while device screen is off and app is in background; verify live GPS coordinates resolve without blank output.
     - Test with background location permission denied vs granted ("Allow all the time"). Verify GPS timeout (5s) fallback when satellite fix is unavailable.
9. **Location geofence triggers device smoke test**
   - Configure `GEOFENCE_ENTER` and `GEOFENCE_EXIT` rules with test coordinates and radius (e.g. 150m).
   - Verify permission flow: prompts for `ACCESS_FINE_LOCATION` and `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") before registration.
   - Verify Home screen status shows `Registered` for active geofence rules.
   - Cross geofence boundary: verify `GeofenceBroadcastReceiver` receives transition intent, persists to DataStore queue, reconciles `AutomationService`, and executes matching rule.
   - Verify rule evaluation correctly filters `ENTER` vs `EXIT` triggers.
   - Verify recent transition coordinates populate location templates without a redundant location lookup; after a delay or stale queued fix, verify a fresh lookup or empty values.
   - Disable rule or stop engine: verify geofences are unregistered from Google Play Services and status reflects `Unregistered`.
10. **Encrypted backup and localized-history device smoke test**
    - App language switching passed Xiaomi physical-device validation.
    - Export a basic (plain JSON) backup; verify phone numbers, SMS sender filters, webhook details, JSON command source, and calendar accounts are absent and imported rules are disabled.
    - Export an encrypted full backup (format v2) with an 8-character-or-longer password; verify plaintext secrets are absent from file, wrong password leaves rules unchanged, and correct password restores secrets plus enabled state. Also confirm a legacy v1 backup (`6+` character password) still restores.
    - Share/import one encrypted rule and verify its full configuration is restored.
    - Execute notification, SMS, and location actions in Turkish, then verify History results and newly generated automatic rule names are Turkish. Verify custom rule names are unchanged.
11. **Media and music device validation**
    - Deny notification access and verify media controls and triggers report the limitation; check existing-session seeding and a newly observed playing session.
    - With a selected music app absent or disabled, verify the editor's explanation and save/manual-run restrictions; reinstall or enable it and confirm state refresh on return.
    - Verify template-based song links, including YouTube Music surrounding whitespace, and distinguish opening a player from actual playback.

## Acceptance Gate

No feature is marked complete until:

- Unit tests pass.
- Debug APK builds.
- Xiaomi 15T Pro / HyperOS 3 smoke test passes.
- Duplicate event, delayed event, and unavailable-permission cases are checked.
- Any device-specific limitation is documented.
