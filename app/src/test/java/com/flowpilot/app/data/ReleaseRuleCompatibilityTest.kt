package com.flowpilot.app.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.flowpilot.app.data.model.TriggerEvent
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Run a read and an unrelated edit against stored 2.4.0 fields without going through import. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseRuleCompatibilityTest {
    @Test fun existingRulesSurviveReadingEditingAndReopening() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val repo = AutomationRepository(context)
        val rules = stringPreferencesKey("rules")
        val raw = """[
          {"id":"a","name":"Area","enabled":false,"triggerEvent":"GEOFENCE_ENTER",
           "geofenceName":"Saved point","geofenceLatitude":12.5,"geofenceLongitude":23.5,
           "geofenceRadiusMeters":235,"action":"NFC_ON","actions":["NFC_ON"],"createdAt":1},
          {"id":"b","name":"Charging","enabled":true,"triggerEvent":"CHARGER_CONNECTED",
           "action":"NFC_ON","actions":["NFC_ON"],"createdAt":2}
        ]"""
        val previous = repo.rawDataStore.data.first()[rules]
        try {
            repo.rawDataStore.edit { it[rules] = raw }
            val before = repo.automations.first().associateBy { it.id }
            assertThat(before.keys).containsExactly("a", "b")
            val area = before.getValue("a")
            assertThat(area.enabled).isFalse()
            assertThat(area.triggerEvent).isEqualTo(TriggerEvent.GEOFENCE_ENTER)
            assertThat(area.geofenceName).isEqualTo("Saved point")
            assertThat(area.geofenceLatitude).isEqualTo(12.5)
            assertThat(area.geofenceLongitude).isEqualTo(23.5)
            assertThat(area.geofenceRadiusMeters).isEqualTo(235)
            assertThat(repo.rawDataStore.data.first()[rules]).isEqualTo(raw)
            repo.setEnabled("b", false)
            val after = AutomationRepository(context).automations.first().associateBy { it.id }
            assertThat(after.keys).containsExactly("a", "b")
            assertThat(after["a"]).isEqualTo(area)
            assertThat(after.getValue("b").enabled).isFalse()
        } finally {
            repo.rawDataStore.edit { if (previous == null) it.remove(rules) else it[rules] = previous }
        }
    }
}
