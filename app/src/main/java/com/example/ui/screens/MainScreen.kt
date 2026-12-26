package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppLaunchCandidate
import com.example.model.AssistantState
import com.example.model.JarvisLanguage
import com.example.model.JarvisUiState
import com.example.model.quickCommandsFor
import com.example.ui.components.JarvisOrbWebView
import com.example.ui.theme.AmberListening
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PinkSpeaking
import com.example.ui.theme.StatusError
import com.example.ui.theme.SurfaceStroke
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletThinking
import com.example.ui.theme.VoidBlack

@Composable
fun MainScreen(
    uiState: JarvisUiState,
    onOrbTap: () -> Unit,
    onMicTap: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onSubmitText: (String) -> Unit,
    onDemoCycle: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onCycleLanguage: (JarvisLanguage) -> Unit,
    onSelectAppCandidate: (AppLaunchCandidate) -> Unit,
    onDismissBanner: () -> Unit,
    onOrbStats: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var typedInput by remember { mutableStateOf("") }

    val ambientColor by animateColorAsState(
        targetValue = when (uiState.assistantState) {
            AssistantState.IDLE -> Color(0x14FFB547)
            AssistantState.LISTENING -> AmberListening.copy(alpha = 0.22f)
            AssistantState.THINKING -> VioletThinking.copy(alpha = 0.22f)
            AssistantState.SPEAKING -> PinkSpeaking.copy(alpha = 0.24f)
        },
        animationSpec = tween(durationMillis = 520),
        label = "ambient_glow"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06050A))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top header: JARVIS + language switch + history + settings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "JARVIS",
                        style = MaterialTheme.typography.titleMedium.copy(
                            letterSpacing = 5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary.copy(alpha = 0.92f)
                        ),
                        maxLines = 1
                    )
                    if (uiState.isOffline) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = "Offline mode",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Compact language switcher pill
                val nextLang = when (uiState.settings.voice.language) {
                    JarvisLanguage.ENGLISH -> JarvisLanguage.TELUGU
                    JarvisLanguage.TELUGU -> JarvisLanguage.HINDI
                    JarvisLanguage.HINDI -> JarvisLanguage.ENGLISH
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(100.dp))
                        .background(ElevatedSurface.copy(alpha = 0.72f))
                        .border(1.dp, SurfaceStroke, RoundedCornerShape(100.dp))
                        .clickable { onCycleLanguage(nextLang) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("language_switch_chip")
                        .semantics {
                            contentDescription = "Language ${uiState.settings.voice.language.label}. Tap to switch to ${nextLang.label}."
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiState.settings.voice.language.shortCode,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmberListening
                    )
                }

                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.testTag("history_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "Chat history and voice notes",
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Open settings",
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // WebView orb + state chips + captions (assets/jarvis_orb.html)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                JarvisOrbWebView(
                    state = uiState.assistantState,
                    audioLevel = uiState.audioLevel,
                    caption = uiState.caption,
                    modifier = Modifier.fillMaxSize()
                )

                // Honest status / error banner & disambiguation chips overlaid neatly at top
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    AnimatedVisibility(
                        visible = uiState.statusBanner != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        val bannerText = uiState.statusBanner.orEmpty()
                        val stroke = if (uiState.statusBannerIsError) StatusError.copy(alpha = 0.55f) else SurfaceStroke
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ElevatedSurface.copy(alpha = 0.9f))
                                .border(1.dp, stroke, RoundedCornerShape(14.dp))
                                .clickable {
                                    if (bannerText.contains("API key", ignoreCase = true)) {
                                        onOpenSettings()
                                    } else {
                                        onDismissBanner()
                                    }
                                }
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = if (uiState.statusBannerIsError) StatusError else TextPrimary
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissBanner) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss message",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState.pendingAppChoices.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.pendingAppChoices.forEach { candidate ->
                                Surface(
                                    onClick = { onSelectAppCandidate(candidate) },
                                    shape = RoundedCornerShape(100.dp),
                                    color = ElevatedSurface,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberListening.copy(alpha = 0.5f)),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = candidate.label,
                                        style = MaterialTheme.typography.bodySmall.copy(color = AmberListening),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Quick command chips
            val quickCmds = remember(uiState.settings.voice.language) {
                quickCommandsFor(uiState.settings.voice.language)
            }
            if (!uiState.showTextInput) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickCmds.forEach { cmd ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(100.dp))
                                .background(DeepSurface.copy(alpha = 0.85f))
                                .border(1.dp, SurfaceStroke, RoundedCornerShape(100.dp))
                                .clickable { onSubmitText(cmd.spokenPrompt) }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                .testTag("quick_chip_${cmd.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cmd.label,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Expandable typed command input fallback
            AnimatedVisibility(visible = uiState.showTextInput) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = typedInput,
                        onValueChange = { typedInput = it },
                        placeholder = {
                            Text(
                                "Ask JARVIS or type a command...",
                                color = TextDim,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (typedInput.isNotBlank()) {
                                    onSubmitText(typedInput)
                                    typedInput = ""
                                }
                            }
                        ),
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberListening,
                            unfocusedBorderColor = SurfaceStroke,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = DeepSurface,
                            unfocusedContainerColor = DeepSurface,
                            cursorColor = AmberListening
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("typed_command_input")
                    )

                    Surface(
                        onClick = {
                            if (typedInput.isNotBlank()) {
                                onSubmitText(typedInput)
                                typedInput = ""
                            }
                        },
                        shape = CircleShape,
                        color = AmberListening,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_command_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send command",
                                tint = VoidBlack,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Bottom control dock: Demo Cycle | Mic | Keyboard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Demo state cycle button (subtle)
                Surface(
                    onClick = onDemoCycle,
                    shape = CircleShape,
                    color = if (uiState.demoModeActive) VioletThinking.copy(alpha = 0.22f) else ElevatedSurface.copy(alpha = 0.85f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (uiState.demoModeActive) VioletThinking else SurfaceStroke
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("demo_cycle_button")
                        .semantics { contentDescription = "Cycle orb state demo" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Cycle state demo",
                            tint = if (uiState.demoModeActive) VioletThinking else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Primary Mic button
                val isListening = uiState.assistantState == AssistantState.LISTENING
                val isBusy = uiState.assistantState == AssistantState.THINKING ||
                    uiState.assistantState == AssistantState.SPEAKING
                val micBg = when {
                    isListening -> AmberListening
                    isBusy -> PinkSpeaking.copy(alpha = 0.24f)
                    else -> ElevatedSurface
                }
                val micBorder = when {
                    isListening -> AmberListening
                    isBusy -> PinkSpeaking
                    else -> AmberListening.copy(alpha = 0.55f)
                }

                Surface(
                    onClick = onMicTap,
                    shape = CircleShape,
                    color = micBg,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, micBorder),
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(
                            elevation = if (isListening) 22.dp else 8.dp,
                            shape = CircleShape,
                            ambientColor = micBorder,
                            spotColor = micBorder
                        )
                        .testTag("mic_button")
                        .semantics {
                            contentDescription = if (isListening) "Stop listening" else "Start listening"
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening || isBusy) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop" else "Microphone",
                            tint = if (isListening) VoidBlack else if (isBusy) PinkSpeaking else AmberListening,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Keyboard input button
                Surface(
                    onClick = onToggleKeyboard,
                    shape = CircleShape,
                    color = if (uiState.showTextInput) AmberListening.copy(alpha = 0.2f) else ElevatedSurface.copy(alpha = 0.85f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (uiState.showTextInput) AmberListening else SurfaceStroke
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("keyboard_button")
                        .semantics { contentDescription = "Toggle typed input" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Keyboard,
                            contentDescription = "Keyboard input",
                            tint = if (uiState.showTextInput) AmberListening else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatePillChip(
    label: String,
    active: Boolean,
    accent: Color,
    testTag: String
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(240),
        label = "chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accent else SurfaceStroke.copy(alpha = 0.65f),
        animationSpec = tween(240),
        label = "chip_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (active) accent else TextDim,
        animationSpec = tween(240),
        label = "chip_text"
    )

    Box(
        modifier = Modifier
            .then(
                if (active) Modifier.shadow(14.dp, RoundedCornerShape(100.dp), ambientColor = accent, spotColor = accent)
                else Modifier
            )
            .clip(RoundedCornerShape(100.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(100.dp))
            .padding(horizontal = 13.dp, vertical = 7.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.0.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}
