package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class MonthlyClosingBalanceShareInterestCalculatorTest {
    @Test
    fun calculatesMonthlyInterestOnClosingBalance() {
        val result = MonthlyClosingBalanceShareInterestCalculator.calculate(
            LocalDate.parse("2025-04-01"),
            LocalDate.parse("2025-06-01"),
            listOf(
                ShareBalanceChange(LocalDate.parse("2025-04-10"), 1_000_000L),
                ShareBalanceChange(LocalDate.parse("2025-05-15"), 500_000L)
            ),
            listOf(ShareInterestRate(LocalDate.parse("2025-04-01"), "12"))
        )
        assertEquals(2, result.size)
        assertEquals(1_000_000L, result[0].closingBalancePaise)
        assertEquals(10_000L, result[0].interestPaise)
        assertEquals(1_500_000L, result[1].closingBalancePaise)
        assertEquals(15_000L, result[1].interestPaise)
    }

    @Test
    fun appliesRateChangesFromTheirEffectiveMonth() {
        val result = MonthlyClosingBalanceShareInterestCalculator.calculate(
            LocalDate.parse("2025-04-01"),
            LocalDate.parse("2025-06-01"),
            emptyList(),
            listOf(
                ShareInterestRate(LocalDate.parse("2025-04-01"), "12"),
                ShareInterestRate(LocalDate.parse("2025-05-01"), "6")
            ),
            openingBalancePaise = 1_200_000L
        )
        assertEquals(12_000L, result[0].interestPaise)
        assertEquals(6_000L, result[1].interestPaise)
    }

    @Test
    fun rejectsNegativeBalanceDuringReplay() {
        assertThrows(IllegalArgumentException::class.java) {
            MonthlyClosingBalanceShareInterestCalculator.calculate(
                LocalDate.parse("2025-04-01"),
                LocalDate.parse("2025-05-01"),
                listOf(ShareBalanceChange(LocalDate.parse("2025-04-20"), -1L)),
                listOf(ShareInterestRate(LocalDate.parse("2025-04-01"), "8"))
            )
        }
    }

    @Test
    fun requiresRateEffectiveByFinancialYearStart() {
        assertThrows(IllegalArgumentException::class.java) {
            MonthlyClosingBalanceShareInterestCalculator.calculate(
                LocalDate.parse("2025-04-01"),
                LocalDate.parse("2025-05-01"),
                emptyList(),
                listOf(ShareInterestRate(LocalDate.parse("2025-04-02"), "8"))
            )
        }
    }

    @Test
    fun includesChangesDatedOnLastDayOfMonth() {
        val result = MonthlyClosingBalanceShareInterestCalculator.calculate(
            LocalDate.parse("2025-04-01"),
            LocalDate.parse("2025-05-01"),
            listOf(ShareBalanceChange(LocalDate.parse("2025-04-30"), 1_000_000L)),
            listOf(ShareInterestRate(LocalDate.parse("2025-04-01"), "12"))
        )
        assertEquals(10_000L, result.single().interestPaise)
    }
}
