package com.example.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.settings.ThemePreference
import com.example.reminders.ReminderScheduler
import com.example.util.ExternalIntents
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    reminderScheduler: ReminderScheduler
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var apiKeyInput by remember { mutableStateOf("") }
    var modelNameInput by remember { mutableStateOf("") }
    var tomTomKeyInput by remember { mutableStateOf("") }
    var trafficPaddingInput by remember { mutableStateOf("") }
    var travelInput by remember { mutableStateOf("") }
    var offsetsInput by remember { mutableStateOf("") }
    var initialized by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    var showTomTomKey by remember { mutableStateOf(false) }
    var showClearSamplesDialog by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    LaunchedEffect(state.settings) {
        if (!initialized) {
            apiKeyInput = state.settings.geminiApiKey
            modelNameInput = state.settings.geminiModelName
            tomTomKeyInput = state.settings.tomTomApiKey
            trafficPaddingInput = state.settings.trafficBufferPaddingMinutes.toString()
            travelInput = state.settings.defaultTravelMinutes.toString()
            offsetsInput = state.settings.defaultReminderOffsets
            initialized = true
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportJobsToUri(context, uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importJobsFromUri(context, uri)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.settings_title)) })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Traffic Routing (TomTom) Section
                SettingsBentoCard(
                    icon = Icons.Filled.Traffic,
                    title = "Live Traffic Routing (TomTom)"
                ) {
                    OutlinedTextField(
                        value = tomTomKeyInput,
                        onValueChange = { tomTomKeyInput = it },
                        label = { Text("TomTom Routing API Key") },
                        placeholder = { Text("Paste key from developer.tomtom.com") },
                        supportingText = { Text("Stored locally on device only. Enables real-time traffic sequencing, congestion polylines, and live ETAs.") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showTomTomKey = !showTomTomKey }) {
                                Icon(
                                    imageVector = if (showTomTomKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showTomTomKey) "Hide TomTom key" else "Show TomTom key"
                                )
                            }
                        },
                        visualTransformation = if (showTomTomKey) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_tomtom_key_input")
                    )

                    OutlinedTextField(
                        value = trafficPaddingInput,
                        onValueChange = { trafficPaddingInput = it.filter(Char::isDigit).take(3) },
                        label = { Text("Van Loading & Parking Buffer (minutes)") },
                        supportingText = { Text("Added on top of live TomTom drive time when updating job departure buffers.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_traffic_padding_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pad = trafficPaddingInput.toIntOrNull() ?: 10
                                viewModel.saveTomTomConfig(tomTomKeyInput, pad)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_save_tomtom_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save")
                        }
                        Button(
                            onClick = {
                                val pad = trafficPaddingInput.toIntOrNull() ?: 10
                                viewModel.testTomTomKey(tomTomKeyInput, pad)
                            },
                            enabled = !state.isTestingTomTomKey,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_test_tomtom_button")
                        ) {
                            if (state.isTestingTomTomKey) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testing…")
                            } else {
                                Text("Test Traffic Key")
                            }
                        }
                    }

                    state.tomTomTestResult?.let { resultText ->
                        KeyTestResultBanner(
                            ok = state.tomTomTestSuccess == true,
                            text = resultText
                        )
                    }
                }

                // Gemini AI Section
                SettingsBentoCard(
                    icon = Icons.Filled.AutoAwesome,
                    title = stringResource(R.string.settings_ai_section)
                ) {
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(stringResource(R.string.settings_api_key_label)) },
                        placeholder = { Text("Paste key from aistudio.google.com/apikey") },
                        supportingText = { Text(stringResource(R.string.settings_api_key_helper)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                                )
                            }
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_api_key_input")
                    )

                    OutlinedTextField(
                        value = modelNameInput,
                        onValueChange = { modelNameInput = it },
                        label = { Text(stringResource(R.string.settings_model_label)) },
                        placeholder = { Text("gemini-2.5-flash") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_model_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.saveApiKey(apiKeyInput)
                                viewModel.saveModelName(modelNameInput)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_save_ai_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save")
                        }
                        Button(
                            onClick = { viewModel.testApiKey(apiKeyInput, modelNameInput) },
                            enabled = !state.isTestingKey,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_test_key_button")
                        ) {
                            if (state.isTestingKey) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testing…")
                            } else {
                                Text(stringResource(R.string.settings_test_key))
                            }
                        }
                    }

                    state.keyTestResult?.let { resultText ->
                        KeyTestResultBanner(
                            ok = state.keyTestSuccess == true,
                            text = resultText
                        )
                    }
                }

                // Job & Reminder Defaults
                SettingsBentoCard(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(R.string.settings_defaults_section)
                ) {
                    OutlinedTextField(
                        value = travelInput,
                        onValueChange = { travelInput = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.settings_default_travel)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_default_travel_input")
                    )
                    OutlinedTextField(
                        value = offsetsInput,
                        onValueChange = { offsetsInput = it },
                        label = { Text(stringResource(R.string.settings_default_offsets)) },
                        placeholder = { Text("60,30") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_default_offsets_input")
                    )
                    Button(
                        onClick = {
                            val travel = travelInput.toIntOrNull() ?: 45
                            viewModel.saveDefaults(travel, offsetsInput)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("settings_save_defaults_button")
                    ) {
                        Text("Save Defaults")
                    }
                }

                // Appearance
                SettingsBentoCard(
                    icon = Icons.Filled.Palette,
                    title = stringResource(R.string.settings_appearance_section)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = state.settings.themePreference == pref,
                                onClick = { viewModel.setThemePreference(pref) },
                                label = { Text(pref.label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_theme_${pref.name.lowercase()}")
                            )
                        }
                    }
                }

                // Notifications & Exact Alarms
                SettingsBentoCard(
                    icon = Icons.Filled.NotificationsActive,
                    title = stringResource(R.string.settings_permissions_section)
                ) {
                    val canExact = reminderScheduler.canScheduleExactAlarms()
                    Text(
                        text = "Notifications: ${if (hasNotifPermission) "Allowed" else "Not granted"} • Exact alarms: ${if (canExact) "Enabled" else "Inexact fallback"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                            OutlinedButton(
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Allow Alerts")
                            }
                        }
                        OutlinedButton(
                            onClick = { ExternalIntents.openExactAlarmSettings(context) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_exact_alarm_button")
                        ) {
                            Text("Exact Alarm Settings")
                        }
                    }
                }

                // Backup & Sample Data
                SettingsBentoCard(
                    icon = Icons.Filled.Backup,
                    title = stringResource(R.string.settings_backup_section)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportLauncher.launch("field-fleet-backup-${LocalDate.now()}.json") },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_export_button")
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_export_json))
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("settings_import_button")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_import_json))
                        }
                    }

                    if (state.sampleJobCount > 0) {
                        OutlinedButton(
                            onClick = { showClearSamplesDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("settings_clear_samples_button")
                        ) {
                            Icon(Icons.Filled.CleaningServices, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("${stringResource(R.string.settings_clear_samples)} (${state.sampleJobCount})")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showClearSamplesDialog) {
        AlertDialog(
            onDismissRequest = { showClearSamplesDialog = false },
            title = { Text("Clear Sample Jobs?") },
            text = { Text("Remove the ${state.sampleJobCount} pre-loaded sample jobs? Your own jobs will not be touched.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearSamplesDialog = false
                        viewModel.clearSampleData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Clear Samples")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSamplesDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun KeyTestResultBanner(ok: Boolean, text: String) {
    Surface(
        color = if (ok) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun SettingsBentoCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            content()
        }
    }
}
