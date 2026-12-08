
package com.societyfinancemanager.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase

data class Loan(
    val id: Long,
    val societyId: Long,
    val loanAccountNumber: String,
    val loanType: String,
    val sanctionDate: String,
    val principalAmountPaise: Long,
    val annualInterestRate: String,
    val tenureMonths: Int,
    val monthlyInstallmentPaise: Long,
    val status: String
)

data class LoanPayment(
    val id: Long,
    val loanId: Long,
    val paymentDate: String,
    val principalPaidPaise: Long,
    val interestPaidPaise: Long,
    val chargesPaidPaise: Long,
    val reference: String,
    val notes: String
)

data class LoanBalance(
    val principalOutstandingPaise: Long,
    val totalPrincipalPaidPaise: Long,
    val totalInterestPaidPaise: Long,
    val totalChargesPaidPaise: Long
)

class LoanDatabase(context: Context) {

    private val helper = SocietyDatabase(context.applicationContext)
    private val database: SQLiteDatabase = helper.writableDatabase

    fun addLoan(loan: Loan): Long {
        require(loan.loanAccountNumber.isNotBlank())
        require(loan.principalAmountPaise > 0)
        require(loan.tenureMonths > 0)
        require(loan.monthlyInstallmentPaise >= 0)

        val values = ContentValues().apply {
            put("society_id", loan.societyId)
            put("loan_account_number", loan.loanAccountNumber.trim())
            put("loan_type", loan.loanType.trim())
            put("sanction_date", loan.sanctionDate)
            put("principal_amount_paise", loan.principalAmountPaise)
            put("annual_interest_rate", loan.annualInterestRate)
            put("tenure_months", loan.tenureMonths)
            put("monthly_installment_paise", loan.monthlyInstallmentPaise)
            put("status", loan.status)
        }

        database.beginTransaction()
        try {
            val loanId = database.insertOrThrow("loans", null, values)
            val shareDeductionPaise = LoanShareDeductionCalculator.calculateShareDeductionPaise(loan.principalAmountPaise)
            if (shareDeductionPaise > 0L) {
                val shareValues = ContentValues().apply {
                    put("society_id", loan.societyId)
                    put("transaction_date", loan.sanctionDate)
                    put("transaction_type", ShareTransactionType.LOAN_SHARE_DEDUCTION)
                    put("amount_paise", shareDeductionPaise)
                    put("reference", "Loan " + loan.loanAccountNumber.trim() + " - 10% compulsory share")
                    put("notes", "Automatically diverted at loan sanction. Sanctioned principal paise=" + loan.principalAmountPaise + "; net disbursement paise=" + Math.subtractExact(loan.principalAmountPaise, shareDeductionPaise) + ".")
                    put("created_at", System.currentTimeMillis())
                    put("source_loan_id", loanId)
                }
                database.insertOrThrow("share_transactions", null, shareValues)
            }
            val rateValues = ContentValues().apply {
                put("loan_id", loanId)
                put("effective_from", loan.sanctionDate)
                put("annual_rate_percent", loan.annualInterestRate)
                put("created_at", System.currentTimeMillis())
            }
            database.insertOrThrow("loan_rate_history", null, rateValues)
            database.setTransactionSuccessful()
            return loanId
        } finally {
            database.endTransaction()
        }
    }

    /** Null means this legacy loan predates compulsory-share tracking. */
    fun getLoanShareDeductionPaise(loanId: Long): Long? =
        database.rawQuery(
            "SELECT amount_paise FROM share_transactions WHERE source_loan_id = ? AND transaction_type = ? LIMIT 1",
            arrayOf(loanId.toString(), ShareTransactionType.LOAN_SHARE_DEDUCTION)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    fun addLoanRateChange(loanId: Long, effectiveFrom: String, annualRatePercent: String): Long {
        val effectiveDate = java.time.LocalDate.parse(effectiveFrom)
        val parsedRate = java.math.BigDecimal(annualRatePercent.trim())
        require(parsedRate >= java.math.BigDecimal.ZERO && parsedRate <= java.math.BigDecimal("100")) {
            "Annual interest rate must be between 0 and 100."
        }
        val sanctionDate = database.rawQuery(
            "SELECT sanction_date FROM loans WHERE id = ?",
            arrayOf(loanId.toString())
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Loan not found." }
            java.time.LocalDate.parse(cursor.getString(0))
        }
        require(!effectiveDate.isBefore(sanctionDate)) { "Rate effective date cannot be before the loan sanction date." }
        val latestRateDate = database.rawQuery(
            "SELECT MAX(effective_from) FROM loan_rate_history WHERE loan_id = ?",
            arrayOf(loanId.toString())
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        require(latestRateDate == null || effectiveFrom > latestRateDate) {
            "Add rate changes in date order. Existing rate history is append-only."
        }
        val values = ContentValues().apply {
            put("loan_id", loanId)
            put("effective_from", effectiveFrom)
            put("annual_rate_percent", parsedRate.stripTrailingZeros().toPlainString())
            put("created_at", System.currentTimeMillis())
        }
        return database.insertOrThrow("loan_rate_history", null, values)
    }

    fun getLoanRateHistory(loanId: Long): List<ShareInterestRate> {
        val result = mutableListOf<ShareInterestRate>()
        database.query(
            "loan_rate_history",
            arrayOf("effective_from", "annual_rate_percent"),
            "loan_id = ?",
            arrayOf(loanId.toString()),
            null, null, "effective_from ASC, id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(ShareInterestRate(
                    java.time.LocalDate.parse(cursor.getString(0)),
                    cursor.getString(1)
                ))
            }
        }
        return result
    }

    fun getLoansForSociety(societyId: Long): List<Loan> {
        val result = mutableListOf<Loan>()

        database.query(
            "loans",
            null,
            "society_id = ?",
            arrayOf(societyId.toString()),
            null,
            null,
            "id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toLoan())
            }
        }

        return result
    }

    fun getAllLoans(): List<Loan> {
        val result = mutableListOf<Loan>()

        database.query(
            "loans",
            null,
            null,
            null,
            null,
            null,
            "id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toLoan())
            }
        }

        return result
    }

    fun updateLoan(loan: Loan): Int {
        require(loan.loanAccountNumber.isNotBlank())
        require(loan.principalAmountPaise > 0)
        require(loan.tenureMonths > 0)
        require(loan.monthlyInstallmentPaise >= 0)

        // The sanctioned principal is the opening balance for the payment ledger.
        // Changing it after payments exist would silently rewrite historical balances.
        database.rawQuery(
            "SELECT principal_amount_paise, sanction_date, annual_interest_rate FROM loans WHERE id = ?",
            arrayOf(loan.id.toString())
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Loan not found." }
            val oldPrincipal = cursor.getLong(0)
            val oldSanctionDate = cursor.getString(1)
            val oldRate = cursor.getString(2)
            val oldSocietyId = database.rawQuery(
                "SELECT society_id FROM loans WHERE id = ?",
                arrayOf(loan.id.toString())
            ).use { societyCursor ->
                check(societyCursor.moveToFirst()) { "Loan not found." }
                societyCursor.getLong(0)
            }
            require(oldSocietyId == loan.societyId) {
                "A loan cannot be reassigned to another society."
            }
            require(oldRate == loan.annualInterestRate) {
                "Use the dated rate-change workflow to change the interest rate."
            }
            require(oldPrincipal == loan.principalAmountPaise) {
                "Sanctioned principal is immutable after loan creation. Add a documented adjustment instead."
            }
            require(oldSanctionDate == loan.sanctionDate) {
                "Sanction date is immutable after loan creation."
            }
        }

        val values = ContentValues().apply {
            put("society_id", loan.societyId)
            put("loan_account_number", loan.loanAccountNumber.trim())
            put("loan_type", loan.loanType.trim())
            put("sanction_date", loan.sanctionDate)
            put("principal_amount_paise", loan.principalAmountPaise)
            put("annual_interest_rate", loan.annualInterestRate)
            put("tenure_months", loan.tenureMonths)
            put("monthly_installment_paise", loan.monthlyInstallmentPaise)
            put("status", loan.status)
        }

        return database.update("loans", values, "id = ?", arrayOf(loan.id.toString()))
    }

    fun addPayment(
        loanId: Long,
        paymentDate: String,
        principalPaidPaise: Long,
        interestPaidPaise: Long,
        chargesPaidPaise: Long,
        reference: String = "",
        notes: String = ""
    ): Long {
        val parsedPaymentDate = java.time.LocalDate.parse(paymentDate)
        require(principalPaidPaise >= 0 && interestPaidPaise >= 0 && chargesPaidPaise >= 0)
        val totalPaymentPaise = Math.addExact(
            Math.addExact(principalPaidPaise, interestPaidPaise),
            chargesPaidPaise
        )
        require(totalPaymentPaise > 0) { "Enter a payment amount." }
        database.beginTransaction()
        try {
            val sanctionDate = database.rawQuery(
                "SELECT sanction_date FROM loans WHERE id = ?",
                arrayOf(loanId.toString())
            ).use { cursor ->
                check(cursor.moveToFirst()) { "Loan not found." }
                java.time.LocalDate.parse(cursor.getString(0))
            }
            require(!parsedPaymentDate.isBefore(sanctionDate)) { "Payment date cannot be before the loan sanction date." }
            val balance = getLoanBalance(loanId)
            require(principalPaidPaise <= balance.principalOutstandingPaise) { "Principal payment exceeds outstanding principal." }
            val values = ContentValues().apply {
                put("loan_id", loanId)
                put("payment_date", paymentDate)
                put("principal_paid_paise", principalPaidPaise)
                put("interest_paid_paise", interestPaidPaise)
                put("charges_paid_paise", chargesPaidPaise)
                put("reference", reference.trim())
                put("notes", notes.trim())
                put("created_at", System.currentTimeMillis())
            }
            val id = database.insertOrThrow("loan_payments", null, values)
            database.setTransactionSuccessful()
            return id
        } finally {
            database.endTransaction()
        }
    }

    fun getPayments(loanId: Long): List<LoanPayment> {
        val result = mutableListOf<LoanPayment>()
        database.query("loan_payments", null, "loan_id = ?", arrayOf(loanId.toString()), null, null, "payment_date DESC, id DESC").use { cursor ->
            while (cursor.moveToNext()) {
                result.add(LoanPayment(
                    cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("loan_id")),
                    cursor.getString(cursor.getColumnIndexOrThrow("payment_date")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("principal_paid_paise")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("interest_paid_paise")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("charges_paid_paise")),
                    cursor.getString(cursor.getColumnIndexOrThrow("reference")),
                    cursor.getString(cursor.getColumnIndexOrThrow("notes"))
                ))
            }
        }
        return result
    }

    fun getLoanBalance(loanId: Long): LoanBalance {
        var principal = 0L
        var interest = 0L
        var charges = 0L
        database.rawQuery(
            "SELECT l.principal_amount_paise, " +
                "COALESCE(SUM(p.principal_paid_paise),0), " +
                "COALESCE(SUM(p.interest_paid_paise),0), " +
                "COALESCE(SUM(p.charges_paid_paise),0) " +
                "FROM loans l LEFT JOIN loan_payments p ON p.loan_id=l.id WHERE l.id=? GROUP BY l.id",
            arrayOf(loanId.toString())
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Loan not found." }
            val principalPaid = cursor.getLong(1)
            require(principalPaid <= cursor.getLong(0)) { "Recorded principal payments exceed the sanctioned principal. Review the payment ledger." }
            principal = Math.subtractExact(cursor.getLong(0), principalPaid)
            interest = cursor.getLong(2)
            charges = cursor.getLong(3)
            return LoanBalance(principal, principalPaid, interest, charges)
        }
    }

    fun updateLoanStatus(loanId: Long, status: String): Int {
        require(status == "ACTIVE" || status == "CLOSED")

        val values = ContentValues().apply {
            put("status", status)
        }

        return database.update(
            "loans",
            values,
            "id = ?",
            arrayOf(loanId.toString())
        )
    }

    fun closeDatabase() {
        helper.close()
    }

    private fun android.database.Cursor.toLoan(): Loan {
        return Loan(
            id = getLong(getColumnIndexOrThrow("id")),
            societyId = getLong(getColumnIndexOrThrow("society_id")),
            loanAccountNumber = getString(getColumnIndexOrThrow("loan_account_number")),
            loanType = getString(getColumnIndexOrThrow("loan_type")),
            sanctionDate = getString(getColumnIndexOrThrow("sanction_date")),
            principalAmountPaise = getLong(getColumnIndexOrThrow("principal_amount_paise")),
            annualInterestRate = getString(getColumnIndexOrThrow("annual_interest_rate")),
            tenureMonths = getInt(getColumnIndexOrThrow("tenure_months")),
            monthlyInstallmentPaise = getLong(getColumnIndexOrThrow("monthly_installment_paise")),
            status = getString(getColumnIndexOrThrow("status"))
        )
    }
}
