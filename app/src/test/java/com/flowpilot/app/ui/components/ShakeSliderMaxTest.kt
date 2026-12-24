package com.flowpilot.app.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShakeSliderMaxTest {
    @Test
    fun `slider never offers more than the sensor or the format allows`() {
        assertThat(shakeSliderMax(156.9f, 20f)).isEqualTo(60f)
        assertThat(shakeSliderMax(null, 20f)).isEqualTo(60f)
        assertThat(shakeSliderMax(58.8f, 20f)).isWithin(0.1f).of(49f)
        assertThat(shakeSliderMax(39.2f, 20f)).isEqualTo(32f)
        assertThat(shakeSliderMax(39.2f, 50f)).isEqualTo(50f)
    }
}
