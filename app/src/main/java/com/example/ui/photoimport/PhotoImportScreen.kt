package com.example.ui.photoimport

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.ImageStorageHelper
import com.example.ui.components.EmptyStateView
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LowConfidenceBorder
import com.example.ui.theme.LowConfidenceTint
import com.example.util.DateTimeUtils
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoImportScreen(
    viewModel: PhotoImportViewModel,
    imageStorageHelper: ImageStorageHelper,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSavedToDashboard: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var editingDateForKey by remember { mutableStateOf<String?>(null) }
    var editingTimeForKey by remember { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.onImageSelected(uri)
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onImageSelected(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.extractedDrafts.isNotEmpty()) R.string.photo_review_title
                            else R.string.photo_import_title
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("photo_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (state.extractedDrafts.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.validationWarning?.let { warning ->
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = { viewModel.saveSelectedJobs(onSavedToDashboard) },
                            enabled = !state.isSaving && state.selectedCount > 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("photo_save_selected_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (state.isSaving) "Saving…"
                                else "${stringResource(R.string.photo_save_selected)} (${state.selectedCount})"
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                item(key = "capture_card") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (state.savedPrivateImagePath == null) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_schedule_scan_hero_1796160679019),
                                    contentDescription = "Scan handwritten schedule illustration",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Text(
                                    text = "Snap a weekly sheet or job card",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "Works with English & Polish handwritten or printed schedules. Images are downscaled to 1600px before analysis and kept strictly on this device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                AsyncImage(
                                    model = File(state.savedPrivateImagePath!!),
                                    contentDescription = "Selected schedule preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val (uri, _) = imageStorageHelper.createCameraCaptureUri()
                                            pendingCameraUri = uri
                                            takePictureLauncher.launch(uri)
                                        }.onFailure {
                                            Toast.makeText(
                                                context,
                                                "No camera app available on this device.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    enabled = !state.isAnalyzing && !state.isPreparingImage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("photo_take_button")
                                ) {
                                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.photo_take_photo))
                                }

                                OutlinedButton(
                                    onClick = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !state.isAnalyzing && !state.isPreparingImage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("photo_pick_button")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.photo_pick_gallery))
                                }
                            }

                            if (state.isPreparingImage) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text("Preparing downscaled copy…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }

                            if (state.savedPrivateImagePath != null) {
                                Button(
                                    onClick = viewModel::analyzeCurrentImage,
                                    enabled = !state.isAnalyzing && !state.isPreparingImage,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .testTag("photo_analyze_button")
                                ) {
                                    if (state.isAnalyzing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("Analyzing with Gemini…")
                                    } else {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.photo_analyze))
                                    }
                                }
                            }
                        }
                    }
                }

                // Error feedback cards
                state.error?.let { err ->
                    item(key = "error_card") {
                        when (err) {
                            PhotoImportError.MissingApiKey -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Key, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.photo_no_key_title),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.photo_no_key_body),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Button(
                                            onClick = onOpenSettings,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("photo_open_settings_button")
                                        ) {
                                            Text(stringResource(R.string.photo_open_settings))
                                        }
                                    }
                                }
                            }

                            PhotoImportError.Offline -> {
                                OfflineStatusBanner(
                                    message = "You are offline. Connect to the internet to analyze schedule photos with Gemini, or add jobs manually offline."
                                )
                            }

                            is PhotoImportError.InvalidJson -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Could not parse Gemini JSON (retried once)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = err.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = err.rawText.ifBlank { "(empty response)" },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(
                                                    ClipData.newPlainText("Gemini raw output", err.rawText)
                                                )
                                                Toast.makeText(context, "Raw response copied", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy Raw Text")
                                        }
                                    }
                                }
                            }

                            is PhotoImportError.Generic -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = err.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.hasCompletedAnalysis && state.extractedDrafts.isEmpty() && state.error == null) {
                    item(key = "empty_extracted") {
                        EmptyStateView(
                            icon = Icons.Filled.AutoAwesome,
                            title = "No jobs detected in photo",
                            subtitle = "Try taking a brighter, straighter photo of the schedule or add jobs manually."
                        )
                    }
                }

                if (state.extractedDrafts.isNotEmpty()) {
                    item(key = "review_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Found ${state.extractedDrafts.size} job(s). Review and edit highlighted fields — nothing is saved until you tap Save Selected.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = state.extractedDrafts,
                        key = { _, draft -> draft.localKey }
                    ) { index, draft ->
                        ExtractedJobReviewCard(
                            index = index,
                            draft = draft,
                            onUpdate = { transform -> viewModel.updateDraft(draft.localKey, transform) },
                            onPickDate = { editingDateForKey = draft.localKey },
                            onPickTime = { editingTimeForKey = draft.localKey }
                        )
                    }
                }
            }
        }
    }

    // Date picker dialog for a specific review card
    editingDateForKey?.let { key ->
        val target = state.extractedDrafts.firstOrNull { it.localKey == key }
        if (target != null) {
            val initMillis = target.startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val dpState = rememberDatePickerState(initialSelectedDateMillis = initMillis)
            DatePickerDialog(
                onDismissRequest = { editingDateForKey = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dpState.selectedDateMillis?.let { millis ->
                                val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                viewModel.updateDraft(key) { it.copy(startDate = picked) }
                            }
                            editingDateForKey = null
                        }
                    ) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { editingDateForKey = null }) { Text("Cancel") }
                }
            ) { DatePicker(state = dpState) }
        }
    }

    // Time picker dialog for a specific review card
    editingTimeForKey?.let { key ->
        val target = state.extractedDrafts.firstOrNull { it.localKey == key }
        if (target != null) {
            val tpState = rememberTimePickerState(
                initialHour = target.startTime.hour,
                initialMinute = target.startTime.minute,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = { editingTimeForKey = null },
                title = { Text("Start Time (24h)") },
                text = { TimePicker(state = tpState) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.updateDraft(key) {
                                it.copy(startTime = LocalTime.of(tpState.hour, tpState.minute))
                            }
                            editingTimeForKey = null
                        }
                    ) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { editingTimeForKey = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun ExtractedJobReviewCard(
    index: Int,
    draft: ReviewableJobDraft,
    onUpdate: ((ReviewableJobDraft) -> ReviewableJobDraft) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit
) {
    val startMillis = DateTimeUtils.combineDateAndTime(draft.startDate, draft.startTime)
    val confidencePercent = (draft.confidence * 100).roundToInt()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (draft.isLowConfidence) 2.dp else 1.dp,
            color = if (draft.isLowConfidence) LowConfidenceBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("review_job_card_$index")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = draft.selected,
                        onCheckedChange = { checked -> onUpdate { it.copy(selected = checked) } },
                        modifier = Modifier.testTag("review_checkbox_$index")
                    )
                    Text(
                        text = "Extracted Job #${index + 1}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    color = if (draft.isLowConfidence) LowConfidenceTint else MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        if (draft.isLowConfidence) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Low confidence warning",
                                tint = LowConfidenceBorder,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = "$confidencePercent% conf.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (draft.uncertainFields.isNotEmpty()) {
                Text(
                    text = "Check highlighted fields: ${draft.uncertainFields.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LowConfidenceBorder,
                    fontWeight = FontWeight.Medium
                )
            }

            ReviewField(
                value = draft.title,
                onValueChange = { v -> onUpdate { it.copy(title = v) } },
                label = "Title *",
                isUncertain = draft.isFieldUncertain("title")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickDate,
                    border = if (draft.isFieldUncertain("date")) BorderStroke(2.dp, LowConfidenceBorder) else null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Filled.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(DateTimeUtils.formatDateUk(startMillis))
                }
                OutlinedButton(
                    onClick = onPickTime,
                    border = if (draft.isFieldUncertain("time")) BorderStroke(2.dp, LowConfidenceBorder) else null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(DateTimeUtils.formatTime24(startMillis))
                }
            }

            ReviewField(
                value = draft.pickupAddress,
                onValueChange = { v -> onUpdate { it.copy(pickupAddress = v) } },
                label = "Pickup Address *",
                isUncertain = draft.isFieldUncertain("pickupAddress", "pickupaddress", "pickup")
            )

            ReviewField(
                value = draft.dropoffAddress,
                onValueChange = { v -> onUpdate { it.copy(dropoffAddress = v) } },
                label = "Drop-off Address",
                isUncertain = draft.isFieldUncertain("dropoffAddress", "dropoffaddress", "dropoff")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewField(
                    value = draft.clientName,
                    onValueChange = { v -> onUpdate { it.copy(clientName = v) } },
                    label = "Client",
                    isUncertain = draft.isFieldUncertain("clientName", "clientname"),
                    modifier = Modifier.weight(1f)
                )
                ReviewField(
                    value = draft.clientPhone,
                    onValueChange = { v -> onUpdate { it.copy(clientPhone = v) } },
                    label = "Phone",
                    isUncertain = draft.isFieldUncertain("clientPhone", "clientphone"),
                    keyboardType = KeyboardType.Phone,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewField(
                    value = draft.crew,
                    onValueChange = { v -> onUpdate { it.copy(crew = v) } },
                    label = "Crew",
                    isUncertain = draft.isFieldUncertain("crew"),
                    modifier = Modifier.weight(1f)
                )
                ReviewField(
                    value = draft.vehicles,
                    onValueChange = { v -> onUpdate { it.copy(vehicles = v) } },
                    label = "Vehicles",
                    isUncertain = draft.isFieldUncertain("vehicles"),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewField(
                    value = draft.travelMinutesText,
                    onValueChange = { v -> onUpdate { it.copy(travelMinutesText = v.filter(Char::isDigit).take(3)) } },
                    label = "Travel (min)",
                    isUncertain = false,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
                ReviewField(
                    value = draft.reminderOffsetsMinutes,
                    onValueChange = { v -> onUpdate { it.copy(reminderOffsetsMinutes = v) } },
                    label = "Reminders",
                    isUncertain = false,
                    modifier = Modifier.weight(1f)
                )
            }

            ReviewField(
                value = draft.notes,
                onValueChange = { v -> onUpdate { it.copy(notes = v) } },
                label = "Notes",
                isUncertain = draft.isFieldUncertain("notes"),
                singleLine = false
            )
        }
    }
}

@Composable
private fun ReviewField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isUncertain: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(if (isUncertain) "$label (check)" else label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = if (isUncertain) {
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = LowConfidenceBorder,
                unfocusedBorderColor = LowConfidenceBorder,
                focusedContainerColor = LowConfidenceTint,
                unfocusedContainerColor = LowConfidenceTint
            )
        } else {
            OutlinedTextFieldDefaults.colors()
        },
        modifier = modifier
    )
}
