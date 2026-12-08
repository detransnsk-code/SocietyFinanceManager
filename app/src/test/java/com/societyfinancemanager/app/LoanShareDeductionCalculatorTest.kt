package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LoanShareDeductionCalculatorTest {
    @Test fun calculatesTenPercentInPaise() {
        assertEquals(100_000L, LoanShareDeductionCalculator.calculateShareDeductionPaise(1_000_000L))
    }

    @Test fun roundsHalfUpToWholePaise() {
        assertEquals(1L, LoanShareDeductionCalculator.calculateShareDeductionPaise(5L))
        assertEquals(0L, LoanShareDeductionCalculator.calculateShareDeductionPaise(4L))
    }

    @Test fun rejectsNonPositivePrincipal() {
        assertThrows(IllegalArgumentException::class.java) {
            LoanShareDeductionCalculator.calculateShareDeductionPaise(0L)
        }
    }
}
