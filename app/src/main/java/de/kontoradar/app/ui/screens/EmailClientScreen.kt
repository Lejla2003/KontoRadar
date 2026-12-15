package de.kontoradar.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.EmailMessage
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.MailFolder
import de.kontoradar.app.viewmodel.KontoRadarUiState
import de.kontoradar.app.viewmodel.KontoRadarViewModel

/** Kündigungen schreiben, verschicken (über Mail-App oder Teilen) und nachverfolgen. */
@Composable
fun EmailClientScreen(
    uiState: KontoRadarUiState,
    viewModel: KontoRadarViewModel,
    onNavigateTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val composer = uiState.composer
    val folderMails = uiState.emails.filter { it.folder == uiState.selectedMailFolder }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (composer != null && uiState.pendingSendMode != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hast du die Kündigung für ${composer.contractName} abgeschickt?", fontWeight = FontWeight.Bold)
                        Text(
                            "Dann trage ich sie als verschickt ein und erinnere dich, falls keine Bestätigung kommt.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.confirmSent(true) }) { Text("Ja, verschickt") }
                            OutlinedButton(onClick = { viewModel.confirmSent(false) }) { Text("Noch nicht") }
                        }
                    }
                }
            }
        }

        item {
            if (composer == null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Kündigung schreiben", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Tipp im Radar oder bei einem Vertrag auf „Kündigen“. Das Schreiben wird mit deinen Daten, der Vertragsnummer und dem richtigen Termin vorbereitet.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (uiState.settings.senderName.isBlank()) {
                            Text(
                                "Trag vorher in den Einstellungen deinen Namen und deine Anschrift ein.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = { onNavigateTab(3) }) { Text("Zu den Einstellungen") }
                        }
                    }
                }
            } else {
                ComposerCard(
                    uiState = uiState,
                    viewModel = viewModel,
                    onMailApp = { viewModel.openInMailApp(context) },
                    onShare = { viewModel.shareCancellation(context) },
                    onCopy = {
                        clipboard.setText(AnnotatedString(composer.body))
                        viewModel.markPendingSend("Kopiert (Website, Brief o. Ä.)")
                    },
                    onSettings = { onNavigateTab(3) }
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MailFolder.entries.forEach { folder ->
                    val count = uiState.emails.count { it.folder == folder }
                    FilterChip(
                        selected = uiState.selectedMailFolder == folder,
                        onClick = { viewModel.selectMailFolder(folder) },
                        label = { Text("${folder.label} ($count)") }
                    )
                }
            }
        }

        if (folderMails.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text(
                        "Noch nichts unter „${uiState.selectedMailFolder.label}“.",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            items(folderMails, key = { it.id }) { mail ->
                val contract = uiState.contracts.find { it.id == mail.contractId }
                MailEntryCard(
                    mail = mail,
                    awaitingConfirmation = mail.folder == MailFolder.SENT && contract?.status == ContractStatus.SENT,
                    onConfirmed = { contract?.let { viewModel.markConfirmed(it.id) } }
                )
            }
        }
    }
}

@Composable
private fun ComposerCard(
    uiState: KontoRadarUiState,
    viewModel: KontoRadarViewModel,
    onMailApp: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onSettings: () -> Unit
) {
    val c = uiState.composer ?: return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Kündigung: ${c.contractName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = viewModel::discardComposer) {
                    Icon(Icons.Outlined.Close, contentDescription = "Verwerfen")
                }
            }
            if (uiState.settings.senderName.isBlank() || uiState.settings.senderAddress.isBlank()) {
                Text(
                    "Dein Name oder deine Anschrift fehlt noch – im Text stehen Platzhalter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onSettings) { Text("Absender eintragen") }
            }
            OutlinedTextField(
                value = c.to,
                onValueChange = { v -> viewModel.updateComposer { it.copy(to = v) } },
                label = { Text("An (E-Mail des Anbieters)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = c.cc,
                onValueChange = { v -> viewModel.updateComposer { it.copy(cc = v) } },
                label = { Text("CC (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = c.subject,
                onValueChange = { v -> viewModel.updateComposer { it.copy(subject = v) } },
                label = { Text("Betreff") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = c.body,
                onValueChange = { v -> viewModel.updateComposer { it.copy(body = v) } },
                label = { Text("Kündigungstext") },
                minLines = 6,
                maxLines = 14,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = onMailApp, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("In Mail-App öffnen und senden")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Teilen")
                }
                OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kopieren")
                }
            }
            Text(
                "Sicherster Weg bei wichtigen Verträgen: per E-Mail mit Eingangsbestätigung oder als Einschreiben. " +
                    "Viele Anbieter haben außerdem einen Kündigungsbutton auf ihrer Website.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MailEntryCard(
    mail: EmailMessage,
    awaitingConfirmation: Boolean,
    onConfirmed: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mail.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(Fmt.date(mail.date), style = MaterialTheme.typography.labelSmall)
            }
            Text(
                (if (mail.toAddress.isNotBlank()) "An: ${mail.toAddress} · " else "") + mail.deliveryMode,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                mail.body,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Weniger" else "Ganzer Text") }
                if (awaitingConfirmation) {
                    TextButton(onClick = onConfirmed) {
                        Icon(Icons.Outlined.MarkEmailRead, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bestätigung erhalten")
                    }
                }
            }
        }
    }
}
