package de.kontoradar.app.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.kontoradar.app.data.ContractItem
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.Deadline
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.RadarAnalysis
import java.time.ZoneOffset

/** Auswahlfeld ohne experimentelle APIs. */
@Composable
fun <T> SelectField(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            Modifier
                .matchParentSize()
                .clickable { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Kurzer Text zur Frist eines Vertrags, z. B. "Frist in 12 Tagen (03.01.2027)". */
fun deadlineText(c: ContractItem, d: Deadline?): String = when {
    c.status == ContractStatus.CONFIRMED -> "Gekündigt" + (c.confirmedDate?.let { " am ${Fmt.date(it)}" } ?: "")
    c.status == ContractStatus.SENT -> "Kündigung verschickt" + (c.sentDate?.let { " am ${Fmt.date(it)}" } ?: "")
    c.status == ContractStatus.KEPT -> "Bewusst behalten"
    d == null -> "Frist unbekannt – Laufzeit ergänzen"
    d.anytime -> "Jederzeit kündbar" + if (c.noticeValue > 0) " (Frist ${c.noticeValue} ${c.noticeUnit.label})" else ""
    d.daysLeft == 0L -> "Heute letzter Kündigungstag!"
    d.daysLeft == 1L -> "Morgen letzter Kündigungstag"
    else -> "Kündigen bis ${Fmt.date(d.lastNoticeDate)} (in ${d.daysLeft} Tagen)"
}

@Composable
fun deadlineColor(c: ContractItem, d: Deadline?): Color = when {
    c.status != ContractStatus.ACTIVE -> MaterialTheme.colorScheme.onSurfaceVariant
    d == null -> MaterialTheme.colorScheme.onSurfaceVariant
    d.anytime -> MaterialTheme.colorScheme.primary
    d.daysLeft <= 14 -> MaterialTheme.colorScheme.error
    d.daysLeft <= 45 -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.primary
}

/** Trägt die Frist als ganztägigen Termin in den Kalender ein (ohne Kalender-Berechtigung). */
fun addDeadlineToCalendar(context: Context, c: ContractItem, d: Deadline) {
    val begin = d.lastNoticeDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val description = buildString {
        appendLine("Letzter sicherer Tag, um ${c.name} zu kündigen.")
        appendLine("Sonst verlängert sich der Vertrag um ${RadarAnalysis.monthsText(d.renewalMonths)}.")
        if (c.provider.isNotBlank()) appendLine("Anbieter: ${c.provider}")
        if (c.contractNumber.isNotBlank()) appendLine("Vertragsnummer: ${c.contractNumber}")
        if (c.recipientEmail.isNotBlank()) appendLine("Kündigung an: ${c.recipientEmail}")
        append("Kosten: ${Fmt.eur(c.amount)} ${c.cycle.label}")
    }
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, "Kündigen: ${c.name}")
        .putExtra(CalendarContract.Events.DESCRIPTION, description)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 24L * 60 * 60 * 1000)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Keine Kalender-App gefunden.", Toast.LENGTH_SHORT).show()
    }
}
