package com.flowpilot.app.actions

import android.content.Context
import com.flowpilot.app.engine.EngineWake
import org.json.JSONArray
import org.json.JSONObject

/** A scheduled undo of a variable or rule-enabled change; survives process death. */
data class PendingRevert(
    val kind: Kind,
    /** Variable name, or rule id. */
    val target: String,
    /** Previous variable value (null = was unset) or "true"/"false" for rule enabled state. */
    val previous: String?,
    val dueAtMs: Long,
    /** A missing value denotes a local or legacy revert. A remote request records its token match. */
    val termuxRemoteTokenMatched: Boolean? = null,
) {
    enum class Kind { VARIABLE, RULE_ENABLED }
}

class PendingRevertStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("flowpilot_reverts", Context.MODE_PRIVATE)
    private var cachedRaw: String? = null
    private var cachedList: List<PendingRevert> = emptyList()

    @Synchronized
    fun all(): List<PendingRevert> {
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        if (raw === cachedRaw || raw == cachedRaw) {
            return cachedList
        }
        return try {
            val array = JSONArray(raw)
            val parsed = (0 until array.length()).mapNotNull { i ->
                val o = array.getJSONObject(i)
                val kind = PendingRevert.Kind.entries.firstOrNull { it.name == o.optString("k") } ?: return@mapNotNull null
                PendingRevert(kind, o.getString("t"), if (o.has("p") && !o.isNull("p")) o.getString("p") else null,
                    o.getLong("d"), termuxRemoteTokenMatched = o.opt("termuxAuthorized") as? Boolean)
            }
            cachedRaw = raw
            cachedList = parsed
            parsed
        } catch (_: Exception) {
            cachedRaw = raw
            cachedList = emptyList()
            emptyList()
        }
    }

    /** Replaces an earlier revert for the same target so the original state is what gets restored. */
    @Synchronized
    fun schedule(revert: PendingRevert): Boolean {
        val existing = all()
        val sameTarget = existing.firstOrNull { it.kind == revert.kind && it.target == revert.target }
        val entry = if (sameTarget != null) {
            revert.copy(
                previous = sameTarget.previous,
                // Rescheduling locally must not remove a gate already attached to this revert.
                termuxRemoteTokenMatched = revert.termuxRemoteTokenMatched ?: sameTarget.termuxRemoteTokenMatched,
            )
        } else revert
        val list = existing.filterNot { it.kind == revert.kind && it.target == revert.target } + entry
        if (list.size > MAX_PENDING) return false
        return write(list).also { EngineWake.wake() }
    }

    @Synchronized
    fun cancel(kind: PendingRevert.Kind, target: String) {
        write(all().filterNot { it.kind == kind && it.target == target })
    }

    /** Removes and returns entries due at [nowMs]. */
    @Synchronized
    fun takeDue(nowMs: Long): List<PendingRevert> {
        val list = all()
        val due = list.filter { it.dueAtMs <= nowMs }
        if (due.isNotEmpty()) write(list - due.toSet())
        return due
    }

    private fun write(list: List<PendingRevert>): Boolean {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("k", it.kind.name).put("t", it.target).put("p", it.previous ?: JSONObject.NULL)
                .put("d", it.dueAtMs).put("termuxAuthorized", it.termuxRemoteTokenMatched))
        }
        val encoded = array.toString()
        val committed = prefs.edit().putString(KEY, encoded).commit()
        if (committed) {
            cachedRaw = encoded
            cachedList = list.toList()
        }
        return committed
    }

    companion object {
        private const val KEY = "pending"
        const val MAX_PENDING = 50
    }
}
