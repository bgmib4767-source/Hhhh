package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ApiKeyStatus
import com.example.model.JarvisLanguage
import com.example.model.JarvisUiState
import com.example.ui.theme.AmberListening
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PinkSpeaking
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.SurfaceStroke
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletThinking
import com.example.ui.theme.VoidBlack
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: JarvisUiState,
    onBack: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: (String?) -> Unit,
    onDeleteApiKey: () -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectLanguage: (JarvisLanguage) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onRoboticToggle: (Boolean) -> Unit,
    onEffectStrengthChange: (Float) -> Unit,
    onSelectVoiceName: (JarvisLanguage, String) -> Unit,
    onTestVoice: () -> Unit,
    onInstallVoiceData: () -> Unit,
    onWakeWordToggle: (Boolean) -> Unit,
    onBackgroundModeToggle: (Boolean) -> Unit,
    onSaveCity: (String) -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestContacts: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var keyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var voiceMenuOpen by remember { mutableStateOf(false) }
    var cityDraft by remember(uiState.settings.city) { mutableStateOf(uiState.settings.city) }

    val selectedLang = uiState.settings.voice.language
    val voicesForLang = uiState.settings.voice.availableVoices[selectedLang.code].orEmpty()
    val missingVoiceForLang = uiState.settings.voice.missingVoiceLanguages.contains(selectedLang.code)
    val selectedVoiceName = uiState.settings.voice.selectedVoiceNames[selectedLang.code] ?: "System default"

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = ElevatedSurface,
            title = { Text("Delete API key?", color = TextPrimary) },
            text = {
                Text(
                    "This completely removes your encrypted Gemini API key from this device. On-device phone controls will keep working offline.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        keyDraft = ""
                        onDeleteApiKey()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = VoidBlack),
                    modifier = Modifier.testTag("confirm_delete_key_button")
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Text(
                    text = "SETTINGS",
                    fontFamily = MonoFontFamily,
                    fontSize = 14.sp,
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${uiState.fpsEstimate} FPS · ${uiState.particleCount}",
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    color = TextDim,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Gemini API Key Card
                item {
                    SettingsSectionCard(
                        title = "GEMINI API KEY",
                        accent = AmberListening,
                        icon = Icons.Rounded.Key
                    ) {
                        val statusColor = when (uiState.apiKeyStatus) {
                            ApiKeyStatus.VALID -> StatusSuccess
                            ApiKeyStatus.INVALID -> StatusError
                            ApiKeyStatus.ERROR -> StatusWarning
                            ApiKeyStatus.TESTING -> VioletThinking
                            ApiKeyStatus.CONFIGURED -> AmberListening
                            ApiKeyStatus.MISSING -> TextDim
                        }
                        val statusLabel = when (uiState.apiKeyStatus) {
                            ApiKeyStatus.VALID -> "VERIFIED"
                            ApiKeyStatus.INVALID -> "INVALID KEY"
                            ApiKeyStatus.ERROR -> "CHECK FAILED"
                            ApiKeyStatus.TESTING -> "TESTING..."
                            ApiKeyStatus.CONFIGURED -> "STORED · ${uiState.maskedKeyPreview}"
                            ApiKeyStatus.MISSING -> "NOT SET"
                        }

                        Text(
                            text = statusLabel,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                            color = statusColor
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Encrypted with Android Keystore AES-GCM and excluded from backups. Any key format (including AQ.) is accepted.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                        Spacer(Modifier.height(10.dp))

                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            placeholder = {
                                Text(
                                    if (uiState.hasApiKey) "Paste new key to replace..." else "Paste your Gemini API key",
                                    color = TextDim
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showKeyText = !showKeyText },
                                    modifier = Modifier.testTag("toggle_key_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (showKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showKeyText) "Hide API key" else "Show API key",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberListening,
                                unfocusedBorderColor = SurfaceStroke,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = AmberListening
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("api_key_input")
                        )

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onSaveApiKey(keyDraft)
                                    keyDraft = ""
                                },
                                enabled = keyDraft.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = AmberListening, contentColor = VoidBlack),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_api_key_button")
                            ) {
                                Text(if (uiState.hasApiKey) "Replace" else "Add")
                            }

                            OutlinedButton(
                                onClick = { onTestApiKey(keyDraft.takeIf { it.isNotBlank() }) },
                                border = BorderStroke(1.dp, SurfaceStroke),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_api_key_button")
                            ) {
                                Text("Test", color = TextPrimary)
                            }

                            if (uiState.hasApiKey) {
                                IconButton(
                                    onClick = { showDeleteConfirm = true },
                                    modifier = Modifier.testTag("delete_api_key_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete API key",
                                        tint = StatusError
                                    )
                                }
                            }
                        }

                        uiState.apiKeyMessage?.let { msg ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = if (uiState.apiKeyStatus == ApiKeyStatus.VALID) StatusSuccess
                                    else if (uiState.apiKeyStatus == ApiKeyStatus.INVALID) StatusError
                                    else TextSecondary
                                )
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "MODEL",
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.6.sp,
                            color = TextDim
                        )
                        Spacer(Modifier.height(6.dp))
                        Box {
                            val activeModel = uiState.settings.availableModels
                                .firstOrNull { it.id == uiState.settings.selectedModelId }
                            Surface(
                                onClick = { modelMenuOpen = true },
                                shape = RoundedCornerShape(12.dp),
                                color = DeepSurface,
                                border = BorderStroke(1.dp, SurfaceStroke),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("model_picker_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = activeModel?.displayName ?: uiState.settings.selectedModelId,
                                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = modelMenuOpen,
                                onDismissRequest = { modelMenuOpen = false },
                                modifier = Modifier.background(ElevatedSurface)
                            ) {
                                uiState.settings.availableModels.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.displayName,
                                                color = if (option.id == uiState.settings.selectedModelId) AmberListening else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        onClick = {
                                            onSelectModel(option.id)
                                            modelMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Language & Voice Card
                item {
                    SettingsSectionCard(
                        title = "LANGUAGE & VOICE",
                        accent = PinkSpeaking,
                        icon = Icons.Rounded.Mic
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            JarvisLanguage.entries.forEach { lang ->
                                val selected = lang == selectedLang
                                Surface(
                                    onClick = { onSelectLanguage(lang) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) PinkSpeaking.copy(alpha = 0.2f) else DeepSurface,
                                    border = BorderStroke(1.dp, if (selected) PinkSpeaking else SurfaceStroke),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_lang_${lang.shortCode.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = lang.nativeLabel,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (selected) PinkSpeaking else TextPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            maxLines = 1
                                        )
                                        Text(
                                            text = lang.code,
                                            fontFamily = MonoFontFamily,
                                            fontSize = 9.sp,
                                            color = TextDim
                                        )
                                    }
                                }
                            }
                        }

                        if (missingVoiceForLang) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onInstallVoiceData,
                                border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("install_voice_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Install ${selectedLang.label} voice data", color = StatusWarning)
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Robotic voice effect", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text("50 Hz ring modulation + 15 ms echo", color = TextDim, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = uiState.settings.voice.roboticEnabled,
                                onCheckedChange = onRoboticToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = PinkSpeaking
                                ),
                                modifier = Modifier.testTag("robotic_toggle")
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        LabeledSlider(
                            label = "Pitch",
                            value = uiState.settings.voice.pitch,
                            valueText = String.format(Locale.US, "%.2f", uiState.settings.voice.pitch),
                            range = 0.45f..1.5f,
                            accent = PinkSpeaking,
                            onValueChange = onPitchChange
                        )
                        LabeledSlider(
                            label = "Speed",
                            value = uiState.settings.voice.speed,
                            valueText = String.format(Locale.US, "%.2f×", uiState.settings.voice.speed),
                            range = 0.6f..1.75f,
                            accent = PinkSpeaking,
                            onValueChange = onSpeedChange
                        )
                        if (uiState.settings.voice.roboticEnabled) {
                            LabeledSlider(
                                label = "Effect strength",
                                value = uiState.settings.voice.effectStrength,
                                valueText = "${(uiState.settings.voice.effectStrength * 100).toInt()}%",
                                range = 0f..0.85f,
                                accent = PinkSpeaking,
                                onValueChange = onEffectStrengthChange
                            )
                        }

                        if (voicesForLang.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Box {
                                Surface(
                                    onClick = { voiceMenuOpen = true },
                                    shape = RoundedCornerShape(12.dp),
                                    color = DeepSurface,
                                    border = BorderStroke(1.dp, SurfaceStroke),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("voice_picker_button")
                                ) {
                                    Text(
                                        text = "Voice: $selectedVoiceName",
                                        style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = voiceMenuOpen,
                                    onDismissRequest = { voiceMenuOpen = false },
                                    modifier = Modifier.background(ElevatedSurface)
                                ) {
                                    voicesForLang.forEach { vName ->
                                        DropdownMenuItem(
                                            text = { Text(vName, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                onSelectVoiceName(selectedLang, vName)
                                                voiceMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onTestVoice,
                            colors = ButtonDefaults.buttonColors(containerColor = PinkSpeaking, contentColor = VoidBlack),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_voice_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test voice")
                        }
                    }
                }

                // 3. Wake Words, Background Mode & Morning City
                item {
                    SettingsSectionCard(
                        title = "LISTENING & BRIEFING",
                        accent = VioletThinking,
                        icon = Icons.Rounded.Security
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Wake words", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text("“Hey Jarvis”, “జార్విస్”, “जार्विस”", color = TextDim, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = uiState.settings.wakeWordEnabled,
                                onCheckedChange = onWakeWordToggle,
                                colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = VioletThinking),
                                modifier = Modifier.testTag("wake_word_toggle")
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Background mode", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Runs a microphone notification while active. Uses more battery and may be stopped by some phones.",
                                    color = StatusWarning.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = uiState.settings.backgroundModeEnabled,
                                onCheckedChange = onBackgroundModeToggle,
                                colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = VioletThinking),
                                modifier = Modifier.testTag("background_mode_toggle")
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = cityDraft,
                                onValueChange = { cityDraft = it },
                                label = { Text("City for Good Morning weather", color = TextSecondary) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = VioletThinking,
                                    unfocusedBorderColor = SurfaceStroke,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { onSaveCity(cityDraft) },
                                border = BorderStroke(1.dp, SurfaceStroke)
                            ) {
                                Text("Save", color = VioletThinking)
                            }
                        }
                    }
                }

                // 4. Permissions Hub
                item {
                    SettingsSectionCard(
                        title = "PERMISSIONS",
                        accent = AmberListening,
                        icon = Icons.Rounded.Security
                    ) {
                        PermissionRow("Microphone", "Voice input and wake words", uiState.micPermissionGranted, onRequestMic)
                        PermissionRow("Notifications", "Background mode Talk/Stop controls", uiState.notificationPermissionGranted, onRequestNotifications)
                        PermissionRow("Contacts (optional)", "Look up names when dialing or messaging", uiState.contactsPermissionGranted, onRequestContacts)
                        PermissionRow("Modify system settings", "Adjust screen brightness directly", uiState.writeSettingsGranted, onOpenWriteSettings)
                        PermissionRow("Display over other apps", "Open apps while in background mode", uiState.overlayPermissionGranted, onOpenOverlaySettings)
                    }
                }

                item { Spacer(Modifier.height(28.dp)) }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ElevatedSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, SurfaceStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary))
            Text(valueText, fontFamily = MonoFontFamily, fontSize = 11.sp, color = TextPrimary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = SurfaceStroke
            )
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    reason: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onAction)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = if (granted) "Granted" else "Not granted",
            tint = if (granted) StatusSuccess else StatusWarning,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary))
            Text(reason, style = MaterialTheme.typography.bodySmall.copy(color = TextDim))
        }
        if (!granted) {
            Text(
                text = "GRANT",
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                color = AmberListening
            )
        }
    }
}
