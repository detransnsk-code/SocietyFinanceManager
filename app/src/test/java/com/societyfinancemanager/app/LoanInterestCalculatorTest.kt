package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LoanInterestCalculatorTest {

    @Test
    fun calculatesOneMonthInterestOnOpeningPrincipal() {
        // ₹1,00,000 at 12% p.a. gives ₹1,000 for one full month.
        assertEquals(
            100_000L,
            LoanInterestCalculator.oneMonthInterestPaise(10_000_000L, "12")
        )
    }

    @Test
    fun roundsHalfPaiseUp() {
        // 6 paise × 100% ÷ 1200 = 0.5 paise.
        assertEquals(
            1L,
            LoanInterestCalculator.oneMonthInterestPaise(6L, "100")
        )
    }

    @Test
    fun zeroPrincipalProducesZeroInterest() {
        assertEquals(0L, LoanInterestCalculator.oneMonthInterestPaise(0L, "12"))
    }

    @Test
    fun rejectsNegativePrincipal() {
        assertThrows(IllegalArgumentException::class.java) {
            LoanInterestCalculator.oneMonthInterestPaise(-1L, "12")
        }
    }

    @Test
    fun rejectsRateAboveOneHundredPercent() {
        assertThrows(IllegalArgumentException::class.java) {
            LoanInterestCalculator.oneMonthInterestPaise(10_000L, "100.01")
        }
    }

    @Test
    fun rejectsMalformedRate() {
        assertThrows(NumberFormatException::class.java) {
            LoanInterestCalculator.oneMonthInterestPaise(10_000L, "twelve")
        }
    }
}
