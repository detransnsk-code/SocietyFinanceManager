
package com.societyfinancemanager.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Apply a validated restore before any screen creates SQLiteOpenHelper instances.
        EncryptedDatabaseBackup.applyPendingRestore(applicationContext)?.let { error ->
            Toast.makeText(
                applicationContext,
                "Backup restore was not applied: $error",
                Toast.LENGTH_LONG
            ).show()
        }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SocietyFinanceApp()
                }
            }
        }
    }
}

private data class AppTab(
    val english: String,
    val marathi: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SocietyFinanceApp() {
    var isMarathi by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = listOf(
        AppTab("Home", "मुख्यपृष्ठ", Icons.Default.Home),
        AppTab("Societies", "संस्था", Icons.Default.People),
        AppTab("Loans", "कर्ज", Icons.Default.AccountBalance),
        AppTab("Shares", "भागभांडवल", Icons.Default.Payments),
        AppTab("Reports", "अहवाल", Icons.Default.Assessment)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.finance_manager_logo),
                            contentDescription = "Finance Manager logo",
                            modifier = Modifier.height(36.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (isMarathi) "सोसायटी फायनान्स मॅनेजर" else "Finance Manager")
                    }
                },
                actions = {
                    TextButton(onClick = { isMarathi = !isMarathi }) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Change language"
                        )
                        Text(if (isMarathi) "English" else "मराठी")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            androidx.compose.material3.Icon(
                                tab.icon,
                                contentDescription = null
                            )
                        },
                        label = {
                            Text(if (isMarathi) tab.marathi else tab.english)
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            0 -> DashboardScreen(
                isMarathi,
                Modifier.padding(innerPadding)
            )

            1 -> SocietiesScreen(
                isMarathi,
                Modifier.padding(innerPadding)
            )

            2 -> LoansScreen(
                isMarathi,
                Modifier.padding(innerPadding)
            )

            3 -> SharesScreen(
                isMarathi,
                Modifier.padding(innerPadding)
            )

            4 -> ReportsScreen(
                isMarathi,
                Modifier.padding(innerPadding)
            )
        }
    }
}

@Composable
private fun DashboardScreen(
    isMarathi: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val societyDatabase = remember { SocietyDatabase(context.applicationContext) }
    val loanDatabase = remember { LoanDatabase(context.applicationContext) }
    val shareLedger = remember { ShareLedgerDatabase(context.applicationContext) }

    var societyCount by remember { mutableIntStateOf(0) }
    var activeLoanCount by remember { mutableIntStateOf(0) }
    var outstandingPrincipalPaise by remember { mutableStateOf(0L) }
    var monthlyInstallmentsPaise by remember { mutableStateOf(0L) }
    var shareCapitalPaise by remember { mutableStateOf(0L) }
    var membershipBalancePaise by remember { mutableStateOf(0L) }
    var isLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val societies = societyDatabase.getAllSocieties()
        val loans = loanDatabase.getAllLoans()
        societyCount = societies.size
        val activeLoans = loans.filter { it.status == "ACTIVE" }
        activeLoanCount = activeLoans.size
        outstandingPrincipalPaise = loans.fold(0L) { total, loan ->
            Math.addExact(total, loanDatabase.getLoanBalance(loan.id).principalOutstandingPaise)
        }
        monthlyInstallmentsPaise = activeLoans.fold(0L) { total, loan ->
            Math.addExact(total, loan.monthlyInstallmentPaise)
        }
        val shareBalances = societies.map { shareLedger.getBalances(it.id) }
        shareCapitalPaise = shareBalances.fold(0L) { total, balance ->
            Math.addExact(total, balance.shareCapitalPaise)
        }
        membershipBalancePaise = shareBalances.fold(0L) { total, balance ->
            Math.addExact(total, balance.membershipBalancePaise)
        }
        isLoaded = true
    }

    fun formatMoney(paise: Long): String =
        java.math.BigDecimal.valueOf(paise, 2)
            .setScale(2, java.math.RoundingMode.HALF_UP)
            .toPlainString()

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 16.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(R.drawable.finance_manager_logo),
                        contentDescription = "BSNL Telecom Cooperative Society Finance Manager logo",
                        modifier = Modifier.height(116.dp),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("BSNL Telecom Cooperative Society", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Finance Manager", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (isMarathi) "कर्ज • भागभांडवल • अहवाल" else "Track Loans • Manage Payments • View Reports",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Text(
                text = if (isMarathi) "आपल्या आर्थिक नोंदींचा आढावा" else "Your financial overview",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isMarathi) "ऑफलाइन सोसायटी व्यवस्थापन" else "Offline society management",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "एकूण कर्जाची मूळ बाकी" else "Total loan principal outstanding",
                value = if (isLoaded) "₹${formatMoney(outstandingPrincipalPaise)}" else "—",
                note = if (isLoaded) {
                    if (isMarathi) "$activeLoanCount सक्रिय कर्जे" else "$activeLoanCount active loan(s)"
                } else {
                    if (isMarathi) "आर्थिक नोंदी लोड होत आहेत" else "Loading financial records"
                }
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "भागभांडवल शिल्लक" else "Share capital balance",
                value = if (isLoaded) "₹${formatMoney(shareCapitalPaise)}" else "—",
                note = if (isMarathi) "नोंदवलेल्या व्यवहारांनुसार" else "Based on recorded share transactions"
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "सभासद निधी शिल्लक" else "Membership balance",
                value = if (isLoaded) "₹${formatMoney(membershipBalancePaise)}" else "—",
                note = if (isMarathi) "प्रत्यक्ष सोसायटी जमा व हस्तांतरणानुसार" else "Actual society receipts less transfers"
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "सक्रिय कर्जांचा मासिक हप्ता" else "Monthly installments for active loans",
                value = if (isLoaded) "₹${formatMoney(monthlyInstallmentsPaise)}" else "—",
                note = if (isLoaded) {
                    if (isMarathi) "एकूण सोसायट्या: $societyCount" else "Societies recorded: $societyCount"
                } else {
                    if (isMarathi) "आर्थिक नोंदी लोड होत आहेत" else "Loading financial records"
                }
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (isMarathi) "महत्त्वाची नोंद" else "Important note",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (isMarathi) {
                            "ही आकडेवारी अॅपमध्ये नोंदवलेल्या व्यवहारांवर आधारित आहे. व्याज, थकबाकी आणि सोसायटीचे अंतिम हिशेब स्वतंत्रपणे तपासा."
                        } else {
                            "Figures are based on transactions entered in the app. Verify interest, arrears and final society statements separately."
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    value: String,
    note: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SocietiesScreen(
    isMarathi: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val database = remember {
        SocietyDatabase(context.applicationContext)
    }

    val societies = remember {
        mutableStateListOf<Society>()
    }

    var showForm by remember { mutableStateOf(false) }
    var editingSociety by remember { mutableStateOf<Society?>(null) }
    var deletingSociety by remember { mutableStateOf<Society?>(null) }

    var societyName by remember { mutableStateOf("") }
    var registrationNumber by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    fun refreshSocieties() {
        societies.clear()
        societies.addAll(database.getAllSocieties())
    }

    LaunchedEffect(database) {
        refreshSocieties()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            if (isMarathi) "सोसायटी व्यवस्थापन" else "Society Management",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                editingSociety = null
                societyName = ""
                registrationNumber = ""
                address = ""
                errorMessage = ""
                showForm = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (isMarathi) "+ नवीन सोसायटी जोडा"
                else "+ Add New Society"
            )
        }

        Spacer(Modifier.height(16.dp))

        if (societies.isEmpty()) {
            Text(
                if (isMarathi) {
                    "अद्याप कोणतीही सोसायटी जोडलेली नाही."
                } else {
                    "No societies added yet."
                },
                style = MaterialTheme.typography.bodyLarge
            )
        } else {
            Text(
                if (isMarathi) "नोंदणीकृत सोसायट्या"
                else "Registered Societies",
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(societies, key = { it.id }) { society ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                society.name,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                "${if (isMarathi) "नोंदणी क्रमांक" else "Registration No."}: " +
                                    (society.registrationNumber.ifBlank {
                                        if (isMarathi) "नाही" else "Not provided"
                                    })
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                "${if (isMarathi) "पत्ता" else "Address"}: " +
                                    (society.address.ifBlank {
                                        if (isMarathi) "नाही" else "Not provided"
                                    })
                            )

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        editingSociety = society
                                        societyName = society.name
                                        registrationNumber = society.registrationNumber
                                        address = society.address
                                        errorMessage = ""
                                        showForm = true
                                    }
                                ) {
                                    Text(if (isMarathi) "संपादित करा" else "Edit")
                                }

                                TextButton(
                                    onClick = {
                                        deletingSociety = society
                                    }
                                ) {
                                    Text(if (isMarathi) "हटवा" else "Delete")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        AlertDialog(
            onDismissRequest = { showForm = false },
            title = {
                Text(
                    if (editingSociety == null) {
                        if (isMarathi) "नवीन सोसायटी" else "Add Society"
                    } else {
                        if (isMarathi) "सोसायटी संपादित करा" else "Edit Society"
                    }
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = societyName,
                        onValueChange = {
                            societyName = it
                            errorMessage = ""
                        },
                        label = {
                            Text(if (isMarathi) "सोसायटीचे नाव" else "Society Name")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = registrationNumber,
                        onValueChange = { registrationNumber = it },
                        label = {
                            Text(
                                if (isMarathi) "नोंदणी क्रमांक"
                                else "Registration Number"
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = {
                            Text(if (isMarathi) "पत्ता" else "Address")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    if (errorMessage.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errorMessage,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (societyName.isBlank()) {
                            errorMessage = if (isMarathi) {
                                "सोसायटीचे नाव आवश्यक आहे."
                            } else {
                                "Society name is required."
                            }
                        } else {
                            try {
                                val existing = editingSociety

                                if (existing == null) {
                                    database.addSociety(
                                        societyName,
                                        registrationNumber,
                                        address
                                    )
                                } else {
                                    database.updateSociety(
                                        existing.copy(
                                            name = societyName.trim(),
                                            registrationNumber = registrationNumber.trim(),
                                            address = address.trim()
                                        )
                                    )
                                }

                                refreshSocieties()
                                showForm = false
                            } catch (exception: Exception) {
                                errorMessage = if (isMarathi) {
                                    "नोंद जतन करता आली नाही."
                                } else {
                                    "Could not save the society. Please try again."
                                }
                            }
                        }
                    }
                ) {
                    Text(if (isMarathi) "जतन करा" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForm = false }) {
                    Text(if (isMarathi) "रद्द करा" else "Cancel")
                }
            }
        )
    }

    deletingSociety?.let { society ->
        AlertDialog(
            onDismissRequest = { deletingSociety = null },
            title = {
                Text(if (isMarathi) "सोसायटी हटवायची?" else "Delete Society?")
            },
            text = {
                Text(
                    if (isMarathi) {
                        "${society.name} हटवायची आहे का?"
                    } else {
                        "Are you sure you want to delete ${society.name}?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        try {
                            database.deleteSociety(society.id)
                            refreshSocieties()
                            deletingSociety = null
                        } catch (exception: Exception) {
                            deletingSociety = null
                            Toast.makeText(
                                context,
                                if (isMarathi) {
                                    "या सोसायटीशी कर्ज जोडलेले असल्यामुळे हटवता येत नाही."
                                } else {
                                    "This society cannot be deleted because a loan is linked to it."
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) {
                    Text(if (isMarathi) "हटवा" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSociety = null }) {
                    Text(if (isMarathi) "रद्द करा" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun PlaceholderScreen(
    title: String,
    isMarathi: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)

        Spacer(Modifier.height(8.dp))

        Text(
            if (isMarathi) {
                "हा विभाग पुढील विकास टप्प्यात तयार केला जाईल."
            } else {
                "This section will be implemented in the next development stage."
            },
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
