package com.flowpilot.app.engine

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lets event sources cut short the engine's slower screen-off wait. Every source that queues an
 * event must call [wake] after queueing it. Safe to call from any thread.
 */
internal object EngineWake {
    const val IDLE_INTERVAL_MS = 5_000L
    /** Lets related broadcasts and system state (keyguard, network) arrive before the round. */
    const val SETTLE_MS = 250L

    private val generation = MutableStateFlow(0L)

    fun wake() = generation.update { it + 1 }

    /** Take before a round reads anything, so a wake during the round is not lost. */
    fun mark(): Long = generation.value

    suspend fun awaitNextRound(seen: Long, idle: Boolean, activeIntervalMs: Long) {
        if (!idle) {
            delay(activeIntervalMs)
        } else if (withTimeoutOrNull(IDLE_INTERVAL_MS) { generation.first { it != seen } } != null) {
            delay(SETTLE_MS)
        }
    }
}

/**
 * Whether the engine may wait for [EngineWake] instead of polling. Only with the screen off, and only
 * when no enabled rule depends on the clock or on state that nothing reports: after a deep sleep a
 * long wait could outlast a short wake-up and run such a rule late.
 */
internal fun engineMayIdle(
    screenOn: Boolean?,
    rules: List<Automation>,
    hasPendingDeadline: Boolean,
    listenerConnected: Boolean,
): Boolean {
    if (screenOn != false || hasPendingDeadline) return false
    val demand = TriggerListenerDemand.from(rules)
    val conditions = ConditionStateDemand.from(rules)
    if (demand.needs(
            TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED,
            TriggerEvent.TIME_SCHEDULE, TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED,
        ) || conditions.hasSettingTriggers
    ) return false
    val needsListener = demand.needs(TriggerEvent.NOTIFICATION_RECEIVED) || demand.needsMedia || conditions.media
    return listenerConnected || !needsListener
}

/** The SSID costs a system read, so it is fetched only for rules that compare or print it. */
internal fun needsWifiSsid(rules: List<Automation>): Boolean {
    val active = rules.filter { it.enabled }
    return TriggerListenerDemand.from(active).needsWifi ||
        active.any { wifiTemplate.containsMatchIn(it.toString()) }
}

private val wifiTemplate = Regex("""\{\s*wifi(Ssid|\.ssid)""")
