package com.flowpilot.app.engine

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.flowpilot.app.permission.CapabilityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.LinkedHashMap

/**
 * Transient notification event abstraction. Never persists raw text/title/body.
 */
data class TransientNotificationEvent(
    val packageName: String,
    val postTime: Long,
    val key: String,
    val title: String,
    /** Primary notification text; does not include [bigText]. */
    val text: String,
    val bigText: String = "",
    /** Resolved application label, falling back to [packageName]. */
    val appLabel: String = "",
)

/**
 * Pure deduplication helper for notifications to ensure unit-testability without Android framework classes.
 */
class NotificationDeduplicator(private val ttlMs: Long = 60_000L, private val maxEntries: Int = 200) {
    private val recentKeys = LinkedHashMap<String, Entry>(maxEntries)

    @Synchronized
    fun shouldProcess(key: String, postTime: Long, currentTime: Long = System.currentTimeMillis()): Boolean {
        trim(currentTime)
        val lastSeen = recentKeys[key]
        if (lastSeen != null && postTime <= lastSeen.postTime) {
            return false
        }
        recentKeys[key] = Entry(postTime = postTime, seenAt = currentTime)
        while (recentKeys.size > maxEntries) {
            recentKeys.entries.iterator().apply {
                next()
                remove()
            }
        }
        return true
    }

    @Synchronized
    fun clear() {
        recentKeys.clear()
    }

    private fun trim(currentTime: Long) {
        val oldestAllowed = currentTime - ttlMs
        val iterator = recentKeys.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.seenAt < oldestAllowed) {
                iterator.remove()
            }
        }
    }

    private data class Entry(val postTime: Long, val seenAt: Long)
}

/**
 * Throttles listener rebind requests. The system can leave an allowed listener unbound after
 * an APK update or an OEM process kill; retrying too often is wasteful, but never retrying
 * leaves notification rules silently dead until the user toggles access.
 */
internal class NotificationListenerRebindGate(
    private val baseIntervalMs: Long = 30_000L,
    private val maxIntervalMs: Long = 300_000L,
) {
    private var lastAttemptMs: Long? = null
    private var consecutiveAttempts: Int = 0

    @Synchronized
    fun shouldAttempt(
        connected: Boolean,
        accessGranted: Boolean,
        nowMs: Long,
        force: Boolean = false,
    ): Boolean {
        if (connected || !accessGranted) return false
        val last = lastAttemptMs
        if (last != null) {
            val requiredInterval = if (force) FORCE_COOLDOWN_MS else currentIntervalMs()
            if (nowMs - last < requiredInterval) return false
        }
        if (force) {
            consecutiveAttempts = 0
        }
        lastAttemptMs = nowMs
        consecutiveAttempts++
        return true
    }

    @Synchronized
    fun reset() {
        lastAttemptMs = null
        consecutiveAttempts = 0
    }

    private fun currentIntervalMs(): Long {
        if (consecutiveAttempts <= 1) return baseIntervalMs
        val shift = (consecutiveAttempts - 1).coerceAtMost(10)
        val scaled = baseIntervalMs.shl(shift)
        return if (scaled <= 0L || scaled > maxIntervalMs) maxIntervalMs else scaled
    }

    private companion object {
        const val FORCE_COOLDOWN_MS = 2_000L
    }
}

/**
 * Tracks active [FlowPilotNotificationListener] instances by identity so an older instance's
 * delayed [FlowPilotNotificationListener.onDestroy] cannot clobber [FlowPilotNotificationListener.isConnected]
 * after a replacement instance has already connected.
 */
internal class NotificationListenerConnectionTracker {
    private val activeTokens = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
    private var latest: Any? = null

    @Synchronized
    fun onConnected(token: Any): Boolean {
        activeTokens.add(token)
        latest = token
        return true
    }

    @Synchronized
    fun onDisconnected(token: Any): Boolean {
        activeTokens.remove(token)
        if (latest === token) latest = activeTokens.firstOrNull()
        return activeTokens.isNotEmpty()
    }

    @Synchronized
    fun isConnected(): Boolean = activeTokens.isNotEmpty()

    /** The most recently connected live instance, or null when none is connected. */
    @Synchronized
    fun current(): Any? = latest

    @Synchronized
    fun clear() {
        activeTokens.clear()
        latest = null
    }
}

/** Minimal identity of an active notification: never carries title or text. */
internal data class ActiveNotificationRef(val key: String, val packageName: String)

/**
 * Pure selection of which notification keys a dismiss action must cancel.
 * THIS targets only the triggering key; ALL_FROM_PACKAGE targets every active notification of the
 * triggering package plus the triggering key (cancelling an already-removed key is harmless).
 */
internal fun selectNotificationKeysToDismiss(
    scope: com.flowpilot.app.data.model.NotificationDismissScope,
    triggerKey: String,
    triggerPackage: String,
    active: List<ActiveNotificationRef>,
): List<String> {
    if (triggerKey.isBlank()) return emptyList()
    return when (scope) {
        com.flowpilot.app.data.model.NotificationDismissScope.THIS -> listOf(triggerKey)
        com.flowpilot.app.data.model.NotificationDismissScope.ALL_FROM_PACKAGE ->
            if (triggerPackage.isBlank()) {
                listOf(triggerKey)
            } else {
                (listOf(triggerKey) + active.filter { it.packageName == triggerPackage }.map { it.key }).distinct()
            }
    }
}

/**
 * Pure helper: FlowPilot release and debug builds can run side by side and each posts an
 * ongoing engine notification. A listener must ignore both so a rule with no app filter cannot
 * speak its own status notification (or the sibling build's) back to the user.
 */
internal fun isFlowPilotNotificationPackage(candidate: String, listenerPackage: String): Boolean {
    val base = listenerPackage.removeSuffix(".debug")
    return candidate == listenerPackage || candidate == base || candidate == "$base.debug"
}

/**
 * HyperOS posts silent, ongoing volume/headphone notifications from this system package.
 * They carry no user-facing content, so an unfiltered notification rule must not treat a
 * volume-key press as an incoming notification.
 */
internal fun isIgnoredSystemNotificationPackage(candidate: String): Boolean =
    candidate == "com.miui.misound"

internal fun isIgnoredNotificationPackage(candidate: String, listenerPackage: String): Boolean =
    isFlowPilotNotificationPackage(candidate, listenerPackage) || isIgnoredSystemNotificationPackage(candidate)

/**
 * Listens for posted notifications to trigger rules matching user-configured app & keyword.
 * Never persists or logs sensitive notification content.
 */
class FlowPilotNotificationListener : NotificationListenerService() {

    private var lastWatchdogCheckMs = 0L
    @Volatile
    private var isDestroyed = false
    private val intakeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        checkWatchdog()
        if (isDestroyed || sbn == null) return
        if (!isConnected) {
            markConnected(this)
        }
        val pkg = sbn.packageName ?: return
        // Ignore own, sibling-build, and system volume UI notifications to prevent trigger loops/noise.
        if (isIgnoredNotificationPackage(pkg, packageName)) return

        val key = sbn.key ?: "${pkg}_${sbn.id}_${sbn.postTime}"
        val postTime = sbn.postTime

        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras?.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        intakeScope.launch {
            // Label lookup is a binder call; keep it off the notification callback thread.
            val event = TransientNotificationEvent(
                packageName = pkg,
                postTime = postTime,
                key = key,
                title = title,
                text = text,
                bigText = bigText,
                appLabel = resolveAppLabel(pkg),
            )
            try {
                if (AutomationService.enqueueNotificationIfEngineEnabled(applicationContext, event)) {
                    AutomationService.reconcileEnabled(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Notification intake failed (${e.javaClass.simpleName})")
            }
        }
    }

    private fun resolveAppLabel(packageName: String): String = try {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    } catch (_: Throwable) {
        packageName
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isDestroyed = false
        markConnected(this)
        checkWatchdog(force = true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        val stillConnected = markDisconnected(this)
        EngineWake.wake()
        // In-flight intake jobs only resolve a label and enqueue; let them finish so events are not lost.
        if (!stillConnected) {
            val appContext = applicationContext
            rebindScope.launch {
                delay(1_000L)
                ensureBound(appContext)
            }
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        markDisconnected(this)
        intakeScope.cancel()
        super.onDestroy()
    }

    private fun checkWatchdog(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (force || now - lastWatchdogCheckMs > 60_000L) {
            lastWatchdogCheckMs = now
            intakeScope.launch {
                try {
                    AutomationService.reconcileEnabled(applicationContext)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {}
            }
        }
    }

    companion object {
        private const val TAG = "FlowPilotNotification"

        @Volatile
        var isConnected: Boolean = false
            private set

        internal const val MAX_EVENT_AGE_MS = 2 * 60 * 1000L
        internal const val MAX_QUEUE_SIZE = 100

        private val queueLock = Any()
        private val eventQueue = ArrayDeque<TransientNotificationEvent>(MAX_QUEUE_SIZE)
        private val rebindGate = NotificationListenerRebindGate()
        private val connectionTracker = NotificationListenerConnectionTracker()
        private val rebindScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val deduplicator = NotificationDeduplicator()

        private fun markConnected(instance: FlowPilotNotificationListener) {
            isConnected = connectionTracker.onConnected(instance)
            rebindGate.reset()
        }

        private fun markDisconnected(instance: FlowPilotNotificationListener): Boolean {
            val stillConnected = connectionTracker.onDisconnected(instance)
            isConnected = stillConnected
            return stillConnected
        }

        /** Active notification identities (key + package only), or null when no listener is connected. */
        internal fun activeNotificationRefs(): List<ActiveNotificationRef>? {
            val listener = connectionTracker.current() as? FlowPilotNotificationListener ?: return null
            return try {
                listener.activeNotifications?.mapNotNull { sbn ->
                    val key = sbn.key ?: return@mapNotNull null
                    ActiveNotificationRef(key, sbn.packageName.orEmpty())
                }.orEmpty()
            } catch (_: SecurityException) {
                null
            }
        }

        /**
         * Cancels the given notification keys through the connected listener.
         * Returns false when no listener is connected. Keys are never logged.
         */
        internal fun cancelNotificationKeys(keys: List<String>): Boolean {
            val listener = connectionTracker.current() as? FlowPilotNotificationListener ?: return false
            if (keys.isEmpty()) return true
            if (keys.size == 1) listener.cancelNotification(keys.first()) else listener.cancelNotifications(keys.toTypedArray())
            return true
        }

        /**
         * Asks the system to bind this listener when access is granted but the process is not
         * connected (observed on HyperOS after an in-place update). Safe to call repeatedly;
         * requests are throttled and ignored while the listener is live.
         */
        fun ensureBound(
            context: Context,
            nowMs: Long = SystemClock.elapsedRealtime(),
            force: Boolean = false,
        ): Boolean {
            if (isConnected) return true
            val accessGranted = CapabilityManager(context).hasNotificationListenerAccess()
            if (!rebindGate.shouldAttempt(isConnected, accessGranted, nowMs, force = force)) return false
            return try {
                Log.i(TAG, "Listener not bound; requesting system rebind")
                NotificationListenerService.requestRebind(ComponentName(context, FlowPilotNotificationListener::class.java))
                true
            } catch (_: Throwable) {
                Log.w(TAG, "Listener rebind request failed")
                false
            }
        }

        fun enqueueIfEnabled(engineEnabled: Boolean, event: TransientNotificationEvent): Boolean = synchronized(queueLock) {
            if (!engineEnabled || eventQueue.size >= MAX_QUEUE_SIZE ||
                !deduplicator.shouldProcess(event.key, event.postTime)) return false
            eventQueue.addLast(event)
            EngineWake.wake()
            true
        }

        fun drainEvents(currentTime: Long = System.currentTimeMillis()): List<TransientNotificationEvent> = synchronized(queueLock) {
            var dropped = 0
            val accepted = buildList {
                while (eventQueue.isNotEmpty()) {
                    val event = eventQueue.removeFirst()
                    if (event.postTime <= currentTime && event.postTime >= currentTime - MAX_EVENT_AGE_MS) {
                        add(event)
                    } else {
                        dropped++
                    }
                }
            }
            logDroppedTransientEvents(TAG, dropped)
            accepted
        }

        fun clearTransientState() = synchronized(queueLock) {
            eventQueue.clear()
            deduplicator.clear()
            rebindGate.reset()
        }
    }
}
