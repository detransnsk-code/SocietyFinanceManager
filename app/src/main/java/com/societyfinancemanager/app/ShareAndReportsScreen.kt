package com.societyfinancemanager.app

import android.content.ContentValues
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import java.io.OutputStreamWriter
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object ShareTransactionType {
    const val SALARY_DEDUCTION = "SALARY_DEDUCTION"
    const val MONTHLY_MEMBERSHIP_DEDUCTION = "MONTHLY_MEMBERSHIP_DEDUCTION"
    const val MEMBERSHIP_RECEIPT = "MEMBERSHIP_RECEIPT"
    const val MEMBERSHIP_TO_SHARE = "MEMBERSHIP_TO_SHARE"
    const val SHARE_DEPOSIT = "SHARE_DEPOSIT"
    const val SHARE_INTEREST = "SHARE_INTEREST"
    const val SHARE_WITHDRAWAL = "SHARE_WITHDRAWAL"
    const val LOAN_SHARE_DEDUCTION = "LOAN_SHARE_DEDUCTION"

    val all = listOf(
        SALARY_DEDUCTION, MONTHLY_MEMBERSHIP_DEDUCTION, MEMBERSHIP_RECEIPT, MEMBERSHIP_TO_SHARE,
        SHARE_DEPOSIT, SHARE_INTEREST, SHARE_WITHDRAWAL
    )

    fun label(type: String, marathi: Boolean): String = when (type) {
        SALARY_DEDUCTION -> if (marathi) "पगारातून कपात (नोंद)" else "Salary deduction (recorded)"
        MONTHLY_MEMBERSHIP_DEDUCTION -> if (marathi) "मासिक सभासद वर्गणी कपात" else "Monthly membership salary deduction"
        MEMBERSHIP_RECEIPT -> if (marathi) "सोसायटीकडून प्रत्यक्ष जमा" else "Actual society receipt"
        MEMBERSHIP_TO_SHARE -> if (marathi) "सभासद निधी ते भागभांडवल हस्तांतरण" else "Membership-to-share transfer"
        SHARE_DEPOSIT -> if (marathi) "थेट भागभांडवल जमा" else "Direct share-capital deposit"
        SHARE_INTEREST -> if (marathi) "भागभांडवल व्याज जमा" else "Share interest credit"
        SHARE_WITHDRAWAL -> if (marathi) "भागभांडवलातून पैसे काढणे" else "Share-capital withdrawal"
        LOAN_SHARE_DEDUCTION -> if (marathi) "कर्ज मंजुरीतून अनिवार्य १०% भागभांडवल" else "Compulsory 10% share from loan sanction"
        else -> type
    }
}

internal data class ShareTransaction(
    val id: Long,
    val societyId: Long,
    val date: String,
    val type: String,
    val amountPaise: Long,
    val reference: String,
    val notes: String
)

internal data class ShareBalances(
    val salaryDeductionsPaise: Long,
    val monthlyMembershipDeductionsPaise: Long,
    val actualReceiptsPaise: Long,
    val membershipBalancePaise: Long,
    val unreconciledDeductionsPaise: Long,
    val shareCapitalPaise: Long
)

internal data class ReconciliationCandidate(val transaction: ShareTransaction, val remainingPaise: Long)

internal class ShareLedgerDatabase(context: Context) {
    private val helper = SocietyDatabase(context.applicationContext)
    private val db: SQLiteDatabase = helper.writableDatabase

    fun addTransaction(
        societyId: Long,
        date: String,
        type: String,
        amountPaise: Long,
        reference: String,
        notes: String
    ): Long {
        LocalDate.parse(date)
        require(type in ShareTransactionType.all)
        require(amountPaise > 0) { "Amount must be greater than zero." }

        db.beginTransaction()
        try {
            validateChronologicalLedger(societyId, date, type, amountPaise)
            val values = ContentValues().apply {
                put("society_id", societyId)
                put("transaction_date", date)
                put("transaction_type", type)
                put("amount_paise", amountPaise)
                put("reference", reference.trim())
                put("notes", notes.trim())
                put("created_at", System.currentTimeMillis())
            }
            val id = db.insertOrThrow("share_transactions", null, values)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }


    /** Save a new monthly membership amount effective from the first day of a month. */
    fun setMonthlyMembershipAmount(societyId: Long, effectiveMonth: String, amountPaise: Long) {
        val month = LocalDate.parse(effectiveMonth).withDayOfMonth(1).toString()
        require(amountPaise > 0L) { "Monthly membership amount must be greater than zero." }
        val existing = db.rawQuery(
            "SELECT 1 FROM membership_monthly_amount_history WHERE society_id = ? AND effective_month = ?",
            arrayOf(societyId.toString(), month)
        ).use { it.moveToFirst() }
        require(!existing) { "An amount is already configured for this effective month. Choose a later month." }
        val values = ContentValues().apply {
            put("society_id", societyId); put("effective_month", month)
            put("amount_paise", amountPaise); put("created_at", System.currentTimeMillis())
        }
        db.insertOrThrow("membership_monthly_amount_history", null, values)
    }

    /**
     * Generate any missing monthly deduction entries from the first configured
     * month through the current month. Existing months are never duplicated.
     */
    fun generateMonthlyMembershipDeductions(societyId: Long, throughMonth: String = LocalDate.now().withDayOfMonth(1).toString()): Int {
        val end = LocalDate.parse(throughMonth).withDayOfMonth(1)
        val history = mutableListOf<Pair<LocalDate, Long>>()
        db.rawQuery(
            "SELECT effective_month, amount_paise FROM membership_monthly_amount_history WHERE society_id = ? ORDER BY effective_month, id",
            arrayOf(societyId.toString())
        ).use { c -> while (c.moveToNext()) history.add(LocalDate.parse(c.getString(0)) to c.getLong(1)) }
        if (history.isEmpty()) return 0
        var month = history.first().first
        require(!end.isBefore(month)) { "The selected month is before the first configured membership month." }
        var created = 0
        db.beginTransaction()
        try {
            while (!month.isAfter(end)) {
                val amount = history.lastOrNull { !it.first.isAfter(month) }?.second
                if (amount != null) {
                    val exists = db.rawQuery(
                        "SELECT 1 FROM membership_monthly_deductions WHERE society_id = ? AND deduction_month = ?",
                        arrayOf(societyId.toString(), month.toString())
                    ).use { it.moveToFirst() }
                    if (!exists) {
                        val date = month.toString()
                        validateChronologicalLedger(societyId, date, ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION, amount)
                        val tx = ContentValues().apply {
                            put("society_id", societyId); put("transaction_date", date)
                            put("transaction_type", ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION)
                            put("amount_paise", amount); put("reference", "Monthly membership deduction")
                            put("notes", "Generated from the monthly membership amount effective in this month.")
                            put("created_at", System.currentTimeMillis())
                        }
                        val txId = db.insertOrThrow("share_transactions", null, tx)
                        val marker = ContentValues().apply {
                            put("society_id", societyId); put("deduction_month", date)
                            put("amount_paise", amount); put("transaction_id", txId)
                            put("created_at", System.currentTimeMillis())
                        }
                        db.insertOrThrow("membership_monthly_deductions", null, marker)
                        created++
                    }
                }
                month = month.plusMonths(1)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return created
    }

    fun getLatestMonthlyMembershipAmount(societyId: Long): Pair<String, Long>? =
        db.rawQuery("SELECT effective_month, amount_paise FROM membership_monthly_amount_history WHERE society_id = ? ORDER BY effective_month DESC LIMIT 1", arrayOf(societyId.toString())).use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getLong(1) else null
        }

    fun getMembershipBalanceAsOf(societyId: Long, throughDate: String): Long {
        LocalDate.parse(throughDate)
        var balance = 0L
        getTransactions(societyId)
            .filter { it.date <= throughDate }
            .sortedWith(compareBy<ShareTransaction> { it.date }.thenBy { it.id })
            .forEach { entry ->
                when (entry.type) {
                    ShareTransactionType.MEMBERSHIP_RECEIPT, ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION ->
                        balance = Math.addExact(balance, entry.amountPaise)
                    ShareTransactionType.MEMBERSHIP_TO_SHARE ->
                        balance = Math.subtractExact(balance, entry.amountPaise)
                }
            }
        require(balance >= 0L) { "Historical membership ledger is negative on $throughDate." }
        return balance
    }

    /** Posts the March 31 transfer and closing marker atomically. */
    fun closeFinancialYear(societyId: Long, financialYearStart: Int): Long {
        require(financialYearStart in 1900..9998) { "Enter a valid financial-year start year." }
        val closingDate = LocalDate.of(financialYearStart + 1, 3, 31).toString()
        require(!LocalDate.now().isBefore(LocalDate.parse(closingDate))) { "A financial year cannot be closed before its 31 March closing date." }
        db.beginTransaction()
        try {
            val alreadyClosed = db.rawQuery(
                "SELECT 1 FROM financial_year_closings WHERE society_id = ? AND financial_year_start = ? LIMIT 1",
                arrayOf(societyId.toString(), financialYearStart.toString())
            ).use { it.moveToFirst() }
            require(!alreadyClosed) { "This financial year has already been closed for this society." }

            val amount = getMembershipBalanceAsOf(societyId, closingDate)
            if (amount > 0L) {
                validateChronologicalLedger(societyId, closingDate, ShareTransactionType.MEMBERSHIP_TO_SHARE, amount)
                val transfer = ContentValues().apply {
                    put("society_id", societyId)
                    put("transaction_date", closingDate)
                    put("transaction_type", ShareTransactionType.MEMBERSHIP_TO_SHARE)
                    put("amount_paise", amount)
                    put("reference", "FY $financialYearStart-${(financialYearStart + 1).toString().takeLast(2)} closing")
                    put("notes", "Automatic internal transfer at financial-year closing; no cash receipt.")
                    put("created_at", System.currentTimeMillis())
                }
                db.insertOrThrow("share_transactions", null, transfer)
            }

            val closing = ContentValues().apply {
                put("society_id", societyId)
                put("financial_year_start", financialYearStart)
                put("closing_date", closingDate)
                put("transferred_amount_paise", amount)
                put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("financial_year_closings", null, closing)
            db.setTransactionSuccessful()
            return amount
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Replays the dated ledger including the proposed entry, preventing
     * backdated entries from making historical or later balances negative.
     */
    private fun validateChronologicalLedger(
        societyId: Long, date: String, type: String, amountPaise: Long
    ) {
        val entries = getTransactions(societyId).toMutableList()
        entries.add(ShareTransaction(Long.MAX_VALUE, societyId, date, type, amountPaise, "", ""))
        var membershipBalance = 0L
        var shareBalance = 0L
        entries.sortedWith(compareBy<ShareTransaction> { it.date }.thenBy { it.id })
            .forEach { entry ->
                when (entry.type) {
                    ShareTransactionType.MEMBERSHIP_RECEIPT, ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION ->
                        membershipBalance = Math.addExact(membershipBalance, entry.amountPaise)
                    ShareTransactionType.MEMBERSHIP_TO_SHARE -> {
                        membershipBalance = Math.subtractExact(membershipBalance, entry.amountPaise)
                        require(membershipBalance >= 0L) {
                            "Membership transfer would exceed the available balance on " + entry.date + "."
                        }
                        shareBalance = Math.addExact(shareBalance, entry.amountPaise)
                    }
                    ShareTransactionType.SHARE_DEPOSIT, ShareTransactionType.SHARE_INTEREST,
                    ShareTransactionType.LOAN_SHARE_DEDUCTION ->
                        shareBalance = Math.addExact(shareBalance, entry.amountPaise)
                    ShareTransactionType.SHARE_WITHDRAWAL -> {
                        shareBalance = Math.subtractExact(shareBalance, entry.amountPaise)
                        require(shareBalance >= 0L) {
                            "Share withdrawal would exceed the available balance on " + entry.date + "."
                        }
                    }
                }
            }
    }
    fun getShareInterestRateHistory(societyId: Long): List<ShareInterestRate> {
        val rates = mutableListOf<ShareInterestRate>()
        db.rawQuery("SELECT effective_from, annual_rate_percent FROM society_share_rate_history WHERE society_id = ? ORDER BY effective_from, id", arrayOf(societyId.toString())).use { c ->
            while (c.moveToNext()) rates.add(ShareInterestRate(LocalDate.parse(c.getString(0)), c.getString(1)))
        }
        return rates
    }

    fun addShareInterestRate(societyId: Long, effectiveFrom: String, annualRatePercent: String): Long {
        val date = LocalDate.parse(effectiveFrom)
        val rate = BigDecimal(annualRatePercent.trim())
        require(rate >= BigDecimal.ZERO && rate <= BigDecimal("100")) { "Annual share-interest rate must be between 0 and 100." }
        val history = getShareInterestRateHistory(societyId)
        require(history.none { it.effectiveFrom == date }) { "A share-interest rate already exists for this effective date." }
        require(history.isEmpty() || date.isAfter(history.maxOf { it.effectiveFrom })) { "Add share-interest rates in effective-date order. Existing rates cannot be changed." }
        val values = ContentValues().apply {
            put("society_id", societyId); put("effective_from", date.toString())
            put("annual_rate_percent", rate.stripTrailingZeros().toPlainString()); put("created_at", System.currentTimeMillis())
        }
        return db.insertOrThrow("society_share_rate_history", null, values)
    }

    fun getShareInterestPreview(societyId: Long, financialYearStart: Int): List<MonthlyShareInterest> {
        require(financialYearStart in 1900..9998) { "Enter a valid financial-year start year." }
        val start = LocalDate.of(financialYearStart, 4, 1)
        val end = LocalDate.of(financialYearStart + 1, 4, 1)
        val entries = getTransactions(societyId).sortedWith(compareBy<ShareTransaction> { it.date }.thenBy { it.id })
        fun signedDelta(entry: ShareTransaction): Long? = when (entry.type) {
            ShareTransactionType.MEMBERSHIP_TO_SHARE, ShareTransactionType.SHARE_DEPOSIT,
            ShareTransactionType.SHARE_INTEREST, ShareTransactionType.LOAN_SHARE_DEDUCTION -> entry.amountPaise
            ShareTransactionType.SHARE_WITHDRAWAL -> Math.negateExact(entry.amountPaise)
            else -> null
        }
        var opening = 0L
        entries.filter { LocalDate.parse(it.date).isBefore(start) }.forEach { entry ->
            signedDelta(entry)?.let { opening = Math.addExact(opening, it) }
        }
        require(opening >= 0L) { "Opening share balance is negative; correct the ledger before calculating interest." }
        val changes = entries.mapNotNull { entry ->
            val d = LocalDate.parse(entry.date)
            val delta = signedDelta(entry)
            if (delta != null && !d.isBefore(start) && d.isBefore(end)) ShareBalanceChange(d, delta) else null
        }
        return MonthlyClosingBalanceShareInterestCalculator.calculate(start, end, changes, getShareInterestRateHistory(societyId), opening)
    }

    fun isFinancialYearClosed(societyId: Long, financialYearStart: Int): Boolean =
        db.rawQuery(
            "SELECT 1 FROM financial_year_closings WHERE society_id = ? AND financial_year_start = ? LIMIT 1",
            arrayOf(societyId.toString(), financialYearStart.toString())
        ).use { it.moveToFirst() }

    fun isShareInterestPosted(societyId: Long, financialYearStart: Int): Boolean =
        db.rawQuery("SELECT 1 FROM share_interest_postings WHERE society_id = ? AND financial_year_start = ? LIMIT 1", arrayOf(societyId.toString(), financialYearStart.toString())).use { it.moveToFirst() }

    fun postShareInterest(societyId: Long, financialYearStart: Int, expectedTotalPaise: Long): Long {
        require(financialYearStart in 1900..9998) { "Enter a valid financial-year start year." }
        require(expectedTotalPaise >= 0L) { "Expected interest cannot be negative." }
        val closingDate = LocalDate.of(financialYearStart + 1, 3, 31)
        require(!LocalDate.now().isBefore(closingDate)) { "Share interest can only be posted after the financial year has ended." }
        db.beginTransaction()
        try {
            require(isFinancialYearClosed(societyId, financialYearStart)) {
                "Close this society's financial year first. The 31 March membership-to-share transfer must be included in the March closing balance before share interest is posted."
            }
            require(!isShareInterestPosted(societyId, financialYearStart)) { "Share interest has already been posted for this financial year." }
            val preview = getShareInterestPreview(societyId, financialYearStart)
            val total = preview.fold(0L) { sum, month -> Math.addExact(sum, month.interestPaise) }
            require(total == expectedTotalPaise) {
                "The ledger or rate history changed after the preview. Recalculate and review the updated amount before posting."
            }
            if (total > 0L) {
                val date = closingDate.toString()
                validateChronologicalLedger(societyId, date, ShareTransactionType.SHARE_INTEREST, total)
                val rateSummary = preview.map { it.annualRatePercent }.distinct().joinToString(", ")
                val values = ContentValues().apply {
                    put("society_id", societyId); put("transaction_date", date)
                    put("transaction_type", ShareTransactionType.SHARE_INTEREST)
                    put("amount_paise", total)
                    put("reference", "FY $financialYearStart-${(financialYearStart + 1).toString().takeLast(2)} share interest")
                    put("notes", "Annual credit calculated from monthly closing balances; annual rates used (%): $rateSummary.")
                    put("created_at", System.currentTimeMillis())
                }
                db.insertOrThrow("share_transactions", null, values)
            }
            val posting = ContentValues().apply {
                put("society_id", societyId); put("financial_year_start", financialYearStart)
                put("financial_year_end_exclusive", LocalDate.of(financialYearStart + 1, 4, 1).toString())
                put("total_interest_paise", total); put("posted_at", System.currentTimeMillis())
            }
            db.insertOrThrow("share_interest_postings", null, posting)
            db.setTransactionSuccessful()
            return total
        } finally { db.endTransaction() }
    }

    fun getReconciliationCandidates(societyId: Long, type: String): List<ReconciliationCandidate> {
        require(type == ShareTransactionType.SALARY_DEDUCTION || type == ShareTransactionType.MEMBERSHIP_RECEIPT)
        return getTransactions(societyId).filter { it.type == type }.mapNotNull { entry ->
            val remaining = getReconciliationRemaining(entry.id)
            if (remaining > 0L) ReconciliationCandidate(entry, remaining) else null
        }
    }

    private fun getReconciliationRemaining(transactionId: Long): Long {
        val total = db.rawQuery("SELECT amount_paise FROM share_transactions WHERE id = ?", arrayOf(transactionId.toString())).use { cursor ->
            require(cursor.moveToFirst()) { "Transaction not found." }; cursor.getLong(0)
        }
        val allocated = db.rawQuery("SELECT COALESCE(SUM(amount_paise),0) FROM salary_reconciliation_allocations WHERE salary_transaction_id = ? OR receipt_transaction_id = ?", arrayOf(transactionId.toString(), transactionId.toString())).use { cursor ->
            cursor.moveToFirst(); cursor.getLong(0)
        }
        return Math.subtractExact(total, allocated)
    }

    fun reconcileSalaryDeduction(salaryTransactionId: Long, receiptTransactionId: Long, amountPaise: Long, reconciliationDate: String, notes: String) {
        LocalDate.parse(reconciliationDate)
        require(amountPaise > 0L) { "Reconciliation amount must be greater than zero." }
        db.beginTransaction()
        try {
            val all = getTransactions()
            val salary = all.firstOrNull { it.id == salaryTransactionId } ?: throw IllegalArgumentException("Salary deduction not found.")
            val receipt = all.firstOrNull { it.id == receiptTransactionId } ?: throw IllegalArgumentException("Society receipt not found.")
            require(salary.type == ShareTransactionType.SALARY_DEDUCTION) { "Select a salary deduction." }
            require(receipt.type == ShareTransactionType.MEMBERSHIP_RECEIPT) { "Select an actual society receipt." }
            require(salary.societyId == receipt.societyId) { "Both entries must belong to the same society." }
            require(reconciliationDate >= salary.date && reconciliationDate >= receipt.date) { "Reconciliation date cannot precede either transaction." }
            require(amountPaise <= getReconciliationRemaining(salaryTransactionId)) { "Amount exceeds the unreconciled salary deduction." }
            require(amountPaise <= getReconciliationRemaining(receiptTransactionId)) { "Amount exceeds the unreconciled society receipt." }
            val values = ContentValues().apply {
                put("salary_transaction_id", salaryTransactionId); put("receipt_transaction_id", receiptTransactionId)
                put("amount_paise", amountPaise); put("reconciliation_date", reconciliationDate)
                put("notes", notes.trim()); put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("salary_reconciliation_allocations", null, values)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun getTransactions(societyId: Long? = null): List<ShareTransaction> {
        val result = mutableListOf<ShareTransaction>()
        db.query(
            "share_transactions", null,
            if (societyId == null) null else "society_id = ?",
            if (societyId == null) null else arrayOf(societyId.toString()),
            null, null, "transaction_date DESC, id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ShareTransaction(
                        cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        cursor.getLong(cursor.getColumnIndexOrThrow("society_id")),
                        cursor.getString(cursor.getColumnIndexOrThrow("transaction_date")),
                        cursor.getString(cursor.getColumnIndexOrThrow("transaction_type")),
                        cursor.getLong(cursor.getColumnIndexOrThrow("amount_paise")),
                        cursor.getString(cursor.getColumnIndexOrThrow("reference")),
                        cursor.getString(cursor.getColumnIndexOrThrow("notes"))
                    )
                )
            }
        }
        return result
    }

    fun getBalances(societyId: Long): ShareBalances {
        var salary = 0L
        var receipts = 0L
        var monthlyMembership = 0L
        var transfers = 0L
        var deposits = 0L
        var interest = 0L
        var loanShareDeductions = 0L
        var withdrawals = 0L
        db.rawQuery(
            "SELECT transaction_type, COALESCE(SUM(amount_paise),0) FROM share_transactions WHERE society_id = ? GROUP BY transaction_type",
            arrayOf(societyId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                when (cursor.getString(0)) {
                    ShareTransactionType.SALARY_DEDUCTION -> salary = cursor.getLong(1)
                    ShareTransactionType.MEMBERSHIP_RECEIPT -> receipts = cursor.getLong(1)
                    ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION -> monthlyMembership = cursor.getLong(1)
                    ShareTransactionType.MEMBERSHIP_TO_SHARE -> transfers = cursor.getLong(1)
                    ShareTransactionType.SHARE_DEPOSIT -> deposits = cursor.getLong(1)
                    ShareTransactionType.SHARE_INTEREST -> interest = cursor.getLong(1)
                    ShareTransactionType.LOAN_SHARE_DEDUCTION -> loanShareDeductions = cursor.getLong(1)
                    ShareTransactionType.SHARE_WITHDRAWAL -> withdrawals = cursor.getLong(1)
                }
            }
        }
        val reconciledSalary = db.rawQuery(
            "SELECT COALESCE(SUM(a.amount_paise),0) FROM salary_reconciliation_allocations a JOIN share_transactions s ON s.id = a.salary_transaction_id WHERE s.society_id = ?",
            arrayOf(societyId.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        require(reconciledSalary <= salary) { "Reconciliation ledger is inconsistent: matched salary amounts exceed recorded deductions." }
        val membershipBalance = Math.subtractExact(Math.addExact(receipts, monthlyMembership), transfers)
        val shareCapital = Math.subtractExact(
            Math.addExact(Math.addExact(Math.addExact(deposits, transfers), interest), loanShareDeductions),
            withdrawals
        )
        require(membershipBalance >= 0L) { "Membership ledger is inconsistent: transfers exceed receipts." }
        require(shareCapital >= 0L) { "Share ledger is inconsistent: withdrawals exceed available share capital." }
        return ShareBalances(
            salaryDeductionsPaise = salary,
            monthlyMembershipDeductionsPaise = monthlyMembership,
            actualReceiptsPaise = receipts,
            membershipBalancePaise = membershipBalance,
            unreconciledDeductionsPaise = Math.subtractExact(salary, reconciledSalary),
            shareCapitalPaise = shareCapital
        )
    }

    fun close() = helper.close()
}

private fun money(paise: Long): String =
    BigDecimal.valueOf(paise, 2).setScale(2, RoundingMode.HALF_UP).toPlainString()

@Composable
internal fun SharesScreen(isMarathi: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val societyDb = remember { SocietyDatabase(context.applicationContext) }
    val ledger = remember { ShareLedgerDatabase(context.applicationContext) }
    val societies = remember { mutableStateListOf<Society>() }
    val transactions = remember { mutableStateListOf<ShareTransaction>() }
    var selectedSociety by remember { mutableStateOf<Society?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var showSocietyPicker by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }
    var showYearEndDialog by remember { mutableStateOf(false) }
    var showReconciliationDialog by remember { mutableStateOf(false) }
    var showShareInterestDialog by remember { mutableStateOf(false) }
    var shareInterestYear by remember { mutableStateOf((if (LocalDate.now().monthValue >= 4) LocalDate.now().year - 1 else LocalDate.now().year - 2).toString()) }
    var shareInterestRate by remember { mutableStateOf("") }
    var shareInterestEffectiveDate by remember { mutableStateOf("") }
    var shareInterestPreview by remember { mutableStateOf<List<MonthlyShareInterest>?>(null) }
    var selectedSalaryId by remember { mutableStateOf<Long?>(null) }
    var selectedReceiptId by remember { mutableStateOf<Long?>(null) }
    var reconciliationAmount by remember { mutableStateOf("") }
    var reconciliationDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var reconciliationNotes by remember { mutableStateOf("") }
    var financialYearStart by remember { mutableStateOf((if (LocalDate.now().monthValue >= 4) LocalDate.now().year else LocalDate.now().year - 1).toString()) }
    var type by remember { mutableStateOf(ShareTransactionType.SALARY_DEDUCTION) }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var amount by remember { mutableStateOf("") }
    var monthlyMembershipAmount by remember { mutableStateOf("") }
    var monthlyMembershipEffectiveMonth by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    fun refresh() {
        societies.clear()
        societies.addAll(societyDb.getAllSocieties())
        if (selectedSociety == null || societies.none { it.id == selectedSociety?.id }) {
            selectedSociety = societies.firstOrNull()
        }
        selectedSociety?.let { society ->
            runCatching { ledger.generateMonthlyMembershipDeductions(society.id) }
        }
        transactions.clear()
        transactions.addAll(ledger.getTransactions(selectedSociety?.id))
    }
    LaunchedEffect(Unit) { refresh() }

    val balances = selectedSociety?.let { ledger.getBalances(it.id) }
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(if (isMarathi) "भागभांडवल व सभासद निधी" else "Shares & Membership", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { showSocietyPicker = true }, modifier = Modifier.fillMaxWidth(), enabled = societies.isNotEmpty()) {
            Text(selectedSociety?.name ?: if (isMarathi) "सोसायटी निवडा" else "Select society")
        }
        if (selectedSociety == null) {
            Text(if (isMarathi) "प्रथम सोसायटी नोंदवा." else "Add a society first.")
        } else {
            val configuredMembership = selectedSociety?.let { ledger.getLatestMonthlyMembershipAmount(it.id) }
            if (configuredMembership != null && monthlyMembershipAmount.isBlank()) monthlyMembershipAmount = money(configuredMembership.second)
            Text(if (isMarathi) "मासिक सभासद वर्गणी" else "Monthly membership amount", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(monthlyMembershipAmount, { monthlyMembershipAmount = it }, label = { Text(if (isMarathi) "मासिक रक्कम (₹)" else "Monthly amount (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(monthlyMembershipEffectiveMonth, { monthlyMembershipEffectiveMonth = it }, label = { Text(if (isMarathi) "लागू महिना (YYYY-MM-DD)" else "Effective month (YYYY-MM-DD; use first day)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Text(if (isMarathi) "नवीन रक्कम दिलेल्या महिन्यापासून लागू होईल. मागील महिने भरण्यासाठी सुरुवातीचा महिना निवडा." else "A changed amount applies from the effective month. To enter previous deductions, set the first effective month and save; missing months will be filled automatically.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                try {
                    val society = selectedSociety ?: throw IllegalArgumentException("Select a society.")
                    val month = LocalDate.parse(monthlyMembershipEffectiveMonth.trim()).withDayOfMonth(1).toString()
                    val paise = BigDecimal(monthlyMembershipAmount.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                    ledger.setMonthlyMembershipAmount(society.id, month, paise)
                    val created = ledger.generateMonthlyMembershipDeductions(society.id)
                    transactions.clear(); transactions.addAll(ledger.getTransactions(society.id))
                    Toast.makeText(context, "$created monthly deduction(s) added.", Toast.LENGTH_LONG).show()
                    monthlyMembershipEffectiveMonth = LocalDate.now().withDayOfMonth(1).toString()
                } catch (e: Exception) { error = e.message ?: "Could not save monthly membership amount." }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (isMarathi) "मासिक रक्कम जतन करा व कपाती नोंदवा" else "Save amount and create missing monthly deductions") }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            balances?.let { b ->
                SummaryTile(if (isMarathi) "पगार कपात (नोंद)" else "Salary deductions recorded", b.salaryDeductionsPaise)
                SummaryTile(if (isMarathi) "मासिक सभासद कपात" else "Monthly membership deductions", b.monthlyMembershipDeductionsPaise)
                SummaryTile(if (isMarathi) "प्रत्यक्ष सोसायटी जमा" else "Actual society receipts", b.actualReceiptsPaise)
                SummaryTile(if (isMarathi) "न जुळलेली कपात" else "Unreconciled deductions", b.unreconciledDeductionsPaise)
                SummaryTile(if (isMarathi) "सभासद निधी शिल्लक" else "Membership balance", b.membershipBalancePaise)
                SummaryTile(if (isMarathi) "भागभांडवल शिल्लक" else "Share-capital balance", b.shareCapitalPaise)
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                type = ShareTransactionType.SALARY_DEDUCTION
                date = LocalDate.now().toString()
                amount = ""; reference = ""; notes = ""; error = ""
                showForm = true
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isMarathi) "+ नवीन नोंद जोडा" else "+ Add share transaction")
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                financialYearStart = (if (LocalDate.now().monthValue >= 4) LocalDate.now().year else LocalDate.now().year - 1).toString()
                error = ""
                showYearEndDialog = true
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isMarathi) "आर्थिक वर्ष बंद करा (३१ मार्च)" else "Close financial year (31 March)")
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                val fy = if (LocalDate.now().monthValue >= 4) LocalDate.now().year - 1 else LocalDate.now().year - 2
                shareInterestYear = fy.toString()
                shareInterestRate = ""
                shareInterestEffectiveDate = LocalDate.of(fy, 4, 1).toString()
                shareInterestPreview = null; error = ""; showShareInterestDialog = true
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isMarathi) "भागभांडवल व्याज मोजा / जमा करा" else "Calculate / post share interest")
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                selectedSalaryId = null; selectedReceiptId = null
                reconciliationAmount = ""; reconciliationDate = LocalDate.now().toString()
                reconciliationNotes = ""; error = ""; showReconciliationDialog = true
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isMarathi) "पगार कपात जुळवा" else "Reconcile salary deductions")
            }
            Spacer(Modifier.height(8.dp))
            Text(if (isMarathi) "व्यवहार इतिहास" else "Transaction history", style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(transactions, key = { it.id }) { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(ShareTransactionType.label(item.type, isMarathi), style = MaterialTheme.typography.titleSmall)
                            Text("${item.date}  •  ₹${money(item.amountPaise)}")
                            if (item.reference.isNotBlank()) Text((if (isMarathi) "संदर्भ: " else "Reference: ") + item.reference)
                            if (item.notes.isNotBlank()) Text(item.notes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (transactions.isEmpty()) item { Text(if (isMarathi) "व्यवहार उपलब्ध नाहीत." else "No transactions recorded yet.") }
            }
        }
    }

    if (showForm) {
        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (isMarathi) "भागभांडवल व्यवहार" else "Share transaction") },
            text = {
                Column(Modifier.height(440.dp).verticalScroll(rememberScrollState())) {
                    Text(if (isMarathi) "व्यवहार प्रकार" else "Transaction type")
                    Button(onClick = { showTypePicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(ShareTransactionType.label(type, isMarathi))
                    }
                    OutlinedTextField(date, { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(amount, { amount = it }, label = { Text(if (isMarathi) "रक्कम (₹)" else "Amount (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(reference, { reference = it }, label = { Text(if (isMarathi) "पावती / संदर्भ" else "Receipt / reference") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(notes, { notes = it }, label = { Text(if (isMarathi) "नोंदी" else "Notes") }, modifier = Modifier.fillMaxWidth())
                    if (type == ShareTransactionType.SALARY_DEDUCTION) Text(if (isMarathi) "ही पगार कपातीची नोंद आहे; प्रत्यक्ष सोसायटी जमा वेगळी नोंदवा." else "This records a salary deduction only. Record the actual society receipt separately.", style = MaterialTheme.typography.bodySmall)
                    if (type == ShareTransactionType.MEMBERSHIP_TO_SHARE) Text(if (isMarathi) "मार्चअखेर हस्तांतरणासाठी हा व्यवहार वापरा. ही अंतर्गत नोंद आहे; रोख जमा नाही." else "Use this for the March year-end transfer. It is an internal ledger transfer, not a cash deposit.", style = MaterialTheme.typography.bodySmall)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    try {
                        val society = selectedSociety ?: throw IllegalArgumentException("Select a society.")
                        val paise = BigDecimal(amount.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        ledger.addTransaction(society.id, LocalDate.parse(date.trim()).toString(), type, paise, reference, notes)
                        refresh()
                        showForm = false
                    } catch (e: Exception) {
                        error = e.message ?: (if (isMarathi) "व्यवहार जतन करता आला नाही." else "Could not save transaction.")
                    }
                }) { Text(if (isMarathi) "जतन करा" else "Save") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text(if (isMarathi) "रद्द करा" else "Cancel") } }
        )
    }

    if (showYearEndDialog) {
        val year = financialYearStart.toIntOrNull()
        val closingDate = year?.takeIf { it in 1900..9998 }?.let { LocalDate.of(it + 1, 3, 31).toString() }
        val preview = if (closingDate != null && selectedSociety != null) {
            runCatching { ledger.getMembershipBalanceAsOf(selectedSociety!!.id, closingDate) }.getOrNull()
        } else null
        AlertDialog(
            onDismissRequest = { showYearEndDialog = false },
            title = { Text(if (isMarathi) "आर्थिक वर्ष समाप्ती" else "Financial-year closing") },
            text = {
                Column {
                    Text(if (isMarathi) "आर्थिक वर्ष सुरू होण्याचे वर्ष (उदा. २०२५ म्हणजे २०२५-२६)" else "Financial year start year (e.g. 2025 means FY 2025–26)")
                    OutlinedTextField(
                        value = financialYearStart,
                        onValueChange = { financialYearStart = it.filter(Char::isDigit).take(4) },
                        label = { Text(if (isMarathi) "सुरुवातीचे वर्ष" else "Start year") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(if (closingDate != null) "Closing date: $closingDate" else "Enter a valid year.")
                    Text(if (preview != null) "Membership balance to transfer: ₹${money(preview)}" else "Unable to calculate the historical balance. Check the ledger.")
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Text(
                        if (isMarathi) "पुष्टी केल्यावर ३१ मार्च रोजी उपलब्ध सभासद निधी भागभांडवलात अंतर्गत हस्तांतरित होईल. रोख जमा होणार नाही. एकाच वर्षाचे हस्तांतरण पुन्हा होऊ शकत नाही."
                        else "Confirming posts an internal transfer of the available membership balance to share capital on 31 March. It is not a cash deposit. The same year cannot be closed twice.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = closingDate != null && preview != null && selectedSociety != null && !LocalDate.now().isBefore(LocalDate.parse(closingDate)),
                    onClick = {
                        try {
                            val society = selectedSociety ?: throw IllegalStateException("Select a society.")
                            ledger.closeFinancialYear(society.id, year!!)
                            refresh()
                            showYearEndDialog = false
                        } catch (e: Exception) {
                            error = e.message ?: "Could not close financial year."
                        }
                    }
                ) { Text(if (isMarathi) "पुष्टी करा व बंद करा" else "Confirm and close") }
            },
            dismissButton = {
                TextButton(onClick = { showYearEndDialog = false }) {
                    Text(if (isMarathi) "रद्द करा" else "Cancel")
                }
            }
        )
    }

    if (showShareInterestDialog) {
        val year = shareInterestYear.toIntOrNull()
        val societyId = selectedSociety?.id
        val history = societyId?.let { ledger.getShareInterestRateHistory(it) }.orEmpty()
        val alreadyPosted = year != null && societyId != null && ledger.isShareInterestPosted(societyId, year)
        val yearClosed = year != null && societyId != null && ledger.isFinancialYearClosed(societyId, year)
        AlertDialog(
            onDismissRequest = { showShareInterestDialog = false },
            title = { Text(if (isMarathi) "भागभांडवल व्याज" else "Share-interest calculation and posting") },
            text = {
                Column(Modifier.height(480.dp).verticalScroll(rememberScrollState())) {
                    OutlinedTextField(shareInterestYear, { shareInterestYear = it.filter(Char::isDigit).take(4); shareInterestPreview = null }, label = { Text("Financial year start (e.g. 2025 = 2025–26)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(shareInterestRate, { shareInterestRate = it; shareInterestPreview = null }, label = { Text("Annual share-interest rate (%)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(shareInterestEffectiveDate, { shareInterestEffectiveDate = it; shareInterestPreview = null }, label = { Text("Rate effective from (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(onClick = {
                        try {
                            val id = societyId ?: throw IllegalArgumentException("Select a society.")
                            ledger.addShareInterestRate(id, LocalDate.parse(shareInterestEffectiveDate).toString(), shareInterestRate)
                            shareInterestRate = ""; shareInterestPreview = null; error = ""
                        } catch (e: Exception) { error = e.message ?: "Could not save rate." }
                    }, modifier = Modifier.fillMaxWidth(), enabled = societyId != null && shareInterestRate.isNotBlank() && shareInterestEffectiveDate.isNotBlank()) {
                        Text(if (isMarathi) "दर इतिहासात जतन करा" else "Save dated rate")
                    }
                    if (history.isNotEmpty()) {
                        Text(if (isMarathi) "जतन केलेले दर" else "Saved rate history", style = MaterialTheme.typography.titleSmall)
                        history.forEach { Text("${it.effectiveFrom}: ${it.annualRatePercent}%") }
                    } else Text("No share-interest rate is saved for this society yet.")
                    Button(onClick = {
                        try {
                            val id = societyId ?: throw IllegalArgumentException("Select a society.")
                            val fy = year ?: throw IllegalArgumentException("Enter a valid financial year.")
                            shareInterestPreview = ledger.getShareInterestPreview(id, fy); error = ""
                        } catch (e: Exception) { shareInterestPreview = null; error = e.message ?: "Could not calculate interest." }
                    }, modifier = Modifier.fillMaxWidth(), enabled = societyId != null && year != null) {
                        Text(if (isMarathi) "व्याज पूर्वावलोकन" else "Calculate preview")
                    }
                    shareInterestPreview?.let { rows ->
                        Text("Monthly closing-balance preview", style = MaterialTheme.typography.titleSmall)
                        rows.forEach { row ->
                            Text("${row.month}: closing ₹${money(row.closingBalancePaise)} × ${row.annualRatePercent}% → ₹${money(row.interestPaise)}")
                        }
                        val total = rows.fold(0L) { sum, row -> Math.addExact(sum, row.interestPaise) }
                        Text("Total interest: ₹${money(total)}", style = MaterialTheme.typography.titleMedium)
                    }
                    if (!yearClosed && year != null) Text(
                        "Close this society's financial year first. The 31 March membership-to-share transfer must be included in the March closing balance before interest is posted.",
                        color = MaterialTheme.colorScheme.error
                    )
                    if (alreadyPosted) Text("Interest has already been posted for this financial year. Duplicate posting is blocked.", color = MaterialTheme.colorScheme.error)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Text("This workflow uses monthly closing share balance and the dated annual rates saved above. Confirm that this matches the society's rules. Posting creates dated ledger entries and cannot be edited or deleted.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(enabled = shareInterestPreview != null && year != null && societyId != null && yearClosed && !alreadyPosted && !LocalDate.now().isBefore(LocalDate.of(year + 1, 3, 31)), onClick = {
                    try {
                        val expectedTotal = shareInterestPreview!!.fold(0L) { sum, month -> Math.addExact(sum, month.interestPaise) }
                        val total = ledger.postShareInterest(societyId!!, year!!, expectedTotal)
                        refresh(); shareInterestPreview = null; showShareInterestDialog = false
                        Toast.makeText(context, "Posted share interest: ₹${money(total)}", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) { error = e.message ?: "Could not post share interest." }
                }) { Text(if (isMarathi) "पूर्वावलोकन जमा करा" else "Confirm and post preview") }
            },
            dismissButton = { TextButton(onClick = { showShareInterestDialog = false }) { Text(if (isMarathi) "बंद" else "Close") } }
        )
    }

    if (showReconciliationDialog) {
        val societyId = selectedSociety?.id
        val salaryCandidates = societyId?.let { ledger.getReconciliationCandidates(it, ShareTransactionType.SALARY_DEDUCTION) }.orEmpty()
        val receiptCandidates = societyId?.let { ledger.getReconciliationCandidates(it, ShareTransactionType.MEMBERSHIP_RECEIPT) }.orEmpty()
        AlertDialog(
            onDismissRequest = { showReconciliationDialog = false },
            title = { Text(if (isMarathi) "पगार कपात व सोसायटी जमा जुळवा" else "Reconcile salary deduction and society receipt") },
            text = {
                Column(Modifier.height(460.dp).verticalScroll(rememberScrollState())) {
                    Text(if (isMarathi) "पगार कपात निवडा" else "Select salary deduction")
                    salaryCandidates.forEach { candidate ->
                        TextButton(onClick = {
                            selectedSalaryId = candidate.transaction.id
                            val receipt = receiptCandidates.firstOrNull { it.transaction.id == selectedReceiptId }
                            val maxAmount = minOf(candidate.remainingPaise, receipt?.remainingPaise ?: candidate.remainingPaise)
                            reconciliationAmount = BigDecimal.valueOf(maxAmount, 2).toPlainString()
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (selectedSalaryId == candidate.transaction.id) "✓ " else "") +
                                candidate.transaction.date + " • ₹" + money(candidate.remainingPaise) + " remaining")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (isMarathi) "प्रत्यक्ष पावती निवडा" else "Select actual society receipt")
                    receiptCandidates.forEach { candidate ->
                        TextButton(onClick = {
                            selectedReceiptId = candidate.transaction.id
                            val salary = salaryCandidates.firstOrNull { it.transaction.id == selectedSalaryId }
                            val maxAmount = minOf(candidate.remainingPaise, salary?.remainingPaise ?: candidate.remainingPaise)
                            reconciliationAmount = BigDecimal.valueOf(maxAmount, 2).toPlainString()
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (selectedReceiptId == candidate.transaction.id) "✓ " else "") +
                                candidate.transaction.date + " • ₹" + money(candidate.remainingPaise) + " remaining")
                        }
                    }
                    OutlinedTextField(reconciliationAmount, { reconciliationAmount = it },
                        label = { Text("Amount to reconcile (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(reconciliationDate, { reconciliationDate = it },
                        label = { Text("Reconciliation date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(reconciliationNotes, { reconciliationNotes = it },
                        label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    if (salaryCandidates.isEmpty() || receiptCandidates.isEmpty()) {
                        Text("Outstanding salary deductions and actual society receipts are both required.")
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(enabled = selectedSalaryId != null && selectedReceiptId != null, onClick = {
                    try {
                        val paise = BigDecimal(reconciliationAmount.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        ledger.reconcileSalaryDeduction(selectedSalaryId!!, selectedReceiptId!!, paise,
                            LocalDate.parse(reconciliationDate.trim()).toString(), reconciliationNotes)
                        refresh()
                        showReconciliationDialog = false
                    } catch (e: Exception) {
                        error = e.message ?: "Could not reconcile entries."
                    }
                }) { Text(if (isMarathi) "जुळवणी जतन करा" else "Save reconciliation") }
            },
            dismissButton = {
                TextButton(onClick = { showReconciliationDialog = false }) {
                    Text(if (isMarathi) "रद्द करा" else "Cancel")
                }
            }
        )
    }

    if (showSocietyPicker) {
        AlertDialog(onDismissRequest = { showSocietyPicker = false }, title = { Text(if (isMarathi) "सोसायटी निवडा" else "Select society") },
            text = { Column { societies.forEach { s -> TextButton(onClick = { selectedSociety = s; transactions.clear(); transactions.addAll(ledger.getTransactions(s.id)); val configured = ledger.getLatestMonthlyMembershipAmount(s.id); monthlyMembershipAmount = configured?.second?.let { money(it) } ?: ""; val nextMonth = LocalDate.now().withDayOfMonth(1).plusMonths(1); val afterConfigured = configured?.first?.let { LocalDate.parse(it).plusMonths(1) } ?: nextMonth; monthlyMembershipEffectiveMonth = maxOf(nextMonth, afterConfigured).toString(); error = ""; showSocietyPicker = false }, modifier = Modifier.fillMaxWidth()) { Text(s.name) } } } },
            confirmButton = { TextButton(onClick = { showSocietyPicker = false }) { Text(if (isMarathi) "बंद" else "Close") } })
    }
    if (showTypePicker) {
        AlertDialog(onDismissRequest = { showTypePicker = false }, title = { Text(if (isMarathi) "व्यवहार प्रकार निवडा" else "Choose transaction type") },
            text = { Column { ShareTransactionType.all.filterNot { it == ShareTransactionType.MONTHLY_MEMBERSHIP_DEDUCTION }.forEach { t -> TextButton(onClick = { type = t; showTypePicker = false }, modifier = Modifier.fillMaxWidth()) { Text(ShareTransactionType.label(t, isMarathi)) } } } },
            confirmButton = { TextButton(onClick = { showTypePicker = false }) { Text(if (isMarathi) "बंद" else "Close") } })
    }
}

@Composable
private fun CountTile(title: String, count: Int) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, modifier = Modifier.weight(1f))
            Text(count.toString(), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun SummaryTile(title: String, paise: Long) {
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, modifier = Modifier.weight(1f))
            Text("₹${money(paise)}", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
internal fun ReportsScreen(isMarathi: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val societyDb = remember { SocietyDatabase(context.applicationContext) }
    val ledger = remember { ShareLedgerDatabase(context.applicationContext) }
    val loanDb = remember { LoanDatabase(context.applicationContext) }
    val societies = remember { mutableStateListOf<Society>() }
    val loans = remember { mutableStateListOf<Loan>() }
    LaunchedEffect(Unit) {
        societies.clear(); societies.addAll(societyDb.getAllSocieties())
        loans.clear(); loans.addAll(loanDb.getAllLoans())
    }
    val loanBalances = loans.map { loan -> loanDb.getLoanBalance(loan.id) }
    val totalPrincipal = loanBalances.fold(0L) { total, balance -> Math.addExact(total, balance.principalOutstandingPaise) }
    val totalLoanPayments = loanBalances.fold(0L) { total, balance ->
        Math.addExact(total, Math.addExact(balance.totalPrincipalPaidPaise, Math.addExact(balance.totalInterestPaidPaise, balance.totalChargesPaidPaise)))
    }
    val allShareBalances = societies.map { it to ledger.getBalances(it.id) }
    val totalMembership = allShareBalances.fold(0L) { total, pair -> Math.addExact(total, pair.second.membershipBalancePaise) }
    val totalShareCapital = allShareBalances.fold(0L) { total, pair -> Math.addExact(total, pair.second.shareCapitalPaise) }
    val totalUnreconciled = allShareBalances.fold(0L) { total, pair -> Math.addExact(total, pair.second.unreconciledDeductionsPaise) }

    val reportLines = buildList {
        add("Society Finance Manager — Financial Report")
        add("Generated: ${LocalDate.now()}")
        add("Registered societies: ${societies.size}")
        add("Outstanding loan principal: INR ${money(totalPrincipal)}")
        add("Recorded loan payments: INR ${money(totalLoanPayments)}")
        add("Membership balance: INR ${money(totalMembership)}")
        add("Share capital: INR ${money(totalShareCapital)}")
        add("Unreconciled salary deductions: INR ${money(totalUnreconciled)}")
        add("")
        add("Society-wise summary")
        allShareBalances.forEach { (society, share) ->
            add("${society.name} | loan principal INR ${money(loans.filter { it.societyId == society.id }.fold(0L) { sum, loan -> Math.addExact(sum, loanDb.getLoanBalance(loan.id).principalOutstandingPaise) })} | membership INR ${money(share.membershipBalancePaise)} | share capital INR ${money(share.shareCapitalPaise)} | unreconciled deductions INR ${money(share.unreconciledDeductionsPaise)}")
        }
        add("")
        add("Disclaimer: This report reflects records entered in the app and is not an audited statement.")
    }
    val csvRows = buildList {
        add(listOf("Report section", "Name / Date", "Type / Details", "Amount / Value"))
        add(listOf("Summary", "Registered societies", "", societies.size.toString()))
        add(listOf("Summary", "Outstanding loan principal (INR)", "", money(totalPrincipal)))
        add(listOf("Summary", "Recorded loan payments (INR)", "", money(totalLoanPayments)))
        add(listOf("Summary", "Membership balance (INR)", "", money(totalMembership)))
        add(listOf("Summary", "Share capital (INR)", "", money(totalShareCapital)))
        add(listOf("Summary", "Unreconciled salary deductions (INR)", "", money(totalUnreconciled)))
        allShareBalances.forEach { (society, share) ->
            val principal = loans.filter { it.societyId == society.id }.fold(0L) { sum, loan -> Math.addExact(sum, loanDb.getLoanBalance(loan.id).principalOutstandingPaise) }
            add(listOf("Society", society.name, "Loan principal (INR)", money(principal)))
            add(listOf("Society", society.name, "Membership balance (INR)", money(share.membershipBalancePaise)))
            add(listOf("Society", society.name, "Share capital (INR)", money(share.shareCapitalPaise)))
            add(listOf("Society", society.name, "Unreconciled deductions (INR)", money(share.unreconciledDeductionsPaise)))
        }
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) runCatching { exportReportsPdf(context, uri, reportLines) }
            .onFailure { Toast.makeText(context, "PDF export failed: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) runCatching { exportReportsCsv(context, uri, csvRows) }
            .onFailure { Toast.makeText(context, "CSV export failed: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val xlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) runCatching { exportReportsXlsx(context, uri, csvRows) }
            .onFailure { Toast.makeText(context, "Excel export failed: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(if (isMarathi) "आर्थिक अहवाल" else "Financial Reports", style = MaterialTheme.typography.headlineSmall) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { pdfLauncher.launch("Society-Finance-Report-${LocalDate.now()}.pdf") }, modifier = Modifier.weight(1f)) {
                    Text(if (isMarathi) "PDF निर्यात" else "Export PDF")
                }
                Button(onClick = { xlsxLauncher.launch("Society-Finance-Report-${LocalDate.now()}.xlsx") }, modifier = Modifier.weight(1f)) {
                    Text(if (isMarathi) "Excel XLSX" else "Excel XLSX")
                }
            }
        }
        item {
            Button(onClick = { csvLauncher.launch("Society-Finance-Report-${LocalDate.now()}.csv") }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isMarathi) "CSV निर्यात" else "Export CSV")
            }
        }
        item { CountTile(if (isMarathi) "नोंदणीकृत सोसायट्या" else "Registered societies", societies.size) }
        item { SummaryTile(if (isMarathi) "एकूण कर्जाची मूळ बाकी" else "Total outstanding loan principal", totalPrincipal) }
        item { SummaryTile(if (isMarathi) "एकूण नोंदवलेले कर्ज भरणे" else "Total recorded loan payments", totalLoanPayments) }
        item { SummaryTile(if (isMarathi) "सभासद निधी शिल्लक" else "Membership balance", totalMembership) }
        item { SummaryTile(if (isMarathi) "भागभांडवल शिल्लक" else "Share capital balance", totalShareCapital) }
        item { SummaryTile(if (isMarathi) "न जुळलेली पगार कपात" else "Unreconciled salary deductions", totalUnreconciled) }
        item { Text(if (isMarathi) "सोसायटीनुसार तपशील" else "Society-wise summary", style = MaterialTheme.typography.titleMedium) }
        items(societies, key = { it.id }) { society ->
            val societyLoans = loans.filter { it.societyId == society.id }
            val societyPrincipal = societyLoans.fold(0L) { sum, loan -> Math.addExact(sum, loanDb.getLoanBalance(loan.id).principalOutstandingPaise) }
            val share = ledger.getBalances(society.id)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(society.name, style = MaterialTheme.typography.titleMedium)
                    Text((if (isMarathi) "कर्ज मूळ बाकी: ₹" else "Loan principal outstanding: ₹") + money(societyPrincipal))
                    Text((if (isMarathi) "सभासद निधी: ₹" else "Membership balance: ₹") + money(share.membershipBalancePaise))
                    Text((if (isMarathi) "भागभांडवल: ₹" else "Share capital: ₹") + money(share.shareCapitalPaise))
                    Text((if (isMarathi) "न जुळलेली कपात: ₹" else "Unreconciled deductions: ₹") + money(share.unreconciledDeductionsPaise))
                }
            }
        }
        item {
            Text(
                if (isMarathi) "टीप: अहवाल सध्या अॅपमध्ये नोंदवलेल्या व्यवहारांवर आधारित आहेत. व्याज/वर्षअखेर हस्तांतरण सोसायटीच्या नियमांनुसार नोंदवा." else "Note: Reports reflect transactions entered in this app. Enter interest credits and year-end transfers according to your society's rules. These are not audited statements.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


private fun exportReportsPdf(context: Context, uri: Uri, lines: List<String>) {
    val document = PdfDocument()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 10f
    }
    val pageWidth = 595
    val pageHeight = 842
    val left = 40f
    val lineHeight = 16f
    var pageNumber = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var y = 48f
    try {
        lines.forEach { raw ->
            val wrapped = if (raw.isBlank()) listOf("") else raw.chunked(92)
            wrapped.forEach { line ->
                if (y > pageHeight - 45f) {
                    document.finishPage(page)
                    pageNumber++
                    page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    y = 48f
                }
                page.canvas.drawText(line, left, y, paint)
                y += lineHeight
            }
        }
        document.finishPage(page)
        val output = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Unable to open the selected PDF destination.")
        output.use { document.writeTo(it) }
    } finally {
        document.close()
    }
}

private fun exportReportsCsv(context: Context, uri: Uri, rows: List<List<String>>) {
    val output = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Unable to open the selected CSV destination.")
    OutputStreamWriter(output, Charsets.UTF_8).use { writer ->
        writer.write("\uFEFF")
        rows.forEach { row ->
            writer.write(row.joinToString(",") { value ->
                val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
                "\"" + safe.replace("\"", "\"\"") + "\""
            })
            writer.write("\r\n")
        }
    }
}


/** Creates a standards-compliant, single-sheet XLSX workbook without external libraries. */
internal fun xlsxXmlEscape(value: String): String = buildString {
    var index = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        index += Character.charCount(codePoint)
        val validXmlCharacter = codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD ||
            codePoint in 0x20..0xD7FF || codePoint in 0xE000..0xFFFD ||
            codePoint in 0x10000..0x10FFFF
        if (!validXmlCharacter) continue
        when (codePoint) {
            0x26 -> append("&amp;")
            0x3C -> append("&lt;")
            0x3E -> append("&gt;")
            0x22 -> append("&quot;")
            0x27 -> append("&apos;")
            else -> appendCodePoint(codePoint)
        }
    }
}

internal fun xlsxColumnName(index: Int): String {
    require(index >= 0) { "Column index cannot be negative." }
    var n = index + 1
    val result = StringBuilder()
    while (n > 0) {
        val remainder = (n - 1) % 26
        result.insert(0, ('A'.code + remainder).toChar())
        n = (n - 1) / 26
    }
    return result.toString()
}

private fun exportReportsXlsx(context: Context, uri: Uri, rows: List<List<String>>) {
    val sheet = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rowIndex, row ->
            val excelRow = rowIndex + 1
            append("<row r=\"").append(excelRow).append("\">")
            row.forEachIndexed { columnIndex, value ->
                val ref = xlsxColumnName(columnIndex) + excelRow
                append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                append(xlsxXmlEscape(value))
                append("</t></is></c>")
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }
    val output = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Unable to open the selected Excel destination.")
    output.use { stream ->
        ZipOutputStream(stream).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            entry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Financial Report" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            entry("xl/worksheets/sheet1.xml", sheet)
        }
    }
}