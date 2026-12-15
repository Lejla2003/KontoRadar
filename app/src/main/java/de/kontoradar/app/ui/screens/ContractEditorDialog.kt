package de.kontoradar.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.kontoradar.app.data.BillingCycle
import de.kontoradar.app.data.Categories
import de.kontoradar.app.data.ContractItem
import de.kontoradar.app.data.DeadlineCalculator
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.NoticeUnit
import de.kontoradar.app.ui.components.SelectField
import de.kontoradar.app.ui.components.deadlineText

@Composable
fun ContractEditorDialog(
    initial: ContractItem,
    isNew: Boolean,
    onSave: (ContractItem) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var provider by remember(initial.id) { mutableStateOf(initial.provider) }
    var email by remember(initial.id) { mutableStateOf(initial.recipientEmail) }
    var cc by remember(initial.id) { mutableStateOf(initial.ccEmail) }
    var number by remember(initial.id) { mutableStateOf(initial.contractNumber) }
    var category by remember(initial.id) { mutableStateOf(initial.category) }
    var amount by remember(initial.id) { mutableStateOf(Fmt.number(initial.amount)) }
    var previous by remember(initial.id) { mutableStateOf(initial.previousAmount?.let(Fmt::number).orEmpty()) }
    var cycle by remember(initial.id) { mutableStateOf(initial.cycle) }
    var start by remember(initial.id) { mutableStateOf(initial.startDate?.let(Fmt::date).orEmpty()) }
    var minTerm by remember(initial.id) { mutableStateOf(initial.minTermMonths.toString()) }
    var renewal by remember(initial.id) { mutableStateOf(initial.renewalMonths.toString()) }
    var notice by remember(initial.id) { mutableStateOf(initial.noticeValue.toString()) }
    var noticeUnit by remember(initial.id) { mutableStateOf(initial.noticeUnit) }
    var anytime by remember(initial.id) { mutableStateOf(initial.cancelAnytime) }
    var rarely by remember(initial.id) { mutableStateOf(initial.rarelyUsed) }
    var note by remember(initial.id) { mutableStateOf(initial.note) }
    var showErrors by remember { mutableStateOf(false) }

    val amountValue = Fmt.parseAmount(amount)
    val startValue = Fmt.parseDate(start)
    val nameError = name.isBlank()
    val amountError = amountValue == null || amountValue < 0
    val startError = start.isNotBlank() && startValue == null

    fun build(): ContractItem = initial.copy(
        name = name.trim(),
        provider = provider.trim(),
        recipientEmail = email.trim(),
        ccEmail = cc.trim(),
        contractNumber = number.trim(),
        category = category,
        amount = amountValue ?: 0.0,
        previousAmount = Fmt.parseAmount(previous)?.takeIf { it > 0 },
        cycle = cycle,
        startDate = startValue,
        minTermMonths = minTerm.toIntOrNull()?.coerceIn(0, 120) ?: 0,
        renewalMonths = renewal.toIntOrNull()?.coerceIn(1, 60) ?: 1,
        noticeValue = notice.toIntOrNull()?.coerceIn(0, 365) ?: 0,
        noticeUnit = noticeUnit,
        cancelAnytime = anytime,
        rarelyUsed = rarely,
        note = note.trim()
    )

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Schließen") }
                    Text(
                        if (isNew) "Neuer Vertrag" else "Vertrag bearbeiten",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (nameError || amountError || startError) showErrors = true else onSave(build())
                    }) { Text("Speichern", fontWeight = FontWeight.Bold) }
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (initial.sourceTag != "Von Hand" && isNew) {
                        Text(
                            "Aus ${initial.sourceTag} übernommen. Bitte prüfen – nicht erkannte Felder sind leer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Section("Allgemein")
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Name *") }, singleLine = true,
                        isError = showErrors && nameError,
                        supportingText = { if (showErrors && nameError) Text("Bitte einen Namen eingeben") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = provider, onValueChange = { provider = it },
                        label = { Text("Anbieter (Firma)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    SelectField("Kategorie", Categories.all, category, { it }, { category = it }, Modifier.fillMaxWidth())

                    Section("Kosten")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amount, onValueChange = { amount = it },
                            label = { Text("Betrag € *") }, singleLine = true,
                            isError = showErrors && amountError,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        SelectField("Zahlweise", BillingCycle.entries, cycle, { it.label }, { cycle = it }, Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = previous, onValueChange = { previous = it },
                        label = { Text("Früherer Betrag € (falls teurer geworden)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    CheckRow("Nutze ich kaum", rarely) { rarely = it }

                    Section("Laufzeit & Kündigungsfrist")
                    CheckRow("Jederzeit kündbar (keine Mindestlaufzeit mehr)", anytime) { anytime = it }
                    if (!anytime) {
                        OutlinedTextField(
                            value = start, onValueChange = { start = it },
                            label = { Text("Vertragsbeginn (TT.MM.JJJJ)") }, singleLine = true,
                            isError = startError,
                            supportingText = { if (startError) Text("Datum z. B. als 01.03.2025 eingeben") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField("Mindestlaufzeit (Monate)", minTerm, { minTerm = it }, Modifier.weight(1f))
                            NumberField("Verlängert um (Monate)", renewal, { renewal = it }, Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Kündigungsfrist", notice, { notice = it }, Modifier.weight(1f))
                        SelectField("Einheit", NoticeUnit.entries, noticeUnit, { it.label }, { noticeUnit = it }, Modifier.weight(1f))
                    }
                    Text(
                        "Seit März 2022 sind neue Verträge nach der Mindestlaufzeit meist monatlich kündbar (Verlängerung um 1 Monat, Frist 1 Monat). Im Zweifel in deinen Vertragsunterlagen nachsehen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Live-Vorschau der berechneten Frist
                    val preview = build()
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(
                            deadlineText(preview, DeadlineCalculator.compute(preview)),
                            modifier = Modifier.padding(12.dp),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Section("Kündigung")
                    OutlinedTextField(
                        value = email, onValueChange = { email = it },
                        label = { Text("E-Mail für Kündigungen") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cc, onValueChange = { cc = it },
                        label = { Text("CC (optional)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = number, onValueChange = { number = it },
                        label = { Text("Vertrags-/Kundennummer") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note, onValueChange = { note = it },
                        label = { Text("Notiz") }, minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter(Char::isDigit).take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}
