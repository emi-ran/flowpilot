package com.flowpilot.app.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import com.flowpilot.app.data.model.MobileNetworkType

data class MobileNetworkTransition(val from: MobileNetworkType, val to: MobileNetworkType)

/** DisplayInfo includes the carrier-reported NSA override; raw NR represents SA.
 * Unknown, IWLAN and non-cellular technologies never become network transitions.
 */
@RequiresApi(Build.VERSION_CODES.S)
@Suppress("DEPRECATION")
internal fun classifyMobileNetwork(network: Int, overrideType: Int): MobileNetworkType? = when (network) {
    TelephonyManager.NETWORK_TYPE_NR -> MobileNetworkType.FIVE_G_SA
    TelephonyManager.NETWORK_TYPE_LTE -> when (overrideType) {
        TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
        TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE,
        TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> MobileNetworkType.FIVE_G_NSA
        else -> MobileNetworkType.FOUR_G
    }
    TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
    TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT,
    TelephonyManager.NETWORK_TYPE_IDEN, TelephonyManager.NETWORK_TYPE_GSM -> MobileNetworkType.TWO_G
    TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_EVDO_0,
    TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B,
    TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
    TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSPAP,
    TelephonyManager.NETWORK_TYPE_EHRPD, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> MobileNetworkType.THREE_G
    else -> null
}

/**
 * One generation per subscription binding, including A → B → A. Old callbacks
 * cannot seed the new SIM. Duplicate samples never extend the stability window.
 */
internal class MobileNetworkReducer {
    private data class Pending(val type: MobileNetworkType, val since: Long)
    private var previous: MobileNetworkType? = null
    private var pending: Pending? = null
    private var generation = 0L

    fun reset(): Long {
        previous = null
        pending = null
        return ++generation
    }

    fun offer(token: Long, current: MobileNetworkType?, nowMs: Long) {
        if (token != generation) return
        // An unknown reading (no service, IWLAN) keeps the last known type, so a
        // handoff across a coverage gap still fires once a type is readable again.
        if (current == null || current == previous) {
            pending = null
        } else if (pending == null || pending?.type != current) {
            pending = Pending(current, nowMs)
        }
    }

    fun settle(nowMs: Long): MobileNetworkTransition? {
        val reading = pending ?: return null
        if (nowMs - reading.since < 2_000L) return null
        pending = null
        val old = previous
        previous = reading.type
        if (old == null) return null
        return MobileNetworkTransition(old, reading.type)
    }
}

/**
 * Callbacks and the existing engine loop share the main dispatcher. Only an
 * enabled rule registers listeners. No extra timers, modem polling or wake locks.
 */
internal class MobileNetworkTracker(private val context: Context) {
    private val supported by lazy { isSupported(context) }
    private var listener: Api31? = null
    private var retryAfter = 0L

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !supported) return
        val now = SystemClock.elapsedRealtime()
        if (now < retryAfter) return
        // Demand is reconciled twice per second. Avoid binder calls on the idle path.
        if (listener?.healthy == true) return
        stop()
        if (hasPermission(context)) {
            val tracker = Api31(context)
            if (tracker.start()) {
                listener = tracker
                return
            }
        }
        retryAfter = now + 5_000L
    }

    fun drainTransition(): MobileNetworkTransition? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listener?.drain() else null

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listener?.stop()
        listener = null
        retryAfter = 0L
    }

    companion object {
        fun isSupported(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

        private fun hasPermission(context: Context) =
            context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31(private val context: Context) {
        private val manager = context.getSystemService(TelephonyManager::class.java)
        private val reducer = MobileNetworkReducer()
        private var scopedManager: TelephonyManager? = null
        private var scopedCallback: TelephonyCallback? = null
        private var subscriptionId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
        var healthy = false
            private set

        private val subscriptionCallback = object : TelephonyCallback(), TelephonyCallback.ActiveDataSubscriptionIdListener {
            override fun onActiveDataSubscriptionIdChanged(subId: Int) {
                if (healthy) bind(subId)
            }
        }

        fun start(): Boolean {
            val tm = manager ?: return false
            healthy = true
            try {
                tm.registerTelephonyCallback(context.mainExecutor, subscriptionCallback)
                bind(SubscriptionManager.getActiveDataSubscriptionId())
            } catch (e: RuntimeException) {
                registrationFailed(e)
            }
            return healthy
        }

        private fun bind(subId: Int) {
            if (subId == subscriptionId && scopedCallback != null) return
            val token = clearScoped()
            subscriptionId = subId
            if (!SubscriptionManager.isValidSubscriptionId(subId)) return
            try {
                val tm = checkNotNull(manager).createForSubscriptionId(subId)
                val callback = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                    override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                        if (!healthy) return
                        val type = classifyMobileNetwork(info.networkType, info.overrideNetworkType)
                        reducer.offer(token, type, SystemClock.elapsedRealtime())
                    }
                }
                scopedManager = tm
                scopedCallback = callback
                tm.registerTelephonyCallback(context.mainExecutor, callback)
            } catch (e: RuntimeException) {
                registrationFailed(e)
            }
        }

        private fun registrationFailed(e: RuntimeException) {
            Log.w("FlowPilotMobileNetwork", "Registration failed (${e.javaClass.simpleName})")
            stop()
        }

        fun drain(): MobileNetworkTransition? {
            val transition = reducer.settle(SystemClock.elapsedRealtime()) ?: return null
            if (!hasPermission(context)) {
                stop()
                return null
            }
            // The active-SIM callback can race the old SIM's last display update.
            val current = SubscriptionManager.getActiveDataSubscriptionId()
            if (current != subscriptionId) {
                bind(current)
                return null
            }
            return transition
        }

        private fun clearScoped(): Long {
            val token = reducer.reset()
            scopedCallback?.let { cb -> runCatching { scopedManager?.unregisterTelephonyCallback(cb) } }
            scopedCallback = null
            scopedManager = null
            return token
        }

        fun stop() {
            if (!healthy) return
            healthy = false
            clearScoped()
            runCatching { manager?.unregisterTelephonyCallback(subscriptionCallback) }
        }
    }
}
