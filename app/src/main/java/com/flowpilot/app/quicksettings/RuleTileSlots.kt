package com.flowpilot.app.quicksettings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Maps the fixed pool of rule tiles to rule ids. A tile component is disabled until a rule is
 * assigned to it, so unused slots never show up in the Quick Settings editor.
 */
object RuleTileSlots {

    const val COUNT = 10

    private val services: List<Class<out RuleTileService>> = listOf(
        RuleTile1::class.java, RuleTile2::class.java, RuleTile3::class.java, RuleTile4::class.java,
        RuleTile5::class.java, RuleTile6::class.java, RuleTile7::class.java, RuleTile8::class.java,
        RuleTile9::class.java, RuleTile10::class.java,
    )

    fun component(context: Context, slot: Int): ComponentName = ComponentName(context, services[slot])

    fun ruleId(context: Context, slot: Int): String? = prefs(context).getString(key(slot), null)

    fun slotOf(context: Context, ruleId: String): Int? = (0 until COUNT).firstOrNull { ruleId(context, it) == ruleId }

    fun freeSlot(context: Context): Int? = (0 until COUNT).firstOrNull { ruleId(context, it) == null }

    fun icon(context: Context, slot: Int): String = prefs(context).getString(iconKey(slot), null) ?: RuleTileIcons.DEFAULT

    fun setIcon(context: Context, slot: Int, icon: String) {
        prefs(context).edit().putString(iconKey(slot), icon).apply()
    }

    /** Gives [slot] to the rule, replacing its current owner. A rule holds at most one slot. */
    @Synchronized
    fun assign(context: Context, slot: Int, ruleId: String, icon: String) {
        slotOf(context, ruleId)?.takeIf { it != slot }?.let { clear(context, it) }
        prefs(context).edit().putString(key(slot), ruleId).putString(iconKey(slot), icon).apply()
        setEnabled(context, slot, true)
    }

    @Synchronized
    fun release(context: Context, ruleId: String) {
        slotOf(context, ruleId)?.let { clear(context, it) }
    }

    /** Frees the slots of rules that no longer exist. */
    @Synchronized
    fun retain(context: Context, ruleIds: Set<String>) {
        for (slot in 0 until COUNT) {
            val owner = ruleId(context, slot) ?: continue
            if (owner !in ruleIds) clear(context, slot)
        }
    }

    private fun clear(context: Context, slot: Int) {
        prefs(context).edit().remove(key(slot)).remove(iconKey(slot)).apply()
        setEnabled(context, slot, false)
    }

    private fun setEnabled(context: Context, slot: Int, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            component(context, slot),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences("rule_tiles", Context.MODE_PRIVATE)

    private fun key(slot: Int) = "slot_$slot"

    private fun iconKey(slot: Int) = "icon_$slot"
}
