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


data class LoanInterestRateChange(
    val effectiveDate: LocalDate,
    val annualRatePercent: String
)

/** Daily ACT/365 Fixed accrual across dated rate changes and principal reductions. */
object DailyLoanInterestCalculator {
    private val HUNDRED = BigDecimal("100")
    private val DAYS_IN_YEAR = BigDecimal("365")


    fun accruedInterestWithRateHistoryPaise(
        openingPrincipalPaise: Long,
        startDate: LocalDate,
        endDateExclusive: LocalDate,
        rateHistory: List<LoanInterestRateChange>,
        principalReductions: List<PrincipalReduction> = emptyList()
    ): Long {
        require(openingPrincipalPaise >= 0) { "Opening principal cannot be negative." }
        require(!endDateExclusive.isBefore(startDate)) { "End date cannot be before start date." }
        require(rateHistory.isNotEmpty()) { "At least one dated interest rate is required." }
        val rates = rateHistory.sortedBy { it.effectiveDate }
        require(rates.map { it.effectiveDate }.distinct().size == rates.size) {
            "Only one interest rate may be recorded per effective date."
        }
        require(!rates.first().effectiveDate.isAfter(startDate)) {
            "A rate effective on or before the accrual start date is required."
        }
        rates.forEach {
            val rate = BigDecimal(it.annualRatePercent.trim())
            require(rate >= BigDecimal.ZERO && rate <= BigDecimal("100")) {
                "Annual interest rate must be between 0 and 100."
            }
        }
        principalReductions.forEach {
            require(it.amountPaise > 0) { "Principal reductions must be greater than zero." }
            require(!it.effectiveDate.isBefore(startDate) && it.effectiveDate.isBefore(endDateExclusive)) {
                "Principal reductions must fall inside the accrual period."
            }
        }
        val reductionsByDate = principalReductions.groupBy { it.effectiveDate }
        val boundaries = (rates.map { it.effectiveDate } +
            principalReductions.map { it.effectiveDate } +
            listOf(startDate, endDateExclusive))
            .filter { !it.isBefore(startDate) && !it.isAfter(endDateExclusive) }
            .distinct()
            .sorted()
        var principal = openingPrincipalPaise
        var total = BigDecimal.ZERO
        for (index in 0 until boundaries.lastIndex) {
            val segmentStart = boundaries[index]
            val segmentEnd = boundaries[index + 1]
            reductionsByDate[segmentStart].orEmpty().forEach { reduction ->
                principal = Math.subtractExact(principal, reduction.amountPaise)
                require(principal >= 0L) { "Principal reductions exceed the outstanding principal on $segmentStart." }
            }
            val applicableRate = rates.last { !it.effectiveDate.isAfter(segmentStart) }.annualRatePercent
            val segmentDays = ChronoUnit.DAYS.between(segmentStart, segmentEnd)
            total = total.add(
                interestForDays(principal, BigDecimal(applicableRate), segmentDays)
            )
        }
        return total.setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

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
