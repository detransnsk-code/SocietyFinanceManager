package com.societyfinancemanager.app

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Share-interest preview for societies that credit interest on each month's
 * closing share balance. It deliberately does not post ledger transactions.
 * Confirm the society's rate, qualifying balance, and rounding rules first.
 */
data class ShareBalanceChange(
    val date: LocalDate,
    /** Signed paise: positive adds to share capital; negative reduces it. */
    val deltaPaise: Long
)

data class ShareInterestRate(
    val effectiveFrom: LocalDate,
    val annualRatePercent: String
)

data class MonthlyShareInterest(
    val month: YearMonth,
    val closingBalancePaise: Long,
    val annualRatePercent: String,
    val interestPaise: Long
)

object MonthlyClosingBalanceShareInterestCalculator {
    fun calculate(
        financialYearStart: LocalDate,
        financialYearEndExclusive: LocalDate,
        balanceChanges: List<ShareBalanceChange>,
        rateHistory: List<ShareInterestRate>,
        openingBalancePaise: Long = 0L
    ): List<MonthlyShareInterest> {
        require(financialYearStart.dayOfMonth == 1) { "Financial-year start must be the first day of a month." }
        require(financialYearEndExclusive.dayOfMonth == 1 &&
            financialYearEndExclusive.isAfter(financialYearStart)) {
            "Financial-year end must be the first day of a later month."
        }
        require(openingBalancePaise >= 0L) { "Opening share balance cannot be negative." }
        require(balanceChanges.all { !it.date.isBefore(financialYearStart) && it.date.isBefore(financialYearEndExclusive) }) {
            "Balance changes must fall within the financial year."
        }
        require(rateHistory.isNotEmpty()) { "At least one share-interest rate is required." }

        val rates = rateHistory.sortedBy { it.effectiveFrom }
        require(rates.first().effectiveFrom <= financialYearStart) {
            "A share-interest rate effective on or before the financial-year start is required."
        }
        require(rates.map { it.effectiveFrom }.distinct().size == rates.size) {
            "Only one rate can start on a given date."
        }
        rates.forEach {
            val rate = BigDecimal(it.annualRatePercent.trim())
            require(rate >= BigDecimal.ZERO && rate <= BigDecimal("100")) {
                "Annual share-interest rate must be between 0 and 100."
            }
        }

        val changes = balanceChanges.sortedBy { it.date }
        var changeIndex = 0
        var rateIndex = 0
        var balance = openingBalancePaise
        var month = YearMonth.from(financialYearStart)
        val endMonth = YearMonth.from(financialYearEndExclusive)
        val result = mutableListOf<MonthlyShareInterest>()

        while (month.isBefore(endMonth)) {
            val monthEnd = month.atEndOfMonth()
            while (changeIndex < changes.size && !changes[changeIndex].date.isAfter(monthEnd)) {
                balance = Math.addExact(balance, changes[changeIndex].deltaPaise)
                require(balance >= 0L) {
                    "Share balance becomes negative on ${changes[changeIndex].date}."
                }
                changeIndex++
            }
            while (rateIndex + 1 < rates.size && !rates[rateIndex + 1].effectiveFrom.isAfter(monthEnd)) {
                rateIndex++
            }
            val rateText = rates[rateIndex].annualRatePercent.trim()
            val interest = BigDecimal.valueOf(balance)
                .multiply(BigDecimal(rateText))
                .divide(BigDecimal("1200"), 0, RoundingMode.HALF_UP)
                .longValueExact()
            result.add(MonthlyShareInterest(month, balance, rateText, interest))
            month = month.plusMonths(1)
        }
        return result
    }
}
