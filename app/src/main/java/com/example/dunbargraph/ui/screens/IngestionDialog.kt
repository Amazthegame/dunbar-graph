@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.example.dunbargraph.ui.screens

import com.example.dunbargraph.ui.components.AssumedScienceTag

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContactPhone
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngestionDialog(
    onDismiss: () -> Unit,
    onOpenAboutScience: () -> Unit = {},
    onConfirm: (
        displayName: String,
        phone: String?,
        contactUri: String?,
        relationshipType: String,
        isBiologicalKin: Boolean,
        assignedRing: Int?,
        distanceBucket: String
    ) -> Unit
) {
    val context = LocalContext.current

    var displayName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var selectedContactUri by remember { mutableStateOf<String?>(null) }

    // Relationship type
    var relationshipType by remember { mutableStateOf("CHOSEN_FRIEND") }
    var isBiologicalKin by remember { mutableStateOf(false) }
    var distanceBucket by remember { mutableStateOf("UNKNOWN") }

    // Questionnaire state: inside-out single elimination
    // Step 1: 3 AM crisis (Yes -> 5, No -> Step 2)
    // Step 2: Funeral (Yes -> 15, No -> Step 3)
    // Step 3: Milestone (Yes -> 50, No -> Step 4)
    // Step 4: Airport/Bar (Yes -> 150, No -> null)
    var currentQuestionStep by remember { mutableIntStateOf(1) }
    var resolvedRing by remember { mutableStateOf<Int?>(null) }
    var isQuestionnaireComplete by remember { mutableStateOf(false) }

    // Contact picker launcher
    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedContactUri = uri.toString()
            queryContactDetails(context, uri) { name, phone ->
                if (!name.isNullOrBlank()) displayName = name
                if (!phone.isNullOrBlank()) phoneNumber = phone
            }
        }
    }

    // Permission launcher for READ_CONTACTS
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            contactPickerLauncher.launch(null)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        "Ingestion Questionnaire",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Robin Dunbar's concentric ring classifier",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Section 1: Contact Details
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Contact Details",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedButton(
                            onClick = {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED

                                if (hasPermission) {
                                    contactPickerLauncher.launch(null)
                                } else {
                                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("pick_contact_button")
                        ) {
                            Icon(Icons.Default.ContactPhone, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Contact", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display Name (stored in encrypted vault)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_name_input")
                    )

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        label = { Text("Phone Number (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Section 2: Relationship Type
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Relationship Type",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    val types = listOf(
                        Triple("ROMANTIC_PARTNER", "Romantic Partner", "1.0x baseline silence threshold"),
                        Triple("KINSHIP_FAMILY", "Kinship / Family", "Kinship insulation model"),
                        Triple("CHOSEN_FRIEND", "Chosen Friend", "1.0x standard social decay"),
                        Triple("PROFESSIONAL_FUNCTIONAL", "Professional / Functional", "0.5x accelerated decay threshold")
                    )

                    types.forEach { (typeKey, label, desc) ->
                        val isSelected = relationshipType == typeKey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable {
                                    relationshipType = typeKey
                                    if (typeKey != "KINSHIP_FAMILY") isBiologicalKin = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    relationshipType = typeKey
                                    if (typeKey != "KINSHIP_FAMILY") isBiologicalKin = false
                                }
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val multiplierText = when (typeKey) {
                                    "ROMANTIC_PARTNER" -> "1.0x"
                                    "KINSHIP_FAMILY" -> "3.0x kin / 1.0x"
                                    "CHOSEN_FRIEND" -> "1.0x"
                                    "PROFESSIONAL_FUNCTIONAL" -> "0.5x"
                                    else -> null
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                    if (multiplierText != null) {
                                        Text(
                                            "($multiplierText)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.align(Alignment.CenterVertically)
                                        )
                                        AssumedScienceTag(
                                            onClick = onOpenAboutScience,
                                            modifier = Modifier.align(Alignment.CenterVertically),
                                            testTag = "assumed_tag_${typeKey.lowercase()}"
                                        )
                                    }
                                }
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    if (relationshipType == "KINSHIP_FAMILY") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            "Biological Kin? (3.0x)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.CenterVertically)
                                        )
                                        AssumedScienceTag(
                                            onClick = onOpenAboutScience,
                                            modifier = Modifier.align(Alignment.CenterVertically),
                                            testTag = "assumed_tag_bio_kin"
                                        )
                                    }
                                    Text(
                                        "Applies Dunbar's 3.0x threshold insulation against drift",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = isBiologicalKin,
                                    onCheckedChange = { isBiologicalKin = it },
                                    modifier = Modifier.testTag("bio_kin_toggle")
                                )
                            }
                        }
                    }

                    // Geographic Distance Covariate (Research covariate only, not used by engine)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Geographic Distance (Research Covariate)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Coarse distance bucket for relationship context. Not used in drift or ring calculations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "SAME_AREA" to "Same Area",
                            "SAME_REGION" to "Same Region",
                            "FAR" to "Far",
                            "OVERSEAS" to "Overseas",
                            "UNKNOWN" to "Unknown"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = distanceBucket == key,
                                onClick = { distanceBucket = key },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // Section 3: Single-Elimination Inside-Out Questionnaire
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Inside-Out Questionnaire",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(onClick = {
                            currentQuestionStep = 1
                            resolvedRing = null
                            isQuestionnaireComplete = false
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reset questionnaire", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }

                    Text(
                        "Single-elimination starting from inner circle. Binary answers ('Unsure' counts as No).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )

                    if (!isQuestionnaireComplete) {
                        when (currentQuestionStep) {
                            1 -> QuestionCard(
                                questionNumber = 1,
                                questionText = "In a serious emotional or financial crisis, would you turn to this person for help or advice?",
                                onYes = {
                                    resolvedRing = 5
                                    isQuestionnaireComplete = true
                                },
                                onNo = {
                                    currentQuestionStep = 2
                                }
                            )
                            2 -> QuestionCard(
                                questionNumber = 2,
                                questionText = "Would this person's death leave you personally devastated?",
                                onYes = {
                                    resolvedRing = 15
                                    isQuestionnaireComplete = true
                                },
                                onNo = {
                                    currentQuestionStep = 3
                                }
                            )
                            3 -> QuestionCard(
                                questionNumber = 3,
                                questionText = "Would you invite this person to a party or social gathering you host?",
                                onYes = {
                                    resolvedRing = 50
                                    isQuestionnaireComplete = true
                                },
                                onNo = {
                                    currentQuestionStep = 4
                                }
                            )
                            4 -> QuestionCard(
                                questionNumber = 4,
                                questionText = "Do you keep in touch with this person at least once a year?",
                                onYes = {
                                    resolvedRing = 150
                                    isQuestionnaireComplete = true
                                },
                                onNo = {
                                    resolvedRing = null // Outer
                                    isQuestionnaireComplete = true
                                }
                            )
                        }
                    } else {
                        // Questionnaire completed
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val (ringName, ringDesc) = when (resolvedRing) {
                                    5 -> Pair("Ring 5: Support Clique", "Your most intimate core of 5 closest relationships.")
                                    15 -> Pair("Ring 15: Sympathy Group", "People whose loss would leave a devastating void.")
                                    50 -> Pair("Ring 50: Close Friends", "Invited to milestones; meaningful recurring connection.")
                                    150 -> Pair("Ring 150: Active Network", "Dunbar's natural human cognitive limit of social reciprocity.")
                                    else -> Pair("Outer Ring (Beyond 150)", "Acquaintances and functional contacts outside the core network.")
                                }

                                Text(
                                    "Result: $ringName",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    ringDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = {
                                    currentQuestionStep = 1
                                    resolvedRing = null
                                    isQuestionnaireComplete = false
                                }) {
                                    Text("Re-answer Questionnaire")
                                }
                            }
                        }
                    }
                }
            }

            // Save Button
            Button(
                onClick = {
                    if (displayName.isNotBlank() && isQuestionnaireComplete) {
                        onConfirm(
                            displayName.trim(),
                            phoneNumber.trim().ifEmpty { null },
                            selectedContactUri,
                            relationshipType,
                            isBiologicalKin,
                            resolvedRing,
                            distanceBucket
                        )
                        onDismiss()
                    }
                },
                enabled = displayName.isNotBlank() && isQuestionnaireComplete,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_contact_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save to Vault & Graph", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QuestionCard(
    questionNumber: Int,
    questionText: String,
    onYes: () -> Unit,
    onNo: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Question $questionNumber of 4:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                questionText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onNo,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("question_no_button")
                ) {
                    Text("No / Unsure")
                }

                Button(
                    onClick = onYes,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("question_yes_button")
                ) {
                    Text("Yes")
                }
            }
        }
    }
}

private fun queryContactDetails(
    context: Context,
    uri: Uri,
    callback: (name: String?, phone: String?) -> Unit
) {
    var name: String? = null
    var phone: String? = null

    try {
        val cursor: Cursor? = context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.HAS_PHONE_NUMBER),
            null,
            null,
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val idIndex = it.getColumnIndex(ContactsContract.Contacts._ID)
                val nameIndex = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                val hasPhoneIndex = it.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)

                if (nameIndex != -1) name = it.getString(nameIndex)

                val contactId = if (idIndex != -1) it.getString(idIndex) else null
                val hasPhone = if (hasPhoneIndex != -1) it.getInt(hasPhoneIndex) > 0 else false

                if (hasPhone && contactId != null) {
                    val phoneCursor = context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(contactId),
                        null
                    )
                    phoneCursor?.use { pc ->
                        if (pc.moveToFirst()) {
                            val numIndex = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            if (numIndex != -1) phone = pc.getString(numIndex)
                        }
                    }
                }
            }
        }
    } catch (_: Exception) {
        // Fallback gracefully if contact provider is unavailable
    }

    callback(name, phone)
}
