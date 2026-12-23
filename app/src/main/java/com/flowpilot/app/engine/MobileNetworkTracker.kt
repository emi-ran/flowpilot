package com.flowpilot.app.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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

/** Commit only settled readings. Initial, unknown and repeated states never fire. */
internal class MobileNetworkReducer {
    private var previous: MobileNetworkType? = null

    fun reset() { previous = null }

    fun commit(current: MobileNetworkType?): MobileNetworkTransition? {
        val old = previous
        previous = current
        if (old == null || current == null || old == current) return null
        return MobileNetworkTransition(old, current)
    }
}

/**
 * Runs on AutomationEngine's main dispatcher. Registers only while an enabled rule
 * demands the trigger. Uses the active DATA subscription, not the default voice SIM
 * or the Wi-Fi/default internet transport. No modem polling or extra wake lock.
 */
class MobileNetworkTracker(private val context: Context) {
    private var listener: Any? = null
    private var retryAfter = 0L

    fun start() {
        if (!isSupported(context) || context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            stop()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (listener != null || SystemClock.elapsedRealtime() < retryAfter) return
            val tracker = Api31(context)
            if (tracker.start()) listener = tracker
            else retryAfter = SystemClock.elapsedRealtime() + 5_000L
        }
    }

    fun drainTransitions(): List<MobileNetworkTransition> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (listener as? Api31)?.drain().orEmpty()
        } else emptyList()

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) (listener as? Api31)?.stop()
        listener = null
        retryAfter = 0L
    }

    companion object {
        fun isSupported(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31(private val context: Context) {
        private val manager = context.getSystemService(TelephonyManager::class.java)
        private val handler = Handler(Looper.getMainLooper())
        private val reducer = MobileNetworkReducer()
        private val transitions = ArrayDeque<MobileNetworkTransition>()
        private var active = false
        private var scopedManager: TelephonyManager? = null
        private var scopedCallback: TelephonyCallback? = null
        private var subscriptionId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
        private var generation = 0L
        private var pending: Runnable? = null
        private var pendingReading: MobileNetworkType? = null
        private var hasPending = false

        private val subscriptionCallback = object : TelephonyCallback(), TelephonyCallback.ActiveDataSubscriptionIdListener {
            override fun onActiveDataSubscriptionIdChanged(subId: Int) {
                if (active) bind(SubscriptionManager.getActiveDataSubscriptionId())
            }
        }

        fun start(): Boolean {
            val tm = manager ?: return false
            active = true
            return try {
                tm.registerTelephonyCallback(context.mainExecutor, subscriptionCallback)
                bind(SubscriptionManager.getActiveDataSubscriptionId())
                true
            } catch (e: Exception) {
                Log.w("FlowPilotMobileNetwork", "Registration failed (${e.javaClass.simpleName})")
                stop()
                false
            }
        }

        private fun bind(subId: Int) {
            if (subId == subscriptionId && scopedCallback != null) return
            clearScoped()
            subscriptionId = subId
            if (!SubscriptionManager.isValidSubscriptionId(subId)) return
            val tm = manager?.createForSubscriptionId(subId) ?: return
            val token = generation
            val callback = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                    if (!active || generation != token) return
                    // A switch can race with the old SIM's callback.
                    if (SubscriptionManager.getActiveDataSubscriptionId() != subscriptionId) return
                    offer(classifyMobileNetwork(telephonyDisplayInfo.networkType, telephonyDisplayInfo.overrideNetworkType), token)
                }
            }
            try {
                tm.registerTelephonyCallback(context.mainExecutor, callback)
                scopedManager = tm
                scopedCallback = callback
            } catch (e: Exception) {
                Log.w("FlowPilotMobileNetwork", "Subscription registration failed (${e.javaClass.simpleName})")
                // Retry once the engine reconciles demand, without a busy registration loop.
                pending = Runnable { if (active && generation == token) bind(SubscriptionManager.getActiveDataSubscriptionId()) }
                handler.postDelayed(pending!!, 5_000L)
            }
        }

        private fun offer(reading: MobileNetworkType?, token: Long) {
            if (hasPending && pendingReading == reading) return
            pending?.let(handler::removeCallbacks)
            hasPending = true
            pendingReading = reading
            pending = Runnable {
                if (!active || generation != token) return@Runnable
                hasPending = false
                pending = null
                if (SubscriptionManager.getActiveDataSubscriptionId() != subscriptionId ||
                    context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return@Runnable
                reducer.commit(reading)?.let {
                    if (transitions.size >= 32) transitions.removeFirst()
                    transitions.addLast(it)
                }
            }
            handler.postDelayed(pending!!, 2_000L)
        }

        fun drain(): List<MobileNetworkTransition> {
            if (SubscriptionManager.getActiveDataSubscriptionId() != subscriptionId ||
                context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                transitions.clear()
            }
            return transitions.toList().also { transitions.clear() }
        }

        private fun clearScoped() {
            generation++
            pending?.let(handler::removeCallbacks)
            pending = null
            hasPending = false
            pendingReading = null
            scopedCallback?.let { cb -> runCatching { scopedManager?.unregisterTelephonyCallback(cb) } }
            scopedCallback = null
            scopedManager = null
            reducer.reset()
            transitions.clear()
        }

        fun stop() {
            active = false
            clearScoped()
            runCatching { manager?.unregisterTelephonyCallback(subscriptionCallback) }
        }
    }
}
