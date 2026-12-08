package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class DailyLoanInterestCalculatorTest {

    @Test
    fun calculatesFullYearAtAct365Fixed() {
        // ₹1,00,000 × 12% × 365 / 36500 = ₹12,000.
        assertEquals(
            1_200_000L,
            DailyLoanInterestCalculator.accruedInterestPaise(
                10_000_000L,
                "12",
                LocalDate.parse("2025-01-01"),
                LocalDate.parse("2026-01-01")
            )
        )
    }

    @Test
    fun reducesPrincipalFromEffectivePaymentDate() {
        // At 36.5%, daily interest is 0.1%: 10 days on ₹1,000 + 10 days on ₹500.
        assertEquals(
            1_500L,
            DailyLoanInterestCalculator.accruedInterestPaise(
                100_000L,
                "36.5",
                LocalDate.parse("2025-01-01"),
                LocalDate.parse("2025-01-21"),
                listOf(PrincipalReduction(LocalDate.parse("2025-01-11"), 50_000L))
            )
        )
    }

    @Test
    fun reductionOnStartDateAppliesBeforeAccrual() {
        assertEquals(
            500L,
            DailyLoanInterestCalculator.accruedInterestPaise(
                100_000L,
                "36.5",
                LocalDate.parse("2025-01-01"),
                LocalDate.parse("2025-01-11"),
                listOf(PrincipalReduction(LocalDate.parse("2025-01-01"), 50_000L))
            )
        )
    }

    @Test
    fun rejectsReductionsAboveOutstandingPrincipal() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyLoanInterestCalculator.accruedInterestPaise(
                100L,
                "12",
                LocalDate.parse("2025-01-01"),
                LocalDate.parse("2025-02-01"),
                listOf(PrincipalReduction(LocalDate.parse("2025-01-10"), 101L))
            )
        }
    }

    @Test
    fun rejectsReductionOutsideCalculationPeriod() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyLoanInterestCalculator.accruedInterestPaise(
                100L,
                "12",
                LocalDate.parse("2025-01-01"),
                LocalDate.parse("2025-02-01"),
                listOf(PrincipalReduction(LocalDate.parse("2025-02-01"), 10L))
            )
        }
    }

    @Test
    fun rejectsEndDateBeforeStartDate() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyLoanInterestCalculator.accruedInterestPaise(
                100L,
                "12",
                LocalDate.parse("2025-02-01"),
                LocalDate.parse("2025-01-01")
            )
        }
    }
}
