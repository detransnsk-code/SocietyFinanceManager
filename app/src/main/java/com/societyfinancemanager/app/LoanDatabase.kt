
package com.societyfinancemanager.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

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

class LoanDatabase(context: Context) :
    SQLiteOpenHelper(
        context,
        "society_manager.db",
        null,
        2
    ) {

    override fun onCreate(db: SQLiteDatabase) {
        createLoanTable(db)
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int
    ) {
        if (oldVersion < 2) {
            createLoanTable(db)
        }
    }

    private fun createLoanTable(db: SQLiteDatabase) {
        db.execSQL(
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

        return writableDatabase.insertOrThrow("loans", null, values)
    }

    fun getLoansForSociety(societyId: Long): List<Loan> {
        val result = mutableListOf<Loan>()

        readableDatabase.query(
            "loans",
            null,
            "society_id = ?",
            arrayOf(societyId.toString()),
            null,
            null,
            "id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Loan(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        societyId = cursor.getLong(cursor.getColumnIndexOrThrow("society_id")),
                        loanAccountNumber = cursor.getString(cursor.getColumnIndexOrThrow("loan_account_number")),
                        loanType = cursor.getString(cursor.getColumnIndexOrThrow("loan_type")),
                        sanctionDate = cursor.getString(cursor.getColumnIndexOrThrow("sanction_date")),
                        principalAmountPaise = cursor.getLong(cursor.getColumnIndexOrThrow("principal_amount_paise")),
                        annualInterestRate = cursor.getString(cursor.getColumnIndexOrThrow("annual_interest_rate")),
                        tenureMonths = cursor.getInt(cursor.getColumnIndexOrThrow("tenure_months")),
                        monthlyInstallmentPaise = cursor.getLong(cursor.getColumnIndexOrThrow("monthly_installment_paise")),
                        status = cursor.getString(cursor.getColumnIndexOrThrow("status"))
                    )
                )
            }
        }

        return result
    }

    fun getAllLoans(): List<Loan> {
        val result = mutableListOf<Loan>()

        readableDatabase.query(
            "loans",
            null,
            null,
            null,
            null,
            null,
            "id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Loan(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        societyId = cursor.getLong(cursor.getColumnIndexOrThrow("society_id")),
                        loanAccountNumber = cursor.getString(cursor.getColumnIndexOrThrow("loan_account_number")),
                        loanType = cursor.getString(cursor.getColumnIndexOrThrow("loan_type")),
                        sanctionDate = cursor.getString(cursor.getColumnIndexOrThrow("sanction_date")),
                        principalAmountPaise = cursor.getLong(cursor.getColumnIndexOrThrow("principal_amount_paise")),
                        annualInterestRate = cursor.getString(cursor.getColumnIndexOrThrow("annual_interest_rate")),
                        tenureMonths = cursor.getInt(cursor.getColumnIndexOrThrow("tenure_months")),
                        monthlyInstallmentPaise = cursor.getLong(cursor.getColumnIndexOrThrow("monthly_installment_paise")),
                        status = cursor.getString(cursor.getColumnIndexOrThrow("status"))
                    )
                )
            }
        }

        return result
    }

    fun updateLoanStatus(loanId: Long, status: String): Int {
        require(status in listOf("ACTIVE", "CLOSED"))

        val values = ContentValues().apply {
            put("status", status)
        }

        return writableDatabase.update(
            "loans",
            values,
            "id = ?",
            arrayOf(loanId.toString())
        )
    }

    fun closeDatabase() {
        close()
    }
}
