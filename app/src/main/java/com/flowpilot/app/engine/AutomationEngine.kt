package com.flowpilot.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import com.flowpilot.app.actions.ActionDispatcher
import com.flowpilot.app.actions.ActionParametersFactory
import com.flowpilot.app.actions.ActionResultCode
import com.flowpilot.app.actions.TemplateContext
import com.flowpilot.app.actions.TemplateDiagnostics
import com.flowpilot.app.actions.ActionTemplateDiagnostic
import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.PendingEventValues
import com.flowpilot.app.data.model.ActionExecutionRecord
import com.flowpilot.app.data.model.ExecutionHistoryEntry
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.triggerViews
import com.flowpilot.app.data.model.hasTrigger
import com.flowpilot.app.diagnostics.ReasonCode
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.time.LocalDateTime
import java.util.Locale

/**
 * Builds the transient [TemplateContext] for one engine event.
 *
 * Event-specific values live only in this in-memory object; they are never persisted in rule
 * fields, history, or logs. [forRule] adds per-candidate values (rule name, geofence name, app label).
 */
internal object EventTemplateContext {

    fun notification(event: TransientNotificationEvent, liveState: LiveSystemState): TemplateContext =
        base(
            trigger = TriggerEvent.NOTIFICATION_RECEIVED.name,
            timestamp = event.postTime,
            liveState = liveState,
            values = linkedMapOf(
                "notification.title" to event.title,
                "notification.text" to event.text,
                "notification.bigText" to event.bigText,
                "notification.package" to event.packageName,
                "notification.app" to event.appLabel.ifBlank { event.packageName },
            ),
        ).copy(notificationKey = event.key)

    fun sms(event: SmsReceivedEvent, liveState: LiveSystemState): TemplateContext {
        val otp = TemplateRenderer.extractOtp(event.body)
        return base(
            trigger = TriggerEvent.SMS_RECEIVED.name,
            timestamp = event.timestamp,
            liveState = liveState,
            values = buildMap<String, String> {
                put("sms.sender", event.sender)
                put("sms.body", event.body)
                if (otp != null) put("sms.otp", otp)
            },
        ).copy(smsSender = event.sender, smsBody = event.body, smsOtp = otp)
    }

    fun call(
        transition: CallTransition,
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext = base(
        trigger = transition.triggerEvent.name,
        timestamp = timestampMs,
        liveState = liveState,
        values = buildMap<String, String> {
            put("call.state", callState(transition.triggerEvent))
            // Known-empty on Android 12+ where the number may be withheld; strict TTS must not
            // confuse that with an unknown variable.
            put("call.number", transition.phoneNumber?.takeIf { it.isNotBlank() }.orEmpty())
        },
    )

    fun app(
        trigger: TriggerEvent,
        packageName: String,
        label: String?,
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext = base(
        trigger = trigger.name,
        timestamp = timestampMs,
        liveState = liveState,
        values = mapOf(
            "app.package" to packageName,
            "app.name" to (label?.takeIf { it.isNotBlank() } ?: packageName),
        ),
    )

    fun wifi(
        transition: WifiTransition,
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext {
        val trigger = when (transition.event) {
            WifiStateEvent.CONNECTED -> TriggerEvent.WIFI_CONNECTED
            WifiStateEvent.DISCONNECTED -> TriggerEvent.WIFI_DISCONNECTED
        }
        return base(trigger.name, timestampMs, liveState, mapOf("wifi.ssid" to transition.ssid))
            .copy(wifiSsid = transition.ssid)
    }

    fun bluetooth(
        transition: BluetoothDeviceTransition,
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext {
        val trigger = when (transition.event) {
            BluetoothDeviceEvent.CONNECTED -> TriggerEvent.BLUETOOTH_CONNECTED
            BluetoothDeviceEvent.DISCONNECTED -> TriggerEvent.BLUETOOTH_DISCONNECTED
        }
        return base(
            trigger.name,
            timestampMs,
            liveState,
            mapOf(
                "bluetooth.name" to transition.name.orEmpty(),
                "bluetooth.address" to transition.address,
            ),
        )
    }

    fun media(event: MediaSessionEvent, liveState: LiveSystemState): TemplateContext =
        base(
            trigger = event.event.name,
            timestamp = System.currentTimeMillis(),
            liveState = liveState,
            values = mapOf("media.title" to event.title, "media.artist" to event.artist),
        )

    fun nfc(event: NfcTagScannedEvent, liveState: LiveSystemState): TemplateContext =
        base(
            trigger = TriggerEvent.NFC_TAG_SCANNED.name,
            timestamp = event.timestamp,
            liveState = liveState,
            values = mapOf("nfc.tag" to NfcTagUtils.normalizeTagId(event.tagId)),
        )

    fun shake(event: ShakeEvent, liveState: LiveSystemState): TemplateContext =
        base(
            trigger = TriggerEvent.DEVICE_SHAKE.name,
            timestamp = event.timestampMs,
            liveState = liveState,
            values = mapOf("shake.magnitude" to String.format(Locale.US, "%.1f", event.magnitude)),
        )

    fun backTap(timestampMs: Long, liveState: LiveSystemState): TemplateContext =
        base(
            trigger = TriggerEvent.BACK_DOUBLE_TAP.name,
            timestamp = timestampMs,
            liveState = liveState,
        )

    fun light(
        transition: LightTransition,
        trigger: TriggerEvent,
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext =
        base(
            trigger = trigger.name,
            timestamp = timestampMs,
            liveState = liveState,
            values = mapOf("light.lux" to formatLux(transition.currentLux)),
        )

    fun geofence(
        transition: GeofenceTransition,
        geofenceName: String,
        liveState: LiveSystemState,
    ): TemplateContext {
        val trigger = when (transition.event) {
            GeofenceEvent.ENTER -> TriggerEvent.GEOFENCE_ENTER
            GeofenceEvent.EXIT -> TriggerEvent.GEOFENCE_EXIT
        }
        val coordinates = transition.coordinates
        return base(
            trigger = trigger.name,
            timestamp = transition.timestamp,
            liveState = liveState,
            values = mapOf("geofence.name" to geofenceName),
        ).copy(locationLat = coordinates?.first, locationLng = coordinates?.second)
    }

    fun screen(event: ScreenEvent, liveState: LiveSystemState): TemplateContext {
        val trigger = when (event) {
            ScreenEvent.ON -> TriggerEvent.SCREEN_ON
            ScreenEvent.OFF -> TriggerEvent.SCREEN_OFF
            ScreenEvent.UNLOCKED -> TriggerEvent.DEVICE_UNLOCKED
        }
        return base(
            trigger.name,
            System.currentTimeMillis(),
            liveState,
            mapOf("screen.on" to (event != ScreenEvent.OFF).toString()),
        )
    }

    fun charger(event: ChargerEvent, liveState: LiveSystemState): TemplateContext {
        val trigger = when (event) {
            ChargerEvent.CONNECTED -> TriggerEvent.CHARGER_CONNECTED
            ChargerEvent.DISCONNECTED -> TriggerEvent.CHARGER_DISCONNECTED
        }
        return base(trigger.name, System.currentTimeMillis(), liveState)
            .copy(isCharging = event == ChargerEvent.CONNECTED)
    }

    fun headset(event: HeadsetEvent, liveState: LiveSystemState): TemplateContext {
        val trigger = when (event) {
            HeadsetEvent.CONNECTED -> TriggerEvent.HEADSET_CONNECTED
            HeadsetEvent.DISCONNECTED -> TriggerEvent.HEADSET_DISCONNECTED
        }
        return base(trigger.name, System.currentTimeMillis(), liveState)
    }

    /** Events without event-specific values; the trigger itself comes from [forRule]. */
    fun live(
        liveState: LiveSystemState,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext = base("", timestampMs, liveState)

    fun manual(
        liveState: LiveSystemState,
        locationLat: Double? = null,
        locationLng: Double? = null,
        timestampMs: Long = System.currentTimeMillis(),
    ): TemplateContext = base("MANUAL", timestampMs, liveState)
        .copy(locationLat = locationLat, locationLng = locationLng)

    /** Adds candidate-scoped values; a literal `${trigger}` always names the matched trigger. */
    fun forRule(
        base: TemplateContext,
        rule: com.flowpilot.app.data.model.Automation,
    ): TemplateContext {
        val extra = buildMap<String, String> {
            put("rule.name", rule.normalizedName)
            when (rule.triggerEvent) {
                TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> {
                    val packageName = base.values["app.package"].orEmpty()
                    put("app.name", rule.appName.ifBlank { packageName })
                }
                TriggerEvent.GEOFENCE_ENTER, TriggerEvent.GEOFENCE_EXIT ->
                    put("geofence.name", rule.geofenceName)
                else -> Unit
            }
        }
        return base.copy(
            trigger = rule.triggerEvent.name,
            triggerSourceIndex = rule.matchedTriggerIndex + 1,
            values = base.values + extra,
        )
    }

    private fun base(
        trigger: String,
        timestamp: Long,
        liveState: LiveSystemState,
        values: Map<String, String> = emptyMap(),
    ): TemplateContext = TemplateContext(
        trigger = trigger,
        timestamp = timestamp,
        batteryPercent = liveState.batteryPercent,
        isCharging = liveState.isChargerConnected,
        wifiSsid = liveState.connectedWifiSsid,
        values = values,
    )

    private fun callState(trigger: TriggerEvent): String = when (trigger) {
        TriggerEvent.CALL_RINGING -> "RINGING"
        TriggerEvent.CALL_ANSWERED -> "ANSWERED"
        TriggerEvent.CALL_OUTGOING -> "OUTGOING"
        else -> "ENDED"
    }

    private fun formatLux(value: Float): String =
        if (value.isFinite()) String.format(Locale.US, "%.1f", value) else ""
}

/**
 * Reads whether the engine is disabled during teardown. Runs non-cancellably (a cancelled job would
 * otherwise throw before the read and skip geofence teardown) and falls back to "not disabled".
 */
internal suspend fun readEngineDisabledForTeardown(
    timeoutMs: Long = 5_000L,
    readEnabled: suspend () -> Boolean,
): Boolean = withContext(NonCancellable) {
    try {
        val enabled = withTimeoutOrNull(timeoutMs) { readEnabled() }
        enabled == false
    } catch (e: Exception) {
        false
    }
}

internal fun pollStep(name: String, block: suspend () -> Unit): Pair<String, suspend () -> Unit> = name to block

/** Counts consecutive failures per poll so a persistent failure surfaces once through the failure hook. */
internal class PollFailureTracker(private val threshold: Int = 20) {
    private val consecutive = HashMap<String, Int>()

    /** Returns the count of consecutive failures after recording this one. */
    fun recordFailure(name: String): Int {
        val next = (consecutive[name] ?: 0) + 1
        consecutive[name] = next
        return next
    }

    fun recordSuccess(name: String): Boolean {
        val previous = consecutive.remove(name) ?: 0
        return previous >= threshold
    }

    /** True exactly once per failure streak, when the streak reaches the threshold. */
    fun reachedThreshold(count: Int): Boolean = count == threshold
}

/**
 * Runs each poll independently: one failing poll never skips the others. CancellationException is
 * rethrown. Failures are reported through [onFailure] with the poll name and exception class only.
 */
internal suspend fun runIsolatedPolls(
    polls: List<Pair<String, suspend () -> Unit>>,
    failures: PollFailureTracker,
    onFailure: (name: String, errorClass: String, count: Int) -> Unit,
    onRecovered: (name: String) -> Unit = {},
) {
    for ((name, poll) in polls) {
        try {
            poll()
            if (failures.recordSuccess(name)) onRecovered(name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(name, e.javaClass.simpleName, failures.recordFailure(name))
        }
    }
}

/**
 * The automation engine: polls the foreground app transitions, reduces batch to final state,
 * evaluates enabled rules, dedupes, and executes matching actions.
 */
class AutomationEngine(
    context: Context,
    private val tracker: ForegroundAppTracker = ForegroundAppTracker(context.applicationContext),
    private val chargerTracker: ChargerStateTracker = ChargerStateTracker(context.applicationContext),
    private val batteryTracker: BatteryLevelTracker = BatteryLevelTracker(context.applicationContext),
    private val screenTracker: ScreenStateTracker = ScreenStateTracker(context.applicationContext),
    private val wifiTracker: WifiStateTracker = WifiStateTracker(context.applicationContext),
    private val bluetoothTracker: BluetoothDeviceTracker = BluetoothDeviceTracker(context.applicationContext),
    private val headsetTracker: HeadsetDeviceTracker = HeadsetDeviceTracker(context.applicationContext),
    private val callTracker: CallStateTracker = CallStateTracker(context.applicationContext),
    private val flipTracker: DeviceFlipTracker = DeviceFlipTracker(context.applicationContext),
    private val shakeTracker: DeviceShakeTracker = DeviceShakeTracker(context.applicationContext),
    private val lightTracker: LightSensorTracker = LightSensorTracker(context.applicationContext),
    private val geofenceTracker: GeofenceTracker = GeofenceTracker(context.applicationContext),
    private val ringerTracker: RingerModeTracker = RingerModeTracker(context.applicationContext),
    private val dndTracker: DndStateTracker = DndStateTracker(context.applicationContext),
    private val onRunningChanged: (Boolean) -> Unit = {},
    private val onFailure: () -> Unit = {},
    private val onPollFailure: ((name: String, errorClass: String) -> Unit)? = null,
    private val onPollRecovered: ((name: String) -> Unit)? = null,
) {

    private val appContext = context.applicationContext
    private val deviceReader = DeviceSettingsReader(appContext)
    private val deviceTransitions = DeviceTransitions()
    private val radioTracker = WifiRadioTracker(appContext)
    private val backTaps = Channel<DoubleTap>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val tapTracker = DoubleTapTracker(appContext) { if (it.strongEnough) backTaps.trySend(it) }
    // The screen state decides how long the loops wait, so it is watched even without screen rules.
    private val screenWake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = EngineWake.wake()
    }
    private var screenWakeRegistered = false
    @Volatile private var wifiSsidNeeded = true
    private val mobileNetworkTracker = MobileNetworkTracker(appContext)
    private val repository = AutomationRepository(appContext)
    private val dispatcher = ActionDispatcher.get(appContext)
    private val mediaEvents = Channel<MediaSessionEvent>(capacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val mediaTracker = MediaSessionTracker(appContext) {
        mediaEvents.trySend(it)
        EngineWake.wake()
    }
    private var mediaEventSequence = 0L
    private val conditionStateReader = ConditionStateReader(appContext)
    @Volatile private var conditionDemand = ConditionStateDemand()
    private val reverts = com.flowpilot.app.actions.PendingRevertStore(appContext)
    private val revertProcessor = RevertProcessor(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var job: Job? = null
    // Rule execution runs here, off the poll loop, so long action delays never stall event draining.
    @Volatile private var executionScope: CoroutineScope? = null
    private val ruleExecutionLocks = ConcurrentHashMap<String, Mutex>()
    private val pollFailures = PollFailureTracker()

    val running: Boolean get() = job?.isActive == true

    @Volatile
    private var state: ForegroundState = ForegroundState()
    private val scheduleWindow = ScheduleWindow()
    private val intervalScheduleWindow = IntervalScheduleWindow()
    private val scheduleWakeSignal = Channel<Unit>(capacity = Channel.CONFLATED)
    private val triggerDeduplicator = TriggerExecutionDeduplicator()

    internal fun notifyScheduleAlarm() {
        EngineWake.wake()
        scheduleWakeSignal.trySend(Unit)
    }

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        val previous = job
        job = scope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            // Across service instances, old actions/history and cleanup finish before new trackers start.
            engineLifetime.withLock {
                try {
                    if (repository.isEngineEnabled.first()) runLoop()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFailure()
                    Log.e(TAG, "Engine failed (${e.javaClass.simpleName})")
                } finally {
                    val engineDisabled = readEngineDisabledForTeardown { repository.isEngineEnabled.first() }
                    stopTrackers(teardownGeofences = engineDisabled)
                    if (engineDisabled) ScheduleAlarmScheduler.cancel(appContext)
                    onRunningChanged(false)
                }
            }
        }
        job?.start()
    }

    private suspend fun runLoop() = coroutineScope {
        ScheduleAlarmScheduler.handOffOverdue(appContext, java.time.Instant.now())
        if (!ScheduleAlarmHandoff.hasPending()) {
            scheduleWindow.advance(LocalDateTime.now())
            intervalScheduleWindow.reset(java.time.Instant.now(), java.time.ZoneId.systemDefault())
        }
        tracker.reset()
        state = ForegroundState()
        repository.automations.first().let { rules ->
            wifiSsidNeeded = needsWifiSsid(rules)
            reconcileListeners(rules)
        }
        watchScreen()
        onRunningChanged(true)
        Log.i(TAG, "Starting FlowPilot Automation Engine")
        // Policy stays responsive while action execution suspends (including long action delays).
        launch {
            var previous: List<com.flowpilot.app.data.model.Automation>? = null
            repository.automations.collectLatest { rules ->
                // The main loop may be idling on the old rules.
                if (rules != previous) EngineWake.wake()
                previous = rules
                wifiSsidNeeded = needsWifiSsid(rules)
                // Keep an AlarmManager alarm armed for the next TIME_SCHEDULE occurrence so schedules
                // fire while the screen is off and the CPU sleeps.
                ScheduleAlarmScheduler.handOffOverdue(appContext, java.time.Instant.now())
                ScheduleAlarmScheduler.reschedule(appContext, rules)
                while (isActive) {
                    val seen = EngineWake.mark()
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                    val liveState = LiveSystemState(isScreenOn = pm?.isInteractive)
                    reconcileListeners(rules)
                    updateFlipListeningPolicy(rules, liveState)
                    updateShakeListeningPolicy(rules, liveState)
                    updateTapListeningPolicy(rules, liveState)
                    updateLightListeningPolicy(rules, liveState)
                    geofenceTracker.updateListeningPolicy(rules)
                    // Geofence request IDs identify both parent rule and definition.
                    awaitNextRound(seen, liveState.isScreenOn) { rules }
                }
            }
        }
        executionScope = this
        // Taps are handled as they arrive instead of waiting for the next poll.
        while (backTaps.tryReceive().isSuccess) Unit
        launch {
            for (tap in backTaps) {
                runIsolatedPolls(
                    polls = listOf(pollStep("backTap") { handleBackTap(tap) }),
                    failures = pollFailures,
                    onFailure = ::handlePollFailure,
                    onRecovered = { name -> onPollRecovered?.invoke(name) },
                )
            }
        }
        try {
            while (isActive) {
                val seen = EngineWake.mark()
                val liveState = try {
                    getLiveSystemState()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Live state read failed (${e.javaClass.simpleName})")
                    null
                }
                if (liveState != null) {
                    runIsolatedPolls(
                        polls = listOf(
                            pollStep("foreground") { poll(liveState) },
                            pollStep("charger") { pollChargerEvents(liveState) },
                            pollStep("ringer") { pollRingerEvents(liveState) },
                            pollStep("dnd") { pollDndEvents(liveState) },
                            pollStep("battery") { pollBatteryTransitions(liveState) },
                            pollStep("screen") { pollScreenEvents(liveState) },
                            pollStep("shake") { pollShakeEvents(liveState) },
                            pollStep("light") { pollLightTransitions(liveState) },
                            pollStep("deviceSettings") { pollSettings(liveState) },
                            pollStep("wifiRadio") { pollRadio(liveState) },
                            pollStep("mobileNetwork") { pollMobileNetworkTransitions(liveState) },
                            pollStep("wifi") { pollWifiTransitions(liveState) },
                            pollStep("bluetooth") { pollBluetoothTransitions(liveState) },
                            pollStep("headset") { pollHeadsetEvents(liveState) },
                            pollStep("call") { pollCallTransitions(liveState) },
                            pollStep("media") { pollMediaEvents(liveState) },
                            pollStep("flip") { pollDeviceFlipEvents(liveState) },
                            pollStep("nfc") { pollNfcTagEvents(liveState) },
                            pollStep("notification") { pollNotificationEvents(liveState) },
                            pollStep("sms") { pollSmsEvents(liveState) },
                            pollStep("geofence") { pollGeofenceEvents(liveState) },
                            pollStep("schedule") { pollSchedules(liveState) },
                            pollStep("pendingFlows") { pollPendingFlows() },
                            pollStep("revert") { revertProcessor.runDue() },
                        ),
                        failures = pollFailures,
                        onFailure = ::handlePollFailure,
                        onRecovered = { name -> onPollRecovered?.invoke(name) },
                    )
                }
                awaitNextMainRound(seen, liveState?.isScreenOn) { repository.automations.first() }
            }
        } finally {
            executionScope = null
        }
    }

    private suspend fun isIdleRound(
        screenOn: Boolean?,
        rules: suspend () -> List<com.flowpilot.app.data.model.Automation>,
    ): Boolean = screenOn == false && try {
        engineMayIdle(
            screenOn = screenOn,
            rules = rules(),
            hasPendingDeadline = repository.hasPendingFlows() || reverts.all().isNotEmpty(),
            listenerConnected = FlowPilotNotificationListener.isConnected,
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun awaitNextRound(
        seen: Long,
        screenOn: Boolean?,
        rules: suspend () -> List<com.flowpilot.app.data.model.Automation>,
    ) {
        // Anything unreadable keeps today's polling.
        val idle = isIdleRound(screenOn, rules)
        EngineWake.awaitNextRound(seen, idle, POLL_INTERVAL_MS)
    }

    private suspend fun awaitNextMainRound(
        seen: Long,
        screenOn: Boolean?,
        rules: suspend () -> List<com.flowpilot.app.data.model.Automation>,
    ) {
        val idle = isIdleRound(screenOn, rules)
        if (idle) {
            EngineWake.awaitNextRound(seen, idle = true, POLL_INTERVAL_MS)
        } else {
            withTimeoutOrNull(POLL_INTERVAL_MS) {
                scheduleWakeSignal.receive()
            }
        }
    }

    private fun watchScreen() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(screenWake, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            appContext.registerReceiver(screenWake, filter)
        }
        screenWakeRegistered = true
    }

    private fun handlePollFailure(name: String, errorClass: String, count: Int) {
        // Log the first failure of a streak and the escalation only; polls run every 500 ms.
        if (count == 1 || pollFailures.reachedThreshold(count)) {
            Log.w(TAG, "Engine poll '$name' failed ($errorClass), consecutive=$count")
        }
        if (pollFailures.reachedThreshold(count)) {
            if (onPollFailure != null) onPollFailure(name, errorClass) else onFailure()
        }
    }

    @Synchronized
    fun stop() {
        Log.i(TAG, "Stopping FlowPilot Automation Engine")
        job?.cancel()
    }

    private fun stopTrackers(teardownGeofences: Boolean = false) {
        if (screenWakeRegistered) {
            runCatching { appContext.unregisterReceiver(screenWake) }
            screenWakeRegistered = false
        }
        deviceReader.watch(emptySet())
        deviceTransitions.reset()
        listOf<() -> Unit>(
            chargerTracker::stop, batteryTracker::stop, screenTracker::stop,
            radioTracker::stop, mobileNetworkTracker::stop, wifiTracker::stop, bluetoothTracker::stop, headsetTracker::stop, callTracker::stop,
            flipTracker::stop, shakeTracker::stop, tapTracker::stop, lightTracker::stop,
            mediaTracker::stop, ringerTracker::stop, dndTracker::stop,
        ).forEach { stop ->
            try { stop() } catch (e: Exception) {
                Log.w(TAG, "Tracker cleanup failed (${e.javaClass.simpleName})")
            }
        }
        clearMediaEvents()
        try {
            geofenceTracker.stop(removeSystemGeofences = teardownGeofences)
        } catch (e: Exception) {
            Log.w(TAG, "Geofence tracker cleanup failed (${e.javaClass.simpleName})")
        }
    }


    private fun reconcileListeners(rules: List<com.flowpilot.app.data.model.Automation>) {
        val demand = TriggerListenerDemand.from(rules)
        if (demand.needsBattery) batteryTracker.start() else batteryTracker.stop()
        if (demand.needsCharger) chargerTracker.start() else chargerTracker.stop()
        if (demand.needsRinger) ringerTracker.start() else ringerTracker.stop()
        if (demand.needsDnd) dndTracker.start() else dndTracker.stop()
        if (demand.needsScreen) screenTracker.start() else screenTracker.stop()
        if (demand.needs(TriggerEvent.WIFI_ENABLED, TriggerEvent.WIFI_DISABLED)) radioTracker.start() else radioTracker.stop()
        if (demand.needsWifi) wifiTracker.start() else wifiTracker.stop()
        if (demand.needs(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED)) mobileNetworkTracker.start() else mobileNetworkTracker.stop()
        conditionDemand = ConditionStateDemand.from(rules)
        deviceReader.watch(conditionDemand.settings)
        if (demand.needs(TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED) || demand.needsBluetoothCondition) bluetoothTracker.start() else bluetoothTracker.stop()
        if (demand.needsHeadset) headsetTracker.start() else headsetTracker.stop()
        if (conditionDemand.calls || demand.needs(TriggerEvent.CALL_RINGING, TriggerEvent.CALL_ANSWERED, TriggerEvent.CALL_OUTGOING, TriggerEvent.CALL_ENDED)) callTracker.start() else callTracker.stop()
        if (demand.needsMedia || conditionDemand.media) {
            if (!mediaTracker.start()) clearMediaEvents()
        } else {
            mediaTracker.stop()
            clearMediaEvents()
        }
        tracker.updatePackages(demand.appPackages)
        if (demand.needs(TriggerEvent.NOTIFICATION_RECEIVED) || demand.needsMedia || conditionDemand.media) {
            FlowPilotNotificationListener.ensureBound(appContext)
        }
    }
    private fun getLiveSystemState(): LiveSystemState {
        val batteryPercent = batteryTracker.currentLevel
        val isChargerConnected = batteryTracker.isChargerConnected

        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val isScreenOn = pm?.isInteractive

        val connectedWifi = if (wifiSsidNeeded) wifiTracker.getCurrentConnectedSsid() else null

        val base = LiveSystemState(
            settings = if (conditionDemand.settings.isEmpty()) emptyMap() else deviceReader.read(conditionDemand.settings),
            batteryPercent = batteryPercent,
            isChargerConnected = isChargerConnected,
            isScreenOn = isScreenOn,
            connectedWifiSsid = connectedWifi,
            phoneState = if (conditionDemand.calls) callTracker.currentState() else null,
            playback = if (conditionDemand.media) mediaTracker.playbackCondition() else null,
            lux = if (conditionDemand.light) lightTracker.reading() else null,
            orientation = if (conditionDemand.flip) flipTracker.orientation() else null,
        )
        // Lazy: only fields used by an enabled rule's conditions are read.
        val demand = conditionDemand
        return if (demand == ConditionStateDemand()) base else conditionStateReader.read(
            demand, base, bluetoothTracker.connectedAddresses,
        )
    }

    suspend fun poll(liveState: LiveSystemState = getLiveSystemState()) {
        val rules = repository.automations.first()
        if (rules.none { it.enabled && it.hasTrigger(TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED) }) {
            tracker.reset()
            state = ForegroundState()
            return
        }
        val transitions = withContext(Dispatchers.IO) { tracker.queryNewTransitions() }
        if (transitions.isEmpty()) return

        Log.i(TAG, "Foreground transitions: ${transitions.joinToString { "${it.packageName}:${if (it.isForeground) "open" else "close"}" }}")

        val domainTransitions = transitions.map {
            ForegroundReducer.Transition(
                packageName = it.packageName,
                isForeground = it.isForeground,
                timestamp = it.timestamp,
            )
        }

        val stepOutput = synchronized(this) {
            val output = ForegroundReducer.reduceBatch(state, domainTransitions)
            state = output.state
            output
        }

        stepOutput.closedPackage?.let { pkg ->
            val result = RuleEvaluator.evaluate(rules, AppEvent.CLOSED, pkg, heldOpenLock = false, liveState = liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == TriggerEvent.APP_CLOSED && it.appPackage == pkg },
                matchedIds = result.toExecute.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (result.toExecute.isNotEmpty()) {
                Log.i(TAG, "Executing CLOSED rules for $pkg (${result.toExecute.size} rule(s))")
                val timestamp = domainTransitions.lastOrNull { it.packageName == pkg }?.timestamp
                executeAll(
                    result.toExecute,
                    liveState = liveState,
                    eventContext = EventTemplateContext.app(
                        trigger = TriggerEvent.APP_CLOSED,
                        packageName = pkg,
                        label = null,
                        liveState = liveState,
                        timestampMs = timestamp ?: System.currentTimeMillis(),
                    ),
                    eventId = timestamp?.toString(),
                )
            }
        }

        stepOutput.openedPackage?.let { pkg ->
            val result = RuleEvaluator.evaluate(rules, AppEvent.OPENED, pkg, heldOpenLock = false, liveState = liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == TriggerEvent.APP_OPENED && it.appPackage == pkg },
                matchedIds = result.toExecute.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (result.toExecute.isNotEmpty()) {
                Log.i(TAG, "Executing OPENED rules for $pkg (${result.toExecute.size} rule(s))")
                val timestamp = domainTransitions.lastOrNull { it.packageName == pkg }?.timestamp
                executeAll(
                    result.toExecute,
                    liveState = liveState,
                    eventContext = EventTemplateContext.app(
                        trigger = TriggerEvent.APP_OPENED,
                        packageName = pkg,
                        label = null,
                        liveState = liveState,
                        timestampMs = timestamp ?: System.currentTimeMillis(),
                    ),
                    eventId = timestamp?.toString(),
                )
            }
        }
    }

    /**
     * Bounded one-shot schedule evaluation used only when [ScheduleAlarmReceiver] cannot start
     * [AutomationService] from the background (e.g., OEM or Android 12+ FGS restriction).
     */
    internal suspend fun executeScheduledAlarmFallback(
        authorization: EventExecutionAuthorization.Token,
    ) {
        val rules = repository.automations.first()
        wifiSsidNeeded = needsWifiSsid(rules)
        reconcileListeners(rules)
        try {
            val liveState = getLiveSystemState()
            pollSchedules(liveState, eventAuthorization = authorization)
        } finally {
            stopTrackers(teardownGeofences = false)
        }
    }

    private suspend fun pollSchedules(
        liveState: LiveSystemState,
        eventAuthorization: EventExecutionAuthorization.Token? = null,
    ) {
        val rules = repository.automations.first()
        val nowInstant = java.time.Instant.now()
        if (ScheduleAlarmScheduler.handOffOverdue(appContext, nowInstant)) {
            // This poll got here before the alarm; it covers the target, so arm the next one.
            ScheduleAlarmScheduler.reschedule(appContext, rules, now = nowInstant)
        }
        val alarms = ScheduleAlarmHandoff.drainAll()
        try {
            runDueSchedules(rules, nowInstant, alarms.scheduledAtMs, liveState, eventAuthorization)
        } finally {
            alarms.release()
        }
    }

    /** Runs matching rules with the CPU held awake only until their actions finish. */
    private suspend fun executeScheduled(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState,
        eventAuthorization: EventExecutionAuthorization.Token?,
        eventId: String,
    ) {
        val wakeLock = ScheduleWakeLock.acquire(appContext)
        var running: Job? = null
        try {
            running = executeAll(
                rules,
                liveState = liveState,
                eventContext = EventTemplateContext.live(liveState),
                eventAuthorization = eventAuthorization,
                eventId = eventId,
            )
        } finally {
            val job = running
            if (job == null) wakeLock?.release() else job.invokeOnCompletion { wakeLock?.release() }
        }
    }

    private suspend fun runDueSchedules(
        rules: List<com.flowpilot.app.data.model.Automation>,
        nowInstant: java.time.Instant,
        pendingAlarms: List<Long>,
        liveState: LiveSystemState,
        eventAuthorization: EventExecutionAuthorization.Token?,
    ) {
        val zone = java.time.ZoneId.systemDefault()
        val nowLocal = LocalDateTime.ofInstant(nowInstant, zone)
        val intervalRules = rules.triggerViews().filter {
            it.enabled && it.triggerEvent == TriggerEvent.TIME_SCHEDULE && it.intervalMinutes != null
        }
        val intervalConfigs = intervalRules.map {
            com.flowpilot.app.data.model.TriggerDefinition.Schedule(
                it.scheduledMinute, it.scheduledDays, it.intervalMinutes, it.windowStartMinute, it.windowEndMinute,
            )
        }
        val occurrences = if (pendingAlarms.isNotEmpty()) {
            val earliestScheduled = java.time.Instant.ofEpochMilli(pendingAlarms.min())
            intervalScheduleWindow.claimAlarm(earliestScheduled, nowInstant, zone, intervalConfigs)
        } else {
            intervalScheduleWindow.advance(nowInstant, zone, intervalConfigs)
        }
        for ((index, occurrence) in occurrences) {
            val rule = intervalRules[index]
            if (!rule.isCoolingDown(nowInstant.toEpochMilli()) && RuleEvaluator.matchesRuleConditions(rule, liveState, nowInstant.toEpochMilli())) {
                executeScheduled(listOf(rule), liveState, eventAuthorization, occurrence.toString())
            }
        }
        if (!TriggerListenerDemand.from(rules).needs(TriggerEvent.TIME_SCHEDULE)) {
            scheduleWindow.advance(nowLocal, zone)
            return
        }
        val minutes = if (pendingAlarms.isNotEmpty()) {
            val earliestScheduled = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(pendingAlarms.min()), zone)
            scheduleWindow.claimAlarm(earliestScheduled, nowLocal, zone)
        } else {
            scheduleWindow.advance(nowLocal, zone)
        }
        for (minute in minutes) {
            currentCoroutineContext().ensureActive()
            val matches = ScheduleEvaluator.matchingRules(repository.automations.first(), minute, liveState)
            if (matches.isNotEmpty()) {
                executeScheduled(matches, liveState, eventAuthorization, minute.toString())
            }
        }
    }

    private suspend fun pollChargerEvents(liveState: LiveSystemState) {
        val events = chargerTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateCharger(rules, event, liveState)
            val effectiveState = liveState.copy(isChargerConnected = (event == ChargerEvent.CONNECTED))
            val trigger = if (event == ChargerEvent.CONNECTED) TriggerEvent.CHARGER_CONNECTED else TriggerEvent.CHARGER_DISCONNECTED
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == trigger },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = effectiveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing $event charger rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = effectiveState,
                    eventContext = EventTemplateContext.charger(event, effectiveState),
                )
            }
        }
    }

    private suspend fun pollRingerEvents(liveState: LiveSystemState) {
        val events = ringerTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (state in events) {
            val matches = RuleEvaluator.evaluateRinger(rules, state, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == state.triggerEvent },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing ringer $state rules (${matches.size} rule(s))")
                executeAll(matches, liveState = liveState, eventContext = EventTemplateContext.live(liveState))
            }
        }
    }

    private suspend fun pollDndEvents(liveState: LiveSystemState) {
        val events = dndTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (state in events) {
            val matches = RuleEvaluator.evaluateDnd(rules, state, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == state.triggerEvent },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing DND $state rules (${matches.size} rule(s))")
                executeAll(matches, liveState = liveState, eventContext = EventTemplateContext.live(liveState))
            }
        }
    }

    private suspend fun pollBatteryTransitions(liveState: LiveSystemState) {
        val transitions = batteryTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        for (transition in transitions) {
            val matches = RuleEvaluator.evaluateBattery(rules, transition, liveState)
            val effectiveState = liveState.copy(batteryPercent = transition.current)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    rule.enabled && when (rule.triggerEvent) {
                        TriggerEvent.BATTERY_BELOW -> transition.previous > rule.batteryLevel && transition.current <= rule.batteryLevel
                        TriggerEvent.BATTERY_ABOVE -> transition.previous < rule.batteryLevel && transition.current >= rule.batteryLevel
                        else -> false
                    }
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = effectiveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing battery threshold rules for ${transition.previous}% -> ${transition.current}% (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = effectiveState,
                    eventContext = EventTemplateContext.live(effectiveState),
                )
            }
        }
    }

    private suspend fun pollHeadsetEvents(liveState: LiveSystemState) {
        val events = headsetTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateHeadset(rules, event, liveState)
            val trigger = if (event == HeadsetEvent.CONNECTED) TriggerEvent.HEADSET_CONNECTED else TriggerEvent.HEADSET_DISCONNECTED
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == trigger },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing $event headset rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.headset(event, liveState),
                )
            }
        }
    }

    private suspend fun pollScreenEvents(liveState: LiveSystemState) {
        val events = screenTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateScreen(rules, event, liveState)
            val effectiveState = liveState.copy(isScreenOn = (event != ScreenEvent.OFF))
            val trigger = when (event) {
                ScreenEvent.ON -> TriggerEvent.SCREEN_ON
                ScreenEvent.OFF -> TriggerEvent.SCREEN_OFF
                ScreenEvent.UNLOCKED -> TriggerEvent.DEVICE_UNLOCKED
            }
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == trigger },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = effectiveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing $event screen rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = effectiveState,
                    eventContext = EventTemplateContext.screen(event, effectiveState),
                )
            }
        }
    }

    private suspend fun pollSettings(liveState: LiveSystemState) {
        if (!conditionDemand.hasSettingTriggers) {
            deviceTransitions.reset()
            return
        }
        val matches = deviceTransitions.update(repository.automations.first().triggerViews(), liveState)
        if (matches.isNotEmpty()) {
            executeAll(matches, liveState = liveState, eventContext = EventTemplateContext.live(liveState))
        }
    }

    private suspend fun pollRadio(liveState: LiveSystemState) {
        val changes = radioTracker.drain()
        if (changes.isEmpty()) return
        val rules = repository.automations.first()
        for (enabled in changes) {
            val state = liveState.copy(isWifiEnabled = enabled,
                connectedWifiSsid = if (enabled) liveState.connectedWifiSsid else null)
            val matches = RuleEvaluator.evaluateWifiRadio(rules, enabled, state)
            val trigger = if (enabled) TriggerEvent.WIFI_ENABLED else TriggerEvent.WIFI_DISABLED
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == trigger },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = state,
            )
            if (matches.isNotEmpty()) executeAll(matches, liveState = state, eventContext = EventTemplateContext.live(state))
        }
    }

    private suspend fun pollMobileNetworkTransitions(liveState: LiveSystemState) {
        val transition = mobileNetworkTracker.drainTransition() ?: return
        val rules = repository.automations.first()
        val matches = RuleEvaluator.evaluateMobileNetwork(rules, transition, liveState)
        recordSkippedForEvent(
            rules = rules.triggerViews().filter { rule ->
                rule.enabled && rule.triggerEvent == TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED &&
                    transition.from != transition.to &&
                    rule.mobileNetworkFrom.matches(transition.from) && rule.mobileNetworkTo.matches(transition.to)
            },
            matchedIds = matches.mapTo(mutableSetOf()) { it.id },
            liveState = liveState,
        )
        if (matches.isNotEmpty()) executeAll(matches, liveState = liveState, eventContext = EventTemplateContext.live(liveState))
    }

    private suspend fun pollWifiTransitions(liveState: LiveSystemState) {
        val transitions = wifiTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        for (transition in transitions) {
            val matches = RuleEvaluator.evaluateWifi(rules, transition, liveState)
            val effectiveState = liveState.copy(
                connectedWifiSsid = if (transition.event == WifiStateEvent.CONNECTED) transition.ssid else null
            )
            val trigger = if (transition.event == WifiStateEvent.CONNECTED) TriggerEvent.WIFI_CONNECTED else TriggerEvent.WIFI_DISCONNECTED
            recordSkippedForEvent(
                rules = rules.triggerViews().filter {
                    it.enabled && it.triggerEvent == trigger && TriggerTargetMatcher.wifiTargetMatches(it.wifiSsid, transition.ssid)
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = effectiveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing Wi-Fi rules for ${transition.event} (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = effectiveState,
                    eventContext = EventTemplateContext.wifi(transition, effectiveState),
                )
            }
        }
    }

    private suspend fun pollNotificationEvents(liveState: LiveSystemState) {
        val events = FlowPilotNotificationListener.drainEvents()
        if (events.isEmpty()) return
        val authorization = AutomationService.authorizeEventExecution(appContext) ?: return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateNotification(rules, event, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    rule.enabled && rule.triggerEvent == TriggerEvent.NOTIFICATION_RECEIVED &&
                        TriggerTargetMatcher.notificationPackageTargetMatches(rule.notificationAppPackage, event.packageName) &&
                        TriggerTargetMatcher.notificationKeywordMatches(rule.notificationKeyword, event.title, "${event.text} ${event.bigText}") &&
                        TriggerTargetMatcher.notificationFieldMatches(rule.notificationTitleFilter, rule.notificationTitleMatchMode, event.title) &&
                        (rule.notificationMessageFilter.isBlank() ||
                            TriggerTargetMatcher.notificationFieldMatches(rule.notificationMessageFilter, rule.notificationMessageMatchMode, event.text) ||
                            TriggerTargetMatcher.notificationFieldMatches(rule.notificationMessageFilter, rule.notificationMessageMatchMode, event.bigText))
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing notification rules for ${event.packageName} (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.notification(event, liveState),
                    eventAuthorization = authorization,
                    eventId = "${event.key}:${event.postTime}",
                )
            }
        }
    }

    private suspend fun pollNfcTagEvents(liveState: LiveSystemState) {
        val events = NfcTagHandoff.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateNfcTag(rules, event, liveState)
            val normalizedTag = NfcTagUtils.normalizeTagId(event.tagId)
            if (normalizedTag.isNotEmpty()) {
                recordSkippedForEvent(
                    rules = rules.triggerViews().filter {
                        it.enabled && it.triggerEvent == TriggerEvent.NFC_TAG_SCANNED &&
                            TriggerTargetMatcher.nfcTargetsMatch(it.nfcTagId, normalizedTag)
                    },
                    matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                    liveState = liveState,
                )
            }
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing NFC tag scanned rules for tag ID [REDACTED_LEN_${event.tagId.length}] (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.nfc(event, liveState),
                    eventId = "${event.tagId}:${event.timestamp / 1000}",
                )
            }
        }
    }

    private fun updateFlipListeningPolicy(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState,
    ) {
        val flipRules = rules.triggerViews().filter {
            it.enabled && (it.triggerEvent == TriggerEvent.DEVICE_FLIPPED_DOWN || it.triggerEvent == TriggerEvent.DEVICE_FLIPPED_UP)
        }
        flipTracker.updateListeningPolicy(
            hasActiveRules = flipRules.isNotEmpty() || conditionDemand.flip,
            anyAllowScreenOff = flipRules.any { it.flipScreenOffDetection },
            isScreenOn = liveState.isScreenOn != false,
        )
    }

    private suspend fun pollDeviceFlipEvents(liveState: LiveSystemState) {
        val events = flipTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateFlip(rules, event, liveState)
            val trigger = when (event) {
                FlipEvent.FLIPPED_DOWN -> TriggerEvent.DEVICE_FLIPPED_DOWN
                FlipEvent.FLIPPED_UP -> TriggerEvent.DEVICE_FLIPPED_UP
            }
            recordSkippedForEvent(
                rules = rules.triggerViews().filter {
                    it.enabled && it.triggerEvent == trigger &&
                        (liveState.isScreenOn != false || it.flipScreenOffDetection)
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing device flip rules for $event (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.live(liveState),
                )
            }
        }
    }

    private fun updateShakeListeningPolicy(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState,
    ) {
        val shakeThresholds = rules.triggerViews()
            .filter { it.enabled && it.triggerEvent == TriggerEvent.DEVICE_SHAKE }
            .map { it.shakeThreshold }
        val minThreshold = ShakeReducer.minimumThreshold(shakeThresholds)
        if (minThreshold != null) {
            // Every rule keeps its own force; the sensor only needs to catch the softest one.
            shakeTracker.updateThreshold(minThreshold)
        }
        shakeTracker.updateListeningPolicy(
            hasActiveRules = minThreshold != null,
            isScreenOn = liveState.isScreenOn != false,
        )
    }

    private fun updateTapListeningPolicy(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState,
    ) {
        val softest = rules.triggerViews()
            .filter { it.enabled && it.triggerEvent == TriggerEvent.BACK_DOUBLE_TAP }
            .minOfOrNull { DoubleTapDetector.clampThreshold(it.tapStrength) }
        if (softest != null) tapTracker.updateThreshold(softest)
        tapTracker.updateListeningPolicy(
            hasActiveRules = softest != null,
            isScreenOn = liveState.isScreenOn != false,
        )
    }

    private suspend fun handleBackTap(tap: DoubleTap) {
        val liveState = getLiveSystemState()
        if (liveState.isScreenOn == false) return
        val now = System.currentTimeMillis()
        val rules = repository.automations.first()
        val matches = RuleEvaluator.evaluateBackTap(rules, liveState, now, tap.strength)
        recordSkippedForEvent(
            rules = rules.triggerViews().filter {
                it.enabled && it.triggerEvent == TriggerEvent.BACK_DOUBLE_TAP &&
                    tap.strength >= DoubleTapDetector.clampThreshold(it.tapStrength)
            },
            matchedIds = matches.mapTo(mutableSetOf()) { it.id },
            liveState = liveState,
            nowMs = now,
        )
        if (matches.isNotEmpty()) {
            Log.i(TAG, "Executing double tap rules (${matches.size} rule(s))")
            executeAll(
                matches,
                liveState = liveState,
                eventContext = EventTemplateContext.backTap(now, liveState),
                eventId = tap.timeNs.toString(),
            )
        }
    }

    private fun updateLightListeningPolicy(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState,
    ) {
        val hasLight = rules.triggerViews().any {
            it.enabled && (it.triggerEvent == TriggerEvent.LIGHT_BELOW || it.triggerEvent == TriggerEvent.LIGHT_ABOVE)
        }
        lightTracker.updateListeningPolicy(
            hasActiveRules = hasLight || conditionDemand.light,
            isScreenOn = liveState.isScreenOn != false,
        )
    }

    private suspend fun pollShakeEvents(liveState: LiveSystemState) {
        val events = shakeTracker.drainEvents()
        if (events.isEmpty()) return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateShake(
                rules = rules,
                liveState = liveState,
                nowMs = event.timestampMs,
                shakeMagnitude = event.magnitude,
            )
            recordSkippedForEvent(
                rules = rules.triggerViews().filter {
                    it.enabled && it.triggerEvent == TriggerEvent.DEVICE_SHAKE &&
                        event.magnitude >= ShakeReducer.clampThreshold(it.shakeThreshold)
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
                nowMs = event.timestampMs,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing shake rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.shake(event, liveState),
                    eventId = event.timestampMs.toString(),
                )
            }
        }
    }

    private suspend fun pollLightTransitions(liveState: LiveSystemState) {
        val transitions = lightTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        for (transition in transitions) {
            val matches = RuleEvaluator.evaluateLight(rules, transition, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    rule.enabled && when (rule.triggerEvent) {
                        TriggerEvent.LIGHT_BELOW -> transition.previousLux > rule.lightLux && transition.currentLux <= rule.lightLux
                        TriggerEvent.LIGHT_ABOVE -> transition.previousLux < rule.lightLux && transition.currentLux >= rule.lightLux
                        else -> false
                    }
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing ambient light rules (${matches.size} rule(s)) for ${transition.previousLux} -> ${transition.currentLux} lx")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.light(transition, TriggerEvent.LIGHT_BELOW, liveState),
                )
            }
        }
    }

    private suspend fun pollBluetoothTransitions(liveState: LiveSystemState) {
        // Permission may be granted while service stays alive; begin listening without restarting engine.
        // Listener lifecycle is reconciled from enabled trigger demand.
        val transitions = bluetoothTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        for (transition in transitions) {
            val matches = RuleEvaluator.evaluateBluetooth(rules, transition, liveState)
            val trigger = when (transition.event) {
                BluetoothDeviceEvent.CONNECTED -> TriggerEvent.BLUETOOTH_CONNECTED
                BluetoothDeviceEvent.DISCONNECTED -> TriggerEvent.BLUETOOTH_DISCONNECTED
            }
            val matchedTriggerRules = rules.triggerViews().filter {
                it.enabled && it.triggerEvent == trigger && TriggerTargetMatcher.bluetoothTargetsMatch(it.bluetoothDeviceAddress, transition.address)
            }
            recordSkippedForEvent(
                rules = matchedTriggerRules,
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            val unmatchedRules = rules.count { it.enabled && it.hasTrigger(trigger) } - matches.size
            Log.i(BLUETOOTH_TAG, "Unmatched transition rules=$unmatchedRules")
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing $trigger Bluetooth rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.bluetooth(transition, liveState),
                )
            }
        }
    }

    private suspend fun pollCallTransitions(liveState: LiveSystemState) {
        // Listener lifecycle is reconciled from enabled trigger demand.
        val transitions = callTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        for (transition in transitions) {
            val matches = RuleEvaluator.evaluateCall(rules, transition, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { it.enabled && it.triggerEvent == transition.triggerEvent },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                Log.i(TAG, "Executing ${transition.triggerEvent.name} call rules (${matches.size} rule(s))")
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.call(transition, liveState),
                )
            }
        }
    }

    private fun clearMediaEvents() {
        while (mediaEvents.tryReceive().isSuccess) Unit
    }

    private suspend fun pollMediaEvents(liveState: LiveSystemState) {
        while (true) {
            val event = mediaEvents.tryReceive().getOrNull() ?: return
            val authorization = AutomationService.authorizeEventExecution(appContext) ?: return
            val rules = repository.automations.first()
            val matches = RuleEvaluator.evaluateMedia(rules, event, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    rule.enabled && rule.triggerEvent == event.event &&
                        event.event in setOf(TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED) &&
                        (rule.mediaTriggerPackage.isBlank() || rule.mediaTriggerPackage == event.packageName)
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                executeAll(
                    matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.media(event, liveState),
                    eventAuthorization = authorization,
                    eventId = (++mediaEventSequence).toString(),
                )
            }
        }
    }

    private suspend fun pollSmsEvents(liveState: LiveSystemState) {
        val events = SmsEventTracker.drainEvents()
        if (events.isEmpty()) return
        val authorization = AutomationService.authorizeEventExecution(appContext) ?: return
        val rules = repository.automations.first()
        for (event in events) {
            val matches = RuleEvaluator.evaluateSms(rules, event, liveState)
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    if (!rule.enabled || rule.triggerEvent != TriggerEvent.SMS_RECEIVED) return@filter false
                    if (!PhoneNumberUtils.matches(rule.smsSenderFilter, event.sender)) return@filter false
                    val keyword = rule.smsKeyword.trim()
                    when (rule.smsMatchMode) {
                        com.flowpilot.app.data.model.SmsMatchMode.ANY -> true
                        com.flowpilot.app.data.model.SmsMatchMode.CONTAINS -> keyword.isBlank() || event.body.contains(keyword, ignoreCase = true)
                        com.flowpilot.app.data.model.SmsMatchMode.EQUALS -> if (keyword.isBlank()) event.body.isBlank() else event.body.trim().equals(keyword, ignoreCase = true)
                        com.flowpilot.app.data.model.SmsMatchMode.STARTS_WITH -> keyword.isBlank() || event.body.trim().startsWith(keyword, ignoreCase = true)
                        com.flowpilot.app.data.model.SmsMatchMode.REGEX -> keyword.isBlank() || SafeRegex.containsMatch(keyword, event.body)
                    }
                },
                matchedIds = matches.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                val masked = PhoneNumberUtils.mask(event.sender)
                Log.i(TAG, "Executing SMS received rules for $masked (${matches.size} rule(s))")
                executeAll(
                    rules = matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.sms(event, liveState),
                    eventId = event.executionId,
                    eventAuthorization = authorization,
                )
            }
        }
    }

    private suspend fun pollGeofenceEvents(liveState: LiveSystemState) {
        val transitions = geofenceTracker.drainTransitions()
        if (transitions.isEmpty()) return
        val rules = repository.automations.first()
        val matchedCallbacks = mutableSetOf<Triple<String, GeofenceEvent, Long>>()
        for (transition in transitions) {
            val evaluated = RuleEvaluator.evaluateGeofence(rules, transition, liveState)
            val matches = evaluated.filter {
                matchedCallbacks.add(Triple(it.id, transition.event, transition.timestamp))
            }
            val geoTrigger = when (transition.event) {
                GeofenceEvent.ENTER -> TriggerEvent.GEOFENCE_ENTER
                GeofenceEvent.EXIT -> TriggerEvent.GEOFENCE_EXIT
            }
            recordSkippedForEvent(
                rules = rules.triggerViews().filter { rule ->
                    rule.enabled && rule.id == transition.automationId &&
                        (transition.triggerIndex == null || rule.matchedTriggerIndex == transition.triggerIndex) &&
                        (transition.executionRevision == null || rule.executionRevision == transition.executionRevision) &&
                        rule.triggerEvent == geoTrigger
                },
                matchedIds = evaluated.mapTo(mutableSetOf()) { it.id },
                liveState = liveState,
            )
            if (matches.isNotEmpty()) {
                val trigger = when (transition.event) {
                    GeofenceEvent.ENTER -> TriggerEvent.GEOFENCE_ENTER
                    GeofenceEvent.EXIT -> TriggerEvent.GEOFENCE_EXIT
                }
                Log.i(TAG, "Executing geofence rules for $trigger (${matches.size} rule(s))")
                executeAll(
                    rules = matches,
                    liveState = liveState,
                    eventContext = EventTemplateContext.geofence(
                        transition = transition,
                        geofenceName = matches.first().geofenceName,
                        liveState = liveState,
                    ),
                    geofenceTransition = transition,
                    eventId = "${transition.automationId}:${transition.event}:${transition.timestamp}",
                )
            }
        }
    }

    /**
     * Hands rule execution to a coroutine separate from the poll loop, so action delays never hold up
     * event draining. Executions of the same rule stay serialized (FIFO) by [ruleExecutionLocks];
     * different rules run concurrently. Falls back to inline execution outside a running engine loop.
     */
    @Suppress("UNUSED_PARAMETER")
    private suspend fun executeAll(
        rules: List<com.flowpilot.app.data.model.Automation>,
        liveState: LiveSystemState = LiveSystemState(),
        eventContext: TemplateContext = TemplateContext(),
        geofenceTransition: GeofenceTransition? = null,
        eventAuthorization: EventExecutionAuthorization.Token? = null,
        eventId: String? = null,
    ): Job? {
        val activeScope = executionScope
        if (activeScope == null) {
            executeAllNow(rules, eventContext, geofenceTransition, eventAuthorization, eventId)
            return null
        }
        return activeScope.launch {
            try {
                executeAllNow(rules, eventContext, geofenceTransition, eventAuthorization, eventId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Rule execution failed (${e.javaClass.simpleName})")
            }
        }
    }

    private suspend fun executeAllNow(
        rules: List<com.flowpilot.app.data.model.Automation>,
        eventContext: TemplateContext,
        geofenceTransition: GeofenceTransition?,
        eventAuthorization: EventExecutionAuthorization.Token?,
        eventId: String?,
    ) {
        for (candidate in rules.distinctBy { it.id }) {
            if (!triggerDeduplicator.accept(candidate.id, candidate.executionRevision, candidate.triggerEvent, candidate.matchedTriggerIndex, eventId)) continue
            val flow = candidate.flow
            val dueAt = flow?.waitDueAt(System.currentTimeMillis())
            if (flow != null && dueAt != null) {
                val captured = PendingEventValues.capture(candidate, eventContext)
                suspend fun enqueue() {
                    val ciphertext = if (captured != null) {
                        try {
                            withContext(Dispatchers.IO) { PendingEventValues.encrypt(captured) }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            repository.appendHistory(
                                ExecutionHistoryEntry.create(
                                    ruleId = candidate.id,
                                    ruleName = candidate.normalizedName,
                                    trigger = candidate.triggerEvent.name,
                                    triggerSourceIndex = candidate.matchedTriggerIndex + 1,
                                    timestamp = System.currentTimeMillis(),
                                    actions = emptyList(),
                                    reasonCode = ReasonCode.EVENT_VALUES_CRYPTO_FAILED.name,
                                    detail = "pendingFlow=dropped, reason=event_values_encrypt_failed",
                                ),
                            )
                            return
                        }
                    } else null
                    repository.enqueueFlow(
                        id = candidate.id,
                        revision = candidate.executionRevision,
                        dueAt = dueAt,
                        restart = flow.restart,
                        triggerIndex = candidate.matchedTriggerIndex,
                        eventValuesCiphertext = ciphertext,
                    )
                }
                if (eventAuthorization != null) AutomationService.executeIfEventAuthorized(eventAuthorization) { enqueue() }
                else enqueue()
                continue
            }
            ruleExecutionLocks.getOrPut(candidate.id) { Mutex() }.withLock {
                executeCandidate(candidate, eventContext, geofenceTransition, eventAuthorization)
            }
        }
    }

    private suspend fun pollPendingFlows() {
        val now = System.currentTimeMillis()
        if (!repository.hasDuePendingFlow(now)) return
        val (rules, due) = repository.consumeDueFlowsIfRulesReadable(now) ?: return
        for (entry in due) {
            val candidate = rules.triggerViews().firstOrNull { it.id == entry.id && it.executionRevision == entry.revision && it.enabled && it.matchedTriggerIndex == entry.triggerIndex }
            if (candidate == null) {
                val current = rules.firstOrNull { it.id == entry.id }
                val reason = when {
                    current == null -> "rule_deleted"
                    !current.enabled -> "rule_disabled"
                    current.executionRevision != entry.revision -> "rule_changed"
                    else -> "trigger_changed"
                }
                repository.appendHistory(
                    ExecutionHistoryEntry.create(
                        ruleId = entry.id,
                        ruleName = current?.normalizedName.orEmpty(),
                        trigger = current?.triggerEvent?.name ?: "PENDING_FLOW",
                        timestamp = now,
                        actions = emptyList(),
                        reasonCode = ReasonCode.EXECUTION_REVOKED.name,
                        detail = "pendingFlow=dropped, reason=$reason",
                    ),
                )
                continue
            }
            val activeScope = executionScope ?: continue
            activeScope.launch {
                ruleExecutionLocks.getOrPut(candidate.id) { Mutex() }.withLock {
                    val eventContext = if (entry.eventValuesCiphertext != null) {
                        try {
                            withContext(Dispatchers.IO) {
                                PendingEventValues.decrypt(entry.eventValuesCiphertext).toTemplateContext()
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            repository.appendHistory(
                                ExecutionHistoryEntry.create(
                                    ruleId = entry.id,
                                    ruleName = candidate.normalizedName,
                                    trigger = candidate.triggerEvent.name,
                                    triggerSourceIndex = candidate.matchedTriggerIndex + 1,
                                    timestamp = now,
                                    actions = emptyList(),
                                    reasonCode = ReasonCode.EVENT_VALUES_CRYPTO_FAILED.name,
                                    detail = "pendingFlow=dropped, reason=event_values_decrypt_failed",
                                ),
                            )
                            return@withLock
                        }
                    } else {
                        TemplateContext()
                    }
                    executeCandidate(candidate, eventContext, null, null)
                }
            }
        }
    }

    private suspend fun executeCandidate(
        candidate: com.flowpilot.app.data.model.Automation,
        eventContext: TemplateContext,
        geofenceTransition: GeofenceTransition?,
        eventAuthorization: EventExecutionAuthorization.Token?,
    ) {
            if (!reservePendingExecution(candidate.id)) return
            try {
                val reservation = repository.reserveExecution(
                    id = candidate.id,
                    expectedRevision = candidate.executionRevision,
                ) ?: return
                val rule = reservation.rule
                val runStartedAt = System.currentTimeMillis()
                var anySuccess = false
                var cancelled = false
                var branchResult: Boolean? = true
                var branchDetail: String? = null
                var branchEmpty = false
                var actionRecords = mutableListOf<ActionExecutionRecord>()
                try {
                    withContext(Dispatchers.IO) {
                        var templateContext = EventTemplateContext.forRule(eventContext, candidate)
                        actionRecords = mutableListOf()
                        val branch = rule.flow?.branch
                        branchResult = if (branch != null) RuleEvaluator.evaluateFlowBranch(branch, getLiveSystemState()) else true
                        branchDetail = when {
                            branch == null -> null
                            branchResult == null -> "branch=stateUnavailable"
                            branchResult == true -> "branch=then"
                            else -> "branch=else"
                        }
                        val actions = when (branchResult) {
                            true -> rule.effectiveActions
                            false -> rule.flow?.elseActions.orEmpty()
                            null -> emptyList()
                        }
                        val delays = if (branchResult == true) rule.effectiveActionDelays else emptyList()
                        branchEmpty = branch != null && branchResult != null && actions.isEmpty()
                        var currentAction: com.flowpilot.app.data.model.ActionType? = null

                        try {
                            for (i in actions.indices) {
                                currentCoroutineContext().ensureActive()
                                val action = actions[i]
                                currentAction = action
                                val delaySec = delays.getOrElse(i) { 0 }

                                if (delaySec > 0) {
                                    if (!repository.renewExecutionReservation(reservation)) {
                                        actionRecords.add(
                                            ActionExecutionRecord.create(
                                                actionType = action,
                                                success = false,
                                                message = "Execution revoked before dispatch",
                                                resultCode = com.flowpilot.app.actions.ActionResultCode.EXECUTION_CANCELLED,
                                                reasonCode = com.flowpilot.app.diagnostics.ReasonCode.EXECUTION_REVOKED.name,
                                                attempted = com.flowpilot.app.diagnostics.RuleDiagnostics.attemptedSummary(rule, action),
                                                delaySeconds = delaySec,
                                            )
                                        )
                                        currentAction = null
                                        break
                                    }
                                    delay(delaySec * 1000L)
                                }

                                currentCoroutineContext().ensureActive()
                                var templateDiagnostics = emptyList<ActionTemplateDiagnostic>()
                                val result = try {
                                    repository.dispatchIfAuthorized(reservation) {
                                        val needsLocation = rule.requiresLocation(action)
                                        val coords = resolveExecutionCoordinates(
                                            requiresLocation = needsLocation,
                                            event = geofenceTransition,
                                            freshLocationProvider = {
                                                LocationFetcher.getCoordinates(appContext, isBackgroundExecution = true)
                                            },
                                            eventLocationAllowed = needsLocation && LocationFetcher.isLocationAvailable(appContext, isBackgroundExecution = true),
                                        )
                                        val actionContext = if (coords != null) {
                                            templateContext.copy(locationLat = coords.first, locationLng = coords.second)
                                        } else {
                                            templateContext
                                        }
                                        val parameters = ActionParametersFactory.create(rule, actionContext)
                                        templateDiagnostics = TemplateDiagnostics.forAction(action, rule, actionContext, parameters)
                                        suspend fun dispatch(): com.flowpilot.app.actions.ActionResult {
                                            if (action != com.flowpilot.app.data.model.ActionType.EXECUTE_JSON_COMMAND) {
                                                return dispatcher.executeAsync(action, parameters)
                                            }
                                            val outcome = com.flowpilot.app.actions.JsonCommandExecution.execute(parameters.jsonCommandSource, parameters.jsonCommandToken, { rule -> repository.importAutomations(listOf(rule), com.flowpilot.app.data.backup.ImportStrategy.MERGE) }) { nestedAction, nestedParameters ->
                                                dispatcher.executeAsync(
                                                    nestedAction,
                                                    nestedParameters.copy(
                                                        triggerNotificationKey = parameters.triggerNotificationKey,
                                                        triggerNotificationPackage = parameters.triggerNotificationPackage,
                                                    ),
                                                )
                                            }
                                            templateContext = outcome.applyTo(templateContext)
                                            return outcome.toActionResult()
                                        }
                                        if (eventAuthorization != null) {
                                            AutomationService.executeIfEventAuthorized(eventAuthorization) { dispatch() }
                                        } else {
                                            dispatch()
                                        }
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    com.flowpilot.app.actions.ActionResult(
                                        success = false,
                                        message = "Execution failed",
                                        reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNEXPECTED_EXCEPTION,
                                        detail = "exception=" + t.javaClass.simpleName,
                                    )
                                }
                                if (result == null) {
                                    actionRecords.add(
                                        ActionExecutionRecord.create(
                                            actionType = action,
                                            success = false,
                                            message = "Execution revoked before dispatch",
                                            resultCode = com.flowpilot.app.actions.ActionResultCode.EXECUTION_CANCELLED,
                                            reasonCode = com.flowpilot.app.diagnostics.ReasonCode.EXECUTION_REVOKED.name,
                                            attempted = com.flowpilot.app.diagnostics.RuleDiagnostics.attemptedSummary(rule, action),
                                            delaySeconds = delaySec,
                                        )
                                    )
                                    currentAction = null
                                    break
                                }
                                Log.i(TAG, "Rule action result: action=${action.name}, success=${result.success}")
                                anySuccess = anySuccess || result.success
                                actionRecords.add(
                                    ActionExecutionRecord.create(
                                        action, result, templateDiagnostics,
                                        attempted = com.flowpilot.app.diagnostics.RuleDiagnostics.attemptedSummary(rule, action),
                                        delaySeconds = delaySec,
                                    )
                                )
                                currentAction = null
                            }
                        } catch (ce: CancellationException) {
                            currentAction?.let { action ->
                                actionRecords.add(
                                    ActionExecutionRecord.create(
                                        actionType = action,
                                        success = false,
                                        message = "Execution cancelled",
                                        resultCode = com.flowpilot.app.actions.ActionResultCode.EXECUTION_CANCELLED,
                                        attempted = com.flowpilot.app.diagnostics.RuleDiagnostics.attemptedSummary(rule, action),
                                    )
                                )
                            }
                            throw ce
                        }
                    }
                } catch (ce: CancellationException) {
                    cancelled = true
                    throw ce
                } finally {
                    withContext(NonCancellable) {
                        val entryDetail = when {
                            branchEmpty && branchDetail != null -> "$branchDetail, emptyBranch=true"
                            else -> branchDetail
                        }
                        val historyEntry = when {
                            actionRecords.isNotEmpty() -> ExecutionHistoryEntry.create(
                                ruleId = rule.id,
                                ruleName = rule.normalizedName,
                                trigger = candidate.triggerEvent.name,
                                triggerSourceIndex = candidate.matchedTriggerIndex + 1,
                                timestamp = System.currentTimeMillis(),
                                startedAt = runStartedAt,
                                durationMs = System.currentTimeMillis() - runStartedAt,
                                conditionTypes = com.flowpilot.app.diagnostics.RuleDiagnostics.conditionTypes(rule),
                                actions = actionRecords,
                                detail = entryDetail,
                            )
                            !cancelled && branchResult == null -> ExecutionHistoryEntry.create(
                                ruleId = rule.id,
                                ruleName = rule.normalizedName,
                                trigger = candidate.triggerEvent.name,
                                triggerSourceIndex = candidate.matchedTriggerIndex + 1,
                                timestamp = System.currentTimeMillis(),
                                startedAt = runStartedAt,
                                durationMs = System.currentTimeMillis() - runStartedAt,
                                conditionTypes = com.flowpilot.app.diagnostics.RuleDiagnostics.conditionTypes(rule),
                                actions = emptyList(),
                                reasonCode = ReasonCode.STATE_UNAVAILABLE.name,
                                detail = entryDetail,
                            )
                            !cancelled && branchEmpty -> {
                                runCatching {
                                    repository.recordSkippedTrigger(
                                        com.flowpilot.app.data.model.SkippedTriggerEntry.create(
                                            ruleId = rule.id,
                                            ruleName = rule.normalizedName,
                                            trigger = candidate.triggerEvent.name,
                                            timestamp = System.currentTimeMillis(),
                                            reason = com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_BRANCH_EMPTY,
                                        ),
                                    )
                                }.onFailure { Log.w(TAG, "Skip record failed: ${it.javaClass.simpleName}") }
                                null
                            }
                            else -> {
                                val fallbackAction = rule.effectiveActions.firstOrNull()
                                ExecutionHistoryEntry.create(
                                    ruleId = rule.id,
                                    ruleName = rule.normalizedName,
                                    trigger = candidate.triggerEvent.name,
                                    triggerSourceIndex = candidate.matchedTriggerIndex + 1,
                                    timestamp = System.currentTimeMillis(),
                                    startedAt = runStartedAt,
                                    durationMs = System.currentTimeMillis() - runStartedAt,
                                    conditionTypes = com.flowpilot.app.diagnostics.RuleDiagnostics.conditionTypes(rule),
                                    actions = if (fallbackAction != null) {
                                        listOf(
                                            ActionExecutionRecord.create(
                                                actionType = fallbackAction,
                                                success = false,
                                                message = if (cancelled) "Execution cancelled" else "Execution failed before dispatch",
                                                resultCode = if (cancelled) {
                                                    com.flowpilot.app.actions.ActionResultCode.EXECUTION_CANCELLED
                                                } else null,
                                                reasonCode = if (cancelled) null else com.flowpilot.app.diagnostics.ReasonCode.FAILED_BEFORE_DISPATCH.name,
                                            ),
                                        )
                                    } else {
                                        emptyList()
                                    },
                                    reasonCode = if (fallbackAction == null && !cancelled) {
                                        com.flowpilot.app.diagnostics.ReasonCode.FAILED_BEFORE_DISPATCH.name
                                    } else null,
                                    detail = entryDetail,
                                )
                            }
                        }
                        if (historyEntry != null) {
                            runCatching { repository.appendHistory(historyEntry) }
                                .onFailure { Log.w(TAG, "History write failed: ${it.javaClass.simpleName}") }
                        }
                    }
                    if (!anySuccess) {
                        withContext(NonCancellable) {
                            repository.releaseExecutionReservation(reservation, successful = false)
                        }
                    } else {
                        withContext(NonCancellable) {
                            repository.releaseExecutionReservation(reservation, successful = true)
                        }
                    }
                }
            } finally {
                releasePendingExecution(candidate.id)
            }
    }

    private suspend fun recordSkippedForEvent(
        rules: List<com.flowpilot.app.data.model.Automation>,
        matchedIds: Set<String>,
        liveState: LiveSystemState,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (rules.isEmpty()) return
        val entries = rules.distinctBy { it.id }.filterNot { it.id in matchedIds }.mapNotNull { rule ->
            val skip = RuleEvaluator.explainSkip(rule, liveState, nowMs) ?: return@mapNotNull null
            com.flowpilot.app.data.model.SkippedTriggerEntry.create(
                ruleId = rule.id,
                ruleName = rule.normalizedName,
                trigger = rule.triggerEvent.name,
                timestamp = nowMs,
                reason = skip.reason,
                conditionType = skip.conditionType?.name,
                conditionIndex = skip.conditionIndex,
            )
        }
        repository.recordSkippedTriggers(entries)
    }

    private suspend fun reservePendingExecution(id: String): Boolean = pendingExecutionMutex.withLock {
        pendingRuleIds.add(id)
    }

    private suspend fun releasePendingExecution(id: String) {
        pendingExecutionMutex.withLock { pendingRuleIds.remove(id) }
    }

    private companion object {
        val engineLifetime = Mutex()
        val pendingExecutionMutex = Mutex()
        val pendingRuleIds = mutableSetOf<String>()
        const val TAG = "FlowPilotEngine"
        const val BLUETOOTH_TAG = "FlowPilotBluetooth"
        const val POLL_INTERVAL_MS = 500L
    }
}
