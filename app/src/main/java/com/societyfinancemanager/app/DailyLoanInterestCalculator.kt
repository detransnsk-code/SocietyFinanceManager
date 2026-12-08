package com.societyfinancemanager.app

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Daily reducing-balance estimate using the ACT/365 Fixed convention.
 *
 * The date interval is [startDate, endDateExclusive). Principal reductions take
 * effect on their effective date, so interest accrues on the old balance up to
 * the preceding day and on the reduced balance from that date onward.
 *
 * This is not a posted interest ledger. A society may use another day-count,
 * payment cut-off, rate-change, or rounding convention.
 */
data class PrincipalReduction(
    val effectiveDate: LocalDate,
    val amountPaise: Long
)

object DailyLoanInterestCalculator {
    private val HUNDRED = BigDecimal("100")
    private val DAYS_IN_YEAR = BigDecimal("365")

    fun accruedInterestPaise(
        openingPrincipalPaise: Long,
        annualInterestRatePercent: String,
        startDate: LocalDate,
        endDateExclusive: LocalDate,
        principalReductions: List<PrincipalReduction> = emptyList()
    ): Long {
        require(openingPrincipalPaise >= 0) { "Opening principal cannot be negative." }
        require(!endDateExclusive.isBefore(startDate)) { "End date cannot be before start date." }

        val annualRate = BigDecimal(annualInterestRatePercent.trim())
        require(annualRate >= BigDecimal.ZERO && annualRate <= BigDecimal("100")) {
            "Annual interest rate must be between 0 and 100."
        }
        principalReductions.forEach {
            require(it.amountPaise >= 0) { "Principal reduction cannot be negative." }
            require(!it.effectiveDate.isBefore(startDate) && it.effectiveDate.isBefore(endDateExclusive)) {
                "Principal reduction date must fall inside the calculation period."
            }
        }

        val reductionsByDate = principalReductions
            .groupBy { it.effectiveDate }
            .toSortedMap()

        var principal = openingPrincipalPaise
        var segmentStart = startDate
        var accrued = BigDecimal.ZERO

        for ((effectiveDate, reductions) in reductionsByDate) {
            val days = ChronoUnit.DAYS.between(segmentStart, effectiveDate)
            accrued = accrued.add(
                interestForDays(principal, annualRate, days)
            )
            val reductionPaise = reductions.fold(0L) { total, item ->
                Math.addExact(total, item.amountPaise)
            }
            require(reductionPaise <= principal) {
                "Principal reductions exceed the outstanding principal."
            }
            principal -= reductionPaise
            segmentStart = effectiveDate
        }

        val remainingDays = ChronoUnit.DAYS.between(segmentStart, endDateExclusive)
        accrued = accrued.add(interestForDays(principal, annualRate, remainingDays))

        return accrued.setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    private fun interestForDays(
        principalPaise: Long,
        annualRatePercent: BigDecimal,
        days: Long
    ): BigDecimal {
        if (principalPaise == 0L || days == 0L || annualRatePercent.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO
        }
        return BigDecimal.valueOf(principalPaise)
            .multiply(annualRatePercent)
            .multiply(BigDecimal.valueOf(days))
            .divide(HUNDRED.multiply(DAYS_IN_YEAR), 16, RoundingMode.HALF_UP)
    }
}
