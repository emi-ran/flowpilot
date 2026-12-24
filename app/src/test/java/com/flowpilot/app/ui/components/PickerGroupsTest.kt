package com.flowpilot.app.ui.components

import android.content.Context
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.TriggerEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PickerGroupsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun <T> values(groups: List<PickerCategoryGroup<T>>, query: String = ""): List<T> =
        pickerResults(context, groups, query).flatMap { section -> section.rows.flatMap { row -> row.items.map { it.value } } }

    private fun <T> firstRow(groups: List<PickerCategoryGroup<T>>, query: String): PickerRow<T> =
        pickerResults(context, groups, query).first().rows.first()

    @Test
    fun everyTriggerAppearsExactlyOnce() =
        assertEquals(TriggerEvent.entries.sorted(), values(triggerPickerGroups(context)).sorted())

    @Test
    fun everyActionAppearsExactlyOnce() {
        // Variable and rule-switching actions are edited through their own flow, not this picker.
        val offered = ActionType.entries - setOf(ActionType.SET_VARIABLE, ActionType.SET_RULE_ENABLED)
        assertEquals(offered.sorted(), values(actionPickerGroups(context)).sorted())
    }

    @Test
    fun everyConditionAppearsExactlyOnce() =
        assertEquals(ConditionType.entries.sorted(), values(conditionPickerGroups(context)).sorted())

    @Test
    fun everySubjectIsOneRowWithItsVariantsInOrder() {
        fun <T> shown(groups: List<PickerCategoryGroup<T>>) = pickerResults(context, groups, "")
            .flatMap { it.rows }
            .mapNotNull { row -> row.subject?.let { it to row.items.map { item -> item.value as Any } } }
        val shown = shown(triggerPickerGroups(context)) + shown(actionPickerGroups(context)) + shown(conditionPickerGroups(context))
        assertEquals(pickerSubjects.map { it.id }.sorted(), shown.map { it.first.id }.sorted())
        shown.forEach { (subject, values) -> assertEquals(subject.variants.map { it.value }, values) }
    }

    @Test
    fun everyKeywordStillFindsItsEntry() {
        fun <T> check(groups: List<PickerCategoryGroup<T>>) = groups.flatMap { it.items }.forEach { item ->
            item.keywords.forEach { keyword ->
                val subject = pickerSubjects.firstOrNull { s -> s.variants.any { it.value == item.value } }
                val found = values(groups, keyword).any { value ->
                    value == item.value || subject?.variants?.any { it.value == value } == true
                }
                assertTrue("$keyword -> ${item.value}", found)
            }
        }
        check(triggerPickerGroups(context))
        check(actionPickerGroups(context))
        check(conditionPickerGroups(context))
    }

    @Test
    fun namingOneVariantGoesStraightToIt() {
        assertDirect(actionPickerGroups(context), "wifi off", ActionType.WIFI_OFF)
        assertDirect(actionPickerGroups(context), "wifi on", ActionType.WIFI_ON)
        assertDirect(actionPickerGroups(context), "toggle wi-fi", ActionType.WIFI_TOGGLE)
        assertDirect(triggerPickerGroups(context), "wifi off", TriggerEvent.WIFI_DISABLED)
        assertDirect(conditionPickerGroups(context), "wifi off", ConditionType.WIFI_DISABLED)
        assertDirect(triggerPickerGroups(context), "bluetooth off", TriggerEvent.BLUETOOTH_OFF)
        assertDirect(triggerPickerGroups(context), "wifi disconnected", TriggerEvent.WIFI_DISCONNECTED)
        assertDirect(conditionPickerGroups(context), "wifi disconnected", ConditionType.WIFI_DISCONNECTED)
    }

    @Test
    fun namingTheSubjectShowsAllItsVariants() {
        val row = firstRow(actionPickerGroups(context), "wifi")
        assertEquals("a_wifi", row.subject?.id)
        assertEquals(listOf(ActionType.WIFI_ON, ActionType.WIFI_OFF, ActionType.WIFI_TOGGLE), row.items.map { it.value })
    }

    @Test
    fun wifiAndBluetoothAreOneRowWithTwoPairs() {
        listOf("t_wifi", "t_bluetooth", "c_wifi", "c_bluetooth").forEach { id ->
            assertEquals(id, listOf(2, 2), pickerSubjects.single { it.id == id }.segments.map { it.variants.size })
        }
    }

    @Test
    fun eitherIsOfferedOnlyForTriggerPairs() {
        val withEither = pickerSubjects.filter { subject -> subject.segments.any { it.either } }
        assertTrue(withEither.all { it.id.startsWith("t_") })
        assertTrue(withEither.flatMap { it.segments }.all { it.variants.size == 2 })
        assertEquals(
            listOf("t_battery_level", "t_call", "t_light", "t_media", "t_ringer"),
            pickerSubjects.filter { it.id.startsWith("t_") && it !in withEither }.map { it.id }.sorted(),
        )
    }

    @Test
    @Config(qualifiers = "tr")
    fun turkishSearchGoesStraightToTheVariant() {
        assertDirect(actionPickerGroups(context), "wifi kapat", ActionType.WIFI_OFF)
        assertDirect(actionPickerGroups(context), "wifi aç", ActionType.WIFI_ON)
        assertDirect(actionPickerGroups(context), "wifi durumunu değiştir", ActionType.WIFI_TOGGLE)
        assertEquals("a_wifi", firstRow(actionPickerGroups(context), "wifi").subject?.id)
    }

    private fun <T> assertDirect(groups: List<PickerCategoryGroup<T>>, query: String, expected: T) {
        val row = firstRow(groups, query)
        assertEquals(query, listOf(expected), row.items.map { it.value })
        assertEquals(query, null, row.subject)
    }
}
