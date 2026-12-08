package com.societyfinancemanager.app

import java.math.BigDecimal
import java.math.RoundingMode

/** Calculates the compulsory 10% loan-sanction share deduction at paise precision. */
internal object LoanShareDeductionCalculator {
    private val SHARE_RATE = BigDecimal("0.10")

    fun calculateShareDeductionPaise(sanctionedPrincipalPaise: Long): Long {
        require(sanctionedPrincipalPaise > 0L) { "Sanctioned principal must be greater than zero." }
        return BigDecimal.valueOf(sanctionedPrincipalPaise)
            .multiply(SHARE_RATE)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }
}
