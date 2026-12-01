package com.example.dunbargraph.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dunbargraph.data.crypto.VaultUnreadableException
import com.example.dunbargraph.data.repository.DunbarPerson
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.domain.engine.EvaluationResult
import android.net.Uri
import com.example.dunbargraph.data.export.ParticipantCodeManager
import com.example.dunbargraph.domain.engine.*
import com.example.dunbargraph.ui.circles.CircleNodeUiModel
import com.example.dunbargraph.ui.circles.CirclesGeometry
import com.example.dunbargraph.worker.WorkScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant

import com.example.dunbargraph.domain.timeview.TimeAggregation
import com.example.dunbargraph.domain.timeview.TimeAggregation.TimeWindow
import com.example.dunbargraph.ui.timeview.TimeUiModelBuilder
import com.example.dunbargraph.ui.timeview.TimeViewUiModel

enum class HomeViewMode {
    LIST,
    CIRCLES,
    TIME
}

enum class RingFilter(val label: String, val ringValue: Int?) {
    ALL("All", -1),
    DRIFT_ONLY("Drift Alerts", -2),
    RING_5("Ring 5", 5),
    RING_15("Ring 15", 15),
    RING_50("Ring 50", 50),
    RING_150("Ring 150", 150),
    OUTER("Outer", null)
}

data class DunbarUiState(
    val persons: List<DunbarPerson> = emptyList(),
    val filteredPersons: List<DunbarPerson> = emptyList(),
    val circleNodes: List<CircleNodeUiModel> = emptyList(),
    val viewMode: HomeViewMode = HomeViewMode.LIST,
    val simulationDaysOffset: Int = 0,
    val activeFilter: RingFilter = RingFilter.ALL,
    val searchQuery: String = "",
    val ringCounts: Map<Int?, Int> = emptyMap(),
    val driftAlertCount: Int = 0,
    val activePulsePerson: DunbarPerson? = null,
    val latestPulseResult: Pair<DunbarPerson, EvaluationResult>? = null,
    val isPrivacyAuditVisible: Boolean = false,
    val isVaultUnreadable: Boolean = false,
    val vaultErrorMessage: String? = null,
    val feedbackMessage: String? = null,
    val quickPulsePerson: DunbarPerson? = null,
    val timeViewModel: TimeViewUiModel = TimeUiModelBuilder.build(
        TimeAggregation.aggregate(emptyList(), emptyList(), Instant.EPOCH, TimeWindow.DAYS_90),
        showHallReference = false
    )
)

class DunbarViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DunbarRepository(application)
    private val partnerReviewManager = com.example.dunbargraph.data.relationship.PartnerReviewManager(application)
    private val pulseReminderManager = com.example.dunbargraph.data.reminders.PulseReminderManager(application)

    private val _remindersEnabled = MutableStateFlow(pulseReminderManager.isRemindersEnabled())
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled.asStateFlow()

    private val _viewMode = MutableStateFlow(HomeViewMode.LIST)
    private val _simulationDaysOffset = MutableStateFlow(0)
    private val _activeFilter = MutableStateFlow(RingFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _activePulsePerson = MutableStateFlow<DunbarPerson?>(null)
    private val _latestPulseResult = MutableStateFlow<Pair<DunbarPerson, EvaluationResult>?>(null)
    private val _isPrivacyAuditVisible = MutableStateFlow(false)
    private val _feedbackMessage = MutableStateFlow<String?>(null)
    private val _vaultError = MutableStateFlow<String?>(null)
    private val _retryTrigger = MutableStateFlow(0)
    private val _quickPulseActive = MutableStateFlow(false)
    private val _quickPulseIndex = MutableStateFlow(0)
    private val _timeWindow = MutableStateFlow(TimeWindow.DAYS_90)
    private val _showHallReference = MutableStateFlow(false)

    private data class TimeControls(
        val window: TimeWindow,
        val showHallReference: Boolean
    )

    private val timeControlFlow = combine(_timeWindow, _showHallReference) { window, showHall ->
        TimeControls(window, showHall)
    }

    private val touchpointsFlow = repository.observeAllTouchpoints()
        .catch { e ->
            if (e is CancellationException) throw e
            emit(emptyList())
        }

    private data class FilterState(
        val filter: RingFilter,
        val search: String,
        val viewMode: HomeViewMode,
        val simulationDays: Int
    )

    private data class DialogState(
        val activePulsePerson: DunbarPerson?,
        val latestPulseResult: Pair<DunbarPerson, EvaluationResult>?,
        val isPrivacyAuditVisible: Boolean,
        val feedbackMessage: String?,
        val vaultError: String?,
        val quickPulseActive: Boolean,
        val quickPulseIndex: Int
    )

    private val filterStateFlow = combine(
        _activeFilter,
        _searchQuery,
        _viewMode,
        _simulationDaysOffset
    ) { filter, search, mode, simDays ->
        FilterState(filter, search, mode, simDays)
    }

    private data class BaseDialogState(
        val activePulsePerson: DunbarPerson?,
        val latestPulseResult: Pair<DunbarPerson, EvaluationResult>?,
        val isPrivacyAuditVisible: Boolean,
        val feedbackMessage: String?,
        val vaultError: String?
    )

    private val baseDialogStateFlow = combine(
        _activePulsePerson,
        _latestPulseResult,
        _isPrivacyAuditVisible,
        _feedbackMessage,
        _vaultError
    ) { pulsePerson, pulseResult, auditVisible, feedback, vaultErr ->
        BaseDialogState(pulsePerson, pulseResult, auditVisible, feedback, vaultErr)
    }

    private val dialogStateFlow = combine(
        baseDialogStateFlow,
        _quickPulseActive,
        _quickPulseIndex
    ) { base, qpActive, qpIndex ->
        DialogState(
            activePulsePerson = base.activePulsePerson,
            latestPulseResult = base.latestPulseResult,
            isPrivacyAuditVisible = base.isPrivacyAuditVisible,
            feedbackMessage = base.feedbackMessage,
            vaultError = base.vaultError,
            quickPulseActive = qpActive,
            quickPulseIndex = qpIndex
        )
    }

    private fun Throwable.isVaultSecurityError(): Boolean {
        var curr: Throwable? = this
        while (curr != null) {
            if (curr is VaultUnreadableException || curr is SecurityException) {
                return true
            }
            curr = curr.cause
        }
        return false
    }

    private fun handlePersonsFlowError(e: Throwable) {
        if (e.isVaultSecurityError()) {
            _vaultError.value = e.message ?: "Failed to open encrypted vault"
        } else {
            _feedbackMessage.value = "Failed to load relationships: ${e.message ?: "Unknown error"}"
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val personsFlow = combine(_retryTrigger, _simulationDaysOffset) { trigger, simDays ->
        Pair(trigger, simDays)
    }.flatMapLatest { (_, simDays) ->
        flow {
            try {
                emitAll(repository.observeAllPersons(simulationDaysOffset = simDays.toLong()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                handlePersonsFlowError(e)
                emit(emptyList<DunbarPerson>())
            }
        }.catch { e ->
            if (e is CancellationException) {
                throw e
            }
            handlePersonsFlowError(e)
            emit(emptyList())
        }
    }

    val uiState: StateFlow<DunbarUiState> = combine(
        personsFlow,
        touchpointsFlow,
        filterStateFlow,
        dialogStateFlow,
        timeControlFlow
    ) { allPersons, allTouchpoints, filters, dialogs, timeControls ->
        val ringCounts = allPersons.groupBy { it.currentRing }.mapValues { it.value.size }
        val driftCount = allPersons.count { it.evaluation.driftAlert }

        val filtered = allPersons.filter { person ->
            val matchesFilter = when (filters.filter) {
                RingFilter.ALL -> true
                RingFilter.DRIFT_ONLY -> person.evaluation.driftAlert
                RingFilter.RING_5 -> person.currentRing == 5
                RingFilter.RING_15 -> person.currentRing == 15
                RingFilter.RING_50 -> person.currentRing == 50
                RingFilter.RING_150 -> person.currentRing == 150
                RingFilter.OUTER -> person.currentRing == null
            }
            val matchesSearch = filters.search.isBlank() ||
                    person.displayName.contains(filters.search, ignoreCase = true) ||
                    person.relationshipType.contains(filters.search, ignoreCase = true)

            matchesFilter && matchesSearch
        }

        val ringOccupancy = allPersons.groupBy { it.currentRing }
            .mapNotNull { (ring, list) -> ring?.let { it to list.size } }
            .toMap()
        val now = if (filters.simulationDays == 0) Instant.now() else Instant.now().plus(java.time.Duration.ofDays(filters.simulationDays.toLong()))

        val circleNodes = allPersons.map { person ->
            val verdict = person.evaluation.verdict
            val isDecay = verdict == "DECAY"
            val isPromote = verdict == "PROMOTE"

            var displayRing: Int? = person.currentRing
            var finalState = person.evaluation.drift.driftState

            if (isDecay) {
                var projectedNode = DunbarNode(
                    nodeId = person.nodeId,
                    relationship = DunbarRelationship(
                        type = person.relationshipType,
                        isBiologicalKin = person.isBiologicalKin
                    ),
                    classification = DunbarClassification(
                        baselineRing = person.baselineRing,
                        currentRing = person.currentRing,
                        classifiedAt = person.classifiedAt
                    ),
                    metrics = DunbarMetrics(
                        lastTouchpointAt = person.lastTouchpointAt,
                        promoteStreak = person.promoteStreak,
                        demoteStreak = person.demoteStreak,
                        latestPulse = person.latestPulse
                    )
                )
                var currentEval = person.evaluation
                var steps = 0
                while (currentEval.verdict == "DECAY" && currentEval.toRing != projectedNode.classification.currentRing && steps < 4) {
                    steps++
                    val nextRing = currentEval.toRing
                    projectedNode = projectedNode.copy(
                        classification = projectedNode.classification.copy(currentRing = nextRing)
                    )
                    val nextEval = DunbarEngine.evaluateNode(projectedNode, now, ringOccupancy)
                    if (nextEval.verdict == "DECAY" && nextEval.toRing != nextRing) {
                        currentEval = nextEval
                    } else {
                        currentEval = nextEval.copy(toRing = nextRing, verdict = "DECAY")
                        break
                    }
                }
                displayRing = currentEval.toRing
                finalState = "DECAY"
            } else if (isPromote) {
                displayRing = person.evaluation.toRing
            }

            val isRingChanged = isDecay || isPromote

            val driftRatio: Double = if (isRingChanged) {
                0.0 // Inner edge of new ring
            } else if (displayRing == null) {
                0.0
            } else {
                val thresh = person.evaluation.drift.effectiveThresholdDays
                if (thresh != null && thresh > 0.0) {
                    person.evaluation.drift.elapsedDays / thresh
                } else {
                    0.0
                }
            }

            CircleNodeUiModel(
                nodeId = person.nodeId,
                initials = CirclesGeometry.deriveInitials(person.displayName),
                currentRing = person.currentRing,
                displayRing = displayRing,
                relationshipType = person.relationshipType,
                driftRatio = driftRatio,
                driftState = finalState,
                isBiologicalKin = person.isBiologicalKin
            )
        }

        val duePersons = allPersons.filter { it.isPulseDue }
        val quickPulsePerson = if (dialogs.quickPulseActive && filters.simulationDays == 0) {
            duePersons.getOrNull(dialogs.quickPulseIndex)
        } else null

        val timeNodes = allPersons.map { p ->
            TimeAggregation.NodeInput(
                nodeId = p.nodeId,
                initials = CirclesGeometry.deriveInitials(p.displayName),
                currentRing = p.currentRing
            )
        }
        val timeTouchpoints = allTouchpoints.map { tp ->
            TimeAggregation.TouchpointInput(
                nodeId = tp.nodeId,
                timestamp = Instant.ofEpochMilli(tp.timestampEpochMs),
                channel = tp.channel,
                durationBucket = tp.durationBucket
            )
        }
        val timeAggResult = TimeAggregation.aggregate(
            nodes = timeNodes,
            touchpoints = timeTouchpoints,
            now = now,
            window = timeControls.window
        )
        val timeViewUiModel = TimeUiModelBuilder.build(
            result = timeAggResult,
            showHallReference = timeControls.showHallReference
        )

        DunbarUiState(
            persons = allPersons,
            filteredPersons = filtered,
            circleNodes = circleNodes,
            viewMode = filters.viewMode,
            simulationDaysOffset = filters.simulationDays,
            activeFilter = filters.filter,
            searchQuery = filters.search,
            ringCounts = ringCounts,
            driftAlertCount = driftCount,
            activePulsePerson = dialogs.activePulsePerson,
            latestPulseResult = dialogs.latestPulseResult,
            isPrivacyAuditVisible = dialogs.isPrivacyAuditVisible,
            isVaultUnreadable = dialogs.vaultError != null,
            vaultErrorMessage = dialogs.vaultError,
            feedbackMessage = dialogs.feedbackMessage,
            quickPulsePerson = quickPulsePerson,
            timeViewModel = timeViewUiModel
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DunbarUiState()
    )

    fun setViewMode(mode: HomeViewMode) {
        _viewMode.value = mode
    }

    fun setTimeWindow(window: TimeWindow) {
        _timeWindow.value = window
        if (window != TimeWindow.ALL_TIME) {
            _showHallReference.value = false
        }
    }

    fun setShowHallReference(show: Boolean) {
        if (_timeWindow.value == TimeWindow.ALL_TIME) {
            _showHallReference.value = show
        } else {
            _showHallReference.value = false
        }
    }

    fun setSimulationDaysOffset(days: Int) {
        _simulationDaysOffset.value = days.coerceAtLeast(0)
    }

    fun resetSimulation() {
        _simulationDaysOffset.value = 0
    }

    fun retryVaultAccess() {
        _vaultError.value = null
        _retryTrigger.value += 1
    }

    fun setFilter(filter: RingFilter) {
        _activeFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun recordTouchpointToday(
        nodeId: String,
        displayName: String,
        channel: String = "UNSPECIFIED",
        durationBucket: String? = null,
        activity: String? = null,
        episodeTags: String? = null
    ) {
        viewModelScope.launch {
            try {
                repository.recordTouchpointToday(
                    nodeId = nodeId,
                    channel = channel,
                    durationBucket = durationBucket,
                    activity = activity,
                    episodeTags = episodeTags
                )
                _feedbackMessage.value = "Touchpoint logged today with $displayName ($channel). Drift timer reset."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isVaultSecurityError()) {
                    _vaultError.value = e.message
                } else {
                    _feedbackMessage.value = "Error: ${e.message}"
                }
            }
        }
    }

    fun updateDistanceBucket(nodeId: String, distanceBucket: String) {
        viewModelScope.launch {
            try {
                repository.updateDistanceBucket(nodeId, distanceBucket)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isVaultSecurityError()) {
                    _vaultError.value = e.message
                } else {
                    _feedbackMessage.value = "Error: ${e.message}"
                }
            }
        }
    }

    fun openPulseScreen(person: DunbarPerson) {
        _activePulsePerson.value = person
    }

    fun dismissPulseScreen() {
        _activePulsePerson.value = null
    }

    fun submitPulse(nodeId: String, closeness: Int, intervalDays: Int) {
        viewModelScope.launch {
            try {
                val person = uiState.value.persons.find { it.nodeId == nodeId } ?: return@launch
                val result = repository.submitPulse(nodeId, closeness, intervalDays)
                _activePulsePerson.value = null
                _latestPulseResult.value = Pair(person, result)

                val summary = when (result.verdict) {
                    "PROMOTE" -> "Promoted to Ring ${result.toRing}! (${result.reason})"
                    "DECAY" -> "Demoted to Ring ${result.toRing ?: "Outer"} (${result.reason})"
                    else -> {
                        if (result.capacityBlocked) {
                            "Promotion blocked by Ring capacity (${result.reason})"
                        } else if (result.updatedStreaks.promoteStreak > 0) {
                            "Promote streak increased: ${result.updatedStreaks.promoteStreak}/${DunbarEngine.STREAK_REQUIRED}"
                        } else if (result.updatedStreaks.demoteStreak > 0) {
                            "Demote streak increased: ${result.updatedStreaks.demoteStreak}/${DunbarEngine.STREAK_REQUIRED}"
                        } else {
                            "Relationship held stable at Ring ${result.toRing ?: "Outer"}"
                        }
                    }
                }
                _feedbackMessage.value = summary
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isVaultSecurityError()) {
                    _vaultError.value = e.message
                } else {
                    _feedbackMessage.value = "Error: ${e.message}"
                }
            }
        }
    }

    fun dismissPulseResultDialog() {
        _latestPulseResult.value = null
    }

    fun ingestContact(
        displayName: String,
        phone: String?,
        contactUri: String?,
        relationshipType: String,
        isBiologicalKin: Boolean,
        assignedRing: Int?,
        distanceBucket: String = "UNKNOWN"
    ) {
        viewModelScope.launch {
            try {
                repository.ingestContact(
                    displayName = displayName,
                    phone = phone,
                    contactUri = contactUri,
                    relationshipType = relationshipType,
                    isBiologicalKin = isBiologicalKin,
                    assignedRing = assignedRing,
                    distanceBucket = distanceBucket
                )
                val ringLabel = assignedRing?.let { "Ring $it" } ?: "Outer Ring"
                _feedbackMessage.value = "Added $displayName to $ringLabel with anonymized cryptographic node_id."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isVaultSecurityError()) {
                    _vaultError.value = e.message
                } else {
                    _feedbackMessage.value = "Error: ${e.message}"
                }
            }
        }
    }

    fun deletePerson(nodeId: String, displayName: String) {
        viewModelScope.launch {
            try {
                repository.deletePerson(nodeId)
                _feedbackMessage.value = "Removed $displayName from vault and graph."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isVaultSecurityError()) {
                    _vaultError.value = e.message
                } else {
                    _feedbackMessage.value = "Error: ${e.message}"
                }
            }
        }
    }

    fun togglePrivacyAudit(visible: Boolean) {
        _isPrivacyAuditVisible.value = visible
    }

    fun triggerDriftWorkEvaluation() {
        WorkScheduler.triggerImmediateDriftCheck(getApplication())
        _feedbackMessage.value = "Daily WorkManager drift evaluation triggered."
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private val participantCodeManager = ParticipantCodeManager(getApplication())
    private val _participantCode = MutableStateFlow(participantCodeManager.getParticipantCode())
    val participantCode: StateFlow<String> = _participantCode.asStateFlow()

    fun resetParticipantCode() {
        val newCode = participantCodeManager.resetParticipantCode()
        _participantCode.value = newCode
    }

    fun exportResearchDataToUri(uri: Uri, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val state = uiState.value
                if (state.simulationDaysOffset != 0) {
                    onError("Cannot export research data while simulation is active.")
                    return@launch
                }
                val zipBytes = repository.buildResearchExportZip(
                    participantCode = _participantCode.value,
                    simulationDaysOffset = state.simulationDaysOffset.toLong()
                )
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(zipBytes)
                    out.flush()
                } ?: throw IllegalStateException("Could not open output stream for selected file.")
                _feedbackMessage.value = "Research data export saved successfully."
                onSuccess()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onError(e.message ?: "Failed to export research data")
            }
        }
    }

    fun startQuickPulse() {
        if (_simulationDaysOffset.value != 0) {
            _feedbackMessage.value = "Quick Pulse is disabled during simulation."
            return
        }
        val due = uiState.value.persons.filter { it.isPulseDue }
        if (due.isEmpty()) {
            _feedbackMessage.value = "No relationships currently due for a pulse check-in."
            return
        }
        _quickPulseIndex.value = 0
        _quickPulseActive.value = true
    }

    fun skipQuickPulse() {
        val due = uiState.value.persons.filter { it.isPulseDue }
        val nextIndex = _quickPulseIndex.value + 1
        if (nextIndex >= due.size) {
            _quickPulseActive.value = false
            _quickPulseIndex.value = 0
            _feedbackMessage.value = "Quick Pulse check-in completed."
        } else {
            _quickPulseIndex.value = nextIndex
        }
    }

    fun submitQuickPulse(closeness: Int, intervalDays: Int) {
        val due = uiState.value.persons.filter { it.isPulseDue }
        val currentPerson = due.getOrNull(_quickPulseIndex.value)
        if (currentPerson != null) {
            submitPulse(currentPerson.nodeId, closeness, intervalDays)
        }
        val nextIndex = _quickPulseIndex.value + 1
        if (nextIndex >= due.size) {
            _quickPulseActive.value = false
            _quickPulseIndex.value = 0
            _feedbackMessage.value = "Quick Pulse check-in completed."
        } else {
            _quickPulseIndex.value = nextIndex
        }
    }

    fun cancelQuickPulse() {
        _quickPulseActive.value = false
        _quickPulseIndex.value = 0
    }

    fun confirmPartner(nodeId: String, currentRing: Int?) {
        partnerReviewManager.confirmPartner(nodeId, currentRing)
        _retryTrigger.value += 1
        _feedbackMessage.value = "Relationship confirmed as partner."
    }

    fun updateRelationshipType(nodeId: String, newType: String) {
        viewModelScope.launch {
            try {
                repository.updateRelationshipType(nodeId, newType)
                partnerReviewManager.clearConfirmation(nodeId)
                _retryTrigger.value += 1
                _feedbackMessage.value = "Updated relationship type to $newType."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _feedbackMessage.value = "Error: ${e.message}"
            }
        }
    }

    fun toggleReminders(enabled: Boolean, hasNotificationPermission: Boolean) {
        if (enabled && !hasNotificationPermission) {
            _feedbackMessage.value = "Notification permission required to enable pulse reminders."
            return
        }
        pulseReminderManager.setRemindersEnabled(enabled)
        _remindersEnabled.value = enabled
        if (enabled) {
            com.example.dunbargraph.worker.PulseReminderWorker.createNotificationChannel(getApplication())
            com.example.dunbargraph.worker.WorkScheduler.schedulePulseReminders(getApplication())
            _feedbackMessage.value = "Pulse reminders enabled."
        } else {
            com.example.dunbargraph.worker.WorkScheduler.cancelPulseReminders(getApplication())
            _feedbackMessage.value = "Pulse reminders disabled."
        }
    }
}
