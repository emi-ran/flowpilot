package com.flowpilot.app.ui.screens

import com.flowpilot.app.ui.components.optionColumns
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CooldownSettingsTest {
    @Test fun presetValuesSelectTheirCellAndOthersSelectCustom() {
        listOf(0, 1, 5, 15, 60).forEach { assertThat(selectedCooldownPreset(it, customChosen = false)).isEqualTo(it) }
        listOf(30, 1440, INVALID_COOLDOWN).forEach { assertThat(selectedCooldownPreset(it, customChosen = false)).isNull() }
        assertThat(selectedCooldownPreset(5, customChosen = true)).isNull()
    }

    @Test fun customTextIsValidFrom1To1440() {
        assertThat(parseCustomCooldown("1")).isEqualTo(1)
        assertThat(parseCustomCooldown("30")).isEqualTo(30)
        assertThat(parseCustomCooldown("1440")).isEqualTo(1440)
        assertThat(parseCustomCooldown("")).isEqualTo(INVALID_COOLDOWN)
        assertThat(parseCustomCooldown("0")).isEqualTo(INVALID_COOLDOWN)
        listOf("1441", "-1", "+5", "1.5", "99999999999").forEach { assertThat(parseCustomCooldown(it)).isNull() }
    }

    @Test fun sixOptionsFormAGridWithoutAnOrphan() {
        assertThat(optionColumns(6) { true }).isEqualTo(3)
        assertThat(optionColumns(6) { it <= 2 }).isEqualTo(2)
        assertThat(optionColumns(6) { false }).isEqualTo(1)
    }
}
