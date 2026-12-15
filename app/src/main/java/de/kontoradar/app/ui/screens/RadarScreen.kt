package de.kontoradar.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.kontoradar.app.data.AlertSeverity
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.RadarAlert
import de.kontoradar.app.ui.components.deadlineColor
import de.kontoradar.app.ui.components.deadlineText
import de.kontoradar.app.viewmodel.KontoRadarUiState
import de.kontoradar.app.viewmodel.KontoRadarViewModel

@Composable
fun RadarScreen(
    uiState: KontoRadarUiState,
    viewModel: KontoRadarViewModel,
    onNavigateTab: (Int) -> Unit,
    onOpenImportSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alerts = uiState.alerts
    val upcoming = uiState.contracts
        .filter { it.status == ContractStatus.ACTIVE }
        .mapNotNull { c -> uiState.deadlineOf(c)?.takeIf { !it.anytime }?.let { c to it } }
        .sortedBy { it.second.daysLeft }
        .take(4)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!uiState.loaded) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            return@LazyColumn
        }

        if (uiState.contracts.isEmpty()) {
            item {
                WelcomeCard(
                    onImport = onOpenImportSheet,
                    onManual = viewModel::openNewContract,
                    onSamples = viewModel::loadSamples
                )
            }
            return@LazyColumn
        }

        item { SummaryHeaderCard(uiState) }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenImportSheet, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan / Import")
                }
                OutlinedButton(onClick = viewModel::openNewContract, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Vertrag")
                }
            }
        }

        if (upcoming.isNotEmpty()) {
            item { SectionTitle("Nächste Fristen") }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        upcoming.forEach { (c, d) ->
                            val progress = (1f - (d.daysLeft.coerceIn(0L, 90L) / 90f)).coerceIn(0.03f, 1f)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectContract(c.id) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(c.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(
                                        if (d.daysLeft <= 1) deadlineText(c, d) else "${d.daysLeft} Tage",
                                        color = deadlineColor(c, d),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = deadlineColor(c, d),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    "Bis ${Fmt.date(d.lastNoticeDate)} kündigen · läuft sonst bis ${Fmt.date(d.termEnd.plusMonths(d.renewalMonths.toLong()))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Radar-Hinweise (${alerts.size})") }

        if (alerts.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Keine Frist in den nächsten ${uiState.settings.reminderLeadDays} Tagen, keine Preissprünge. Alles im grünen Bereich.")
                    }
                }
            }
        } else {
            items(alerts, key = { it.contract.id }) { alert ->
                RadarAlertCard(
                    alert = alert,
                    onPrepareCancel = {
                        viewModel.prepareCancellation(alert.contract)
                        onNavigateTab(2)
                    },
                    onKeep = { viewModel.markKept(alert.contract.id) },
                    onConfirmed = { viewModel.markConfirmed(alert.contract.id) },
                    onInspect = { viewModel.selectContract(alert.contract.id) }
                )
            }
        }

        val lastBackup = uiState.settings.lastBackupDate
        val backupOverdue = lastBackup == null || java.time.temporal.ChronoUnit.DAYS.between(lastBackup, uiState.today) > 30
        if (uiState.contracts.count { it.sourceTag != "Beispiel" } >= 3 && backupOverdue) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateTab(3) }
                ) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Backup, contentDescription = null)
                        Text(
                            if (lastBackup == null) "Noch keine Sicherung deiner Verträge. Jetzt in den Einstellungen speichern."
                            else "Letzte Sicherung ist über 2 Monate alt. Tipp hier, um eine neue zu speichern.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        val missing = uiState.contracts.count { it.status == ContractStatus.ACTIVE && !it.hasTermData }
        if (missing > 0) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateTab(1) }
                ) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.EditCalendar, contentDescription = null)
                        Text(
                            "Bei $missing Vertrag/Verträgen fehlen Vertragsbeginn oder Kündigungsfrist. Ergänze sie, damit der Radar rechtzeitig warnt.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun WelcomeCard(onImport: () -> Unit, onManual: () -> Unit, onSamples: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Willkommen beim KontoRadar", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Finde alle Abos und Verträge, verpasse keine Kündigungsfrist mehr und sieh, was dich das im Jahr kostet. " +
                    "Alles bleibt auf deinem Handy.",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Kontoauszug oder Vertrag scannen")
            }
            OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                Text("Vertrag von Hand eintragen")
            }
            TextButton(onClick = onSamples, modifier = Modifier.fillMaxWidth()) {
                Text("Erst mal mit Beispielen ausprobieren")
            }
        }
    }
}

@Composable
private fun SummaryHeaderCard(uiState: KontoRadarUiState) {
    val rate = uiState.settings.hourlyRateEuro
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Laufende Fixkosten", style = MaterialTheme.typography.labelLarge)
            Text(
                text = "${Fmt.eur(uiState.totalMonthlyCost)} / Monat",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${Fmt.eur(uiState.totalAnnualCost)} im Jahr · das sind ${Fmt.hours(uiState.totalAnnualCost, rate)}",
                style = MaterialTheme.typography.bodyMedium
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Savings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Prüfpotenzial: bis zu ${Fmt.eur(uiState.potentialMonthlySavings * 12)} im Jahr",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (uiState.savedAnnual > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Schon gespart: ${Fmt.eur(uiState.savedAnnual)} im Jahr",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun RadarAlertCard(
    alert: RadarAlert,
    onPrepareCancel: () -> Unit,
    onKeep: () -> Unit,
    onConfirmed: () -> Unit,
    onInspect: () -> Unit
) {
    val contract = alert.contract
    val containerColor = when (alert.severity) {
        AlertSeverity.CRITICAL -> MaterialTheme.colorScheme.errorContainer
        AlertSeverity.WARNING -> MaterialTheme.colorScheme.secondaryContainer
        AlertSeverity.INFO -> MaterialTheme.colorScheme.surface
    }

    Card(colors = CardDefaults.cardColors(containerColor = containerColor), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = contract.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(
                    onClick = onInspect,
                    label = { Text("${Fmt.eur(contract.amount)}/${contract.cycle.shortLabel}") }
                )
            }
            Text(alert.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            alert.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alert.awaitingConfirmation) {
                    Button(onClick = onConfirmed, modifier = Modifier.weight(1f)) { Text("Bestätigt") }
                    OutlinedButton(onClick = onPrepareCancel, modifier = Modifier.weight(1f)) { Text("Nachhaken") }
                } else {
                    Button(onClick = onPrepareCancel, modifier = Modifier.weight(1f)) { Text("Kündigen") }
                    OutlinedButton(onClick = onKeep, modifier = Modifier.weight(1f)) { Text("Behalten") }
                }
            }
        }
    }
}
