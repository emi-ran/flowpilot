# Changelog

All notable FlowPilot changes are documented here.

## [Unreleased]

### Added
- **Import JSON** can fill its text field from a `.json` file picked from device storage; you still review it and confirm, with the same checks and size limit as pasted text.
- **Import JSON** accepts pasted or picked text wrapped in a single Markdown code fence, as AI answers often are. Commands from notifications, SMS and other external sources are unchanged.

### Fixed
- Home screen rule cards no longer squeeze the cooldown badge into a narrow multi-line column at large system font sizes; it moves below the capability label when both do not fit ([#135](https://github.com/emi-ran/flowpilot/issues/135)).

## [2.8.0] - 2026-12-31

### Added
- **Run Termux command** action. Enter commands as you would in Termux, or use Advanced mode to specify an executable and its arguments. Enable the action under Settings → Advanced. Running it from messages requires a separate setting and a matching rule token.
- **Control phone with ntfy** preset uses the ntfy app's notification text, generates a fresh token each time it is applied, and lets you change the source app.

### Changed
- **Run JSON command** has a separate optional Token field, a generator, and a one-tap flashlight example. Android 13 and later hide examples containing a token in clipboard previews. Existing encrypted sources keep their storage format.
- Trigger, condition, action and wait cards in the rule editor share one header: the same icon square, title size and grey remove button. A single action can now be removed too; order numbers appear only with two or more actions.
- Set-to-state device actions (Wi-Fi, Bluetooth, mobile data, airplane mode, hotspot, NFC, location, dark theme, auto-rotate, auto-brightness, screen brightness, battery saver, Do Not Disturb, sound profile, volume, screen timeout and torch) now mark `ALREADY_IN_STATE` when the current state can be read reliably beforehand and already matches the target, while still performing the action and keeping toggle actions unchanged.
- `EXECUTE_JSON_COMMAND` history and run reports now preserve the nested action's safe detail, diagnostic, HTTP failure status (for webhooks), `ALREADY_IN_STATE` outcome, hardcoded parser field name on schema/parameter errors, and `JSON_UNAUTHORIZED` on unauthorized commands without exposing payloads or tokens.
- Skipped event-driven triggers (cooldown, unmet condition type/index, or empty if/else branch on engine runs) are now recorded in a separate bounded, coalesced list and shown in a collapsible section on the History screen (EN/TR).
- Rules with an if/else branch now record which branch ran (`branch=then` / `branch=else`), route empty branches to the skipped-triggers list on engine runs (manual runs still leave a non-failing history trace), and record entry-level `STATE_UNAVAILABLE` in `AutomationEngine` when branch state cannot be evaluated (matching `ManualRuleRunner`).
- `RevertProcessor` now records history entries for both `RULE_ENABLED` and `VARIABLE` reverts (success or failure) without storing variable values.
- Shizuku/system executors returning `SYSTEM_COMMAND_FAILED` now include safe `exitCode=<n>` detail (never command output).

### Fixed
- Fix scheduled automations failing to fire while the screen is off: FlowPilot now arms a system alarm for the next fixed-time or interval occurrence (exact when allowed, otherwise inexact) and catches up a due time delivered up to 60 minutes late, including after a cold service start or when the app was closed before a delayed alarm arrived. The phone is kept awake only until the rule's actions finish (60 seconds at most), and schedules do not appear as alarm clocks. In Doze, Android may space frequent alarms several minutes apart. Alarms are re-armed after a reboot or clock change, a bounded fallback runs if Android blocks the service start, and Permissions shows the Android 12+ "Alarms & reminders" access.
- Media actions whose desired state is already met (pause on paused/stopped media, play on playing media) now succeed with an "Already in that state" note in history and run reports instead of failing as `UNKNOWN`.
- Every action failure path now records a specific reason code instead of falling back to `UNKNOWN`.
- Run reports and history details now include observed state metadata (for media: active session count, app package and playback state; for other stateful actions: expected/observed values or exception class names) without private content.
- Diagnostic text sanitization no longer partially redacts canonical UUIDs (such as run IDs) or turns parentheses like `(active player)` into `?`, while preserving redaction of secrets, URLs, emails, phone numbers, MAC addresses and standalone codes.
- When stored rules cannot be decoded, the home screen now shows an error banner instead of silently looking empty, without overwriting stored data.
- Repeated runtime engine poll failures now report which check failed (and its exception class) instead of "Automation did not start".
- Due pending flows dropped because a rule was changed, disabled, or deleted now record a cancelled history entry (`EXECUTION_REVOKED`) without storing event text.
- Rules with a **Wait** before their actions now keep only the event template values actually referenced by the post-wait actions (`actions` and `elseActions`, plus notification key / SMS sender fallback when needed), encrypted unconditionally with Android Keystore AES-GCM inside the pending flow entry (`SecretCipher.encryptAlways` / `decryptRequired`). Nothing is stored when actions reference no event values. Blobs are purged immediately on run, cancel, restart, rule edit, disable, delete, or import/restore replacement. Encrypt/decrypt/decode failures cancel or skip the flow and record `EVENT_VALUES_CRYPTO_FAILED` with payload-free details instead of running with empty values or storing plaintext.
- Manual runs whose branch state cannot be evaluated now write a failure history entry (`STATE_UNAVAILABLE`) with a localized message.
- Notification listener intake errors are logged by exception class only (no notification content); sensor trackers only log success when `registerListener` succeeds and warn on failure; stale discarded geofence transitions are logged by count only; `LocationFetcher` rethrows `CancellationException` and drops an unreachable cached fallback.
- Status bar icons were invisible in the full-screen pickers with the light theme, and could mismatch when the app theme differs from the system theme.
- An unsaved rule was lost when the phone switched between light and dark theme or was rotated; the editor now stays open with everything in it.
- Hardened JSON command parsing with a nesting-depth guard on `CREATE_RULE` / `parse()` before recursive parsing.
- Added a corruption handler for the `automations` DataStore that first copies the corrupt file to a timestamped sibling backup (rethrowing if the backup fails so the original is never replaced), and guarded `FlowPilotApp.onCreate` startup reads/migrations.
- Cached `PendingRevertStore` JSON parsing per raw string to avoid re-parsing every engine round.
- Shut down `CallStateTracker`'s single-thread executor on `stop()` and recreate it cleanly on restart.
- Guarded `GeofenceBroadcastReceiver` error-recording DataStore writes inside catch/error paths.
- Logged only exception class names (not raw `e.message` / throwable) in `SmsReceiver` and `BootReceiver`.
- Rejected share file names that contain separators or escape the share directory in `BackupManager.prepareShareFile`.
- Requested `FOREGROUND_SERVICE_TYPE_LOCATION` in `AutomationService.startForegroundCompat` only when fine or coarse location permission is also granted.
- Used `rule.effectiveActions.firstOrNull()` in `AutomationEngine.executeCandidate` fallback history recording so empty action lists cannot throw `NoSuchElementException`.

## [2.7.0] - 2026-12-24

### Added
- **Double tap on back** trigger (Motion): tap the back of the phone twice while the screen is on. Adjustable strength with a **Test** button; needs an accelerometer and a gyroscope.
- **Take photo** action with the back or front camera, through the phone's camera app (Shizuku) or FlowPilot's own always visible camera screen (saved to Pictures/FlowPilot). Automatic picks between them. A Mirror switch for FlowPilot's front camera (off by default) mirrors preview and saved photo together. New Camera permission, requested only for this action.
- A **Test** button under the shake strength slider: shake the phone to see the live strength and whether it would trigger, before saving. The slider now names its gentle and hard ends and goes up to 60 m/s² (was 32), limited to what the phone's sensor can measure.
- Add the Mobile network type changed trigger (Android 12+) with independent From/To filters for 2G, 3G, LTE, 5G NSA and SA, active data SIM tracking and settled-transition deduplication.
- Add toggle actions for Wi-Fi, Bluetooth, NFC, mobile data, airplane mode, hotspot, location, dark theme, auto-rotate, auto-brightness, battery saver and Do Not Disturb. The current state is read when the action runs; an unreadable state fails without changing anything.
- Add an **Either** option to two-sided events in the trigger picker (plugged in/unplugged, on/off, connected/disconnected and so on). It adds both triggers to the rule and needs two free trigger slots. A network, Bluetooth device, app or area picked for the first is copied to the second until the second is changed.

### Changed
- The ready-made presets are reworked into 16 everyday ones, named after what they do and ordered by usefulness. Silent at Night, Flip to Silence, Quiet During Work Hours, Play Music with Headphones and Rotate Screen for Videos also undo what they turn on. New: Double Tap Back for Screenshot, Play Music in the Car, Rotate Screen for Videos, Turn Off Forgotten Flashlight and Turn Off Forgotten Hotspot. Bedtime, Night Quiet, Night dimming, Morning Wake Up, Morning Commute and Cinema mode are removed. Saved rules do not change.
- Presets that need your home Wi-Fi, a trusted SMS sender, an app or a Bluetooth device no longer fill in a placeholder: the editor opens that field and Save waits until you choose.
- The presets sheet has one scrolling row of categories and compact cards with full descriptions.
- The trigger, condition and action pickers show variants of one subject (Wi-Fi on/off/toggle, device connected/disconnected, ringer modes, screen timeout durations and so on) as one row that expands into its options; Wi-Fi and Bluetooth each hold their switch and connection events in one row. Search opens straight on a single variant when the query names it, such as `wifi off`. Stored rules are unchanged.
- The Create and Edit screens are simpler: Presets and Import JSON moved to a three-dot menu (Create), the order is name, When, Only if, Do, then one **Advanced** section with cooldown, label, shortcut and tile, every Add button and the collapsible row share one style, Add buttons sit under their cards, Save stays fixed at the bottom and Cancel is gone. Editor switches match the home screen.
- The **Do** section reads top to bottom: an optional Wait card, then If / Then / Otherwise. Sustained hotspot and flashlight times moved into their trigger card. Otherwise accepts every action, with its settings on its card (an action used on both sides has one set of settings).
- Waits can be set in minutes and seconds (new optional `flow.waitSeconds`; existing rules are unchanged). "Restart when triggered again" is now "Start the wait over if it happens again".
- **If / else** and **Wait** are small outlined buttons, the Add buttons are slightly lower, and the **Only if** label matches When and Do.
- Cooldown is a 3x2 segmented control with a **Custom** value of 1 to 1440 minutes; the description line under it is gone and the Advanced summary reads "1 hour" or "30 min".
- Conditions join with a tappable **and** / **or** between cards. A nested group is one card with a readable sentence that opens on its own screen; **Not** and **Add group** are in the card menu.
- Grouped picker options are now one full-width segmented control with equal cells (four options form a 2x2 grid) instead of loose chips.
- The trigger list shows one card per trigger with its name, a short summary and a remove button; tapping it opens its settings in place (one at a time), with "or" between cards. "Trigger 1/2" numbers, the shared-cooldown line and trigger reordering are gone: order never changed whether a rule ran, only the number `${trigger.index}` reports.
- Import JSON on the Create screen also accepts a rule copied from the editor's JSON dialog, not only a `CREATE_RULE` command. It arrives turned off with a new ID; a copy that still contains `[REDACTED]` values is refused. External commands are unchanged. The dialog text is shorter and "Copy AI prompt" is an outlined button.
- While the engine is paused, every rule on the home screen looks dimmed; each switch still shows and changes the rule's own state.
- Leaving the rule editor with unsaved changes (Back gesture or button, top-left arrow) now asks whether to discard them or keep editing.

### Fixed
- Lower idle CPU and battery use: rules are decoded and decrypted only when their stored text changes, the Wi-Fi name is read only for rules that use it, and with the screen off the engine waits for events when no rule needs the clock or polling.
- Shizuku `:command` processes now exit when released, and a reinstalled build never reuses an older one.
- The first-run tour says that some presets ask for a detail first, and replaying it with saved rules points at the visible create button.
- Pressing a trigger or action card in the rule editor highlights the card area up to its edges instead of a smaller inner rectangle.
- The **Device flipped face up** trigger also fires when the phone rested tilted between face down and face up.
- App conditions know that no app is in front while the screen is off, and switching screens inside one app no longer counts as closing it.

## [2.6.0] - 2026-12-22

### Fixed
- Keep the shortcut's progress dialog out of screenshots taken by the rule it runs.
- Report well-formed JSON that is not a `CREATE_RULE` command as such instead of as a syntax error.
- Allow the Shizuku background-optimisation commands that were silently rejected by the command allowlist.
- Prevent already-stored device-state rules with out-of-range targets (or invalid `DeviceState` events) from crashing when normalized, loaded, or evaluated: keep them visible and editable without rewriting stored data, block re-saving until fixed, and skip them during trigger and condition evaluation.
- Reject imported legacy device-state triggers with out-of-range target values (for example `MEDIA_VOLUME` above 100) instead of persisting a rule that crashes when its triggers are normalized.
- Allow the screenshot action's `input keyevent 120` command in the Shizuku shell allowlist; it previously failed with "command not allowed" on every run.

### Added
- Run selected automations from their own Quick Settings tiles (up to 10), each with an icon picked from a built-in set. A tap runs the rule without a confirmation; on a locked device it asks to unlock first.
- Add flow options for waiting, conditional branches, sustained hotspot/flashlight states and pending flow cancellation.


## [2.5.0] - 2026-12-20

### Added
- Search for named locations using Android and OpenStreetMap (Photon) without an API key, with "Prefer nearby places" option. Indicate address-only results and avoid reusing a stale venue name when changing a pin.
- Share locations straight from Google Maps to FlowPilot (`ACTION_SEND`) and paste Maps links into geofence triggers and conditions.
- Watch Wi-Fi hotspot sharing on Android 16+, flashlight (torch), Wi-Fi on/off, device switches, volume, brightness, screen timeout and locking. Configure target levels in triggers and conditions.
- Play sound now supports an optional "Stop when unlocked" (`soundStopOnUnlock`, JSON command `PLAY_SOUND` param `stopOnUnlock`) option that stops playback on `ACTION_USER_PRESENT` and cleans up its receiver when playback ends.
- **Import JSON & Copy AI prompt** in `Create automation`: paste a `CREATE_RULE` JSON directly or copy a guide-linked prompt for AI assistants. Imported rules always start **disabled** so you review permissions first.
- New **`preset_find_phone`** template (SMS keyword → max alarm volume, looping alarm sound until unlocked, flashlight on).

### Changed
- New rules start empty. The condition picker hides matching triggers, and `AND`/`OR` + Nested groups only appear when 2+ conditions are added.
- Play sound's `ALARM` preset now plays on the Android alarm stream (`AudioAttributes.USAGE_ALARM`) so it follows alarm volume.
- Compacted `Create automation` shortcut cards (`Presets` | `Import JSON`), standardized uppercase section headers (`WHEN`/`CONDITIONS`/`DO`), disabled `Save` when empty, replaced repeated `AutoAwesome` sparkle icons with `GridView`/`Bolt`/`Hub`, and redesigned `AboutDialog` to fit cleanly on one screen with side-by-side `GitHub` and `Feedback` buttons.
- Simplified `preset_full_battery` (notification + sound) and localized preset defaults (`Home Wi-Fi` / `Ev Wi-Fi`, `WHEREAREYOU` / `NEREDESIN`, `preset_full_battery` notification text) plus SMS placeholders.
- Updated `skills/flowpilot-json-command/`, README (with Downloads badge and Mermaid workflow diagram), docs, website copy, and EN/TR screenshots.

### Fixed
- Allow decrypting legacy v1 encrypted backups with 6–7 character passwords in `BackupDisclosureDialog`.
- Hardening in `PlaceLookup` (case-insensitive `maps.app.goo.gl`, `BuildConfig.VERSION_NAME` User-Agent, clamped read buffer), `GoogleWire` (`runCatching` on `URLDecoder.decode`), `JsonCommandParser` (`OPEN_URL` scheme & `userInfo`), `BackupManager` (zeroing `keyBytes`), and `AutomationRepository` (`MERGE` total rule cap).
- Clipped press ripples cleanly to rounded corners across `Card`/`Surface`/`PickerOptionCard`/`TriggerCardItem`/`ActionCardItem`/`TriggerListEditor`/`BackupDisclosureDialog`/`CreateScreen`/`DetailScreen`.
- Fixed Turkish locale uppercasing in picker headers (`PİL` / `BİLDİRİM`), added `Ellipsis` to `TopAppBar` titles, kept `home_presets` tutorial anchor on empty state, and fixed `HomeScreen` multi-select header wrapping (`2 selected`).
- Fixed Android backup initialization, document output, import/sharing, and Maps link venue resolution (thanks to `@narauone` in PR #111).

## [2.4.0] - 2026-12-16

A large release: a reworked rule editor, many new triggers, conditions and actions, repeating schedules, variables, JSON rule creation, readable run history and a round of security and reliability fixes. Existing rules and version 1 encrypted backups keep working.

### Upgrade notes
- New encrypted backups use format version 2 and need a password of at least 8 characters. FlowPilot 2.3.0 and older cannot restore them.
- Plain (non-encrypted) exports no longer contain phone numbers; re-enter them after importing such a file.
- Some new conditions, triggers and actions ask for additional access only when a rule uses them.

### Added

#### Triggers
- Repeating schedules: every N minutes or hours, optionally inside a daily or overnight window on selected days. Execution is best effort and missed runs are not replayed at startup.
- Headset connected / disconnected (wired, USB, Bluetooth audio), with "start music" and "pause music" presets.
- Ringer mode (normal, vibrate, silent) and Do Not Disturb (on, off). Changes made by FlowPilot's own actions are ignored to prevent loops.

#### Conditions
- Connected Bluetooth device, headset connected, Do Not Disturb on, ringer mode and Airplane mode.
- Mobile data on, Wi-Fi radio on, Location on, charger type (AC, USB, wireless) and battery temperature.
- App in foreground (needs Usage Access).
- Variable equals.

#### Actions
- Screen timeout (15 s to 10 min), with readback.
- Take screenshot (Shizuku; completion cannot be verified).
- Copy to clipboard, for example an SMS code with `${sms.otp}`; marked sensitive on Android 13+.
- Dismiss notification, for notification-triggered rules.
- Notification volume and alarm volume.

#### Automation by JSON
- `CREATE_RULE`: an agent can send a complete rule. It is always created disabled, so you review it and turn it on. A token is required only if the receiving rule configures one.
- `SET_VARIABLE` and `SET_RULE_ENABLED`, both with optional `revertAfterMinutes`. These two are available through JSON commands only, not in the action picker.
- Optional shared-secret token: start the source template with `@token=YOUR_SECRET` and send the same `"token"` with each command.

#### App
- Rule labels with filter chips on the home list, rule search, and bulk enable / disable (conflicting rules are skipped and counted).
- Run history details view with a "Copy report" action: what was attempted, what was observed, a reason code and a suggested fix, without personal data.
- Tapping a rule's permission warning opens permissions with that rule's missing items listed first.
- Autostart guidance on Xiaomi, Redmi and POCO when the notification listener is disconnected.
- Warning when both the release and debug builds are installed with the engine on.

### Changed
- Reworked rule editor: a one-line rule summary, no duplicated trigger card, presets for action delay, segmented repeat unit and clearer advanced options.
- Reworked pickers: paired on/off actions, one Screen timeout card, conditions grouped like triggers, related actions together, a check mark on the selected Bluetooth device, opening at the current selection and lighter scrolling.
- Backup type is chosen with selectable cards.
- Cards and pickers flag more missing access: usage access, SMS receive and background location.

### Security
- Plain exports redact dial and call numbers, SMS recipients and SMS sender filters, in addition to webhook data and JSON command source.
- Encrypted backups use PBKDF2-HMAC-SHA256 with 600,000 iterations and an 8-character minimum password. Limits are checked before key derivation and before any rule changes.
- Values substituted into JSON commands and JSON webhook bodies are escaped, so notification or SMS text cannot inject keys.
- SMS regular-expression matching is time-bounded and input-capped, so a pathological pattern cannot stall the engine.

### Fixed
- Rules that could be silently lost: unreadable or duplicate stored data is now backed up and writes are refused instead of overwriting; secrets that cannot be decrypted are kept rather than replaced with empty values.
- A delayed action no longer stalls other triggers or lets queued notification and SMS events expire; one failing engine step no longer skips the rest.
- `CREATE_RULE` and `SET_RULE_ENABLED` run by a rule no longer deadlock.
- Incoming SMS are no longer dropped because of skewed carrier timestamps or two messages in the same second.
- Time triggers no longer replay times skipped by a daylight-saving change.
- Notification listener reconnection is more robust, with backoff and a direct link to FlowPilot's access screen.
- Shizuku service connections and helper processes no longer leak.
- Mobile Data toggles report failure when the result cannot be read; sent SMS is reported as unverified.
- Geofences are removed when the engine is disabled.
- Remaining hardcoded English or Turkish texts are localized, errors no longer show raw exception messages, and dialogs gained accessibility labels.

### Verification
- Most new triggers, conditions and actions are covered by unit tests only and have not all been verified on a physical device.

## [2.3.0] - 2026-11-15

### Added
- Keep trigger reorder and remove controls compact on narrow screens while preserving their accessibility labels.

- Add optional display-over-other-apps special access in Permissions. It can permit background app launches on supported devices, but also grants overlay capability and does not guarantee launch or playback.
- Run version 1 JSON commands from template sources for all normal actions; nested `EXECUTE_JSON_COMMAND` is rejected. Existing permissions and capability checks remain in force, but the receiver does not authenticate senders: matching content can trigger SMS or calls with possible charges, network changes, or device locking. Per-run outcomes are available to subsequent webhook or SMS actions. The configured source template is limited to 4,000 characters and the rendered JSON to 16,384 UTF-16 units. See `skills/flowpilot-json-command/references/json-commands.md` and the installable agent skill in `skills/flowpilot-json-command` for the detailed schema and safety guidance. The 2026-11-14 JDK 17 release gate passed; device verification is partial.
- Notification triggers support independent title and message contains/exact filters, combined with the selected app using AND; legacy keyword matching retains its OR semantics.
- JSON command source templates are encrypted using Android Keystore. Normal single-rule and full exports clear the source; it must be entered again after normal import. Encrypted exports preserve it.
- Media session controls: play, pause, toggle, next and previous, with an optional target app; media playing, paused and track-changed triggers with an optional app filter. Notification access is required, and observation runs only when enabled rules need it. Sessions present when the tracker starts are silently seeded without events; a newly observed session already playing after startup produces a playing event. Media title and artist are transient template values and are not written to logs or execution history; user-configured template actions can explicitly use them.
- Search for a song or open a supported Spotify or YouTube Music song link. Automatic playback and background launches depend on the target app and Android.
- Show service-specific song-link formats and validate links as they are entered, before saving or running a rule.
- Use trigger variables in music search queries and song-link actions; resolved links are validated against the selected service before opening.
- Mark unavailable music apps in the editor and explain how to install or enable the selected app; report an actionable failure if the target cannot handle the action.
- Prevent saving or manually running music rules when the selected app is missing or disabled; preserve existing and imported rules.
- Execution history and notification diagnostics: History groups repeated single-action failures by rule, action type, and structured `ActionDiagnosticReason` when a non-successful run has exactly one failed action with a diagnostic, while leaving multi-action failures ungrouped; each action row renders structured music-link failure reasons (including bounded expected/observed video ID lengths) and content-free template diagnostics (`ActionTemplateDiagnostic` reporting `notification.text` / `notification.bigText` missing/empty/present states, syntax errors, unknown variables, analysis failures, and empty rendered output) without persisting URLs, phone numbers, notification text, or raw error strings.
- Extend safe action-history reasons to observed Shizuku, permission, system-command, state, target-app/handler, media-session, invalid-input and network failures. Reasons are recorded only when identified; otherwise the generic failure remains. Legacy records remain readable, and no raw error or sensitive action content is retained in diagnostics.
- Alarm creation requests automatic setup with optional repeat weekdays; the existing label supports trigger variables. The Clock app controls UI and alarm lifecycle.
- Create calendar events directly in an explicitly selected writable calendar, with templated details, optional recurrence and a preset or custom reminder up to four weeks before; calendar access is required, and invalid time ranges block saving and manual runs.

### Changed

- Refine trigger selection and notification filter controls; confirm action and trigger removal before deleting them.
- The calendar reminder picker now reopens an existing custom value in its largest whole unit (minutes, hours, days or weeks), keeps the selected preset or custom choice visibly marked, previews the resulting "before" time while you type, validates against the four-week limit inline, and supports keyboard Done, an initially focused amount field, scrolling on small screens, and a single accessible label for the whole selector.

### Fixed
- Explain invalid trigger and action settings when Save is pressed, select the first invalid trigger, and highlight the relevant configuration.
- Mark activity launch requests as unverified in history and JSON command results instead of claiming the target opened; older JSON history is conservatively unverified because its nested action was not recorded.

- Match alphanumeric SMS sender filters by case-insensitive exact identity instead of treating them as an empty filter.
- Stop saved-rule shortcuts from running stale or disabled rules after confirmation or between actions; editor draft tests remain available.
- Distinguish notification access from a live listener connection in rule and permission status. When Android leaves the listener disconnected, offer system settings and explain that retries do not guarantee reconnection or replay missed notifications.
- Show the HTTP status of recognized webhook failures in execution history without exposing stored error text; unrecognized legacy messages remain generic.
- Trim surrounding whitespace from YouTube Music links before validating and opening them, including links resolved from templates.
- The execution-history filters now read as dropdowns instead of plain buttons: each filter shows the current selection with a chevron, fills with the primary container color while a filter is active, offers a check-marked menu and a clear button that resets both filters. A successful action no longer prints "no diagnostic information".

## [2.2.1] - 2026-11-05

### Fixed

- Notification triggers recover when Android leaves the notification listener allowed but unbound after an in-place update or OEM process kill. The engine asks the system to rebind on rule reconciliation, retries after a disconnect, and throttles requests to once every 30 seconds.
- HyperOS volume/headphone UI notifications from `com.miui.misound` no longer fire unfiltered notification rules, so pressing a volume key cannot speak the rule's literal speech text.
- The spoken-message editor now explains when a template still uses variables from the previous trigger after the trigger changes, instead of leaving Save disabled without feedback.

## [2.2.0] - 2026-11-04

### Added

- Dynamic speech and general action templates: `${variable}` placeholders now render from the actual notification, SMS, call, app, Wi-Fi, Bluetooth, NFC, shake, light, geofence, screen, and power events. The speech editor's trigger-aware searchable picker inserts only variables that apply to the rule's configured triggers and shows filter examples.
- Safe template filters (`trim`, `stripPrefix`, `drop`, `truncate`, `lower`, `upper`, `default`, `urlencode`, `jsonescape`), quote-aware parsing, one-pass rendering, and `$${` escaping.
- Offline TTS now synthesizes on demand instead of requiring a separate Generate step. Speech is strict: unknown variables, malformed expressions, or empty rendered text fail with a generic result, while other action fields keep unknown tokens unchanged.
- Content-addressed TTS cache shared across rules, with atomic writes, a 7-day TTL, a 50 MB cap, LRU eviction, periodic cleanup, and a manual Settings clear action.
- The trigger-aware variable picker is available from every template-capable action field: notification, URL, alarm, timer, webhook, phone, SMS, and speech. SMS now uses the same searchable picker instead of a fixed quick-variable chip row.
- First-launch interactive spotlight tutorial: a six-step guided tour (welcome, ready-made presets, create, engine status, settings, done) dims the screen, highlights the real anchor for each step, and can be skipped at any point. Completion is persisted in DataStore so the tour runs once, and Settings gains a Replay tutorial row to run it again on demand.
- Per-rule home-screen shortcuts: Edit → Advanced can pin or remove a launcher shortcut for one automation. The shortcut carries only the rule id; `RuleShortcutActivity` reloads the current rule and always asks for confirmation. Missing or disabled rules never run, and an enabled run bypasses trigger, conditions, cooldown, and the engine pause state without changing the rule's enabled state or last-trigger time. On HyperOS, a denied Home screen shortcuts app-op is detected before the request and the editor opens the MIUI permission page instead of failing silently.

### Changed

- Rule save no longer requires a pre-generated TTS file. Existing rules with blank speech text and a valid legacy cache file still play as before; dynamic rules ignore stale audio.
- Import/export carries speech templates instead of audio. Missing legacy audio is reported after import, and dynamic rules synthesize on first play.
- Notification matching keeps primary text and expanded text separate for `${notification.text}` and `${notification.bigText}` while still matching both.
- Variable rendering moved into `ActionParametersFactory`; webhook and SMS executors now receive already-rendered values and do not apply templates a second time.

### Security

- Notification, SMS, call, app, Wi-Fi, Bluetooth, NFC, shake, light, geofence, screen, and power values enter only a transient template context; they are not written to rule fields, execution history, logs, or exports.
- Rendered TTS audio remains in the app-private cache (excluded from backups), and rendered text is never logged.

### Fixed

- FlowPilot's own engine/status notifications, including those from a side-by-side debug build, are ignored by the notification listener. A rule with no app filter can no longer trigger on FlowPilot's ongoing notification and repeatedly speak its own status.
- New TTS actions no longer adopt the alphabetically first offline voice when none was chosen. An unset voice now uses the phone's default TTS voice, shows as **System default**, and can be restored from the voice picker. The editor preview also uses a demo sentence in the selected voice's language instead of always using the Turkish sample.

## [2.1.0] - 2026-11-03

### Added

- In-app updates: Settings can check the public GitHub Releases API automatically at most once a day or on demand. A newer stable release opens a notes dialog with Download &amp; Install, Open release page, Remind me later, and Skip this version. Downloads are limited to the `emi-ran/flowpilot` GitHub release APK, handed to Android's DownloadManager, and installed only after the user confirms the system installer. The automatic check can be disabled; the About and README privacy wording now says "offline by default" instead of "100% offline".
- Wi-Fi hotspot on/off actions (`HOTSPOT_ON`, `HOTSPOT_OFF`) for Android 16+: FlowPilot runs a shell-side `HotspotBridge` through Shizuku's `newProcess` as `app_process` against its own APK, registers the call as the tethering owner (`com.android.shell`), and toggles tethering through the public `TetheringManager` API. Requires Shizuku and Wi-Fi hardware; Android 15 and older report the action as unsupported. Verified on Xiaomi 15T Pro (Android 16): the shell bridge toggled tethering off and on with the screen off, and a targeted instrumentation run toggled it through the full app → Shizuku → bridge path. The R8-minified release APK retains `HotspotBridge`.

### Fixed

- Shizuku-backed actions no longer fail permanently when the Shizuku `UserService` cannot start on Android 16 (`LoadedApk.makeApplicationInner` crash, Shizuku issue #2541). `ShizukuShell` falls back to Shizuku's allowlisted `newProcess` shell execution with the same 10-second timeout, and retries the UserService after 60 seconds or a binder restart.

### Changed

- Debug builds install as **FlowPilot Dev** with application ID `com.flowpilot.app.debug`, a `-dev` version name, and a green/mint launcher icon, so a development APK no longer replaces or uninstalls the signed release app. Debug builds also hide and skip release update checks because a release APK cannot replace a debug-signed package. Release builds keep `com.flowpilot.app` and the existing dark/blue icon unchanged.
- Android CI and the tag-release workflow now restore/save the Gradle cache via `gradle/actions/setup-gradle` v4.4.4 instead of the retired v1 cache client, use the Gradle build cache (`org.gradle.caching=true`), and run tests, lint, debug assembly, and release validation in a single Gradle invocation on CI. The Android-change detector now fails open (builds when the base commit is unresolved) and only pull-request runs cancel in progress, so main push runs used by release validation are not cancelled by a newer push.

## [2.0.0] - 2026-11-02

### Added

- Multiple OR triggers per rule (#5): Create/Edit can add, remove and reorder up to five independently configured trigger definitions. Existing single-trigger JSON stays unchanged; normal export/share and encrypted backup/restore preserve multi-trigger lists. Matching records the actual source and one-based source index, shares the rule cooldown across sources, and reconciles listeners from all enabled definitions. Unit coverage added; Xiaomi app + Wi-Fi, restart and disabled-rule smoke tests remain pending.
- Nested AND / OR / NOT condition groups: `Automation.conditionTree` adds recursive groups with per-group combinators, negation, empty-group semantics, and a 4-level depth guard. Rules without a tree keep the existing flat-AND `conditions` behavior, and the editor keeps `conditions` as a flattened leaf list for older readers.
- Five new ready-to-use presets exercise the multi-trigger and nested-logic features: Morning Wake Up, Night Quiet, Morning Commute, Focus / Work Mode, and Night Screen Dimming. Preset cards now show the actual trigger count (`+N`) and an AND/OR marker when a preset ships a condition tree; Battery Saver Emergency only fires while unplugged.
- Flashlight toggle action (`TORCH_TOGGLE`): turns the torch on when it is off and off when it is on, resolved from camera torch state callbacks so changes made by the system flashlight tile are respected. The "Shake for Flashlight" preset now switches the light instead of only turning it on.

### Security

- Update checks accept only HTTPS GitHub URLs under `/emi-ran/flowpilot/releases/`, require a parseable version tag newer than `BuildConfig.VERSION_NAME`, and offer only an APK asset from the exact release download path. A downloaded file is installed only when the completion broadcast id matches the one recorded before enqueue, the download reached `STATUS_SUCCESSFUL`, and the user confirms the system installer; no silent install path exists.
- Reject imported condition trees deeper than 4 group levels, with more than 32 leaves, or containing empty groups before any DataStore mutation; existing flat-only payloads still import unchanged.
- Release APKs now carry a GitHub build provenance attestation created after the signed APK passes package/version identity, `apksigner` certificate-digest, and SHA-256 checks and before the release assets are uploaded. If attestation cannot be created, the release job fails. Verification with `gh attestation verify`, `apksigner verify --print-certs`, and `sha256sum` is documented in `docs/security/supply-chain.md`.
- Gradle dependency verification checksums, generated and reviewed as `gradle/verification-metadata.xml`, now cover plugins, artifact metadata, and the app dependency graph; Gradle's default strict mode fails local and CI builds on a missing or mismatched checksum. `google()` is content-filtered to the Android/Gradle groups, and every workflow `uses:` stays pinned to a full commit SHA. Dependency lockfiles are intentionally not used; see `docs/security/supply-chain.md` for the rationale.
- Keep geofence event retention separate from location freshness: reuse coordinates only for fixes under 60 seconds old at action dispatch, otherwise fetch a fresh location or omit location template values.
- Validate normal and encrypted imports before changing stored rules, rejecting invalid rule IDs, unsafe references, invalid active settings, and oversized documents or fields. Imported rules receive new IDs; failed imports preserve existing rules.

### Changed

- The condition editor now keeps flat rules flat: "Add group" moved behind a single "Nested groups" entry, group headers compact to an "All of / Any of" menu plus NOT, unavailable add actions are hidden, and single-child groups left by older drafts flatten on open instead of rendering as a group inside a group.
- Condition editing now opens in the legacy flat list with a Match AND/OR selector; choosing OR or adding a nested group converts it into a tree editor with per-group AND/OR segmented controls, a NOT toggle, add-condition/add-group actions, remove actions, and a compact summary when a group is collapsed. Add actions disable at the 32-leaf import limit, and the section hint now reads "optional · combine with AND / OR".
- Preserve normal-import disabled states and encrypted-restore enabled states. When device-local TTS audio is unavailable, import the rule and prompt the user to regenerate its audio; available verified audio is copied to the new rule ID.
- Redesigned the preset sheet: cards are neutral with a per-category accent limited to the icon tile and dot, category filters wrap instead of scrolling off-screen, each card keeps one filled "Use" action, and the drag handle and header now clear the status bar and camera cutout.
- Trigger cards reuse the trigger picker's per-trigger accent colours (icon tile, schedule picker icon, ambient-light controls) instead of a blue primary container, and the create-screen presets banner is now a neutral card with an amber sparkle instead of a blue fill.
- Secondary actions (Preview vibration, Play sound, set light target, Test) are outlined buttons instead of tonal fills, because the tonal fill matched the dark card surface and read as disabled.
- Home uses the same neutral treatment: the engine status card and rule cards are neutral surfaces with a green status accent or per-trigger accent instead of a blue fill, rule detail lines use muted text, and "Available" capability pills use a muted success green.
- Shake force is now configured per rule: selecting the "Device shaken" trigger reveals a strength slider (6–32 m/s² above gravity, default 20) so each automation can require a light or a firm shake. A hysteresis re-arm keeps one continuous shake from firing multiple times, so a single shake now toggles the flashlight once.
- Rule editor (create and edit) uses one neutral card language: trigger, condition, action, and advanced-options cards share a bordered low surface, section headers read as letter-spaced labels with a muted hint ("CONDITIONS optional · all must match") and neutral reorder hint, action numbers and delay chips no longer use the blue primary fill, the redundant action subtitle is gone, and the footer separates Cancel/Save with a hairline divider and taller buttons.
- Privileged actions now verify platform state instead of trusting command exit codes: NFC and Battery Saver poll the live adapter/setting after the command and fail honestly on mismatch or an unreadable state, while Lock Screen reports verified completion when the display becomes non-interactive and otherwise reports the command as accepted without claiming completion.

## [1.1.0] - 2026-09-15

### Added

- Safe rule duplication from the Home list: creates a disabled, immediately editable copy with a new identity and reset runtime state. Webhook secrets are decrypted and re-encrypted with fresh Android Keystore ciphertext; TTS cache files are copied independently with failure-safe cleanup.
- Non-blocking conflict warnings before saving or enabling automations: detects opposing state actions with likely/possible confidence, links to the conflicting rule for inspection, preserves the pending operation across inspection, and requires a deliberate override. Trigger overlap follows runtime wildcard semantics without exposing notification keywords or other sensitive arguments.

### Changed

- Foreground engine and startup-failure notifications now follow the persisted English, Turkish, or system-language selection across boot, service restart, process recreation, and task removal. Language changes refresh active notification text, channel metadata, and widget state immediately.
- GitHub Pages now has improved mobile navigation, browser-language selection, accessible brand navigation, modular assets, and release-aligned installation guidance.

### Security

- Background NFC discovery now opens a confirmation gate before it can run matching automations; only foreground Android ReaderMode scans execute automatically.
- Webhooks pin initial TCP connections to prevalidated public IP addresses, preserve TLS hostname verification, reject unsafe rendered headers, and use bounded HTTP/1.1 parsing.
- Sensitive SMS and notification events are accepted only while the engine is enabled, bounded and freshness-limited, and reauthorized immediately before execution.
- Automatic rule runs now use durable execution leases and revision checks, preventing cooldown bypasses and revoking queued work after rule changes.
- Execution-history rule names, trigger snapshots, action arguments, and failure messages are sanitized before persistence and during legacy migration; raw provider errors and embedded sensitive markers are not retained.
- Release workflow now requires a current `main` commit, exact successful CI, matching version tag, detailed prepared notes, verified APK identity/signature, and signing environment before publication.
- Enabled Dependabot vulnerability alerts, security update pull requests, secret scanning, push protection, private vulnerability reporting, and protected `main` rules.

### Verification

- GitHub `Build & Test` passed for the merged feature and security changes.
- Physical-device validation passed for safe rule duplication, conflict warnings, background NFC confirmation, and language switching.
- Android instrumentation remains a manual emulator gate.

## [1.0.2] - 2026-09-13

### Added

- Location & Geofencing automations feature family:
  - Triggers: Enter designated geographical area (`GEOFENCE_ENTER`) and exit designated geographical area (`GEOFENCE_EXIT`).
  - Google Play Services `GeofencingClient` integration: hardware-assisted circular region monitoring with zero CPU wake-locks while idle.
  - Persistent DataStore event queue (`geofence_event_queue`, max 50 events): `GeofenceBroadcastReceiver` enqueues boundary events and invokes `AutomationService` reconciliation, guaranteeing zero event loss across process restarts or memory pressure.
  - Permission and system prerequisites validation (`evaluateGeofencePrerequisites`): enforces `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` ("Allow all the time"), and system location service availability prior to hardware registration.
  - Safe lifecycle diff synchronization (`calculateGeofenceDiff`): dynamically adds new geofences, unregisters disabled/deleted rules, and removes-before-re-adding modified rules to prevent request ID collisions in Google Play Services.
  - Rule evaluation filtering (`RuleEvaluator.evaluateGeofence`): strict `ENTER` vs `EXIT` event matching, per-rule cooldown suppression, and live condition satisfaction (time windows, days of week, battery, Wi-Fi).
  - Smart coordinate reuse (`resolveExecutionCoordinates`): transition coordinates from Google Play Services are injected directly into rule context for location templates (`${location.lat}`, `${location.lng}`, `${location.coords}`, `${location.maps_url}`), avoiding redundant fresh GPS lookups for notification-only or template-driven geofence actions.
  - Background service reconciliation: explicit `PendingIntent` delivery from Google Play Services grants API 31+ background foreground-service start exemptions to evaluate events promptly.
  - Lifecycle persistence: system geofences remain registered during temporary engine restarts while engine is enabled, and are fully unregistered only when engine is disabled by the user.
  - Real-time registration diagnostics and status UI: home screen rule cards display live geofence state (`REGISTERED`, `UNREGISTERED`, `TRANSITION_ENTER`, `TRANSITION_EXIT`, `REGISTRATION_FAILED`) and receiver error banners.
  - Unit test suite: coverage for persistent queueing, config validation, diff calculation, prerequisites evaluation, location dependency coordinate resolution, and rule evaluator matching.
- Password-encrypted full backup and restore: explicit encrypted export/share for full backups and single rules, while normal JSON export/share stays sanitized. Portable envelopes use AES-256-GCM, random salt/IV, and PBKDF2-HMAC-SHA256 (100,000 iterations); passwords require six characters. Encrypted restore preserves full rule data and enabled state, validates format/version/KDF bounds/password/authentication before mutation, then re-encrypts secrets with the target device Android Keystore.
- Localized automation history and generated names: new history records persist locale-neutral outcome codes; History renders known outcomes in selected app language. SMS recipients remain masked, technical/redacted failures remain visible, legacy successful history maps to localized generic outcomes, and automatic rule names use saved English or Turkish app language without changing custom names.

### Changed

- Normal exports continue omitting webhook secrets and normal imports continue disabling imported rules.
- Geofence prerequisite and registration failures now use bounded retry backoff (10 seconds to 60 seconds), avoiding rapid retry/DataStore/UI loops. A prerequisite or desired-config change retries immediately.
- Geofence transition coordinates are reused for template context before requesting a fresh location, so notification-only and template-driven geofence actions avoid an unnecessary GPS wait.

## [1.0.1] - 2026-09-05

### Added

- Ready-to-use Automation Presets (Templates) in CreateScreen: Users can browse categorized pre-configured recipes (Bedtime Routine, Full Battery Protection, Battery Saver Emergency, Flip to Silence, Shake for Torch, Cinema/Low Light Mode, Leaving Home, Welcome Home, and SMS Location Responder with 5-second satellite GPS lock delay before sending SMS). Presets populate the creation form with full trigger, condition, multi-action, delay, and parameter states for quick editing and saving.
- Time Window (`TIME_BETWEEN`) and Days of the Week (`DAYS_OF_WEEK`) conditions: rules can now be restricted to specific time intervals (e.g. 23:00 - 07:00, with full overnight midnight-crossing support) and/or specific days of the week (Weekdays, Weekends, or custom day toggles), evaluated alongside any trigger.
- Sound profile actions for Normal, Vibrate, and Silent with Notification Policy Access checks and ringer-mode readback.
- Dark theme actions through Shizuku with post-command state verification.
- Webhook header/body template variables for live automation context.
- Webhook secret encryption at rest using Android Keystore AES-256-GCM and legacy configuration migration.
- In-progress manual action test run in both Create and Edit automation screens: users can immediately test actions directly on the current form state (including all unsaved edits, parameters, delays, volumes, etc.) without needing to save first, via both the TopAppBar Play action and a dedicated Test button next to Add action.
- Persistent automation run history for engine and manual executions, with per-action outcomes, overall success/partial/failure state, and 100-entry retention.
- Bluetooth bonded-device connected/disconnected triggers with Android 12+ `BLUETOOTH_CONNECT` gating, public ACL broadcast lifecycle, no startup replay, and per-device duplicate suppression.
- Bluetooth on/off actions through exact allowlisted Shizuku `svc bluetooth enable|disable` commands with adapter-state readback verification.
- Phone call automations feature family:
  - Triggers: Incoming call ringing (`CALL_RINGING`), call answered (`CALL_ANSWERED`), outgoing call placed (`CALL_OUTGOING`), and call ended (`CALL_ENDED`) with TelephonyCallback / PhoneStateListener integration and edge-triggered transition deduplication. Triggers match on state only without phone-number filtering due to Android 12+ outgoing number limitations for non-default dialers; legacy filter-configured rules operate as state-only / any-number rules. Device validation for this removal has not been run on device.
  - Actions: Open dialer (`OPEN_DIALER`), Prepare dialer with number (`DIAL_NUMBER`), and Direct automated call (`CALL_NUMBER` with `android.permission.CALL_PHONE`).
  - Privacy and data minimization: phone numbers for dial/call actions are masked in UI and rule summaries; execution history, action results, logcat, and diagnostics contain no phone numbers; no call logs or contacts are accessed.
  - Confirmation dialog warning in Create, Detail, and Manual Test Run dialogs for direct call actions.
- Device motion / flip automations feature family:
  - Triggers: Device flipped face down (`DEVICE_FLIPPED_DOWN`) and device flipped face up (`DEVICE_FLIPPED_UP`).
  - Dual physical sensor validation with Proximity (NEAR) + Gravity/Accelerometer Z-axis ($Z \le -6.5 m/s^2$) + lateral horizontal stability ($\le 6.0 m/s^2$).
  - 500ms stability debounce prevents spurious triggers during hand rotation; startup seeding prevents immediate execution on engine start.
  - Battery-optimized sensor lifecycle: dynamic demand-driven registration (sensors detached when no flip rules exist), automatic sleep when screen turns off, and user-configurable screen-off detection (`flipScreenOffDetection`) with low-frequency `SENSOR_DELAY_NORMAL` (~5Hz).
  - Pure deterministic state reducer (`DeviceFlipReducer`) and unit test suite covering state transitions, debounce, screen-off gating, cooldown suppression, and environmental condition matching.
- System connectivity and flashlight control actions:
  - Wi-Fi on/off (`WIFI_ON`, `WIFI_OFF`) through Shizuku `svc wifi enable|disable` with bounded `WifiManager.isWifiEnabled` readback.
  - Mobile Data on/off (`MOBILE_DATA_ON`, `MOBILE_DATA_OFF`) through Shizuku `svc data enable|disable` with `Settings.Global.mobile_data` / `TelephonyManager.isDataEnabled` readback.
  - Airplane Mode on/off (`AIRPLANE_MODE_ON`, `AIRPLANE_MODE_OFF`) through Shizuku `cmd connectivity airplane-mode enable|disable` with `Settings.Global.AIRPLANE_MODE_ON` readback.
  - Flashlight on/off (`TORCH_OFF`, `TORCH_ON`) using standard `CameraManager.setTorchMode` and hardware flash detection, requiring no special permissions or Shizuku.
  - Unit test suite for all new executors and 100% action dispatcher coverage.
- Action list reordering: users can reorder configured actions directly in Create and Edit automation screens via Move Up / Move Down buttons (`ReorderableActionList`, `ActionCardItem`). Execution sequence strictly follows the configured order with per-action delay preservation; covered by unit tests in `ActionsReorderStateTest`.
- Active GPS and background location support:
  - Live GPS/network coordinate acquisition via multi-tier `LocationFetcher`: checks recent cache (<60s, <50m accuracy), triggers active GPS/network fix with 5-second timeout, and falls back to best available cached location.
  - Background location permission flow (`ACCESS_BACKGROUND_LOCATION`) with dedicated setup card and guidance dialog in Permissions screen redirecting users to system app info for "Allow all the time" selection.
  - `FOREGROUND_SERVICE_LOCATION` declaration and `foregroundServiceType="specialUse|location"` attached to `AutomationService` for Android 14+ background compliance.
  - Dynamic template variables for location: `${location.lat}`, `${location.lng}`, `${location.coords}`, and `${location.maps_url}` in `WebhookTemplateRenderer`.
  - Live location coordinates injected during in-app manual test runs (`runRuleNow`).

### Changed

- Removed phone-number filtering from phone call triggers (`CALL_RINGING`, `CALL_ANSWERED`, `CALL_OUTGOING`, `CALL_ENDED`). Android 12+ does not provide outgoing numbers to non-default dialers, so call triggers now match purely on call state. Existing legacy rules with configured number filters are preserved through DataStore JSON deserialization and operate as state-only / any-number rules.
- Android backup is disabled to prevent webhook credential exposure through backup snapshots.
- Create/Edit form keyboard behavior uses Android `adjustResize`, IME-aware padding, and focus-gated bring-into-view scrolling. Keyboard opens only on text-field focus; focused fields return above the IME while typing.
- Webhook logging and execution failures redact sensitive values.
- Run-history diagnostics redact sensitive values and never persist webhook or action configuration fields.
- Bluetooth ACL receiver uses an Android 13+ exported dynamic receiver required for Bluetooth-stack delivery; Bluetooth radio actions now wait for asynchronous adapter-state changes before reporting success or failure.
