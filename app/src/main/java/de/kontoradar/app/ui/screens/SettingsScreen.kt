package de.kontoradar.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.reminders.Notifier
import de.kontoradar.app.ui.components.SelectField
import de.kontoradar.app.viewmodel.KontoRadarUiState
import de.kontoradar.app.viewmodel.KontoRadarViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: KontoRadarUiState,
    viewModel: KontoRadarViewModel,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val s = uiState.settings
    var confirmClear by remember { mutableStateOf(false) }
    // Nach Rückkehr aus den Systemeinstellungen neu prüfen
    val canNotify = remember(uiState.today, s.remindersEnabled, s.askedNotificationPermission) { Notifier.canNotify(context) }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val loadBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readBackup(uri)
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsCard("Absender für Kündigungen") {
            OutlinedTextField(
                value = s.senderName,
                onValueChange = { v -> viewModel.updateSettings { it.copy(senderName = v) } },
                label = { Text("Vor- und Nachname") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = s.senderAddress,
                onValueChange = { v -> viewModel.updateSettings { it.copy(senderAddress = v) } },
                label = { Text("Anschrift (Straße, PLZ Ort)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = s.senderEmail,
                onValueChange = { v -> viewModel.updateSettings { it.copy(senderEmail = v) } },
                label = { Text("Deine E-Mail (für die Bestätigung)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
        }

        SettingsCard("Erinnerungen") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vor Fristen benachrichtigen", modifier = Modifier.weight(1f))
                Switch(
                    checked = s.remindersEnabled,
                    onCheckedChange = { on ->
                        viewModel.updateSettings { it.copy(remindersEnabled = on) }
                        if (on && !canNotify) onRequestNotificationPermission()
                    }
                )
            }
            SelectField(
                label = "Erste Erinnerung",
                options = listOf(7, 14, 30, 45),
                selected = s.reminderLeadDays,
                optionLabel = { "$it Tage vor der Frist" },
                onSelect = { d -> viewModel.updateSettings { it.copy(reminderLeadDays = d) } },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Dazu kommt eine Erinnerung 3 Tage vorher und am Vortag. Außerdem eine Nachfrage, wenn eine Kündigung nach 14 Tagen noch nicht bestätigt ist.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (s.remindersEnabled && !canNotify) {
                Text(
                    "Benachrichtigungen sind für KontoRadar ausgeschaltet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(onClick = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    runCatching { context.startActivity(intent) }
                }) { Text("In den Android-Einstellungen erlauben") }
            }
        }

        SettingsCard("Sicherung") {
            val last = s.lastBackupDate
            val days = last?.let { ChronoUnit.DAYS.between(it, uiState.today) }
            Text(
                when {
                    last == null -> "Noch keine Sicherung. Speichere eine, damit deine Verträge einen Handywechsel oder Verlust überstehen."
                    days == 0L -> "Letzte Sicherung: heute"
                    else -> "Letzte Sicherung: ${Fmt.date(last)} (vor $days Tagen)"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (last == null || (days ?: 0) > 30) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Button(
                onClick = { saveBackup.launch("KontoRadar-Sicherung-${LocalDate.now()}.json") },
                enabled = uiState.contracts.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Sicherung speichern") }
            OutlinedButton(
                onClick = { loadBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Sicherung laden") }
            Text(
                "Speicher die Datei am besten außerhalb des Handys, z. B. in Google Drive. Sie enthält deine Verträge und deinen Absender, aber keine Kontoauszüge.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard("Arbeitszeit-Rechner") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Dein Netto-Stundenlohn", modifier = Modifier.weight(1f))
                Text(
                    String.format(Locale.GERMANY, "%.0f €", s.hourlyRateEuro),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = s.hourlyRateEuro.toFloat(),
                onValueChange = { v -> viewModel.updateSettings { it.copy(hourlyRateEuro = v.roundToInt().toDouble()) } },
                valueRange = 10f..80f
            )
            Text(
                "Zeigt, wie viele Stunden du für ein Abo im Jahr arbeitest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard("Daten") {
            Text(
                "Deine Verträge werden nur auf diesem Handy gespeichert. Kontoauszüge und Fotos werden auf dem Gerät ausgewertet " +
                    "und nicht aufbewahrt – nur die Verträge, die du übernimmst.",
                style = MaterialTheme.typography.bodySmall
            )
            if (uiState.hasSampleData) {
                OutlinedButton(onClick = viewModel::removeSamples, modifier = Modifier.fillMaxWidth()) { Text("Beispielverträge entfernen") }
            } else {
                OutlinedButton(onClick = viewModel::loadSamples, modifier = Modifier.fillMaxWidth()) { Text("Beispielverträge laden") }
            }
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Alle Daten löschen") }
        }

        Text(
            "KontoRadar 2.1 · Keine Rechtsberatung. Fristen bitte im Zweifel im Vertrag prüfen.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    uiState.pendingRestore?.let { snap ->
        val exported = snap.settings.lastBackupDate
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text("Sicherung laden?") },
            text = {
                Text(
                    "Die Datei enthält ${snap.contracts.size} Verträge" +
                        (if (exported != null) " (gesichert am ${Fmt.date(exported)})" else "") + ".\n\n" +
                        if (uiState.contracts.isEmpty()) "Sie werden auf diesem Handy wiederhergestellt."
                        else "Auf diesem Handy sind schon ${uiState.contracts.size} Verträge. Ersetzen löscht sie und übernimmt den Stand der Sicherung. Ergänzen fügt nur hinzu, was fehlt."
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.applyRestore(replace = true) }) {
                    Text(if (uiState.contracts.isEmpty()) "Wiederherstellen" else "Ersetzen")
                }
            },
            dismissButton = {
                Row {
                    if (uiState.contracts.isNotEmpty()) {
                        TextButton(onClick = { viewModel.applyRestore(replace = false) }) { Text("Ergänzen") }
                    }
                    TextButton(onClick = viewModel::cancelRestore) { Text("Abbrechen") }
                }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Alle Daten löschen?") },
            text = { Text("Alle Verträge, Kündigungen und Einstellungen werden von diesem Handy gelöscht. Das lässt sich nicht rückgängig machen.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearAll()
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Abbrechen") } }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
