package com.flowpilot.app.engine

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ChargerTypeCondition
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RingerModeCondition
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.triggerViews

/** First matching definition wins, so overlapping OR branches execute a rule only once. */
private fun List<Automation>.matchingTriggerViews(predicate: (Automation) -> Boolean): List<Automation> =
    triggerViews().filter(predicate).distinctBy { it.id }

/** Current live environmental state evaluated against rule conditions. */
data class LiveSystemState(
    val batteryPercent: Int? = null,
    val isChargerConnected: Boolean? = null,
    val isScreenOn: Boolean? = null,
    val connectedWifiSsid: String? = null,
    /** Normalized (upper-case) addresses of connected Bluetooth devices; null when not read. */
    val connectedBluetoothAddresses: Set<String>? = null,
    /** Wired, USB or Bluetooth audio output present; null when not read. */
    val isHeadsetConnected: Boolean? = null,
    /** Do Not Disturb active; null when not read. */
    val isDndOn: Boolean? = null,
    /** Current ringer mode; null when not read. */
    val ringerMode: RingerModeCondition? = null,
    /** Airplane mode active; null when not read. */
    val isAirplaneModeOn: Boolean? = null,
    /** Mobile data enabled; null when not read. */
    val isMobileDataOn: Boolean? = null,
    /** Wi-Fi radio enabled; null when not read. */
    val isWifiEnabled: Boolean? = null,
    /** Location services enabled; null when not read. */
    val isLocationOn: Boolean? = null,
    /** BatteryManager plug source (0 = unplugged); null when not read. */
    val chargerPlugged: Int? = null,
    /** Battery temperature in degrees Celsius; null when not read. */
    val batteryTemperatureC: Float? = null,
    /** Persistent rule variables; null when not read. */
    val variables: Map<String, String>? = null,
    /** Package currently in the foreground (needs Usage Access); null when unknown. */
    val foregroundPackage: String? = null,
    val locked: Boolean? = null,
    val lux: Float? = null,
    val orientation: FlipOrientation? = null,
    val phoneState: Int? = null,
    val playback: Boolean? = null,
    val settings: Map<String, SettingReading> = emptyMap(),
    val recentFix: Lazy<Pair<Double, Double>?>? = null,
)

/** A foreground-app transition event fed into the engine. */
enum class AppEvent {
    OPENED,
    CLOSED,
}

/** Outcome of evaluating rules against an event. */
data class EvaluationResult(
    /** Rules that matched and are not deduped; these should be executed. */
    val toExecute: List<Automation>,
    /** All enabled rules that matched this app+event, including those suppressed by dedupe. */
    val matched: List<Automation>,
)

/** Payload-free reason why a trigger-matched enabled rule was skipped. */
data class SkippedTriggerReason(
    val reason: String,
    val conditionType: ConditionType? = null,
    val conditionIndex: Int? = null,
)

/**
 * Pure rule-matching + condition evaluation + dedup logic. Unit-testable.
 */
object RuleEvaluator {

    /**
     * Explains why an enabled rule whose trigger matched was skipped (cooldown or first unmet
     * condition). Returns null if the rule is not cooling down and its conditions pass.
     * Never exposes condition values.
     */
    fun explainSkip(
        rule: Automation,
        state: LiveSystemState,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): SkippedTriggerReason? {
        if (rule.isCoolingDown(nowMs)) {
            return SkippedTriggerReason(reason = com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_COOLDOWN)
        }
        val tree = rule.conditionTree
        if (tree != null) {
            if (matchesNode(tree, state, nowMs, zoneId)) return null
            val firstLeaf = firstFailingLeaf(tree, state, nowMs, zoneId)
            return SkippedTriggerReason(
                reason = com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_CONDITION_NOT_MET,
                conditionType = firstLeaf?.first,
                conditionIndex = firstLeaf?.second,
            )
        }
        if (rule.conditions.isEmpty()) return null
        val index = rule.conditions.indexOfFirst { !matchesCondition(it, state, nowMs, zoneId) }
        if (index < 0) return null
        return SkippedTriggerReason(
            reason = com.flowpilot.app.data.model.SkippedTriggerEntry.REASON_CONDITION_NOT_MET,
            conditionType = rule.conditions[index].type,
            conditionIndex = index + 1,
        )
    }

    private fun firstFailingLeaf(
        root: ConditionNode,
        state: LiveSystemState,
        nowMs: Long,
        zoneId: java.time.ZoneId,
    ): Pair<ConditionType, Int>? {
        var leafIndex = 0
        var found: Pair<ConditionType, Int>? = null
        fun walk(node: ConditionNode, expected: Boolean, blocking: Boolean) {
            when (node) {
                is ConditionNode.Leaf -> {
                    leafIndex++
                    if (found == null && blocking && matchesCondition(node.condition, state, nowMs, zoneId) != expected) {
                        found = node.condition.type to leafIndex
                    }
                }
                is ConditionNode.Group -> {
                    val groupBlocks = blocking && matchesNode(node, state, nowMs, zoneId) != expected
                    val childExpected = if (node.negate) !expected else expected
                    node.children.forEach { walk(it, childExpected, groupBlocks) }
                }
            }
        }
        walk(root, expected = true, blocking = true)
        return found
    }

    /** Null means at least one required reading is unavailable; never take ELSE on unknown. */
    fun evaluateFlowBranch(node: ConditionNode, state: LiveSystemState): Boolean? {
        fun known(c: RuleCondition): Boolean = when (c.type) {
            ConditionType.TIME_BETWEEN, ConditionType.DAYS_OF_WEEK -> true
            ConditionType.BATTERY_BELOW, ConditionType.BATTERY_ABOVE -> state.batteryPercent != null
            ConditionType.CHARGER_CONNECTED, ConditionType.CHARGER_DISCONNECTED -> state.isChargerConnected != null
            ConditionType.SCREEN_ON, ConditionType.SCREEN_OFF -> state.isScreenOn != null
            ConditionType.WIFI_CONNECTED, ConditionType.WIFI_DISCONNECTED -> state.connectedWifiSsid != null
            ConditionType.BLUETOOTH_DEVICE_CONNECTED, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED -> state.connectedBluetoothAddresses != null
            ConditionType.HEADSET_CONNECTED, ConditionType.HEADSET_DISCONNECTED -> state.isHeadsetConnected != null
            ConditionType.DND_ON, ConditionType.DND_OFF -> state.isDndOn != null
            ConditionType.RINGER_MODE -> state.ringerMode != null
            ConditionType.AIRPLANE_MODE_ON, ConditionType.AIRPLANE_MODE_OFF -> state.isAirplaneModeOn != null
            ConditionType.MOBILE_DATA_ON, ConditionType.MOBILE_DATA_OFF -> state.isMobileDataOn != null
            ConditionType.WIFI_ENABLED, ConditionType.WIFI_DISABLED -> state.isWifiEnabled != null
            ConditionType.LOCATION_ON, ConditionType.LOCATION_OFF -> state.isLocationOn != null
            ConditionType.CHARGER_TYPE -> state.chargerPlugged != null
            ConditionType.BATTERY_TEMPERATURE_ABOVE -> state.batteryTemperatureC != null
            ConditionType.VARIABLE_EQUALS -> state.variables != null
            ConditionType.APP_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND -> state.foregroundPackage != null
            ConditionType.DEVICE_LOCKED, ConditionType.DEVICE_UNLOCKED -> state.locked != null
            ConditionType.LIGHT_BELOW, ConditionType.LIGHT_ABOVE -> state.lux != null
            ConditionType.FACE_UP, ConditionType.FACE_DOWN -> state.orientation != null
            ConditionType.CALL_RINGING, ConditionType.CALL_ACTIVE, ConditionType.CALL_IDLE -> state.phoneState != null
            ConditionType.MEDIA_PLAYING, ConditionType.MEDIA_PAUSED -> state.playback != null
            ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA -> state.recentFix?.value != null
            else -> state.matchesDeviceSetting(c.type, c.stateValue) != null
        }
        fun available(n: ConditionNode): Boolean = when (n) {
            is ConditionNode.Leaf -> known(n.condition)
            is ConditionNode.Group -> n.children.all(::available)
        }
        return if (available(node)) matchesNode(node, state, System.currentTimeMillis(), java.time.ZoneId.systemDefault()) else null
    }

    /**
     * Checks if all configured conditions on a rule match the live state (AND semantics).
     * If rule has no conditions, returns true (existing behavior unchanged).
     */
    fun matchesConditions(
        conditions: List<RuleCondition>,
        state: LiveSystemState,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): Boolean {
        if (conditions.isEmpty()) return true
        return conditions.all { condition ->
            matchesCondition(condition, state, nowMs, zoneId)
        }
    }

    /**
     * Evaluates a rule's optional condition tree, falling back to the legacy flat-AND list.
     * Trees with a leaf list that is out of sync still evaluate from the tree.
     */
    fun matchesRuleConditions(
        rule: Automation,
        state: LiveSystemState,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): Boolean = rule.conditionTree?.let { matchesNode(it, state, nowMs, zoneId) }
        ?: matchesConditions(rule.conditions, state, nowMs, zoneId)

    /** Evaluates one leaf condition; kept separate so tree leaves share flat-list semantics. */
    private fun matchesCondition(
        condition: RuleCondition,
        state: LiveSystemState,
        nowMs: Long,
        zoneId: java.time.ZoneId,
    ): Boolean = when (condition.type) {
        ConditionType.BATTERY_BELOW -> {
            state.batteryPercent != null && state.batteryPercent <= condition.batteryLevel
        }
        ConditionType.BATTERY_ABOVE -> {
            state.batteryPercent != null && state.batteryPercent >= condition.batteryLevel
        }
        ConditionType.CHARGER_CONNECTED -> {
            state.isChargerConnected == true
        }
        ConditionType.CHARGER_DISCONNECTED -> {
            state.isChargerConnected == false
        }
        ConditionType.SCREEN_ON -> {
            state.isScreenOn == true
        }
        ConditionType.SCREEN_OFF -> {
            state.isScreenOn == false
        }
        ConditionType.WIFI_CONNECTED -> {
            if (state.connectedWifiSsid == null) false
            else if (condition.wifiSsid.isBlank()) true
            else state.connectedWifiSsid.trim().equals(condition.wifiSsid.trim(), ignoreCase = true)
        }
        ConditionType.WIFI_DISCONNECTED -> {
            if (state.connectedWifiSsid == null) true
            else if (condition.wifiSsid.isBlank()) false
            else !state.connectedWifiSsid.trim().equals(condition.wifiSsid.trim(), ignoreCase = true)
        }
        ConditionType.BLUETOOTH_DEVICE_CONNECTED -> {
            val connected = state.connectedBluetoothAddresses
            if (connected == null) false
            else if (condition.bluetoothDeviceAddress.isBlank()) connected.isNotEmpty()
            else connected.any {
                TriggerTargetMatcher.bluetoothTargetsMatch(condition.bluetoothDeviceAddress, it)
            }
        }
        ConditionType.BLUETOOTH_DEVICE_DISCONNECTED -> state.connectedBluetoothAddresses?.let { connected ->
            if (condition.bluetoothDeviceAddress.isBlank()) connected.isEmpty()
            else connected.none { TriggerTargetMatcher.bluetoothTargetsMatch(condition.bluetoothDeviceAddress, it) }
        } == true
        ConditionType.HEADSET_DISCONNECTED -> state.isHeadsetConnected == false
        ConditionType.DND_OFF -> state.isDndOn == false
        ConditionType.HOTSPOT_ON,
        ConditionType.HOTSPOT_OFF,
        ConditionType.BLUETOOTH_ON,
        ConditionType.BLUETOOTH_OFF,
        ConditionType.NFC_ON,
        ConditionType.NFC_OFF,
        ConditionType.BATTERY_SAVER_ON,
        ConditionType.BATTERY_SAVER_OFF,
        ConditionType.DARK_THEME_ON,
        ConditionType.DARK_THEME_OFF,
        ConditionType.AUTO_ROTATE_ON,
        ConditionType.AUTO_ROTATE_OFF,
        ConditionType.AUTO_BRIGHTNESS_ON,
        ConditionType.AUTO_BRIGHTNESS_OFF,
        ConditionType.TORCH_ON,
        ConditionType.TORCH_OFF,
        ConditionType.MEDIA_VOLUME,
        ConditionType.NOTIFICATION_VOLUME,
        ConditionType.ALARM_VOLUME,
        ConditionType.SCREEN_BRIGHTNESS,
        ConditionType.SCREEN_TIMEOUT -> state.matchesDeviceSetting(condition.type, condition.stateValue) == true
        ConditionType.WIFI_DISABLED -> state.isWifiEnabled == false
        ConditionType.MOBILE_DATA_OFF -> state.isMobileDataOn == false
        ConditionType.AIRPLANE_MODE_OFF -> state.isAirplaneModeOn == false
        ConditionType.LOCATION_OFF -> state.isLocationOn == false
        ConditionType.APP_NOT_IN_FOREGROUND -> condition.appPackage.isNotBlank() &&
            state.foregroundPackage != null && state.foregroundPackage != condition.appPackage
        ConditionType.DEVICE_LOCKED -> state.locked == true
        ConditionType.DEVICE_UNLOCKED -> state.locked == false
        ConditionType.LIGHT_BELOW -> state.lux != null && state.lux < condition.lightLux
        ConditionType.LIGHT_ABOVE -> state.lux != null && state.lux > condition.lightLux
        ConditionType.FACE_UP -> state.orientation == FlipOrientation.FACE_UP
        ConditionType.FACE_DOWN -> state.orientation == FlipOrientation.FACE_DOWN
        ConditionType.CALL_RINGING -> state.phoneState == android.telephony.TelephonyManager.CALL_STATE_RINGING
        ConditionType.CALL_ACTIVE -> state.phoneState == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK
        ConditionType.CALL_IDLE -> state.phoneState == android.telephony.TelephonyManager.CALL_STATE_IDLE
        ConditionType.MEDIA_PLAYING -> state.playback == true
        ConditionType.MEDIA_PAUSED -> state.playback == false
        ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA -> state.recentFix?.value?.let { fix ->
            val distance = FloatArray(1)
            android.location.Location.distanceBetween(fix.first, fix.second, condition.areaLatitude, condition.areaLongitude, distance)
            (distance[0] <= condition.areaRadius) == (condition.type == ConditionType.INSIDE_AREA)
        } == true
        ConditionType.HEADSET_CONNECTED -> state.isHeadsetConnected == true
        ConditionType.DND_ON -> state.isDndOn == true
        ConditionType.RINGER_MODE -> state.ringerMode != null && state.ringerMode == condition.ringerMode
        ConditionType.AIRPLANE_MODE_ON -> state.isAirplaneModeOn == true
        ConditionType.MOBILE_DATA_ON -> state.isMobileDataOn == true
        ConditionType.WIFI_ENABLED -> state.isWifiEnabled == true
        ConditionType.LOCATION_ON -> state.isLocationOn == true
        ConditionType.CHARGER_TYPE -> state.chargerPlugged?.let { plugged ->
            when (condition.chargerType) {
                ChargerTypeCondition.AC -> plugged and 1 != 0
                ChargerTypeCondition.USB -> plugged and 2 != 0
                ChargerTypeCondition.WIRELESS -> plugged and 4 != 0
            }
        } == true
        ConditionType.APP_IN_FOREGROUND -> condition.appPackage.isNotBlank() && state.foregroundPackage == condition.appPackage
        ConditionType.VARIABLE_EQUALS -> state.variables?.get(condition.variableName) == condition.variableValue
        ConditionType.BATTERY_TEMPERATURE_ABOVE ->
            state.batteryTemperatureC != null && state.batteryTemperatureC >= condition.temperatureC
        ConditionType.TIME_BETWEEN -> {
            val zdt = java.time.Instant.ofEpochMilli(nowMs).atZone(zoneId)
            val currentMinute = zdt.hour * 60 + zdt.minute
            if (condition.startMinute <= condition.endMinute) {
                currentMinute in condition.startMinute..condition.endMinute
            } else {
                // Overnight span (e.g. 23:00 to 07:00)
                currentMinute >= condition.startMinute || currentMinute <= condition.endMinute
            }
        }
        ConditionType.DAYS_OF_WEEK -> {
            if (condition.days.isEmpty()) {
                true
            } else {
                val zdt = java.time.Instant.ofEpochMilli(nowMs).atZone(zoneId)
                val dayOfWeek = zdt.dayOfWeek.value // 1 (Mon) .. 7 (Sun)
                dayOfWeek in condition.days
            }
        }
    }

    /**
     * [depth] is the nesting level of the current group (root group = 1). Groups deeper than
     * [ConditionNode.MAX_DEPTH] evaluate to false so malformed data cannot overflow the stack.
     */
    private fun matchesNode(
        node: ConditionNode,
        state: LiveSystemState,
        nowMs: Long,
        zoneId: java.time.ZoneId,
        depth: Int = 0,
    ): Boolean = when (node) {
        is ConditionNode.Leaf -> matchesCondition(node.condition, state, nowMs, zoneId)
        is ConditionNode.Group -> {
            val groupDepth = depth + 1
            if (groupDepth > ConditionNode.MAX_DEPTH) {
                false
            } else {
                val combined = when (node.combinator) {
                    ConditionCombinator.AND ->
                        node.children.all { matchesNode(it, state, nowMs, zoneId, groupDepth) }
                    ConditionCombinator.OR ->
                        node.children.any { matchesNode(it, state, nowMs, zoneId, groupDepth) }
                }
                if (node.negate) !combined else combined
            }
        }
    }

    fun evaluateCharger(
        rules: List<Automation>,
        event: ChargerEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val triggerEvent = when (event) {
            ChargerEvent.CONNECTED -> TriggerEvent.CHARGER_CONNECTED
            ChargerEvent.DISCONNECTED -> TriggerEvent.CHARGER_DISCONNECTED
        }
        val effectiveState = liveState.copy(isChargerConnected = (event == ChargerEvent.CONNECTED))
        return rules.matchingTriggerViews {
            it.enabled &&
                it.triggerEvent == triggerEvent &&
                !it.isCoolingDown(nowMs) &&
                matchesRuleConditions(it, effectiveState, nowMs)
        }
    }

    fun evaluateRinger(
        rules: List<Automation>,
        state: RingerState,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> = rules.matchingTriggerViews {
        it.enabled &&
            it.triggerEvent == state.triggerEvent &&
            !it.isCoolingDown(nowMs) &&
            matchesRuleConditions(it, liveState, nowMs)
    }

    fun evaluateWifiRadio(
        rules: List<Automation>, enabled: Boolean, state: LiveSystemState,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = if (enabled) TriggerEvent.WIFI_ENABLED else TriggerEvent.WIFI_DISABLED
        return rules.matchingTriggerViews {
            it.enabled && it.triggerEvent == trigger && !it.isCoolingDown(nowMs) && matchesRuleConditions(it, state, nowMs)
        }
    }

    fun evaluateDnd(
        rules: List<Automation>,
        state: DndState,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> = rules.matchingTriggerViews {
        it.enabled &&
            it.triggerEvent == state.triggerEvent &&
            !it.isCoolingDown(nowMs) &&
            matchesRuleConditions(it, liveState, nowMs)
    }

    fun evaluateHeadset(
        rules: List<Automation>,
        event: HeadsetEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val triggerEvent = when (event) {
            HeadsetEvent.CONNECTED -> TriggerEvent.HEADSET_CONNECTED
            HeadsetEvent.DISCONNECTED -> TriggerEvent.HEADSET_DISCONNECTED
        }
        return rules.matchingTriggerViews {
            it.enabled &&
                it.triggerEvent == triggerEvent &&
                !it.isCoolingDown(nowMs) &&
                matchesRuleConditions(it, liveState, nowMs)
        }
    }

    fun evaluateBattery(
        rules: List<Automation>,
        transition: BatteryLevelTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val effectiveState = liveState.copy(batteryPercent = transition.current)
        return rules.matchingTriggerViews { rule ->
            if (!rule.enabled || rule.isCoolingDown(nowMs)) return@matchingTriggerViews false
            val triggerMatches = when (rule.triggerEvent) {
                TriggerEvent.BATTERY_BELOW -> transition.previous > rule.batteryLevel && transition.current <= rule.batteryLevel
                TriggerEvent.BATTERY_ABOVE -> transition.previous < rule.batteryLevel && transition.current >= rule.batteryLevel
                else -> false
            }
            triggerMatches && matchesRuleConditions(rule, effectiveState, nowMs)
        }
    }

    fun evaluateScreen(
        rules: List<Automation>,
        event: ScreenEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = when (event) {
            ScreenEvent.ON -> TriggerEvent.SCREEN_ON
            ScreenEvent.OFF -> TriggerEvent.SCREEN_OFF
            ScreenEvent.UNLOCKED -> TriggerEvent.DEVICE_UNLOCKED
        }
        val effectiveState = liveState.copy(isScreenOn = (event != ScreenEvent.OFF))
        return rules.matchingTriggerViews {
            it.enabled &&
                it.triggerEvent == trigger &&
                !it.isCoolingDown(nowMs) &&
                matchesRuleConditions(it, effectiveState, nowMs)
        }
    }

    fun evaluateShake(
        rules: List<Automation>,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
        /** Measured net acceleration of the detected shake; rules needing more force are skipped. */
        shakeMagnitude: Float = Float.MAX_VALUE,
    ): List<Automation> {
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.triggerEvent == TriggerEvent.DEVICE_SHAKE &&
                shakeMagnitude >= ShakeReducer.clampThreshold(rule.shakeThreshold) &&
                !rule.isCoolingDown(nowMs) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateBackTap(
        rules: List<Automation>,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
        /** Force of the detected double tap; rules needing more are skipped. */
        strength: Float = Float.MAX_VALUE,
    ): List<Automation> {
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.triggerEvent == TriggerEvent.BACK_DOUBLE_TAP &&
                strength >= DoubleTapDetector.clampThreshold(rule.tapStrength) &&
                !rule.isCoolingDown(nowMs) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateLight(
        rules: List<Automation>,
        transition: LightTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        return rules.matchingTriggerViews { rule ->
            if (!rule.enabled || rule.isCoolingDown(nowMs)) return@matchingTriggerViews false
            val triggerMatches = when (rule.triggerEvent) {
                TriggerEvent.LIGHT_BELOW -> transition.previousLux > rule.lightLux && transition.currentLux <= rule.lightLux
                TriggerEvent.LIGHT_ABOVE -> transition.previousLux < rule.lightLux && transition.currentLux >= rule.lightLux
                else -> false
            }
            triggerMatches && matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateMobileNetwork(
        rules: List<Automation>,
        transition: MobileNetworkTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> = rules.matchingTriggerViews { rule ->
        rule.enabled && rule.triggerEvent == TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED &&
            transition.from != transition.to &&
            rule.mobileNetworkFrom.matches(transition.from) && rule.mobileNetworkTo.matches(transition.to) &&
            !rule.isCoolingDown(nowMs) && matchesRuleConditions(rule, liveState, nowMs)
    }

    fun evaluateWifi(
        rules: List<Automation>,
        transition: WifiTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = when (transition.event) {
            WifiStateEvent.CONNECTED -> TriggerEvent.WIFI_CONNECTED
            WifiStateEvent.DISCONNECTED -> TriggerEvent.WIFI_DISCONNECTED
        }
        val effectiveState = liveState.copy(
            connectedWifiSsid = if (transition.event == WifiStateEvent.CONNECTED) transition.ssid else null
        )
        return rules.matchingTriggerViews { rule ->
            if (!rule.enabled || rule.triggerEvent != trigger || rule.isCoolingDown(nowMs)) return@matchingTriggerViews false
            val ssidMatches = TriggerTargetMatcher.wifiTargetMatches(rule.wifiSsid, transition.ssid)
            ssidMatches && matchesRuleConditions(rule, effectiveState, nowMs)
        }
    }

    fun evaluateBluetooth(
        rules: List<Automation>,
        transition: BluetoothDeviceTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = when (transition.event) {
            BluetoothDeviceEvent.CONNECTED -> TriggerEvent.BLUETOOTH_CONNECTED
            BluetoothDeviceEvent.DISCONNECTED -> TriggerEvent.BLUETOOTH_DISCONNECTED
        }
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.triggerEvent == trigger &&
                !rule.isCoolingDown(nowMs) &&
                TriggerTargetMatcher.bluetoothTargetsMatch(rule.bluetoothDeviceAddress, transition.address) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateMedia(
        rules: List<Automation>,
        event: MediaSessionEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> = rules.matchingTriggerViews { rule ->
        rule.enabled &&
            rule.triggerEvent == event.event &&
            event.event in setOf(TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED) &&
            (rule.mediaTriggerPackage.isBlank() || rule.mediaTriggerPackage == event.packageName) &&
            !rule.isCoolingDown(nowMs) &&
            matchesRuleConditions(rule, liveState, nowMs)
    }

    fun evaluateNotification(
        rules: List<Automation>,
        event: TransientNotificationEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> = rules.matchingTriggerViews { rule ->
        rule.enabled &&
            rule.triggerEvent == TriggerEvent.NOTIFICATION_RECEIVED &&
            !rule.isCoolingDown(nowMs) &&
            TriggerTargetMatcher.notificationPackageTargetMatches(rule.notificationAppPackage, event.packageName) &&
            TriggerTargetMatcher.notificationKeywordMatches(rule.notificationKeyword, event.title, "${event.text} ${event.bigText}") &&
            TriggerTargetMatcher.notificationFieldMatches(rule.notificationTitleFilter, rule.notificationTitleMatchMode, event.title) &&
            (rule.notificationMessageFilter.isBlank() ||
                TriggerTargetMatcher.notificationFieldMatches(rule.notificationMessageFilter, rule.notificationMessageMatchMode, event.text) ||
                TriggerTargetMatcher.notificationFieldMatches(rule.notificationMessageFilter, rule.notificationMessageMatchMode, event.bigText)) &&
            matchesRuleConditions(rule, liveState, nowMs)
    }

    fun evaluateNfcTag(
        rules: List<Automation>,
        event: NfcTagScannedEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val normalizedEventId = NfcTagUtils.normalizeTagId(event.tagId)
        if (normalizedEventId.isEmpty()) return emptyList()
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.triggerEvent == TriggerEvent.NFC_TAG_SCANNED &&
                !rule.isCoolingDown(nowMs) &&
                TriggerTargetMatcher.nfcTargetsMatch(rule.nfcTagId, normalizedEventId) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateCall(
        rules: List<Automation>,
        transition: CallTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.triggerEvent == transition.triggerEvent &&
                !rule.isCoolingDown(nowMs) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateSms(
        rules: List<Automation>,
        event: SmsReceivedEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        return rules.matchingTriggerViews { rule ->
            if (!rule.enabled || rule.triggerEvent != TriggerEvent.SMS_RECEIVED || rule.isCoolingDown(nowMs)) {
                return@matchingTriggerViews false
            }

            // 1. Sender matching
            if (!PhoneNumberUtils.matches(rule.smsSenderFilter, event.sender)) {
                return@matchingTriggerViews false
            }

            // 2. Content matching based on smsMatchMode
            val keyword = rule.smsKeyword.trim()
            val contentMatches = when (rule.smsMatchMode) {
                com.flowpilot.app.data.model.SmsMatchMode.ANY -> true
                com.flowpilot.app.data.model.SmsMatchMode.CONTAINS -> {
                    if (keyword.isBlank()) true
                    else event.body.contains(keyword, ignoreCase = true)
                }
                com.flowpilot.app.data.model.SmsMatchMode.EQUALS -> {
                    if (keyword.isBlank()) event.body.isBlank()
                    else event.body.trim().equals(keyword, ignoreCase = true)
                }
                com.flowpilot.app.data.model.SmsMatchMode.STARTS_WITH -> {
                    if (keyword.isBlank()) true
                    else event.body.trim().startsWith(keyword, ignoreCase = true)
                }
                com.flowpilot.app.data.model.SmsMatchMode.REGEX -> {
                    if (keyword.isBlank()) true
                    else SafeRegex.containsMatch(keyword, event.body)
                }
            }
            if (!contentMatches) return@matchingTriggerViews false

            // 3. Environmental conditions
            matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluate(
        rules: List<Automation>,
        event: AppEvent,
        pkg: String,
        heldOpenLock: Boolean,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): EvaluationResult {
        val triggerEvent = when (event) {
            AppEvent.OPENED -> TriggerEvent.APP_OPENED
            AppEvent.CLOSED -> TriggerEvent.APP_CLOSED
        }

        val matching = rules.matchingTriggerViews { r ->
            r.enabled &&
                r.triggerEvent == triggerEvent &&
                r.appPackage == pkg &&
                !r.isCoolingDown(nowMs) &&
                matchesRuleConditions(r, liveState, nowMs)
        }

        val toExecute = when (event) {
            AppEvent.OPENED -> if (heldOpenLock) emptyList() else matching
            AppEvent.CLOSED -> matching
        }

        return EvaluationResult(toExecute = toExecute, matched = matching)
    }

    fun evaluateFlip(
        rules: List<Automation>,
        event: FlipEvent,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = when (event) {
            FlipEvent.FLIPPED_DOWN -> TriggerEvent.DEVICE_FLIPPED_DOWN
            FlipEvent.FLIPPED_UP -> TriggerEvent.DEVICE_FLIPPED_UP
        }
        return rules.matchingTriggerViews { rule ->
            if (!rule.enabled || rule.triggerEvent != trigger || rule.isCoolingDown(nowMs)) return@matchingTriggerViews false
            // If screen is off and rule does not permit screen-off evaluation, filter out
            if (liveState.isScreenOn == false && !rule.flipScreenOffDetection) return@matchingTriggerViews false
            matchesRuleConditions(rule, liveState, nowMs)
        }
    }

    fun evaluateGeofence(
        rules: List<Automation>,
        transition: GeofenceTransition,
        liveState: LiveSystemState = LiveSystemState(),
        nowMs: Long = System.currentTimeMillis(),
    ): List<Automation> {
        val trigger = when (transition.event) {
            GeofenceEvent.ENTER -> TriggerEvent.GEOFENCE_ENTER
            GeofenceEvent.EXIT -> TriggerEvent.GEOFENCE_EXIT
        }
        return rules.matchingTriggerViews { rule ->
            rule.enabled &&
                rule.id == transition.automationId &&
                (transition.triggerIndex == null || rule.matchedTriggerIndex == transition.triggerIndex) &&
                (transition.executionRevision == null || rule.executionRevision == transition.executionRevision) &&
                rule.triggerEvent == trigger &&
                !rule.isCoolingDown(nowMs) &&
                matchesRuleConditions(rule, liveState, nowMs)
        }
    }
}
