package com.flowpilot.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class OptionSegmentsTest {
    @Test fun rowsNeverLeaveAnOrphanCell() {
        assertEquals(2, optionColumns(2) { true })
        assertEquals(3, optionColumns(3) { true })
        assertEquals(2, optionColumns(4) { true })
        assertEquals(5, optionColumns(5) { true })
    }

    @Test fun cellsStackWhenWordsDoNotFit() {
        assertEquals(1, optionColumns(3) { false })
        assertEquals(1, optionColumns(4) { false })
        assertEquals(1, optionColumns(5) { it < 5 })
    }
}
