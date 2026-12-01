package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dunbargraph.ui.screens.*
import com.example.dunbargraph.ui.viewmodel.DunbarViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DunbarViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleQuickPulseIntent(intent)

        setContent {
            MyApplicationTheme {
                val remindersEnabled by viewModel.remindersEnabled.collectAsStateWithLifecycle()
                var hasNotifPermission by remember {
                    mutableStateOf(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            androidx.core.content.ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        } else {
                            true
                        }
                    )
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasNotifPermission = granted
                    if (!granted && remindersEnabled) {
                        viewModel.toggleReminders(false, false)
                    }
                }

                // Request POST_NOTIFICATIONS on Android 13+ on first launch
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    LaunchedEffect(Unit) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var isIngestionOpen by remember { mutableStateOf(false) }
                var isAboutScienceOpen by remember { mutableStateOf(false) }

                Surface(modifier = Modifier.fillMaxSize()) {
                    if (uiState.isVaultUnreadable) {
                        VaultUnreadableScreen(
                            errorMessage = uiState.vaultErrorMessage,
                            onRetry = viewModel::retryVaultAccess
                        )
                    } else {
                        HomeScreen(
                            uiState = uiState,
                            onFilterSelected = viewModel::setFilter,
                            onSearchChanged = viewModel::setSearchQuery,
                            onViewModeChanged = viewModel::setViewMode,
                            onSimulationOffsetChanged = viewModel::setSimulationDaysOffset,
                            onResetSimulation = viewModel::resetSimulation,
                            onRecordTouchpoint = { nodeId, name, channel, duration, activity, tags ->
                                viewModel.recordTouchpointToday(nodeId, name, channel, duration, activity, tags)
                            },
                            onUpdateDistanceBucket = viewModel::updateDistanceBucket,
                            onOpenPulse = viewModel::openPulseScreen,
                            onOpenIngestion = { isIngestionOpen = true },
                            onDeletePerson = viewModel::deletePerson,
                            onOpenPrivacyAudit = { viewModel.togglePrivacyAudit(true) },
                            onOpenAboutScience = { isAboutScienceOpen = true },
                            onTriggerDriftCheck = viewModel::triggerDriftWorkEvaluation,
                            onClearFeedback = viewModel::clearFeedback,
                            onConfirmPartner = viewModel::confirmPartner,
                            onChangeRelationshipType = viewModel::updateRelationshipType,
                            onStartQuickPulse = viewModel::startQuickPulse,
                            onTimeWindowSelected = viewModel::setTimeWindow,
                            onToggleHallReference = viewModel::setShowHallReference
                        )

                        // Ingestion Questionnaire Bottom Sheet
                        if (isIngestionOpen) {
                            IngestionDialog(
                                onDismiss = { isIngestionOpen = false },
                                onOpenAboutScience = { isAboutScienceOpen = true },
                                onConfirm = { name, phone, uri, relType, isBio, ring, distance ->
                                    viewModel.ingestContact(name, phone, uri, relType, isBio, ring, distance)
                                }
                            )
                        }

                        // Regular 2-Question Pulse Dialog
                        uiState.activePulsePerson?.let { person ->
                            PulseDialog(
                                person = person,
                                onDismiss = viewModel::dismissPulseScreen,
                                onSubmit = { closeness, intervalDays ->
                                    viewModel.submitPulse(person.nodeId, closeness, intervalDays)
                                }
                            )
                        }

                        // Quick Pulse Stepping Dialog (with content-free Skip button)
                        uiState.quickPulsePerson?.let { person ->
                            PulseDialog(
                                person = person,
                                onDismiss = viewModel::cancelQuickPulse,
                                onSubmit = { closeness, intervalDays ->
                                    viewModel.submitQuickPulse(closeness, intervalDays)
                                },
                                onSkip = viewModel::skipQuickPulse
                            )
                        }

                        // Pulse Evaluation Result Dialog
                        uiState.latestPulseResult?.let { (person, result) ->
                            PulseResultDialog(
                                person = person,
                                result = result,
                                onDismiss = viewModel::dismissPulseResultDialog
                            )
                        }

                        // Academic Privacy & Ethics Audit Dialog
                        val exportZipLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.CreateDocument("application/zip")
                        ) { uri: android.net.Uri? ->
                            if (uri != null) {
                                viewModel.exportResearchDataToUri(
                                    uri = uri,
                                    onSuccess = { /* feedback shown via viewModel */ },
                                    onError = { /* feedback shown via viewModel */ }
                                )
                            }
                        }

                        val participantCode by viewModel.participantCode.collectAsStateWithLifecycle()

                        if (uiState.isPrivacyAuditVisible) {
                            PrivacyAuditDialog(
                                persons = uiState.persons,
                                simulationDaysOffset = uiState.simulationDaysOffset,
                                participantCode = participantCode,
                                remindersEnabled = remindersEnabled,
                                hasNotificationPermission = hasNotifPermission,
                                onToggleReminders = { enabled ->
                                    viewModel.toggleReminders(enabled, hasNotifPermission)
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onResetParticipantCode = viewModel::resetParticipantCode,
                                onRequestExportResearchData = {
                                    val weekStr = com.example.dunbargraph.domain.export.ResearchExport.formatIsoWeek(java.time.Instant.now())
                                    exportZipLauncher.launch("dunbar_research_export_${weekStr}.zip")
                                },
                                onOpenAboutScience = { isAboutScienceOpen = true },
                                onDismiss = { viewModel.togglePrivacyAudit(false) }
                            )
                        }

                        // About the Science Screen / Dialog
                        if (isAboutScienceOpen) {
                            AboutScienceDialog(
                                onDismiss = { isAboutScienceOpen = false }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQuickPulseIntent(intent)
    }

    private fun handleQuickPulseIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_QUICK_PULSE, false) == true) {
            viewModel.startQuickPulse()
        }
    }

    companion object {
        const val EXTRA_OPEN_QUICK_PULSE = "com.example.dunbargraph.EXTRA_OPEN_QUICK_PULSE"
    }
}
