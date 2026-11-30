package com.rehealth.genie.ui

import com.rehealth.genie.network.dto.BehaviorRecordDto
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeBehaviorVisibilityTest {
    @Test
    fun loadingDoesNotCreateAnEmptyCardAndRefreshRetainsTodaysRecord() {
        val day = LocalDate.of(2026, 11, 30)
        val pending = BehaviorRecordUiState(date = day, isLoading = true)
        assertFalse(pending.hasVisibleCard(day))
        assertFalse(pending.copy(isLoading = false, confirmed = true).hasVisibleCard(day))
        assertFalse(pending.copy(isLoading = false, error = "unavailable").hasVisibleCard(day))
        val known = pending.copy(records = listOf(BehaviorRecordDto(id = "example")))
        assertTrue(known.hasVisibleCard(day))
        assertFalse(known.hasVisibleCard(day.plusDays(1)))
        assertTrue(pending.copy(isUploading = true).hasVisibleCard(day))
    }
}
