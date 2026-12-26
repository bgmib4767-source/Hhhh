package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ActiveScreen
import com.example.service.JarvisForegroundService
import com.example.ui.screens.HistoryNotesScreen
import com.example.ui.screens.MainScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JarvisTheme
import com.example.viewmodel.JarvisViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: JarvisViewModel by viewModels()

    private val bgStopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == JarvisForegroundService.ACTION_BROADCAST_STOP) {
                viewModel.onBackgroundServiceStoppedExternally()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent?.action == ACTION_LISTEN) {
            viewModel.triggerListenFromIntent()
        }

        ContextCompat.registerReceiver(
            this,
            bgStopReceiver,
            IntentFilter(JarvisForegroundService.ACTION_BROADCAST_STOP),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            JarvisTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val chatHistory by viewModel.chatHistory.collectAsStateWithLifecycle()
                val voiceNotes by viewModel.voiceNotes.collectAsStateWithLifecycle()
                val historyQuery by viewModel.historyQuery.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                    if (it && uiState.activeScreen == ActiveScreen.MAIN) {
                        viewModel.startListeningManual()
                    }
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                }

                val contactsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> viewModel.onAppVisible()
                            Lifecycle.Event.ON_PAUSE -> viewModel.onAppHidden()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val openWriteSettings = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                    runCatching { startActivity(intent) }
                }

                val openOverlaySettings = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    runCatching { startActivity(intent) }
                }

                val requestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.refreshPermissions()
                    }
                }

                Crossfade(
                    targetState = uiState.activeScreen,
                    animationSpec = tween(220),
                    label = "screen_crossfade"
                ) { screen ->
                    when (screen) {
                        ActiveScreen.MAIN -> MainScreen(
                            uiState = uiState,
                            onOrbTap = {
                                if (!uiState.micPermissionGranted && uiState.assistantState == com.example.model.AssistantState.IDLE) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.onOrbTapped()
                                }
                            },
                            onMicTap = {
                                if (!uiState.micPermissionGranted && uiState.assistantState == com.example.model.AssistantState.IDLE) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.onMicButtonTapped()
                                }
                            },
                            onToggleKeyboard = { viewModel.toggleTextInput() },
                            onSubmitText = { viewModel.submitTypedInput(it) },
                            onDemoCycle = { viewModel.cycleDemoState() },
                            onOpenSettings = { viewModel.navigateTo(ActiveScreen.SETTINGS) },
                            onOpenHistory = { viewModel.navigateTo(ActiveScreen.HISTORY) },
                            onCycleLanguage = { viewModel.setLanguage(it) },
                            onSelectAppCandidate = { viewModel.selectPendingApp(it) },
                            onDismissBanner = { viewModel.dismissBanner() },
                            onOrbStats = { fps, pts -> viewModel.onOrbStats(fps, pts) }
                        )

                        ActiveScreen.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            onBack = { viewModel.navigateTo(ActiveScreen.MAIN) },
                            onSaveApiKey = { viewModel.saveApiKey(it) },
                            onTestApiKey = { viewModel.testSavedApiKey(it) },
                            onDeleteApiKey = { viewModel.deleteApiKey() },
                            onSelectModel = { viewModel.setModelId(it) },
                            onSelectLanguage = { viewModel.setLanguage(it) },
                            onPitchChange = { viewModel.setVoicePitch(it) },
                            onSpeedChange = { viewModel.setVoiceSpeed(it) },
                            onRoboticToggle = { viewModel.setRoboticEnabled(it) },
                            onEffectStrengthChange = { viewModel.setEffectStrength(it) },
                            onSelectVoiceName = { lang, name -> viewModel.setVoiceName(lang, name) },
                            onTestVoice = { viewModel.testVoice() },
                            onInstallVoiceData = {
                                runCatching { startActivity(viewModel.getVoiceInstallIntent()) }
                            },
                            onWakeWordToggle = { viewModel.setWakeWordEnabled(it) },
                            onBackgroundModeToggle = { enabled ->
                                if (enabled && !uiState.micPermissionGranted) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.setBackgroundModeEnabled(enabled)
                                }
                            },
                            onSaveCity = { viewModel.setCity(it) },
                            onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onRequestNotifications = requestNotifications,
                            onRequestContacts = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            onOpenWriteSettings = { openWriteSettings() },
                            onOpenOverlaySettings = { openOverlaySettings() }
                        )

                        ActiveScreen.HISTORY -> HistoryNotesScreen(
                            messages = chatHistory,
                            notes = voiceNotes,
                            searchQuery = historyQuery,
                            onSearchQueryChange = { viewModel.updateHistoryQuery(it) },
                            onDeleteMessage = { viewModel.deleteChatMessage(it) },
                            onDeleteAllHistory = { viewModel.deleteAllChatHistory() },
                            onAddNote = { viewModel.addVoiceNote(it) },
                            onDeleteNote = { viewModel.deleteVoiceNote(it) },
                            onReadNoteAloud = { viewModel.readNoteAloud(it) },
                            onBack = { viewModel.navigateTo(ActiveScreen.MAIN) }
                        )

                        ActiveScreen.ONBOARDING -> OnboardingScreen(
                            uiState = uiState,
                            onSelectLanguage = { viewModel.setLanguage(it) },
                            onSaveApiKey = { viewModel.saveApiKey(it) },
                            onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onRequestNotifications = requestNotifications,
                            onRequestContacts = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            onFinish = { viewModel.completeOnboarding() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_LISTEN) {
            viewModel.triggerListenFromIntent()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(bgStopReceiver) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_LISTEN = "com.aistudio.jarvis.ACTION_LISTEN"
    }
}
