package com.societyfinancemanager.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                    Text(if (isMarathi) "सोसायटी फायनान्स मॅनेजर" else "Society Finance Manager")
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
                        icon = { androidx.compose.material3.Icon(tab.icon, contentDescription = null) },
                        label = { Text(if (isMarathi) tab.marathi else tab.english) }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            0 -> DashboardScreen(isMarathi, Modifier.padding(innerPadding))
            else -> PlaceholderScreen(
                title = if (isMarathi) tabs[selectedTab].marathi else tabs[selectedTab].english,
                isMarathi = isMarathi,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

@Composable
private fun DashboardScreen(isMarathi: Boolean, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                title = if (isMarathi) "एकूण कर्ज बाकी" else "Total loan outstanding",
                value = "₹0.00",
                note = if (isMarathi) "नोंदी जोडल्यानंतर येथे दिसेल" else "Will appear after you add records"
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "भागभांडवल शिल्लक" else "Share capital balance",
                value = "₹0.00",
                note = if (isMarathi) "प्रारंभिक नमुना मूल्य" else "Initial sample value"
            )
        }
        item {
            SummaryCard(
                title = if (isMarathi) "या महिन्याची EMI" else "This month's EMI",
                value = "₹0.00",
                note = if (isMarathi) "अद्याप कोणतेही कर्ज नोंदवलेले नाही" else "No loans recorded yet"
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (isMarathi) "पुढील टप्पा" else "Next development step",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (isMarathi) "सोसायटी नोंदणी आणि सुरक्षित स्थानिक डेटाबेस तयार केला जाईल."
                        else "We will add society registration and a secure local database next."
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(title: String, value: String, note: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, isMarathi: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            if (isMarathi) "हा विभाग पुढील विकास टप्प्यात तयार केला जाईल."
            else "This section will be implemented in the next development stage.",
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
