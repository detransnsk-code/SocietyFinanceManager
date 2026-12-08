package com.societyfinancemanager.app

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Transparent estimate for one full monthly period on the opening principal.
 *
 * Formula: principal (paise) × annual nominal rate (%) ÷ 1200.
 * This is an estimate only. Societies may use daily balances, different day-count
 * conventions, rounding rules, or payment cut-off dates.
 */
object LoanInterestCalculator {
    fun oneMonthInterestPaise(
        principalOutstandingPaise: Long,
        annualInterestRatePercent: String
    ): Long {
        require(principalOutstandingPaise >= 0) { "Outstanding principal cannot be negative." }
        val annualRate = BigDecimal(annualInterestRatePercent.trim())
        require(annualRate >= BigDecimal.ZERO && annualRate <= BigDecimal("100")) {
            "Annual interest rate must be between 0 and 100."
        }
        return BigDecimal.valueOf(principalOutstandingPaise)
            .multiply(annualRate)
            .divide(BigDecimal("1200"), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }
}
