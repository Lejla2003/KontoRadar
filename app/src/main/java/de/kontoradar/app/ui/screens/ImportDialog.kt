package de.kontoradar.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.RecurringCandidate
import de.kontoradar.app.viewmodel.KontoRadarViewModel
import java.io.File

@Composable
fun ImportHybridDialog(
    viewModel: KontoRadarViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var showBankHelp by remember { mutableStateOf(false) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingPhotoUri
        if (success && uri != null) {
            viewModel.runOcrFromImageUri(uri)
            onDismiss()
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            viewModel.runOcrFromImageUri(uri)
            onDismiss()
        }
    }
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            viewModel.importStatement(uri)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verträge finden", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        pickCsv.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel", "application/octet-stream")
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Kontoauszug (CSV) durchsuchen")
                }
                Text(
                    if (showBankHelp) {
                        "Im Online-Banking unter Umsätze den Zeitraum auf mindestens 3, besser 12 Monate stellen und „Export als CSV“ wählen. " +
                            "Funktioniert mit Sparkasse, Volksbank, DKB, ING, comdirect, N26 und den meisten anderen Banken. Die Datei wird nur auf dem Handy ausgewertet."
                    } else "Wie bekomme ich die CSV-Datei? ›",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showBankHelp = !showBankHelp }
                )

                OutlinedButton(
                    onClick = {
                        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                        val photoFile = File(dir, "vertrag_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                        pendingPhotoUri = uri
                        takePicture.launch(uri)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Vertrag abfotografieren")
                }

                OutlinedButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Foto oder Scan aus der Galerie")
                }

                OutlinedButton(
                    onClick = {
                        viewModel.openNewContract()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Von Hand eintragen")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } }
    )
}

/** Zeigt die im Kontoauszug gefundenen regelmäßigen Abbuchungen zur Auswahl. */
@Composable
fun ImportReviewDialog(
    candidates: List<RecurringCandidate>,
    transactionCount: Int,
    onAccept: (List<RecurringCandidate>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(candidates) { mutableStateOf(candidates.map { it.id }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${candidates.size} regelmäßige Abbuchungen gefunden", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Aus $transactionCount Buchungen. Wähle, was ein Abo oder Vertrag ist. Gesamt ausgewählt: " +
                        Fmt.eur(candidates.filter { it.id in selected }.sumOf { it.monthlyAmount }) + " im Monat.",
                    style = MaterialTheme.typography.bodySmall
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(candidates, key = { it.id }) { c ->
                        val checked = c.id in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selected = if (checked) selected - c.id else selected + c.id }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected = if (it) selected + c.id else selected - c.id }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(c.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${Fmt.eur(c.amount)} ${c.cycle.label} · ${c.occurrences}× seit ${Fmt.date(c.firstDate)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                c.previousAmount?.let {
                                    Text(
                                        "Preis gestiegen: vorher ${Fmt.eur(it)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAccept(candidates.filter { it.id in selected }) },
                enabled = selected.isNotEmpty()
            ) { Text("${selected.size} übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
