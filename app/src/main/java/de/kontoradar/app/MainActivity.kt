package de.kontoradar.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import de.kontoradar.app.reminders.ReminderWorker
import de.kontoradar.app.ui.components.addDeadlineToCalendar
import de.kontoradar.app.ui.screens.*
import de.kontoradar.app.ui.theme.KontoRadarTheme
import de.kontoradar.app.viewmodel.KontoRadarViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ReminderWorker.schedule(this)
        setContent {
            KontoRadarTheme {
                KontoRadarApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KontoRadarApp(viewModel: KontoRadarViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showImportDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshToday()
        onPauseOrDispose { }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.updateSettings { it.copy(askedNotificationPermission = true, remindersEnabled = granted || it.remindersEnabled) }
    }
    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Einmalig nach Erlaubnis für Erinnerungen fragen, sobald es Verträge gibt
    LaunchedEffect(uiState.loaded, uiState.contracts.isNotEmpty()) {
        val s = uiState.settings
        if (uiState.loaded && uiState.contracts.isNotEmpty() && s.remindersEnabled && !s.askedNotificationPermission) {
            if (Build.VERSION.SDK_INT >= 33) requestNotifications()
            else viewModel.updateSettings { it.copy(askedNotificationPermission = true) }
        }
    }

    LaunchedEffect(uiState.banner) {
        val banner = uiState.banner ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = banner.text,
            actionLabel = if (banner.undoable) "Rückgängig" else null,
            duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
        viewModel.clearBanner()
    }

    // Beim Vorbereiten einer Kündigung zum Kündigungs-Tab wechseln
    LaunchedEffect(uiState.composer?.contractId, uiState.composer != null) {
        if (uiState.composer != null && uiState.pendingSendMode == null) selectedTab = 2
    }

    val tabs = listOf(
        Triple("Radar", Icons.Outlined.Radar, 0),
        Triple("Verträge", Icons.Outlined.ReceiptLong, 1),
        Triple("Kündigen", Icons.Outlined.MailOutline, 2),
        Triple("Einstellungen", Icons.Outlined.Settings, 3)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("KontoRadar", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = "Verträge finden")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                tabs.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            if (index == 0 && uiState.alerts.any { it.severity == de.kontoradar.app.data.AlertSeverity.CRITICAL }) {
                                BadgedBox(badge = { Badge() }) { Icon(icon, contentDescription = null) }
                            } else {
                                Icon(icon, contentDescription = null)
                            }
                        },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> RadarScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onNavigateTab = { selectedTab = it },
                    onOpenImportSheet = { showImportDialog = true }
                )
                1 -> ContractsAndLeaksScreen(uiState = uiState, viewModel = viewModel)
                2 -> EmailClientScreen(uiState = uiState, viewModel = viewModel, onNavigateTab = { selectedTab = it })
                3 -> SettingsScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onRequestNotificationPermission = requestNotifications
                )
            }

            uiState.busyText?.let { text ->
                Card(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    // ---------- Dialoge, von überall erreichbar ----------

    if (showImportDialog) {
        ImportHybridDialog(viewModel = viewModel, onDismiss = { showImportDialog = false })
    }

    uiState.importCandidates?.let { candidates ->
        ImportReviewDialog(
            candidates = candidates,
            transactionCount = uiState.importTransactionCount,
            onAccept = viewModel::acceptCandidates,
            onDismiss = viewModel::dismissCandidates
        )
    }

    uiState.contracts.find { it.id == uiState.selectedContractId }?.let { contract ->
        ContractDetailDialog(
            contract = contract,
            uiState = uiState,
            onDismiss = { viewModel.selectContract(null) },
            onCancelNow = { viewModel.prepareCancellation(contract) },
            onEdit = { viewModel.openEditor(contract) },
            onCalendar = { uiState.deadlineOf(contract)?.let { addDeadlineToCalendar(context, contract, it) } },
            onKeep = { viewModel.markKept(contract.id) },
            onReactivate = { viewModel.reactivate(contract.id) },
            onConfirmed = { viewModel.markConfirmed(contract.id) },
            onDelete = { viewModel.deleteContract(contract.id) }
        )
    }

    uiState.editor?.let { draft ->
        ContractEditorDialog(
            initial = draft,
            isNew = uiState.contracts.none { it.id == draft.id },
            onSave = viewModel::saveContract,
            onDismiss = viewModel::closeEditor
        )
    }
}
