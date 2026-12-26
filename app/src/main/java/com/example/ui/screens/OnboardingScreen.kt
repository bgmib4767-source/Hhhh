package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.JarvisLanguage
import com.example.model.JarvisUiState
import com.example.ui.theme.AmberListening
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PinkSpeaking
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.SurfaceStroke
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletThinking
import com.example.ui.theme.VoidBlack

/**
 * First-run setup flow:
 * Step 0: Language (English, Telugu, Hindi)
 * Step 1: Gemini API key (skippable, encrypted on device)
 * Step 2: Permissions one at a time with plain reasons (Microphone, Notifications, Contacts)
 */
@Composable
fun OnboardingScreen(
    uiState: JarvisUiState,
    onSelectLanguage: (JarvisLanguage) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestContacts: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by remember { mutableIntStateOf(0) }
    var keyDraft by remember { mutableStateOf("") }
    var permSubStep by remember { mutableIntStateOf(0) }

    val glowColor = when (step) {
        0 -> AmberListening.copy(alpha = 0.2f)
        1 -> VioletThinking.copy(alpha = 0.2f)
        else -> PinkSpeaking.copy(alpha = 0.2f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .background(Brush.radialGradient(listOf(glowColor, VoidBlack), radius = 900f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "JARVIS",
                    style = MaterialTheme.typography.displaySmall.copy(
                        letterSpacing = 7.sp,
                        color = TextPrimary
                    )
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "STEP ${step + 1} OF 3",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    color = TextDim
                )
            }

            // Body per step
            when (step) {
                0 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, tint = AmberListening, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Choose your language",
                            style = MaterialTheme.typography.headlineSmall.copy(color = TextPrimary),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Sets speech recognition, replies, and voice. You can switch anytime by voice.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        JarvisLanguage.entries.forEach { lang ->
                            val selected = lang == uiState.settings.voice.language
                            Surface(
                                onClick = { onSelectLanguage(lang) },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) AmberListening.copy(alpha = 0.18f) else ElevatedSurface,
                                border = BorderStroke(1.5.dp, if (selected) AmberListening else SurfaceStroke),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboard_lang_${lang.shortCode.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = lang.nativeLabel,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                color = if (selected) AmberListening else TextPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                        Text(
                                            text = "${lang.label} · ${lang.code}",
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp,
                                            color = TextDim
                                        )
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = AmberListening)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = VioletThinking, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Add your Gemini API key",
                            style = MaterialTheme.typography.headlineSmall.copy(color = TextPrimary),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Stored encrypted on this device only. You can skip this and still use all offline phone controls.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            placeholder = { Text("Paste Gemini API key (optional)", color = TextDim) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VioletThinking,
                                unfocusedBorderColor = SurfaceStroke,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedContainerColor = DeepSurface,
                                unfocusedContainerColor = DeepSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboard_api_key_input")
                        )
                    }
                }

                else -> {
                    val (icon, title, reason, granted, onReq) = when (permSubStep) {
                        0 -> PermPromptData(
                            Icons.Rounded.Mic,
                            "Microphone",
                            "Needed so JARVIS can hear your voice commands and wake words.",
                            uiState.micPermissionGranted,
                            onRequestMic
                        )
                        1 -> PermPromptData(
                            Icons.Rounded.Notifications,
                            "Notifications",
                            "Optional. Shows Talk and Stop controls when Background Mode is enabled.",
                            uiState.notificationPermissionGranted,
                            onRequestNotifications
                        )
                        else -> PermPromptData(
                            Icons.Rounded.Contacts,
                            "Contacts",
                            "Optional. Lets JARVIS find phone numbers by name when opening the dialer or preparing a message.",
                            uiState.contactsPermissionGranted,
                            onRequestContacts
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = PinkSpeaking, modifier = Modifier.size(40.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall.copy(color = TextPrimary)
                        )
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        if (granted) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSuccess)
                                Text("Permission granted", color = StatusSuccess, style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onReq,
                                border = BorderStroke(1.dp, PinkSpeaking),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboard_request_permission")
                            ) {
                                Text("Allow $title", color = PinkSpeaking)
                            }
                        }
                        Text(
                            text = "Permission ${permSubStep + 1} of 3",
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            color = TextDim
                        )
                    }
                }
            }

            // Footer buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (step) {
                    0 -> {
                        Button(
                            onClick = { step = 1 },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberListening, contentColor = VoidBlack),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("onboard_continue_lang")
                        ) { Text("Continue", fontWeight = FontWeight.SemiBold) }
                    }
                    1 -> {
                        TextButton(
                            onClick = { step = 2 },
                            modifier = Modifier.testTag("onboard_skip_key")
                        ) {
                            Text("Skip", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                if (keyDraft.isNotBlank()) onSaveApiKey(keyDraft)
                                step = 2
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = VioletThinking, contentColor = VoidBlack),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("onboard_save_key_continue")
                        ) {
                            Text(if (keyDraft.isNotBlank()) "Save & continue" else "Continue", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    else -> {
                        TextButton(
                            onClick = {
                                if (permSubStep < 2) permSubStep++ else onFinish()
                            }
                        ) {
                            Text(if (permSubStep < 2) "Skip" else "Finish", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                if (permSubStep < 2) permSubStep++ else onFinish()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PinkSpeaking, contentColor = VoidBlack),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("onboard_perm_next")
                        ) {
                            Text(if (permSubStep < 2) "Next permission" else "Start JARVIS", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private data class PermPromptData(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val reason: String,
    val granted: Boolean,
    val onRequest: () -> Unit
)
