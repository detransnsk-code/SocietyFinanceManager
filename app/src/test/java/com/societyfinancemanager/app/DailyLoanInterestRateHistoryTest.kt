package com.societyfinancemanager.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DailyLoanInterestRateHistoryTest {
    @Test
    fun appliesRateChangesOnTheirEffectiveDate() {
        val result = DailyLoanInterestCalculator.accruedInterestWithRateHistoryPaise(
            100_000L,
            LocalDate.parse("2026-01-01"),
            LocalDate.parse("2026-01-11"),
            listOf(
                LoanInterestRateChange(LocalDate.parse("2026-01-01"), "36.5"),
                LoanInterestRateChange(LocalDate.parse("2026-01-06"), "73")
            )
        )
        assertEquals(1_500L, result)
    }

    @Test
    fun appliesPrincipalReductionOnItsEffectiveDate() {
        val result = DailyLoanInterestCalculator.accruedInterestWithRateHistoryPaise(
            100_000L,
            LocalDate.parse("2026-01-01"),
            LocalDate.parse("2026-01-11"),
            listOf(LoanInterestRateChange(LocalDate.parse("2026-01-01"), "36.5")),
            listOf(PrincipalReduction(LocalDate.parse("2026-01-06"), 50_000L))
        )
        assertEquals(750L, result)
    }

    @Test
    fun rejectsMissingOpeningRate() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyLoanInterestCalculator.accruedInterestWithRateHistoryPaise(
                100_000L,
                LocalDate.parse("2026-01-01"),
                LocalDate.parse("2026-01-11"),
                listOf(LoanInterestRateChange(LocalDate.parse("2026-01-02"), "12"))
            )
        }
    }

    @Test
    fun rejectsPrincipalReductionBeyondBalance() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyLoanInterestCalculator.accruedInterestWithRateHistoryPaise(
                100_000L,
                LocalDate.parse("2026-01-01"),
                LocalDate.parse("2026-01-11"),
                listOf(LoanInterestRateChange(LocalDate.parse("2026-01-01"), "12")),
                listOf(PrincipalReduction(LocalDate.parse("2026-01-05"), 100_001L))
            )
        }
    }
}
