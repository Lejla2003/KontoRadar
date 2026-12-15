package de.kontoradar.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.kontoradar.app.data.ContractItem
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.SavingsHint
import de.kontoradar.app.ui.components.deadlineColor
import de.kontoradar.app.ui.components.deadlineText
import de.kontoradar.app.viewmodel.KontoRadarUiState
import de.kontoradar.app.viewmodel.KontoRadarViewModel

private enum class ContractFilter(val label: String) { RUNNING("Laufend"), DONE("Erledigt"), ALL("Alle") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractsAndLeaksScreen(
    uiState: KontoRadarUiState,
    viewModel: KontoRadarViewModel,
    modifier: Modifier = Modifier
) {
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    val hints = uiState.hints

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedSection) {
            Tab(
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                text = { Text("Verträge (${uiState.runningContracts.size})") }
            )
            Tab(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                text = { Text("Spar-Hinweise (${hints.size})") }
            )
        }
        if (selectedSection == 0) ContractList(uiState, viewModel) else HintList(hints, uiState, viewModel)
    }
}

@Composable
private fun ContractList(uiState: KontoRadarUiState, viewModel: KontoRadarViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ContractFilter.RUNNING) }

    val shown = uiState.contracts
        .filter {
            when (filter) {
                ContractFilter.RUNNING -> it.isRunning
                ContractFilter.DONE -> !it.isRunning
                ContractFilter.ALL -> true
            }
        }
        .filter { q ->
            query.isBlank() || listOf(q.name, q.provider, q.category, q.contractNumber)
                .any { it.contains(query.trim(), ignoreCase = true) }
        }
        .sortedWith(compareBy<ContractItem> { uiState.deadlineOf(it)?.takeIf { d -> !d.anytime }?.daysLeft ?: Long.MAX_VALUE }
            .thenByDescending { it.monthlyAmount })

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Suchen …") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContractFilter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Text(
                            if (uiState.contracts.isEmpty()) "Noch keine Verträge. Tipp unten rechts auf +."
                            else "Keine Verträge in dieser Ansicht.",
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            items(shown, key = { it.id }) { contract ->
                ContractRowCard(contract, uiState, onClick = { viewModel.selectContract(contract.id) })
            }
        }
        ExtendedFloatingActionButton(
            onClick = viewModel::openNewContract,
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("Vertrag") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }
}

@Composable
private fun ContractRowCard(contract: ContractItem, uiState: KontoRadarUiState, onClick: () -> Unit) {
    val d = uiState.deadlineOf(contract)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(contract.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    deadlineText(contract, d),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = deadlineColor(contract, d)
                )
                Text(
                    "${contract.category} · ${Fmt.eur(contract.annualAmount)} im Jahr" +
                        if (contract.sourceTag == "Beispiel") " · Beispiel" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.eur(contract.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("pro ${contract.cycle.shortLabel}", style = MaterialTheme.typography.labelSmall)
                if (contract.hasPriceIncrease) {
                    Text(
                        "teurer",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun HintList(hints: List<SavingsHint>, uiState: KontoRadarUiState, viewModel: KontoRadarViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (hints.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text("Keine offenen Spar-Hinweise. Gut aufgestellt!", modifier = Modifier.padding(16.dp))
                }
            }
        } else {
            item {
                Text(
                    "Bis zu ${Fmt.eur(uiState.potentialMonthlySavings * 12)} im Jahr – das sind ${Fmt.hours(uiState.potentialMonthlySavings * 12, uiState.settings.hourlyRateEuro)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        items(hints, key = { it.id }) { hint ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(hint.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(hint.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (hint.monthlyAmount > 0) {
                            Text(
                                "−${Fmt.eur(hint.monthlyAmount * 12)}/J",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Text(hint.description, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (hint.contractIds.size == 1) {
                            TextButton(onClick = { viewModel.selectContract(hint.contractIds.first()) }) { Text("Ansehen") }
                        } else if (hint.category == "Daten ergänzen") {
                            val first = uiState.contracts.find { it.id == hint.contractIds.first() }
                            if (first != null) TextButton(onClick = { viewModel.openEditor(first) }) { Text("Ergänzen") }
                        }
                        TextButton(onClick = { viewModel.dismissHint(hint.id) }) { Text("Passt so") }
                    }
                }
            }
        }
    }
}

/** Details zu einem Vertrag mit allen Aktionen. Wird von jedem Tab aus geöffnet. */
@Composable
fun ContractDetailDialog(
    contract: ContractItem,
    uiState: KontoRadarUiState,
    onDismiss: () -> Unit,
    onCancelNow: () -> Unit,
    onEdit: () -> Unit,
    onCalendar: () -> Unit,
    onKeep: () -> Unit,
    onReactivate: () -> Unit,
    onConfirmed: () -> Unit,
    onDelete: () -> Unit
) {
    val d = uiState.deadlineOf(contract)
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(contract.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(deadlineText(contract, d), color = deadlineColor(contract, d), fontWeight = FontWeight.SemiBold)
                if (d != null && !d.anytime && contract.status == ContractStatus.ACTIVE) {
                    Text("Vertragsende bei Kündigung: ${Fmt.date(d.termEnd)}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                DetailLine("Kosten", "${Fmt.eur(contract.amount)} ${contract.cycle.label} (${Fmt.eur(contract.annualAmount)} im Jahr)")
                contract.previousAmount?.let { DetailLine("Vorher", Fmt.eur(it)) }
                DetailLine("Arbeitszeit", Fmt.hours(contract.annualAmount, uiState.settings.hourlyRateEuro) + " im Jahr")
                if (contract.provider.isNotBlank()) DetailLine("Anbieter", contract.provider)
                if (contract.recipientEmail.isNotBlank()) DetailLine("Kündigung an", contract.recipientEmail)
                if (contract.contractNumber.isNotBlank()) DetailLine("Vertragsnr.", contract.contractNumber)
                contract.startDate?.let { DetailLine("Beginn", Fmt.date(it)) }
                if (!contract.cancelAnytime && contract.startDate != null) {
                    DetailLine(
                        "Laufzeit",
                        "${contract.minTermMonths} Monate, dann je ${contract.renewalMonths} · Frist ${contract.noticeValue} ${contract.noticeUnit.label}"
                    )
                }
                DetailLine("Status", contract.status.label)
                DetailLine("Quelle", contract.sourceTag)
                if (contract.note.isNotBlank()) DetailLine("Notiz", contract.note)

                Spacer(Modifier.height(6.dp))
                when (contract.status) {
                    ContractStatus.ACTIVE -> {
                        Button(onClick = onCancelNow, modifier = Modifier.fillMaxWidth()) { Text("Kündigung schreiben") }
                        if (d != null && !d.anytime) {
                            OutlinedButton(onClick = onCalendar, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Frist in Kalender eintragen")
                            }
                        }
                        OutlinedButton(onClick = onKeep, modifier = Modifier.fillMaxWidth()) { Text("Bewusst behalten") }
                    }
                    ContractStatus.SENT -> {
                        Button(onClick = onConfirmed, modifier = Modifier.fillMaxWidth()) { Text("Bestätigung erhalten") }
                        OutlinedButton(onClick = onCancelNow, modifier = Modifier.fillMaxWidth()) { Text("Erneut senden / nachhaken") }
                    }
                    else -> OutlinedButton(onClick = onReactivate, modifier = Modifier.fillMaxWidth()) { Text("Wieder als aktiv führen") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Bearbeiten")
                    }
                    TextButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Löschen")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("„${contract.name}“ löschen?") },
            text = { Text("Der Vertrag verschwindet aus der Übersicht. Kündigen tut das nichts.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } }
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(92.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
