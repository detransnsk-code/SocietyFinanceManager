package com.societyfinancemanager.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun BackupRestorePanel(isMarathi: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val secret = password.toCharArray()
            busy = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        EncryptedDatabaseBackup.createBackup(context, uri, secret)
                    }
                }
                busy = false
                Toast.makeText(
                    context,
                    result.fold(
                        { if (isMarathi) "कूटबद्ध बॅकअप तयार झाला." else "Encrypted backup created successfully." },
                        { (if (isMarathi) "बॅकअप अयशस्वी: " else "Backup failed: ") + (it.message ?: "Unknown error") }
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val restoreBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val secret = password.toCharArray()
            busy = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        EncryptedDatabaseBackup.stageRestore(context, uri, secret)
                    }
                }
                busy = false
                Toast.makeText(
                    context,
                    result.fold(
                        { if (isMarathi) "बॅकअप तपासला. पुनर्संचयित करण्यासाठी अॅप पूर्णपणे बंद करून पुन्हा उघडा." else "Backup validated and staged. Force-stop and reopen the app to apply the restore." },
                        { (if (isMarathi) "पुनर्संचयित अयशस्वी: " else "Restore failed: ") + (it.message ?: "Unknown error") }
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (isMarathi) "कूटबद्ध बॅकअप आणि पुनर्संचयित" else "Encrypted backup and restore",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                if (isMarathi) "किमान १२ अक्षरांचा मजबूत पासवर्ड वापरा. पासवर्ड हरवल्यास बॅकअप उघडता येणार नाही." else "Use a strong password of at least 12 characters. If you lose this password, the backup cannot be opened.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(if (isMarathi) "बॅकअप पासवर्ड" else "Backup password") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy && password.length >= 12,
                    onClick = { createBackup.launch("Society-Finance-Backup-${LocalDate.now()}.sfmbak") },
                    modifier = Modifier.weight(1f)
                ) { Text(if (isMarathi) "बॅकअप तयार करा" else "Create backup") }
                Button(
                    enabled = !busy && password.length >= 12,
                    onClick = { restoreBackup.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text(if (isMarathi) "पुनर्संचयित करा" else "Restore backup") }
            }
            if (busy) Text(if (isMarathi) "प्रक्रिया सुरू आहे…" else "Working…")
            Text(
                if (isMarathi) "पुनर्संचयित करण्यापूर्वी बॅकअपची अखंडता तपासली जाते. विद्यमान डेटाबेस पुढील अॅप सुरू होताना बदलला जातो." else "The backup is integrity-checked before staging. The current database is replaced only on the next cold app start.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
