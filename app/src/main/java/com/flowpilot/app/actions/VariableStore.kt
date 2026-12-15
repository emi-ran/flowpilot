package com.flowpilot.app.actions

import android.content.Context
import android.content.SharedPreferences

/**
 * Small persistent key/value store for rule variables (set by [ActionType.SET_VARIABLE],
 * read by the Variable equals condition). Names and values are bounded; nothing is logged.
 */
class VariableStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(name: String): String? = prefs.getString(PREFIX + name, null)

    fun all(): Map<String, String> =
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith(PREFIX) && v is String) k.removePrefix(PREFIX) to v else null }.toMap()

    /** Returns false when the name/value is invalid or the variable limit is reached. */
    fun set(name: String, value: String): Boolean {
        if (!isValidName(name) || value.length > MAX_VALUE_LENGTH) return false
        if (get(name) == null && all().size >= MAX_VARIABLES) return false
        return prefs.edit().putString(PREFIX + name, value).commit()
    }

    fun remove(name: String): Boolean = prefs.edit().remove(PREFIX + name).commit()

    companion object {
        private const val PREFS = "flowpilot_variables"
        private const val PREFIX = "v_"
        const val MAX_VARIABLES = 64
        const val MAX_VALUE_LENGTH = 200
        private val namePattern = Regex("^[A-Za-z0-9_.-]{1,40}$")
        fun isValidName(name: String) = namePattern.matches(name)
    }
}
