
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

class LoanDatabase(context: Context) {

    private val database: SQLiteDatabase =
        context.openOrCreateDatabase(
            "society_manager.db",
            Context.MODE_PRIVATE,
            null
        )

    init {
        createLoanTable()
    }

    private fun createLoanTable() {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS loans (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL UNIQUE,
                loan_account_number TEXT NOT NULL,
                loan_type TEXT NOT NULL,
                sanction_date TEXT NOT NULL,
                principal_amount_paise INTEGER NOT NULL,
                annual_interest_rate TEXT NOT NULL,
                tenure_months INTEGER NOT NULL,
                monthly_installment_paise INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'ACTIVE',
                FOREIGN KEY (society_id)
                    REFERENCES societies(id)
                    ON DELETE RESTRICT
            )
            """.trimIndent()
        )
    }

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

        return database.insertOrThrow("loans", null, values)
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
        database.close()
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
