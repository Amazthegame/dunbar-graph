@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.example.dunbargraph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dunbargraph.data.repository.DunbarPerson
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.domain.timeview.TimeAggregation.TimeWindow
import com.example.dunbargraph.ui.circles.CirclesDiagram
import com.example.dunbargraph.ui.components.AssumedScienceTag
import com.example.dunbargraph.ui.timeview.TimeScreen
import com.example.dunbargraph.ui.viewmodel.DunbarUiState
import com.example.dunbargraph.ui.viewmodel.HomeViewMode
import com.example.dunbargraph.ui.viewmodel.RingFilter
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: DunbarUiState,
    onFilterSelected: (RingFilter) -> Unit,
    onSearchChanged: (String) -> Unit,
    onViewModeChanged: (HomeViewMode) -> Unit,
    onSimulationOffsetChanged: (Int) -> Unit,
    onResetSimulation: () -> Unit,
    onRecordTouchpoint: (nodeId: String, name: String, channel: String, durationBucket: String?, activity: String?, episodeTags: String?) -> Unit,
    onUpdateDistanceBucket: (nodeId: String, distanceBucket: String) -> Unit,
    onOpenPulse: (DunbarPerson) -> Unit,
    onOpenIngestion: () -> Unit,
    onDeletePerson: (nodeId: String, name: String) -> Unit,
    onOpenPrivacyAudit: () -> Unit,
    onOpenAboutScience: () -> Unit = {},
    onTriggerDriftCheck: () -> Unit,
    onClearFeedback: () -> Unit,
    onConfirmPartner: (nodeId: String, currentRing: Int?) -> Unit = { _, _ -> },
    onChangeRelationshipType: (nodeId: String, newType: String) -> Unit = { _, _ -> },
    onStartQuickPulse: () -> Unit = {},
    onTimeWindowSelected: (TimeWindow) -> Unit = {},
    onToggleHallReference: (Boolean) -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var personForSheet by remember { mutableStateOf<DunbarPerson?>(null) }
    var personForTouchpoint by remember { mutableStateOf<DunbarPerson?>(null) }
    var personForPartnerReview by remember { mutableStateOf<DunbarPerson?>(null) }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            onClearFeedback()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Dunbar Graph",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    "Local-First Vault",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "Robin Dunbar's Rings (5, 15, 50, 150)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenPrivacyAudit,
                        modifier = Modifier.testTag("privacy_audit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Academic Privacy Audit",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onTriggerDriftCheck,
                        modifier = Modifier.testTag("run_drift_worker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Run Daily Drift Worker",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            if (uiState.viewMode == HomeViewMode.LIST) {
                ExtendedFloatingActionButton(
                    onClick = onOpenIngestion,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Ingest Contact", fontWeight = FontWeight.Bold) },
                    modifier = Modifier.testTag("fab_ingest_contact")
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // View Mode Toggle: List | Circles | Time
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                SegmentedButton(
                    selected = uiState.viewMode == HomeViewMode.LIST,
                    onClick = { onViewModeChanged(HomeViewMode.LIST) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    icon = {},
                    modifier = Modifier.testTag("toggle_list_view")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "List",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
                SegmentedButton(
                    selected = uiState.viewMode == HomeViewMode.CIRCLES,
                    onClick = { onViewModeChanged(HomeViewMode.CIRCLES) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    icon = {},
                    modifier = Modifier.testTag("toggle_circles_view")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Adjust, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Circles",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
                SegmentedButton(
                    selected = uiState.viewMode == HomeViewMode.TIME,
                    onClick = { onViewModeChanged(HomeViewMode.TIME) },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    icon = {},
                    modifier = Modifier.testTag("toggle_time_view")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Time",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }

            when (uiState.viewMode) {
                HomeViewMode.CIRCLES -> {
                    // Circles View: Full-Screen fluid concentric-circle diagram
                    CirclesDiagram(
                        nodes = uiState.circleNodes,
                        simulationDaysOffset = uiState.simulationDaysOffset,
                        onSimulationOffsetChanged = onSimulationOffsetChanged,
                        onResetSimulation = onResetSimulation,
                        onNodeClicked = { clickedNodeId ->
                            personForSheet = uiState.persons.find { it.nodeId == clickedNodeId }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                HomeViewMode.TIME -> {
                    TimeScreen(
                        model = uiState.timeViewModel,
                        simulationDaysOffset = uiState.simulationDaysOffset,
                        onWindowSelected = onTimeWindowSelected,
                        onToggleHallReference = onToggleHallReference,
                        onResetSimulation = onResetSimulation,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                HomeViewMode.LIST -> {
                    // List View
                    LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Section 1: Concentric Rings Capacity Meter
                    item {
                        CapacitySummaryCard(ringCounts = uiState.ringCounts)
                    }

                    // Section 2: Active Drift Alert Banner (if any)
                    if (uiState.driftAlertCount > 0) {
                        item {
                            DriftAlertBanner(
                                driftCount = uiState.driftAlertCount,
                                onFilterDrift = { onFilterSelected(RingFilter.DRIFT_ONLY) }
                            )
                        }
                    }

                    // Section 3: Search Bar
                    item {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchChanged,
                            placeholder = { Text("Search relationships or roles...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchChanged("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("search_text_field"),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    // Section 4: Ring Filter Chips
                    item {
                        FilterChipsRow(
                            selectedFilter = uiState.activeFilter,
                            totalCount = uiState.persons.size,
                            driftCount = uiState.driftAlertCount,
                            ringCounts = uiState.ringCounts,
                            onSelect = onFilterSelected
                        )
                    }

                    // Quick Pulse Banner when contacts are due and simulation is not active
                    val duePulseCount = uiState.persons.count { it.isPulseDue }
                    if (duePulseCount > 0 && uiState.simulationDaysOffset == 0) {
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .testTag("quick_pulse_banner"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        com.example.dunbargraph.domain.reminders.PulseReminderPolicy.buildNotificationText(duePulseCount),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = onStartQuickPulse,
                                        modifier = Modifier.testTag("start_quick_pulse_button")
                                    ) {
                                        Text("Check In")
                                    }
                                }
                            }
                        }
                    }

                    // Section 5: Relationship Cards List
                    if (uiState.filteredPersons.isEmpty()) {
                        item {
                            EmptyStateCard(
                                filter = uiState.activeFilter,
                                search = uiState.searchQuery,
                                onReset = {
                                    onFilterSelected(RingFilter.ALL)
                                    onSearchChanged("")
                                }
                            )
                        }
                    } else {
                        items(uiState.filteredPersons, key = { it.nodeId }) { person ->
                            PersonCard(
                                person = person,
                                isSimulationActive = uiState.simulationDaysOffset != 0,
                                onTalkedToday = { personForTouchpoint = person },
                                onPulse = { onOpenPulse(person) },
                                onUpdateDistance = { newDist -> onUpdateDistanceBucket(person.nodeId, newDist) },
                                onDelete = { onDeletePerson(person.nodeId, person.displayName) },
                                onOpenAboutScience = onOpenAboutScience,
                                onReviewPartner = { personForPartnerReview = person }
                            )
                        }
                    }
                }
            }
        }
    }

        // Modal bottom sheet when tapping a node in Circles mode
        if (personForSheet != null) {
            ModalBottomSheet(
                onDismissRequest = { personForSheet = null }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 32.dp)
                ) {
                    PersonCard(
                        person = personForSheet!!,
                        isSimulationActive = uiState.simulationDaysOffset != 0,
                        onTalkedToday = {
                            val target = personForSheet!!
                            personForSheet = null
                            personForTouchpoint = target
                        },
                        onPulse = {
                            val p = personForSheet!!
                            personForSheet = null
                            onOpenPulse(p)
                        },
                        onUpdateDistance = { newDist ->
                            personForSheet?.let { onUpdateDistanceBucket(it.nodeId, newDist) }
                        },
                        onDelete = {
                            val target = personForSheet!!
                            personForSheet = null
                            onDeletePerson(target.nodeId, target.displayName)
                        },
                        onOpenAboutScience = {
                            personForSheet = null
                            onOpenAboutScience()
                        },
                        onReviewPartner = {
                            val target = personForSheet!!
                            personForSheet = null
                            personForPartnerReview = target
                        }
                    )
                }
            }
        }

        // Dedicated Touchpoint Logging Bottom Sheet
        if (personForTouchpoint != null) {
            val target = personForTouchpoint!!
            LogTouchpointSheet(
                personName = target.displayName,
                isSimulationActive = uiState.simulationDaysOffset != 0,
                onDismiss = { personForTouchpoint = null },
                onConfirm = { channel, duration, activity, tags ->
                    onRecordTouchpoint(
                        target.nodeId,
                        target.displayName,
                        channel,
                        duration,
                        activity,
                        tags
                    )
                    personForTouchpoint = null
                }
            )
        }

        // Partner Review Dialog
        if (personForPartnerReview != null) {
            val target = personForPartnerReview!!
            PartnerReviewDialog(
                person = target,
                onConfirmStillPartner = {
                    onConfirmPartner(target.nodeId, target.currentRing)
                    personForPartnerReview = null
                },
                onChangeToFriend = {
                    onChangeRelationshipType(target.nodeId, "CHOSEN_FRIEND")
                    personForPartnerReview = null
                },
                onChangeToProfessional = {
                    onChangeRelationshipType(target.nodeId, "PROFESSIONAL_FUNCTIONAL")
                    personForPartnerReview = null
                },
                onDismiss = { personForPartnerReview = null }
            )
        }
    }
}

@Composable
private fun CapacitySummaryCard(ringCounts: Map<Int?, Int>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Concentric Ring Occupancy",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Capacity Limit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RingMeterPill(
                    modifier = Modifier.weight(1f),
                    ringLabel = "Ring 5",
                    count = ringCounts[5] ?: 0,
                    capacity = DunbarEngine.CAPACITY[5] ?: 5,
                    color = Ring5Color,
                    subtitle = "Support"
                )
                RingMeterPill(
                    modifier = Modifier.weight(1f),
                    ringLabel = "Ring 15",
                    count = ringCounts[15] ?: 0,
                    capacity = DunbarEngine.CAPACITY[15] ?: 10,
                    color = Ring15Color,
                    subtitle = "Sympathy"
                )
                RingMeterPill(
                    modifier = Modifier.weight(1f),
                    ringLabel = "Ring 50",
                    count = ringCounts[50] ?: 0,
                    capacity = DunbarEngine.CAPACITY[50] ?: 35,
                    color = Ring50Color,
                    subtitle = "Friends"
                )
                RingMeterPill(
                    modifier = Modifier.weight(1f),
                    ringLabel = "Ring 150",
                    count = ringCounts[150] ?: 0,
                    capacity = DunbarEngine.CAPACITY[150] ?: 100,
                    color = Ring150Color,
                    subtitle = "Network"
                )
            }
        }
    }
}

@Composable
private fun RingMeterPill(
    modifier: Modifier = Modifier,
    ringLabel: String,
    count: Int,
    capacity: Int,
    color: Color,
    subtitle: String
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                ringLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "$count/$capacity",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { (count.toFloat() / capacity.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@Composable
private fun DriftAlertBanner(driftCount: Int, onFilterDrift: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { onFilterDrift() },
        colors = CardDefaults.cardColors(containerColor = DriftAlertBg)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = DriftAlertColor,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "$driftCount Relationship Drift Alert(s)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = DriftAlertColor
                )
                Text(
                    "Touchpoint silence thresholds exceeded. Tap to inspect.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftAlertCardSubtext
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = DriftAlertColor
            )
        }
    }
}

@Composable
private fun FilterChipsRow(
    selectedFilter: RingFilter,
    totalCount: Int,
    driftCount: Int,
    ringCounts: Map<Int?, Int>,
    onSelect: (RingFilter) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.ALL,
                onClick = { onSelect(RingFilter.ALL) },
                label = { Text("All ($totalCount)") },
                modifier = Modifier.testTag("filter_all")
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.DRIFT_ONLY,
                onClick = { onSelect(RingFilter.DRIFT_ONLY) },
                label = { Text("Drift Alerts ($driftCount)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DriftAlertBg,
                    selectedLabelColor = DriftAlertColor
                ),
                leadingIcon = {
                    if (driftCount > 0) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = DriftAlertColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                modifier = Modifier.testTag("filter_drift_only")
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.RING_5,
                onClick = { onSelect(RingFilter.RING_5) },
                label = { Text("Ring 5 (${ringCounts[5] ?: 0})") }
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.RING_15,
                onClick = { onSelect(RingFilter.RING_15) },
                label = { Text("Ring 15 (${ringCounts[15] ?: 0})") }
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.RING_50,
                onClick = { onSelect(RingFilter.RING_50) },
                label = { Text("Ring 50 (${ringCounts[50] ?: 0})") }
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.RING_150,
                onClick = { onSelect(RingFilter.RING_150) },
                label = { Text("Ring 150 (${ringCounts[150] ?: 0})") }
            )
        }
        item {
            FilterChip(
                selected = selectedFilter == RingFilter.OUTER,
                onClick = { onSelect(RingFilter.OUTER) },
                label = { Text("Outer (${ringCounts[null] ?: 0})") }
            )
        }
    }
}

@Composable
private fun PersonCard(
    person: DunbarPerson,
    isSimulationActive: Boolean = false,
    onTalkedToday: () -> Unit,
    onPulse: () -> Unit,
    onUpdateDistance: (String) -> Unit = {},
    onDelete: () -> Unit,
    onOpenAboutScience: () -> Unit = {},
    onReviewPartner: () -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    var showDistancePicker by remember { mutableStateOf(false) }

    val ringColor = when (person.currentRing) {
        5 -> Ring5Color
        15 -> Ring15Color
        50 -> Ring50Color
        150 -> Ring150Color
        else -> RingOuterColor
    }

    val isDriftAlert = person.evaluation.driftAlert
    val driftState = person.evaluation.drift.driftState
    val elapsedDays = person.evaluation.drift.elapsedDays
    val thresholdDays = person.evaluation.drift.effectiveThresholdDays

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("person_card_${person.nodeId}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isDriftAlert) DriftAlertBg else MaterialTheme.colorScheme.surface
        ),
        border = if (isDriftAlert) {
            androidx.compose.foundation.BorderStroke(1.5.dp, DriftAlertColor)
        } else {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Row 1: Avatar, Name, Ring badge, Distance covariate, Overflow menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Ring styled avatar
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(ringColor.copy(alpha = 0.15f))
                        .border(2.dp, ringColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val initials = person.displayName
                        .split(" ")
                        .filter { it.isNotEmpty() }
                        .take(2)
                        .map { it.first() }
                        .joinToString("")
                        .uppercase()

                    Text(
                        initials.ifEmpty { "N" },
                        color = ringColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        person.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isDriftAlert) DriftAlertCardText else MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = ringColor.copy(alpha = 0.2f)
                        ) {
                            Text(
                                person.currentRing?.let { "Ring $it" } ?: "Outer",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ringColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        val relLabel = when (person.relationshipType) {
                            "ROMANTIC_PARTNER" -> "Partner (1.0x)"
                            "KINSHIP_FAMILY" -> if (person.isBiologicalKin) "Kin (Bio 3.0x)" else "Kin (Non-bio 1.0x)"
                            "CHOSEN_FRIEND" -> "Friend (1.0x)"
                            "PROFESSIONAL_FUNCTIONAL" -> "Professional (0.5x)"
                            else -> person.relationshipType
                        }

                        Text(
                            relLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDriftAlert) DriftAlertCardSubtext else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Small "assumed" tag beside multiplier that opens About the Science
                        AssumedScienceTag(
                            onClick = onOpenAboutScience,
                            testTag = "assumed_multiplier_tag_${person.nodeId}"
                        )

                        // Distance Covariate Badge (research covariate only)
                        val distLabel = when (person.distanceBucket) {
                            "SAME_AREA" -> "Same Area"
                            "SAME_REGION" -> "Same Region"
                            "FAR" -> "Far"
                            "OVERSEAS" -> "Overseas"
                            else -> "Dist: ?"
                        }
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { showDistancePicker = !showDistancePicker }
                        ) {
                            Text(
                                distLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }

                        // Small "Review relationship type" badge if qualifies
                        if (person.shouldPromptPartnerReview) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier
                                    .clickable { onReviewPartner() }
                                    .testTag("review_partner_badge_${person.nodeId}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Default.HelpOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        "Review relationship type",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = if (isDriftAlert) DriftAlertCardSubtext else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Change Distance Covariate") },
                            onClick = {
                                showMenu = false
                                showDistancePicker = !showDistancePicker
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Place, contentDescription = null)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Relationship") },
                            onClick = {
                                showMenu = false
                                onDelete()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            }
                        )
                    }
                }
            }

            // Optional Distance Covariate Picker Row
            if (showDistancePicker) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Distance:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 4.dp))
                    listOf(
                        "SAME_AREA" to "Area",
                        "SAME_REGION" to "Region",
                        "FAR" to "Far",
                        "OVERSEAS" to "Overseas"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = person.distanceBucket == key,
                            onClick = {
                                onUpdateDistance(key)
                                showDistancePicker = false
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(32.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 2: Drift Status Banner
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = when (driftState) {
                    "DECAY" -> MaterialTheme.colorScheme.errorContainer
                    "DRIFT_ALERT" -> DriftAlertColor.copy(alpha = 0.12f)
                    else -> StableBg
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusIcon = when (driftState) {
                        "DECAY" -> Icons.Default.Warning
                        "DRIFT_ALERT" -> Icons.Default.Warning
                        else -> Icons.Default.CheckCircle
                    }
                    val statusColor = when (driftState) {
                        "DECAY" -> MaterialTheme.colorScheme.error
                        "DRIFT_ALERT" -> DriftAlertColor
                        else -> StableColor
                    }

                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))

                    val statusText = when (driftState) {
                        "DECAY" -> "DECAY: ${elapsedDays.toInt()}d since contact (Silence limit: ${thresholdDays?.toInt()}d)"
                        "DRIFT_ALERT" -> "DRIFT ALERT: ${elapsedDays.toInt()}d since contact (Threshold: ${thresholdDays?.toInt()}d)"
                        else -> "Stable: ${elapsedDays.toInt()}d since touchpoint (Threshold: ${thresholdDays?.toInt() ?: 0}d)"
                    }

                    Text(
                        statusText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isDriftAlert) FontWeight.Bold else FontWeight.Normal,
                        color = statusColor
                    )
                }
            }

            // Streaks Indicator (if any active streaks)
            if (person.promoteStreak > 0 || person.demoteStreak > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (person.promoteStreak > 0) {
                        val isDrifting = person.evaluation.drift.driftState != "STABLE"
                        Text(
                            if (isDrifting) "Promotion paused while drifting" else "Promote streak: ${person.promoteStreak}/${DunbarEngine.STREAK_REQUIRED}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDrifting) MaterialTheme.colorScheme.onSurfaceVariant else StableColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (person.demoteStreak > 0) {
                        Text(
                            "Demote streak: ${person.demoteStreak}/${DunbarEngine.STREAK_REQUIRED}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DriftAlertColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 2.5: Closeness Estimate Display (Display and research only)
            val estimate = person.closenessEstimate
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (estimate != null) {
                        val monthsAgo = (java.time.Duration.between(estimate.anchorTime, java.time.Instant.now()).toDays() / 30).coerceAtLeast(0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "Measured closeness",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${"%.1f".format(estimate.measuredCloseness)} (pulse, ${monthsAgo}m ago)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Estimated now (v1-assumed)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (estimate.isStale) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Text(
                                                "stale",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                                Text(
                                    "%.2f".format(estimate.estimatedCloseness),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Closeness: Needs a pulse check",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        "Estimate uses assumed adjustments; see About the science.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 3: Action Buttons ("Talked Today" & "Pulse")
            if (isSimulationActive) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        "Simulation: actions disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onTalkedToday,
                    enabled = !isSimulationActive,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("talked_today_button_${person.nodeId}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Default.PhoneCallback,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Talked Today", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onPulse,
                    enabled = !isSimulationActive,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pulse_button_${person.nodeId}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Default.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pulse Check", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    filter: RingFilter,
    search: String,
    onReset: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Group,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "No Relationships Found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                if (search.isNotEmpty()) "No results matching \"$search\"."
                else "No contacts found under filter ${filter.label}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = onReset) {
                Text("Reset Filters")
            }
        }
    }
}

@Composable
fun PartnerReviewDialog(
    person: DunbarPerson,
    onConfirmStillPartner: () -> Unit,
    onChangeToFriend: () -> Unit,
    onChangeToProfessional: () -> Unit,
    onDismiss: () -> Unit
) {
    val reviewMessage = com.example.dunbargraph.domain.relationship.PartnerReviewPolicy.buildPartnerReviewMessage(person.currentRing)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Review relationship type",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    reviewMessage,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfirmStillPartner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_still_partner_button")
                ) {
                    Text("Still my partner")
                }
                OutlinedButton(
                    onClick = onChangeToFriend,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_to_friend_button")
                ) {
                    Text("Change to Chosen friend")
                }
                OutlinedButton(
                    onClick = onChangeToProfessional,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_to_professional_button")
                ) {
                    Text("Change to Professional / Functional")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

