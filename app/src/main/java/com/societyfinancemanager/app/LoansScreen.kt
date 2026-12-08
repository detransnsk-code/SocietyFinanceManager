package com.societyfinancemanager.app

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

@Composable
internal fun LoansScreen(isMarathi: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val societyDb = remember { SocietyDatabase(context.applicationContext) }
    val loanDb = remember { LoanDatabase(context.applicationContext) }
    val societies = remember { mutableStateListOf<Society>() }
    val loans = remember { mutableStateListOf<Loan>() }

    var formOpen by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Loan?>(null) }
    var chosenSociety by remember { mutableStateOf<Society?>(null) }
    var account by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("Personal") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var principal by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var months by remember { mutableStateOf("") }
    var emi by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var paymentLoan by remember { mutableStateOf<Loan?>(null) }
    var paymentDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var principalPaid by remember { mutableStateOf("") }
    var interestPaid by remember { mutableStateOf("") }
    var chargesPaid by remember { mutableStateOf("") }
    var paymentReference by remember { mutableStateOf("") }
    var paymentNotes by remember { mutableStateOf("") }
    var paymentError by remember { mutableStateOf("") }
    var rateLoan by remember { mutableStateOf<Loan?>(null) }
    var rateEffectiveDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var newAnnualRate by remember { mutableStateOf("") }
    var rateError by remember { mutableStateOf("") }

    fun refresh() {
        societies.clear()
        societies.addAll(societyDb.getAllSocieties())
        loans.clear()
        loans.addAll(loanDb.getAllLoans())
    }
    LaunchedEffect(Unit) { refresh() }

    fun beginAdd() {
        editing = null
        chosenSociety = societies.firstOrNull()
        account = ""
        type = "Personal"
        date = LocalDate.now().toString()
        principal = ""
        rate = ""
        months = ""
        emi = ""
        error = ""
        formOpen = true
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(if (isMarathi) "कर्ज व्यवस्थापन" else "Loan Management", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { beginAdd() }, enabled = societies.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(if (isMarathi) "+ नवीन कर्ज जोडा" else "+ Add New Loan")
        }
        if (societies.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(if (isMarathi) "कर्ज जोडण्यापूर्वी सोसायटी नोंदवा." else "Add a society first to create a loan.")
        }
        Spacer(Modifier.height(12.dp))
        if (loans.isEmpty()) {
            Text(if (isMarathi) "अद्याप कर्ज नोंदवलेले नाही." else "No loans recorded yet.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(loans, key = { it.id }) { loan ->
                    val societyName = societies.firstOrNull { it.id == loan.societyId }?.name ?: "Society"
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            val rateHistory = loanDb.getLoanRateHistory(loan.id)
                            val currentRate = rateHistory.lastOrNull { !it.effectiveFrom.isAfter(LocalDate.now()) }?.annualRatePercent ?: loan.annualInterestRate
                            Text(societyName, style = MaterialTheme.typography.titleMedium)
                            Text((if (isMarathi) "खाते: " else "Account: ") + loan.loanAccountNumber)
                            Text((if (isMarathi) "प्रकार: " else "Type: ") + loan.loanType)
                            Text((if (isMarathi) "मंजूर मूळ रक्कम: ₹" else "Sanctioned principal: ₹") + BigDecimal.valueOf(loan.principalAmountPaise, 2).toPlainString())
                            loanDb.getLoanShareDeductionPaise(loan.id)?.let { deduction ->
                                Text((if (isMarathi) "भागभांडवलासाठी १०% कपात: ₹" else "10% compulsory share deduction: ₹") + BigDecimal.valueOf(deduction, 2).toPlainString())
                                Text((if (isMarathi) "प्रत्यक्ष मिळालेली निव्वळ रक्कम: ₹" else "Net amount disbursed to you: ₹") + BigDecimal.valueOf(Math.subtractExact(loan.principalAmountPaise, deduction), 2).toPlainString())
                            }
                            Text((if (isMarathi) "व्याजदर: " else "Interest: ") + currentRate + "%")
                            Text((if (isMarathi) "कालावधी: " else "Tenure: ") + loan.tenureMonths + " months")
                            Text((if (isMarathi) "मासिक हप्ता: ₹" else "Monthly instalment: ₹") + BigDecimal.valueOf(loan.monthlyInstallmentPaise, 2).toPlainString())
                            Text(if (loan.status == "ACTIVE") "Active" else "Closed")
                            val balance = loanDb.getLoanBalance(loan.id)
                            Text((if (isMarathi) "बाकी मूळ रक्कम: ₹" else "Principal outstanding: ₹") + BigDecimal.valueOf(balance.principalOutstandingPaise, 2).toPlainString())
                            val estimatedMonthlyInterest = LoanInterestCalculator.oneMonthInterestPaise(balance.principalOutstandingPaise, loan.annualInterestRate)
                            val accruedInterestPreview = runCatching {
                                val todayExclusive = LocalDate.now().plusDays(1)
                                DailyLoanInterestCalculator.accruedInterestWithRateHistoryPaise(
                                    loan.principalAmountPaise,
                                    LocalDate.parse(loan.sanctionDate),
                                    todayExclusive,
                                    rateHistory.map {
                                        LoanInterestRateChange(it.effectiveFrom, it.annualRatePercent)
                                    },
                                    loanDb.getPayments(loan.id).mapNotNull { payment ->
                                        val paidDate = LocalDate.parse(payment.paymentDate)
                                        if (payment.principalPaidPaise > 0L && !paidDate.isBefore(LocalDate.parse(loan.sanctionDate)) && paidDate.isBefore(todayExclusive)) {
                                            PrincipalReduction(paidDate, payment.principalPaidPaise)
                                        } else null
                                    }
                                )
                            }.getOrNull()
                            if (accruedInterestPreview != null) {
                                val interestPaidThroughToday = loanDb.getPayments(loan.id)
                                    .filter { !LocalDate.parse(it.paymentDate).isAfter(LocalDate.now()) }
                                    .fold(0L) { total, payment -> Math.addExact(total, payment.interestPaidPaise) }
                                val estimatedUnpaidInterest = (accruedInterestPreview - interestPaidThroughToday).coerceAtLeast(0L)
                                val estimatedPrepaidInterest = (interestPaidThroughToday - accruedInterestPreview).coerceAtLeast(0L)
                                Text((if (isMarathi) "आजपर्यंत एकूण अंदाजे व्याज: ₹" else "Estimated gross accrued interest through today: ₹") + BigDecimal.valueOf(accruedInterestPreview, 2).toPlainString())
                                Text((if (isMarathi) "आजपर्यंत भरलेले व्याज: ₹" else "Interest payments recorded through today: ₹") + BigDecimal.valueOf(interestPaidThroughToday, 2).toPlainString())
                                Text((if (isMarathi) "अंदाजे बाकी व्याज: ₹" else "Estimated unpaid interest (not yet posted): ₹") + BigDecimal.valueOf(estimatedUnpaidInterest, 2).toPlainString())
                                if (estimatedPrepaidInterest > 0L) {
                                    Text((if (isMarathi) "अंदाजापेक्षा जास्त भरलेले व्याज: ₹" else "Interest paid above this estimate: ₹") + BigDecimal.valueOf(estimatedPrepaidInterest, 2).toPlainString())
                                }
                            }
                            Text((if (isMarathi) "अंदाजे एका महिन्याचे व्याज: ₹" else "Estimated one-month interest: ₹") + BigDecimal.valueOf(estimatedMonthlyInterest, 2).toPlainString(), style = MaterialTheme.typography.bodySmall)
                            Text(if (isMarathi) "हा अंदाज आहे. प्रत्यक्ष व्याज सोसायटीच्या दैनंदिन शिल्लक व राउंडिंग नियमांनुसार बदलू शकते." else "Estimate only. Actual interest may differ under the society’s daily-balance and rounding rules.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = {
                                    rateLoan = loan
                                    rateEffectiveDate = LocalDate.now().toString()
                                    newAnnualRate = ""
                                    rateError = ""
                                }) { Text(if (isMarathi) "दर बदल" else "Change rate") }
                                TextButton(onClick = {
                                    paymentLoan = loan
                                    paymentDate = LocalDate.now().toString()
                                    principalPaid = ""
                                    interestPaid = ""
                                    chargesPaid = ""
                                    paymentReference = ""
                                    paymentNotes = ""
                                    paymentError = ""
                                }) { Text(if (isMarathi) "हप्ता नोंदवा" else "Record payment") }
                                TextButton(onClick = {
                                    editing = loan
                                    chosenSociety = societies.firstOrNull { it.id == loan.societyId }
                                    account = loan.loanAccountNumber
                                    type = loan.loanType
                                    date = loan.sanctionDate
                                    principal = BigDecimal.valueOf(loan.principalAmountPaise, 2).toPlainString()
                                    rate = loan.annualInterestRate
                                    months = loan.tenureMonths.toString()
                                    emi = BigDecimal.valueOf(loan.monthlyInstallmentPaise, 2).toPlainString()
                                    error = ""
                                    formOpen = true
                                }) { Text(if (isMarathi) "संपादित करा" else "Edit") }
                                TextButton(onClick = {
                                    loanDb.updateLoanStatus(loan.id, if (loan.status == "ACTIVE") "CLOSED" else "ACTIVE")
                                    refresh()
                                }) { Text(if (loan.status == "ACTIVE") (if (isMarathi) "बंद करा" else "Close") else (if (isMarathi) "पुन्हा सुरू करा" else "Reopen")) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (formOpen) {
        AlertDialog(
            onDismissRequest = { formOpen = false },
            title = { Text(if (editing == null) (if (isMarathi) "नवीन कर्ज" else "Add Loan") else (if (isMarathi) "कर्ज संपादित करा" else "Edit Loan")) },
            text = {
                Column(Modifier.height(440.dp).verticalScroll(rememberScrollState())) {
                    Text(if (isMarathi) "सोसायटी" else "Society")
                    Button(onClick = { pickerOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(chosenSociety?.name ?: (if (isMarathi) "सोसायटी निवडा" else "Select society"))
                    }
                    OutlinedTextField(account, { account = it }, label = { Text(if (isMarathi) "कर्ज खाते क्रमांक" else "Loan account number") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(type, { type = it }, label = { Text(if (isMarathi) "कर्ज प्रकार" else "Loan type") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(date, { date = it }, label = { Text(if (isMarathi) "मंजुरी दिनांक (YYYY-MM-DD)" else "Sanction date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(principal, { principal = it }, label = { Text(if (isMarathi) "मंजूर मूळ रक्कम (₹)" else "Sanctioned principal (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    val previewPrincipalPaise = runCatching {
                        BigDecimal(principal.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                    }.getOrNull()
                    if (editing == null && previewPrincipalPaise != null && previewPrincipalPaise > 0L) {
                        val previewDeduction = LoanShareDeductionCalculator.calculateShareDeductionPaise(previewPrincipalPaise)
                        Text((if (isMarathi) "भागभांडवलासाठी अनिवार्य १०%: ₹" else "Compulsory 10% diverted to shares: ₹") + BigDecimal.valueOf(previewDeduction, 2).toPlainString())
                        Text((if (isMarathi) "तुम्हाला मिळणारी निव्वळ रक्कम: ₹" else "Net amount you receive: ₹") + BigDecimal.valueOf(Math.subtractExact(previewPrincipalPaise, previewDeduction), 2).toPlainString())
                    }
                    OutlinedTextField(rate, { rate = it }, label = { Text(if (isMarathi) "वार्षिक व्याजदर (%)" else "Annual interest rate (%)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(months, { months = it }, label = { Text(if (isMarathi) "कालावधी (महिने)" else "Tenure (months)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(emi, { emi = it }, label = { Text(if (isMarathi) "मासिक हप्ता (₹)" else "Monthly instalment (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    if (error.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    try {
                        val society = chosenSociety ?: throw IllegalArgumentException("Select a society.")
                        require(account.isNotBlank()) { "Enter the loan account number." }
                        require(type.isNotBlank()) { "Enter the loan type." }
                        val parsedDate = LocalDate.parse(date.trim())
                        val principalPaise = BigDecimal(principal.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        val parsedRate = BigDecimal(rate.trim())
                        val tenure = months.trim().toInt()
                        val emiPaise = BigDecimal(emi.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        require(principalPaise > 0) { "Principal must be greater than zero." }
                        require(parsedRate >= BigDecimal.ZERO && parsedRate <= BigDecimal("100")) { "Interest rate must be between 0 and 100." }
                        require(tenure in 1..600) { "Tenure must be between 1 and 600 months." }
                        require(emiPaise >= 0) { "Monthly instalment cannot be negative." }
                        val oldLoan = editing
                        val record = Loan(oldLoan?.id ?: 0L, society.id, account.trim(), type.trim(), parsedDate.toString(), principalPaise, parsedRate.stripTrailingZeros().toPlainString(), tenure, emiPaise, oldLoan?.status ?: "ACTIVE")
                        if (oldLoan == null) loanDb.addLoan(record) else loanDb.updateLoan(record)
                        refresh()
                        formOpen = false
                    } catch (e: Exception) {
                        error = e.message ?: (if (isMarathi) "कर्ज जतन करता आले नाही. या सोसायटीसाठी आधीच कर्ज असू शकते." else "Could not save. This society may already have a loan.")
                    }
                }) { Text(if (isMarathi) "जतन करा" else "Save") }
            },
            dismissButton = { TextButton(onClick = { formOpen = false }) { Text(if (isMarathi) "रद्द करा" else "Cancel") } }
        )
    }


    if (rateLoan != null) {
        val selectedRateLoan = rateLoan!!
        val history = loanDb.getLoanRateHistory(selectedRateLoan.id)
        AlertDialog(
            onDismissRequest = { rateLoan = null },
            title = { Text(if (isMarathi) "व्याजदर इतिहास" else "Loan interest-rate history") },
            text = {
                Column(Modifier.height(420.dp).verticalScroll(rememberScrollState())) {
                    Text(if (isMarathi) "नवीन दर प्रभावी दिनांकापासून लागू होईल. जुने दर बदलले जाणार नाहीत." else "A new rate applies from its effective date. Existing rate history is never overwritten.")
                    history.forEach { item ->
                        Text("${item.effectiveFrom} • ${item.annualRatePercent}%")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        rateEffectiveDate,
                        { rateEffectiveDate = it },
                        label = { Text(if (isMarathi) "प्रभावी दिनांक (YYYY-MM-DD)" else "Effective date (YYYY-MM-DD)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        newAnnualRate,
                        { newAnnualRate = it },
                        label = { Text(if (isMarathi) "नवीन वार्षिक दर (%)" else "New annual rate (%)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    if (rateError.isNotBlank()) Text(rateError, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    try {
                        loanDb.addLoanRateChange(selectedRateLoan.id, LocalDate.parse(rateEffectiveDate.trim()).toString(), newAnnualRate)
                        refresh()
                        rateLoan = null
                    } catch (e: Exception) {
                        rateError = e.message ?: "Could not save rate change."
                    }
                }) { Text(if (isMarathi) "दर जतन करा" else "Save rate") }
            },
            dismissButton = {
                TextButton(onClick = { rateLoan = null }) { Text(if (isMarathi) "बंद करा" else "Close") }
            }
        )
    }

    if (paymentLoan != null) {
        val selected = paymentLoan!!
        val balance = loanDb.getLoanBalance(selected.id)
        AlertDialog(
            onDismissRequest = { paymentLoan = null },
            title = { Text(if (isMarathi) "कर्ज भरणा" else "Loan payments") },
            text = {
                Column(Modifier.height(460.dp).verticalScroll(rememberScrollState())) {
                    Text((if (isMarathi) "बाकी मूळ रक्कम: ₹" else "Principal outstanding: ₹") + BigDecimal.valueOf(balance.principalOutstandingPaise, 2).toPlainString())
                    OutlinedTextField(paymentDate, { paymentDate = it }, label = { Text("Payment date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(principalPaid, { principalPaid = it }, label = { Text(if (isMarathi) "मूळ रक्कम भरली (₹)" else "Principal paid (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(interestPaid, { interestPaid = it }, label = { Text(if (isMarathi) "व्याज भरले (₹)" else "Interest paid (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(chargesPaid, { chargesPaid = it }, label = { Text(if (isMarathi) "दंड / शुल्क भरले (₹)" else "Charges / penalty paid (₹)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(paymentReference, { paymentReference = it }, label = { Text(if (isMarathi) "पावती / संदर्भ" else "Receipt / reference") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(paymentNotes, { paymentNotes = it }, label = { Text(if (isMarathi) "नोंदी" else "Notes") }, modifier = Modifier.fillMaxWidth())
                    if (paymentError.isNotBlank()) Text(paymentError, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(10.dp))
                    Text(if (isMarathi) "मागील भरणे" else "Payment history", style = MaterialTheme.typography.titleMedium)
                    val history = loanDb.getPayments(selected.id)
                    if (history.isEmpty()) Text(if (isMarathi) "अद्याप भरणा नोंद नाही." else "No payments recorded.")
                    history.forEach { payment ->
                        Text(payment.paymentDate + " • Principal ₹" + BigDecimal.valueOf(payment.principalPaidPaise, 2).toPlainString() + " • Interest ₹" + BigDecimal.valueOf(payment.interestPaidPaise, 2).toPlainString() + " • Charges ₹" + BigDecimal.valueOf(payment.chargesPaidPaise, 2).toPlainString())
                        if (payment.reference.isNotBlank()) Text("Ref: " + payment.reference, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    try {
                        fun toPaise(value: String): Long =
                            if (value.isBlank()) 0L else BigDecimal(value.trim()).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        val parsedDate = LocalDate.parse(paymentDate.trim()).toString()
                        loanDb.addPayment(selected.id, parsedDate, toPaise(principalPaid), toPaise(interestPaid), toPaise(chargesPaid), paymentReference, paymentNotes)
                        refresh()
                        paymentLoan = null
                    } catch (e: Exception) {
                        paymentError = e.message ?: "Could not save payment."
                    }
                }) { Text(if (isMarathi) "भरणा जतन करा" else "Save payment") }
            },
            dismissButton = { TextButton(onClick = { paymentLoan = null }) { Text(if (isMarathi) "बंद करा" else "Close") } }
        )
    }

    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text(if (isMarathi) "सोसायटी निवडा" else "Select Society") },
            text = {
                Column {
                    societies.forEach { society ->
                        TextButton(onClick = { chosenSociety = society; pickerOpen = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(society.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickerOpen = false }) { Text(if (isMarathi) "बंद करा" else "Close") } }
        )
    }
}
