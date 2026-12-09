package com.societyfinancemanager.app

import java.math.BigDecimal
import java.math.RoundingMode

/** One annual dividend percentage applied once to the qualifying year-opening share balance. */
data class AnnualShareDividend(
    val qualifyingBalancePaise: Long,
    val annualRatePercent: String,
    val dividendPaise: Long
)

object AnnualShareDividendCalculator {
    fun calculate(qualifyingBalancePaise: Long, annualRatePercent: String): AnnualShareDividend {
        require(qualifyingBalancePaise >= 0L) { "Qualifying share balance cannot be negative." }
        val rate = BigDecimal(annualRatePercent.trim())
        require(rate >= BigDecimal.ZERO && rate <= BigDecimal("100")) {
            "Annual dividend rate must be between 0 and 100."
        }
        val dividend = BigDecimal.valueOf(qualifyingBalancePaise)
            .multiply(rate)
            .divide(BigDecimal("100"), 0, RoundingMode.HALF_UP)
            .longValueExact()
        return AnnualShareDividend(
            qualifyingBalancePaise = qualifyingBalancePaise,
            annualRatePercent = rate.stripTrailingZeros().toPlainString(),
            dividendPaise = dividend
        )
    }
}

/** Dated annual-rate entry shared by loan and society share-rate histories. */
data class ShareInterestRate(
    val effectiveFrom: java.time.LocalDate,
    val annualRatePercent: String
)
