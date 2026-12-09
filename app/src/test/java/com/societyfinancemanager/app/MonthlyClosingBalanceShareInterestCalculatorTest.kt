package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AnnualShareDividendCalculatorTest {
    @Test
    fun appliesOneAnnualPercentageToPreviousYearEndBalance() {
        // ₹50,000 balance at 31 March × 8% = ₹4,000 annual dividend.
        val result = AnnualShareDividendCalculator.calculate(5_000_000L, "8")
        assertEquals(5_000_000L, result.qualifyingBalancePaise)
        assertEquals("8", result.annualRatePercent)
        assertEquals(400_000L, result.dividendPaise)
    }

    @Test
    fun roundsDividendToNearestPaiseHalfUp() {
        val result = AnnualShareDividendCalculator.calculate(1L, "50")
        assertEquals(1L, result.dividendPaise)
    }

    @Test
    fun zeroRateProducesNoDividend() {
        assertEquals(0L, AnnualShareDividendCalculator.calculate(10_000L, "0").dividendPaise)
    }

    @Test
    fun rejectsNegativeBalance() {
        assertThrows(IllegalArgumentException::class.java) {
            AnnualShareDividendCalculator.calculate(-1L, "8")
        }
    }

    @Test
    fun rejectsRateAboveOneHundredPercent() {
        assertThrows(IllegalArgumentException::class.java) {
            AnnualShareDividendCalculator.calculate(10_000L, "101")
        }
    }
}
