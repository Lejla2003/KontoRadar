package de.kontoradar.app.viewmodel

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.kontoradar.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Banner(val text: String, val undoable: Boolean = false)

data class Composer(
    val contractId: String?,
    val contractName: String,
    val to: String,
    val cc: String,
    val subject: String,
    val body: String
)

data class KontoRadarUiState(
    val loaded: Boolean = false,
    val contracts: List<ContractItem> = emptyList(),
    val emails: List<EmailMessage> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val dismissedHints: Set<String> = emptySet(),
    val today: LocalDate = LocalDate.now(),
    val selectedContractId: String? = null,
    /** Vertrag, der gerade bearbeitet oder neu angelegt wird. */
    val editor: ContractItem? = null,
    val importCandidates: List<RecurringCandidate>? = null,
    val importTransactionCount: Int = 0,
    val composer: Composer? = null,
    /** Mail-App oder Teilen wurde geöffnet – wir fragen nach, ob wirklich verschickt wurde. Wert = Versandweg. */
    val pendingSendMode: String? = null,
    val selectedMailFolder: MailFolder = MailFolder.SENT,
    val busyText: String? = null,
    /** Eingelesene Sicherung, die noch bestätigt werden muss. */
    val pendingRestore: StoreSnapshot? = null,
    val banner: Banner? = null
) {
    val runningContracts: List<ContractItem>
        get() = contracts.filter { it.isRunning }

    val totalMonthlyCost: Double
        get() = runningContracts.sumOf { it.monthlyAmount }

    val totalAnnualCost: Double
        get() = totalMonthlyCost * 12.0

    val alerts: List<RadarAlert>
        get() = RadarAnalysis.alerts(contracts, today, settings.reminderLeadDays)

    val hints: List<SavingsHint>
        get() = RadarAnalysis.hints(contracts).filter { it.id !in dismissedHints }

    /** Grobe Obergrenze: kaum genutzte Verträge, Preiserhöhungen und doppelte Dienste. */
    val potentialMonthlySavings: Double
        get() = hints.filter { it.category != "Daten ergänzen" }.sumOf { it.monthlyAmount }

    /** Was durch bestätigte Kündigungen im Jahr nicht mehr abgebucht wird. */
    val savedAnnual: Double
        get() = contracts.filter { it.status == ContractStatus.CONFIRMED }.sumOf { it.annualAmount }

    val hasSampleData: Boolean
        get() = contracts.any { it.sourceTag == SampleData.TAG }

    fun deadlineOf(c: ContractItem): Deadline? = DeadlineCalculator.compute(c, today)
}

class KontoRadarViewModel(application: Application) : AndroidViewModel(application) {

    private val store = KontoRadarStore(application)
    private val _uiState = MutableStateFlow(KontoRadarUiState())
    val uiState: StateFlow<KontoRadarUiState> = _uiState.asStateFlow()

    private var lastDeleted: Pair<Int, ContractItem>? = null

    init {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) { store.load() }
            _uiState.update {
                it.copy(
                    loaded = true,
                    contracts = snapshot.contracts,
                    emails = snapshot.emails,
                    settings = snapshot.settings,
                    dismissedHints = snapshot.dismissedHints
                )
            }
            // Jede Änderung an den gespeicherten Daten sofort sichern (der Reihe nach).
            _uiState
                .filter { it.loaded }
                .map { StoreSnapshot(it.contracts, it.emails, it.settings, it.dismissedHints) }
                .distinctUntilChanged()
                .collect { snap -> withContext(Dispatchers.IO) { store.save(snap) } }
        }
    }

    private fun banner(text: String, undoable: Boolean = false) {
        _uiState.update { it.copy(banner = Banner(text, undoable)) }
    }

    fun clearBanner() = _uiState.update { it.copy(banner = null) }

    fun refreshToday() = _uiState.update { it.copy(today = LocalDate.now()) }

    // ---------- Verträge ----------

    fun selectContract(id: String?) = _uiState.update { it.copy(selectedContractId = id) }

    fun openNewContract() = _uiState.update { it.copy(editor = ContractItem(name = "", amount = 0.0)) }

    fun openEditor(contract: ContractItem) = _uiState.update { it.copy(editor = contract, selectedContractId = null) }

    fun closeEditor() = _uiState.update { it.copy(editor = null) }

    fun saveContract(contract: ContractItem) {
        _uiState.update { state ->
            val exists = state.contracts.any { it.id == contract.id }
            state.copy(
                contracts = if (exists) state.contracts.map { if (it.id == contract.id) contract else it }
                else listOf(contract) + state.contracts,
                editor = null,
                banner = Banner(if (exists) "„${contract.name}“ gespeichert." else "„${contract.name}“ hinzugefügt.")
            )
        }
    }

    fun deleteContract(id: String) {
        val state = _uiState.value
        val index = state.contracts.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = state.contracts[index]
        lastDeleted = index to removed
        _uiState.update {
            it.copy(
                contracts = it.contracts.filterNot { c -> c.id == id },
                selectedContractId = null,
                editor = null,
                banner = Banner("„${removed.name}“ gelöscht.", undoable = true)
            )
        }
    }

    fun undoDelete() {
        val (index, contract) = lastDeleted ?: return
        lastDeleted = null
        _uiState.update {
            val list = it.contracts.toMutableList()
            list.add(index.coerceAtMost(list.size), contract)
            it.copy(contracts = list)
        }
    }

    private fun updateContract(id: String, transform: (ContractItem) -> ContractItem) {
        _uiState.update { state -> state.copy(contracts = state.contracts.map { if (it.id == id) transform(it) else it }) }
    }

    fun markKept(id: String) {
        updateContract(id) { it.copy(status = ContractStatus.KEPT, rarelyUsed = false) }
        _uiState.update { it.copy(selectedContractId = null) }
        banner("Als bewusst behalten markiert.")
    }

    fun reactivate(id: String) {
        updateContract(id) { it.copy(status = ContractStatus.ACTIVE, sentDate = null, confirmedDate = null) }
        banner("Vertrag wieder als aktiv geführt.")
    }

    fun markConfirmed(contractId: String) {
        val c = _uiState.value.contracts.find { it.id == contractId } ?: return
        val today = LocalDate.now()
        updateContract(contractId) { it.copy(status = ContractStatus.CONFIRMED, confirmedDate = today) }
        val log = EmailMessage(
            contractId = c.id,
            contractName = c.name,
            toAddress = c.recipientEmail,
            ccAddress = "",
            subject = "Kündigung bestätigt: ${c.name}",
            body = "Bestätigung erhalten und eingetragen am ${Fmt.date(today)}. " +
                "Spart ab Vertragsende ${Fmt.eur(c.annualAmount)} im Jahr.",
            folder = MailFolder.CONFIRMATIONS,
            date = today,
            deliveryMode = "Bestätigung"
        )
        _uiState.update {
            it.copy(
                emails = listOf(log) + it.emails,
                selectedContractId = null,
                selectedMailFolder = MailFolder.CONFIRMATIONS,
                banner = Banner("Geschafft: ${c.name} ist gekündigt. +${Fmt.eur(c.annualAmount)} im Jahr.")
            )
        }
    }

    fun dismissHint(id: String) {
        _uiState.update { it.copy(dismissedHints = it.dismissedHints + id, banner = Banner("Hinweis ausgeblendet.")) }
    }

    // ---------- Kündigen ----------

    fun prepareCancellation(contract: ContractItem) {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                selectedContractId = null,
                pendingSendMode = null,
                composer = Composer(
                    contractId = contract.id,
                    contractName = contract.name,
                    to = contract.recipientEmail,
                    cc = contract.ccEmail,
                    subject = CancellationGenerator.buildSubject(contract),
                    body = CancellationGenerator.buildBody(contract, state.settings, state.today)
                )
            )
        }
    }

    fun updateComposer(transform: (Composer) -> Composer) {
        _uiState.update { s -> s.copy(composer = s.composer?.let(transform)) }
    }

    fun discardComposer() = _uiState.update { it.copy(composer = null, pendingSendMode = null) }

    /** Öffnet die Mail-App des Nutzers mit fertig ausgefüllter Kündigung. Verschickt selbst nichts. */
    fun openInMailApp(context: Context) {
        val c = _uiState.value.composer ?: return
        if (c.to.isBlank()) {
            banner("Bitte die E-Mail-Adresse des Anbieters eintragen.")
            return
        }
        val query = buildList {
            if (c.cc.isNotBlank()) add("cc=" + Uri.encode(c.cc.trim()))
            add("subject=" + Uri.encode(c.subject.trim()))
            add("body=" + Uri.encode(c.body.trim()))
        }.joinToString("&")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(c.to.trim(), "@,") + "?" + query)).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(c.to.trim()))
            if (c.cc.isNotBlank()) putExtra(Intent.EXTRA_CC, arrayOf(c.cc.trim()))
            putExtra(Intent.EXTRA_SUBJECT, c.subject.trim())
            putExtra(Intent.EXTRA_TEXT, c.body.trim())
        }
        try {
            context.startActivity(intent)
            _uiState.update { it.copy(pendingSendMode = "Mail-App") }
        } catch (_: ActivityNotFoundException) {
            banner("Keine Mail-App gefunden. Nutze „Teilen“ oder „Kopieren“.")
        }
    }

    /** Für Brief, Fax, Messenger oder Drucken. */
    fun shareCancellation(context: Context) {
        val c = _uiState.value.composer ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, c.subject)
            putExtra(Intent.EXTRA_TEXT, c.body)
        }
        try {
            context.startActivity(Intent.createChooser(send, "Kündigung teilen"))
            _uiState.update { it.copy(pendingSendMode = "Geteilt (Brief, Messenger o. Ä.)") }
        } catch (_: ActivityNotFoundException) {
            banner("Keine App zum Teilen gefunden.")
        }
    }

    /** Text wurde kopiert, um ihn woanders abzuschicken (Kündigungsbutton, Brief). */
    fun markPendingSend(mode: String) {
        _uiState.update { it.copy(pendingSendMode = mode, banner = Banner("Text kopiert.")) }
    }

    /** Der Nutzer bestätigt, dass er die Kündigung wirklich abgeschickt hat. */
    fun confirmSent(wasSent: Boolean) {
        val state = _uiState.value
        val c = state.composer
        val mode = state.pendingSendMode ?: "Von Hand"
        if (!wasSent || c == null) {
            _uiState.update { it.copy(pendingSendMode = null) }
            return
        }
        val today = LocalDate.now()
        val log = EmailMessage(
            contractId = c.contractId,
            contractName = c.contractName,
            toAddress = c.to.trim(),
            ccAddress = c.cc.trim(),
            subject = c.subject.trim(),
            body = c.body.trim(),
            folder = MailFolder.SENT,
            date = today,
            deliveryMode = mode
        )
        _uiState.update {
            it.copy(
                contracts = it.contracts.map { k ->
                    if (k.id == c.contractId && k.status != ContractStatus.CONFIRMED) k.copy(status = ContractStatus.SENT, sentDate = today) else k
                },
                emails = listOf(log) + it.emails,
                composer = null,
                pendingSendMode = null,
                selectedMailFolder = MailFolder.SENT,
                banner = Banner("Eingetragen. Ich erinnere dich, falls in 14 Tagen keine Bestätigung da ist.")
            )
        }
    }

    fun selectMailFolder(folder: MailFolder) = _uiState.update { it.copy(selectedMailFolder = folder) }

    // ---------- Import ----------

    fun runOcrFromImageUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busyText = "Texterkennung läuft …") }
            val text = try {
                val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(app, uri) }
                recognize(image)
            } catch (_: Exception) {
                null
            }
            _uiState.update { it.copy(busyText = null) }
            if (text.isNullOrBlank()) {
                banner("Kein Text erkannt. Versuch es mit mehr Licht oder trag den Vertrag von Hand ein.")
                return@launch
            }
            val draft = OcrParser.parse(text)
            _uiState.update {
                it.copy(
                    editor = draft.toContract("Foto-Scan"),
                    banner = Banner(
                        if (draft.foundFields >= 3) "Vertrag gelesen – bitte kurz prüfen."
                        else "Nur wenig erkannt – bitte die fehlenden Angaben ergänzen."
                    )
                )
            }
        }
    }

    private suspend fun recognize(image: InputImage): String = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                recognizer.close()
                cont.resume(result.text)
            }
            .addOnFailureListener { e ->
                recognizer.close()
                cont.resumeWithException(e)
            }
    }

    fun importStatement(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busyText = "Kontoauszug wird gelesen …") }
            val existing = _uiState.value.contracts.flatMap { listOf(it.name, it.provider) }.filter { it.isNotBlank() }
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw StatementFormatException("Datei konnte nicht geöffnet werden.")
                    val tx = StatementParser.parse(StatementParser.decode(bytes))
                    tx.size to StatementParser.findRecurring(tx, existing)
                }
            }
            _uiState.update { it.copy(busyText = null) }
            result.onSuccess { (count, candidates) ->
                if (candidates.isEmpty()) {
                    banner("$count Buchungen gelesen, aber keine neuen regelmäßigen Abbuchungen gefunden. Tipp: mindestens 3 Monate exportieren.")
                } else {
                    _uiState.update { it.copy(importCandidates = candidates, importTransactionCount = count) }
                }
            }.onFailure { e ->
                banner(
                    if (e is StatementFormatException) e.message ?: "Datei nicht lesbar."
                    else "Datei nicht lesbar. Bitte eine CSV-Datei aus dem Online-Banking wählen."
                )
            }
        }
    }

    fun acceptCandidates(selected: List<RecurringCandidate>) {
        val newContracts = selected.map { c ->
            ContractItem(
                name = c.name,
                provider = c.name,
                category = c.category,
                amount = c.amount,
                cycle = c.cycle,
                previousAmount = c.previousAmount,
                sourceTag = "Kontoauszug"
            )
        }
        _uiState.update {
            it.copy(
                contracts = newContracts + it.contracts,
                importCandidates = null,
                banner = if (newContracts.isEmpty()) null
                else Banner("${newContracts.size} Abbuchung(en) übernommen. Ergänze Vertragsbeginn und Kündigungsfrist, damit der Radar erinnern kann.")
            )
        }
    }

    fun dismissCandidates() = _uiState.update { it.copy(importCandidates = null) }

    // ---------- Sicherung ----------

    fun exportBackup(uri: Uri) {
        val app = getApplication<Application>()
        val state = _uiState.value
        val today = LocalDate.now()
        val snapshot = StoreSnapshot(
            state.contracts, state.emails, state.settings.copy(lastBackupDate = today), state.dismissedHints
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = store.exportJson(snapshot).toByteArray(Charsets.UTF_8)
                    val out = runCatching { app.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: app.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Datei nicht beschreibbar")
                    out.use { it.write(bytes) }
                }.isSuccess
            }
            if (ok) {
                _uiState.update {
                    it.copy(
                        settings = it.settings.copy(lastBackupDate = today),
                        banner = Banner("Sicherung gespeichert: ${state.contracts.size} Verträge.")
                    )
                }
            } else {
                banner("Sicherung konnte nicht gespeichert werden. Bitte einen anderen Speicherort wählen.")
            }
        }
    }

    fun readBackup(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: throw IllegalStateException("Datei konnte nicht geöffnet werden.")
                    store.parseBackup(text)
                }
            }
            result.onSuccess { snap ->
                if (snap.contracts.isEmpty() && snap.emails.isEmpty()) banner("Die Sicherung enthält keine Verträge.")
                else _uiState.update { it.copy(pendingRestore = snap) }
            }.onFailure { e ->
                banner(if (e is IllegalArgumentException) e.message ?: "Keine gültige Sicherung." else "Datei ist keine gültige KontoRadar-Sicherung.")
            }
        }
    }

    /**
     * @param replace true = aktuelle Daten durch die Sicherung ersetzen,
     *                false = nur Verträge und Einträge ergänzen, die noch fehlen
     */
    fun applyRestore(replace: Boolean) {
        val snap = _uiState.value.pendingRestore ?: return
        _uiState.update { state ->
            if (replace) {
                state.copy(
                    contracts = snap.contracts,
                    emails = snap.emails,
                    // Absender und Erinnerungen übernehmen, Berechtigungs-Status vom Gerät behalten
                    settings = snap.settings.copy(askedNotificationPermission = state.settings.askedNotificationPermission),
                    dismissedHints = snap.dismissedHints,
                    pendingRestore = null,
                    selectedContractId = null,
                    banner = Banner("Wiederhergestellt: ${snap.contracts.size} Verträge.")
                )
            } else {
                val knownContracts = state.contracts.map { it.id }.toSet()
                val knownMails = state.emails.map { it.id }.toSet()
                val newContracts = snap.contracts.filter { it.id !in knownContracts }
                val newMails = snap.emails.filter { it.id !in knownMails }
                val s = state.settings
                state.copy(
                    contracts = state.contracts + newContracts,
                    emails = (state.emails + newMails).sortedByDescending { it.date },
                    settings = s.copy(
                        senderName = s.senderName.ifBlank { snap.settings.senderName },
                        senderAddress = s.senderAddress.ifBlank { snap.settings.senderAddress },
                        senderEmail = s.senderEmail.ifBlank { snap.settings.senderEmail }
                    ),
                    dismissedHints = state.dismissedHints + snap.dismissedHints,
                    pendingRestore = null,
                    banner = Banner("${newContracts.size} Verträge ergänzt, ${snap.contracts.size - newContracts.size} waren schon da.")
                )
            }
        }
    }

    fun cancelRestore() = _uiState.update { it.copy(pendingRestore = null) }

    // ---------- Einstellungen ----------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
    }

    fun loadSamples() {
        _uiState.update {
            it.copy(
                contracts = it.contracts + SampleData.contracts(it.today),
                banner = Banner("Beispielverträge geladen. Du kannst sie in den Einstellungen wieder entfernen.")
            )
        }
    }

    fun removeSamples() {
        _uiState.update {
            it.copy(
                contracts = it.contracts.filterNot { c -> c.sourceTag == SampleData.TAG },
                banner = Banner("Beispielverträge entfernt.")
            )
        }
    }

    fun clearAll() {
        _uiState.update {
            KontoRadarUiState(loaded = true, settings = AppSettings(askedNotificationPermission = it.settings.askedNotificationPermission))
                .copy(banner = Banner("Alle Daten gelöscht."))
        }
    }
}
