package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiClient
import com.example.ai.GeminiError
import com.example.ai.GeminiResult
import com.example.ai.LocalizedMessages
import com.example.control.CommandParser
import com.example.control.ParsedCommand
import com.example.control.PhoneController
import com.example.data.ChatMessageEntity
import com.example.data.JarvisDatabase
import com.example.data.JarvisPreferences
import com.example.data.JarvisRepository
import com.example.data.SecureKeyStore
import com.example.data.VoiceNoteEntity
import com.example.model.ActiveScreen
import com.example.model.ApiKeyStatus
import com.example.model.AppLaunchCandidate
import com.example.model.AssistantState
import com.example.model.CaptionSpeaker
import com.example.model.CaptionState
import com.example.model.ChatTurn
import com.example.model.JarvisLanguage
import com.example.model.JarvisSettings
import com.example.model.JarvisUiState
import com.example.service.JarvisForegroundService
import com.example.voice.JarvisSpeechRecognizer
import com.example.voice.JarvisTtsEngine
import com.example.voice.WakeWordDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi

/**
 * Single source of truth and state machine: Idle -> Listening -> Thinking -> Speaking.
 * Keeps cold start instantaneous by lazily starting TTS, SpeechRecognizer, and network work off the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val keyStore = SecureKeyStore(appContext)
    private val preferences = JarvisPreferences(appContext)
    private val repository = JarvisRepository(JarvisDatabase.getInstance(appContext))
    private val geminiClient = GeminiClient()
    private val phoneController = PhoneController(appContext)
    private val ttsEngine = JarvisTtsEngine(appContext)

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery.asStateFlow()

    val chatHistory: StateFlow<List<ChatMessageEntity>> = _historyQuery
        .flatMapLatest { q -> repository.searchMessages(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceNotes: StateFlow<List<VoiceNoteEntity>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var speechRecognizer: JarvisSpeechRecognizer? = null
    private val conversationHistory = ArrayDeque<ChatTurn>()
    private var activeTaskJob: Job? = null
    private var demoJob: Job? = null
    private var isAppVisible = false
    private var waitingForCommandAfterWakeWord = false
    private var pendingShortcutListen = false
    private var captionVersion = 0L

    init {
        refreshPermissions()
        refreshApiKeyState()
        _uiState.update { it.copy(isOffline = !phoneController.isOnline()) }

        // Observe persisted preferences
        viewModelScope.launch {
            preferences.settingsFlow.collect { saved ->
                val currentVoices = _uiState.value.settings.voice.availableVoices
                val currentMissing = _uiState.value.settings.voice.missingVoiceLanguages
                val currentModels = _uiState.value.settings.availableModels
                val merged = saved.copy(
                    voice = saved.voice.copy(
                        availableVoices = currentVoices,
                        missingVoiceLanguages = currentMissing
                    ),
                    availableModels = currentModels
                )
                _uiState.update { state ->
                    state.copy(
                        settings = merged,
                        activeScreen = if (!saved.onboardingComplete && state.activeScreen == ActiveScreen.MAIN && !pendingShortcutListen) {
                            ActiveScreen.ONBOARDING
                        } else {
                            state.activeScreen
                        }
                    )
                }
            }
        }

        // Lazy off-main init for TTS voice inspection & model list refresh
        viewModelScope.launch(Dispatchers.IO) {
            delay(250L)
            refreshTtsVoices()
            val key = keyStore.getApiKey()
            if (!key.isNullOrBlank() && phoneController.isOnline()) {
                refreshGeminiModels(key)
            }
        }
    }

    private fun ensureSpeechRecognizer(): JarvisSpeechRecognizer {
        return speechRecognizer ?: JarvisSpeechRecognizer(
            context = appContext,
            onRmsLevel = { level ->
                if (_uiState.value.assistantState == AssistantState.LISTENING) {
                    _uiState.update { it.copy(audioLevel = level) }
                }
            },
            onPartialResult = { partial ->
                if (_uiState.value.assistantState == AssistantState.LISTENING) {
                    val words = partial.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    showCaption(partial, CaptionSpeaker.USER, words.lastIndex)
                }
            },
            onFinalResult = { finalText ->
                handleRecognizedSpeech(finalText)
            },
            onError = { code, isNoMatchOrTimeout ->
                handleSpeechError(code, isNoMatchOrTimeout)
            }
        ).also { speechRecognizer = it }
    }

    private fun showCaption(text: String, speaker: CaptionSpeaker, activeWordIndex: Int) {
        captionVersion++
        _uiState.update {
            it.copy(
                caption = CaptionState(
                    text = text,
                    speaker = speaker,
                    activeWordIndex = activeWordIndex,
                    version = captionVersion
                )
            )
        }
    }

    fun onAppVisible() {
        isAppVisible = true
        refreshPermissions()
        _uiState.update { it.copy(isOffline = !phoneController.isOnline()) }

        // Start foreground service only while app is visible if user enabled Background Mode
        if (_uiState.value.settings.backgroundModeEnabled && _uiState.value.micPermissionGranted) {
            val started = JarvisForegroundService.start(appContext)
            _uiState.update { it.copy(backgroundServiceRunning = started) }
        }

        if (pendingShortcutListen) {
            pendingShortcutListen = false
            navigateTo(ActiveScreen.MAIN)
            startListeningManual()
        } else if (_uiState.value.settings.wakeWordEnabled &&
            _uiState.value.micPermissionGranted &&
            _uiState.value.activeScreen == ActiveScreen.MAIN &&
            _uiState.value.assistantState == AssistantState.IDLE
        ) {
            ensureSpeechRecognizer().startListening(
                language = _uiState.value.settings.voice.language,
                continuousWakeMode = true
            )
        }
    }

    fun onAppHidden() {
        isAppVisible = false
        demoJob?.cancel()
        if (!_uiState.value.backgroundServiceRunning) {
            speechRecognizer?.release()
        }
    }

    fun onBackgroundServiceStoppedExternally() {
        viewModelScope.launch {
            preferences.setBackgroundModeEnabled(false)
            _uiState.update {
                it.copy(
                    backgroundServiceRunning = false,
                    settings = it.settings.copy(backgroundModeEnabled = false)
                )
            }
        }
    }

    fun triggerListenFromIntent() {
        pendingShortcutListen = true
        if (isAppVisible) {
            pendingShortcutListen = false
            navigateTo(ActiveScreen.MAIN)
            startListeningManual()
        }
    }

    fun refreshPermissions() {
        val mic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
        val contacts = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        val writeSettings = Settings.System.canWrite(appContext)
        val overlay = Settings.canDrawOverlays(appContext)

        _uiState.update {
            it.copy(
                micPermissionGranted = mic,
                notificationPermissionGranted = notif,
                contactsPermissionGranted = contacts,
                writeSettingsGranted = writeSettings,
                overlayPermissionGranted = overlay
            )
        }
    }

    fun onOrbStats(fps: Int, particles: Int) {
        _uiState.update { it.copy(fpsEstimate = fps, particleCount = particles) }
    }

    fun navigateTo(screen: ActiveScreen) {
        if (screen != ActiveScreen.MAIN && _uiState.value.assistantState == AssistantState.LISTENING) {
            speechRecognizer?.stopListening()
            _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
        }
        _uiState.update { it.copy(activeScreen = screen) }
    }

    fun toggleTextInput(show: Boolean? = null) {
        _uiState.update { it.copy(showTextInput = show ?: !it.showTextInput) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null, statusBannerIsError = false) }
    }

    fun onOrbTapped() {
        demoJob?.cancel()
        _uiState.update { it.copy(demoModeActive = false) }
        when (_uiState.value.assistantState) {
            AssistantState.IDLE -> startListeningManual()
            AssistantState.LISTENING -> stopListening()
            AssistantState.THINKING -> cancelCurrentTurn()
            AssistantState.SPEAKING -> interruptAndListen()
        }
    }

    fun onMicButtonTapped() {
        demoJob?.cancel()
        _uiState.update { it.copy(demoModeActive = false) }
        when (_uiState.value.assistantState) {
            AssistantState.IDLE -> startListeningManual()
            AssistantState.LISTENING -> stopListening()
            AssistantState.THINKING -> cancelCurrentTurn()
            AssistantState.SPEAKING -> interruptAndListen()
        }
    }

    fun startListeningManual() {
        refreshPermissions()
        val lang = _uiState.value.settings.voice.language
        if (!_uiState.value.micPermissionGranted) {
            val msg = LocalizedMessages.micDenied(lang)
            _uiState.update { it.copy(statusBanner = msg, statusBannerIsError = true) }
            showCaption(msg, CaptionSpeaker.JARVIS, msg.split(" ").lastIndex)
            return
        }
        ttsEngine.stop()
        activeTaskJob?.cancel()
        waitingForCommandAfterWakeWord = false
        _uiState.update {
            it.copy(
                assistantState = AssistantState.LISTENING,
                audioLevel = 0.08f,
                statusBanner = null,
                pendingAppChoices = emptyList()
            )
        }
        showCaption("", CaptionSpeaker.USER, -1)
        ensureSpeechRecognizer().startListening(lang, continuousWakeMode = false)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
        _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
    }

    private fun cancelCurrentTurn() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        ttsEngine.stop()
        _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
        resumeWakeListenerIfEligible()
    }

    private fun interruptAndListen() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        ttsEngine.stop()
        startListeningManual()
    }

    fun cycleDemoState() {
        demoJob?.cancel()
        ttsEngine.stop()
        speechRecognizer?.stopListening()
        val nextState = when (_uiState.value.assistantState) {
            AssistantState.IDLE -> AssistantState.LISTENING
            AssistantState.LISTENING -> AssistantState.THINKING
            AssistantState.THINKING -> AssistantState.SPEAKING
            AssistantState.SPEAKING -> AssistantState.IDLE
        }
        _uiState.update {
            it.copy(
                assistantState = nextState,
                demoModeActive = nextState != AssistantState.IDLE,
                audioLevel = when (nextState) {
                    AssistantState.LISTENING -> 0.42f
                    AssistantState.SPEAKING -> 0.62f
                    else -> 0f
                }
            )
        }
        when (nextState) {
            AssistantState.LISTENING -> showCaption("Hey Jarvis, play Telugu songs", CaptionSpeaker.USER, 4)
            AssistantState.THINKING -> showCaption("Routing your request", CaptionSpeaker.JARVIS, 2)
            AssistantState.SPEAKING -> showCaption("Searching YouTube for Telugu songs now.", CaptionSpeaker.JARVIS, 5)
            AssistantState.IDLE -> showCaption("", CaptionSpeaker.JARVIS, -1)
        }
        // Subtle animated audio wave in demo mode
        if (nextState == AssistantState.LISTENING || nextState == AssistantState.SPEAKING) {
            demoJob = viewModelScope.launch {
                var t = 0f
                while (true) {
                    val base = if (nextState == AssistantState.SPEAKING) 0.45f else 0.30f
                    val amp = base + 0.42f * kotlin.math.abs(kotlin.math.sin(t))
                    _uiState.update { it.copy(audioLevel = amp.coerceIn(0.05f, 1f)) }
                    t += 0.22f
                    delay(45L)
                }
            }
        }
    }

    private fun handleRecognizedSpeech(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) {
            resumeWakeListenerIfEligible()
            return
        }

        val wake = WakeWordDetector.detect(text)
        val inManualListen = _uiState.value.assistantState == AssistantState.LISTENING

        if (waitingForCommandAfterWakeWord) {
            waitingForCommandAfterWakeWord = false
            processUserUtterance(text)
            return
        }

        if (wake.detected) {
            if (wake.command.isNotBlank()) {
                // Command is in the same sentence ("Jarvis open YouTube") -> run directly
                processUserUtterance(wake.command)
            } else {
                // Only wake word heard -> say "Yes?" and listen
                val lang = _uiState.value.settings.voice.language
                waitingForCommandAfterWakeWord = true
                activeTaskJob?.cancel()
                activeTaskJob = viewModelScope.launch {
                    speakSingleMessage(LocalizedMessages.yesPrompt(lang), listenAfter = true)
                }
            }
            return
        }

        if (inManualListen) {
            processUserUtterance(text)
        } else {
            // Passive wake-word background pass without wake word -> keep listening quietly
            resumeWakeListenerIfEligible()
        }
    }

    private fun handleSpeechError(code: Int, isNoMatchOrTimeout: Boolean) {
        val lang = _uiState.value.settings.voice.language
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            val msg = LocalizedMessages.micDenied(lang)
            _uiState.update {
                it.copy(
                    assistantState = AssistantState.IDLE,
                    audioLevel = 0f,
                    micPermissionGranted = false,
                    statusBanner = msg,
                    statusBannerIsError = true
                )
            }
            return
        }

        if (_uiState.value.assistantState == AssistantState.LISTENING) {
            _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
            if (isNoMatchOrTimeout) {
                val msg = LocalizedMessages.speechNotUnderstood(lang)
                _uiState.update { it.copy(statusBanner = msg, statusBannerIsError = false) }
            }
        }
        resumeWakeListenerIfEligible()
    }

    fun submitTypedInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(showTextInput = false, pendingAppChoices = emptyList()) }

        val wake = WakeWordDetector.detect(text)
        val effective = if (wake.detected && wake.command.isNotBlank()) wake.command else text
        processUserUtterance(effective)
    }

    fun selectPendingApp(candidate: AppLaunchCandidate) {
        _uiState.update { it.copy(pendingAppChoices = emptyList()) }
        val lang = _uiState.value.settings.voice.language
        val outcome = phoneController.launchPackage(candidate.packageName, candidate.label, lang)
        activeTaskJob?.cancel()
        activeTaskJob = viewModelScope.launch {
            speakSingleMessage(outcome.message)
        }
    }

    private fun processUserUtterance(text: String) {
        activeTaskJob?.cancel()
        demoJob?.cancel()
        speechRecognizer?.pauseForSpeaking()

        val lang = _uiState.value.settings.voice.language
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        showCaption(text, CaptionSpeaker.USER, words.lastIndex)

        // Check if we asked for the user's city for Morning Briefing
        if (_uiState.value.awaitingCityPrompt) {
            activeTaskJob = viewModelScope.launch {
                preferences.setCity(text)
                _uiState.update { it.copy(awaitingCityPrompt = false) }
                val briefing = phoneController.buildGoodMorningBriefing(text, lang)
                recordConversation("user", text, lang)
                recordConversation("jarvis", briefing, lang)
                speakSingleMessage(briefing)
            }
            return
        }

        _uiState.update {
            it.copy(
                assistantState = AssistantState.THINKING,
                audioLevel = 0f,
                statusBanner = null,
                statusBannerIsError = false,
                pendingAppChoices = emptyList(),
                isOffline = !phoneController.isOnline()
            )
        }

        activeTaskJob = viewModelScope.launch {
            try {
                recordConversation("user", text, lang)

                // 1. Try fast on-device multilingual command parser first (works offline & without API key!)
                val parsed = CommandParser.parse(text)
                if (parsed != null) {
                    if (parsed is ParsedCommand.GoodMorning) {
                        val savedCity = _uiState.value.settings.city
                        if (savedCity.isBlank()) {
                            _uiState.update { it.copy(awaitingCityPrompt = true) }
                            val ask = LocalizedMessages.askCityForBriefing(lang)
                            recordConversation("jarvis", ask, lang)
                            speakSingleMessage(ask, listenAfter = true)
                        } else {
                            val briefing = phoneController.buildGoodMorningBriefing(savedCity, lang)
                            recordConversation("jarvis", briefing, lang)
                            speakSingleMessage(briefing)
                        }
                        return@launch
                    }

                    val outcome = phoneController.execute(parsed, lang)
                    outcome.switchedLanguage?.let { newLang ->
                        preferences.setLanguage(newLang)
                        _uiState.update {
                            it.copy(settings = it.settings.copy(voice = it.settings.voice.copy(language = newLang)))
                        }
                    }
                    outcome.saveNoteContent?.let { note ->
                        repository.saveNote(note, lang.code)
                    }
                    if (outcome.disambiguateApps.isNotEmpty()) {
                        _uiState.update { it.copy(pendingAppChoices = outcome.disambiguateApps) }
                    }
                    recordConversation("jarvis", outcome.message, outcome.switchedLanguage ?: lang)
                    speakSingleMessage(outcome.message)
                    return@launch
                }

                // 2. Otherwise call Gemini AI with streaming SSE + tool calling + grounding
                val apiKey = keyStore.getApiKey()
                if (apiKey.isNullOrBlank()) {
                    val msg = LocalizedMessages.noApiKey(lang)
                    _uiState.update { it.copy(statusBanner = msg, statusBannerIsError = true) }
                    speakSingleMessage(msg)
                    return@launch
                }

                if (!phoneController.isOnline()) {
                    val msg = LocalizedMessages.noInternet(lang)
                    _uiState.update { it.copy(isOffline = true, statusBanner = msg, statusBannerIsError = true) }
                    speakSingleMessage(msg)
                    return@launch
                }

                val sentenceQueue = Channel<String>(capacity = Channel.UNLIMITED)
                val speakerJob = launch {
                    var startedSpeaking = false
                    for (sentence in sentenceQueue) {
                        if (!startedSpeaking) {
                            startedSpeaking = true
                            _uiState.update { it.copy(assistantState = AssistantState.SPEAKING) }
                        }
                        speakSentenceImmediate(sentence)
                    }
                }

                val result = geminiClient.streamReplyWithTools(
                    apiKey = apiKey,
                    preferredModelId = _uiState.value.settings.selectedModelId,
                    language = lang,
                    history = conversationHistory.toList().dropLast(1),
                    userMessage = text,
                    onSentenceReady = { sentence ->
                        sentenceQueue.send(sentence)
                    },
                    onPartialText = { partial ->
                        if (_uiState.value.assistantState == AssistantState.THINKING) {
                            val w = partial.split(Regex("\\s+")).filter { it.isNotEmpty() }
                            showCaption(partial, CaptionSpeaker.JARVIS, w.lastIndex)
                        }
                    },
                    onExecuteTool = { name, args ->
                        val toolResult = phoneController.executeToolByName(name, args, lang)
                        val switched = toolResult.optString("switched_language")
                        if (switched.isNotBlank()) {
                            val newLang = JarvisLanguage.fromCode(switched)
                            preferences.setLanguage(newLang)
                            _uiState.update {
                                it.copy(settings = it.settings.copy(voice = it.settings.voice.copy(language = newLang)))
                            }
                        }
                        val note = toolResult.optString("saved_note")
                        if (note.isNotBlank()) {
                            repository.saveNote(note, lang.code)
                        }
                        toolResult
                    }
                )

                sentenceQueue.close()
                speakerJob.join()

                when (result) {
                    is GeminiResult.Success -> {
                        if (result.fullText.isNotBlank()) {
                            recordConversation("jarvis", result.fullText, lang)
                        }
                    }
                    is GeminiResult.Failure -> {
                        val errMsg = messageForError(result.error, lang)
                        _uiState.update { it.copy(statusBanner = errMsg, statusBannerIsError = true) }
                        speakSingleMessage(errMsg)
                        return@launch
                    }
                }

                _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
                resumeWakeListenerIfEligible()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                val msg = LocalizedMessages.genericError(lang)
                _uiState.update {
                    it.copy(
                        assistantState = AssistantState.IDLE,
                        audioLevel = 0f,
                        statusBanner = msg,
                        statusBannerIsError = true
                    )
                }
                resumeWakeListenerIfEligible()
            }
        }
    }

    private suspend fun speakSingleMessage(message: String, listenAfter: Boolean = false) {
        if (message.isBlank()) {
            _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
            resumeWakeListenerIfEligible()
            return
        }
        speechRecognizer?.pauseForSpeaking()
        _uiState.update { it.copy(assistantState = AssistantState.SPEAKING) }
        speakSentenceImmediate(message)
        if (listenAfter) {
            startListeningManual()
        } else {
            _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
            resumeWakeListenerIfEligible()
        }
    }

    private suspend fun speakSentenceImmediate(sentence: String) {
        val voiceSettings = _uiState.value.settings.voice
        showCaption(sentence, CaptionSpeaker.JARVIS, 0)
        ttsEngine.speakSentence(
            text = sentence,
            settings = voiceSettings,
            onWordIndex = { idx ->
                _uiState.update { st ->
                    if (st.caption.speaker == CaptionSpeaker.JARVIS && st.caption.text == sentence) {
                        st.copy(caption = st.caption.copy(activeWordIndex = idx))
                    } else st
                }
            },
            onAudioLevel = { level ->
                _uiState.update { it.copy(audioLevel = level) }
            }
        )
    }

    private fun resumeWakeListenerIfEligible() {
        val st = _uiState.value
        if (isAppVisible && st.settings.wakeWordEnabled && st.micPermissionGranted &&
            st.activeScreen == ActiveScreen.MAIN && st.assistantState == AssistantState.IDLE
        ) {
            ensureSpeechRecognizer().resumeAfterSpeaking(st.settings.voice.language, continuousWakeMode = true)
        }
    }

    private suspend fun recordConversation(role: String, text: String, lang: JarvisLanguage) {
        val apiRole = if (role == "user") "user" else "model"
        conversationHistory.addLast(ChatTurn(apiRole, text))
        while (conversationHistory.size > 20) conversationHistory.removeFirst()
        repository.saveMessage(role, text, lang.code)
    }

    private fun messageForError(error: GeminiError, lang: JarvisLanguage): String = when (error) {
        GeminiError.MissingKey -> LocalizedMessages.noApiKey(lang)
        GeminiError.InvalidKey -> LocalizedMessages.invalidApiKey(lang)
        GeminiError.RateLimited -> LocalizedMessages.rateLimit(lang)
        GeminiError.NoInternet -> LocalizedMessages.noInternet(lang)
        GeminiError.Timeout -> LocalizedMessages.timeout(lang)
        is GeminiError.HttpError -> LocalizedMessages.apiGenericError(lang, error.code)
        is GeminiError.Unknown -> LocalizedMessages.genericError(lang)
    }

    // ---- Settings & API Key Actions ----

    private fun refreshApiKeyState() {
        val hasKey = keyStore.hasApiKey()
        _uiState.update {
            it.copy(
                hasApiKey = hasKey,
                maskedKeyPreview = if (hasKey) keyStore.getMaskedPreview() else "",
                apiKeyStatus = if (hasKey) ApiKeyStatus.CONFIGURED else ApiKeyStatus.MISSING
            )
        }
    }

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(apiKeyMessage = "Paste a Gemini API key first.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val saved = keyStore.saveApiKey(trimmed)
            withContext(Dispatchers.Main) {
                refreshApiKeyState()
                _uiState.update {
                    it.copy(
                        apiKeyMessage = if (saved) "API key encrypted and saved on device." else "Could not save API key."
                    )
                }
            }
            if (saved && phoneController.isOnline()) {
                refreshGeminiModels(trimmed)
            }
        }
    }

    fun testSavedApiKey(candidateOverride: String? = null) {
        viewModelScope.launch {
            val keyToTest = candidateOverride?.trim()?.takeIf { it.isNotEmpty() } ?: keyStore.getApiKey()
            if (keyToTest.isNullOrBlank()) {
                _uiState.update {
                    it.copy(apiKeyStatus = ApiKeyStatus.MISSING, apiKeyMessage = "Add an API key before testing.")
                }
                return@launch
            }
            _uiState.update { it.copy(apiKeyStatus = ApiKeyStatus.TESTING, apiKeyMessage = "Testing key...") }
            val result = geminiClient.testApiKey(keyToTest)
            _uiState.update { st ->
                val updatedModels = if (result.models.isNotEmpty()) {
                    result.models
                } else {
                    st.settings.availableModels
                }
                st.copy(
                    apiKeyStatus = when {
                        result.ok -> ApiKeyStatus.VALID
                        result.error == GeminiError.InvalidKey -> ApiKeyStatus.INVALID
                        else -> ApiKeyStatus.ERROR
                    },
                    apiKeyMessage = result.message,
                    settings = st.settings.copy(availableModels = updatedModels)
                )
            }
        }
    }

    fun deleteApiKey() {
        viewModelScope.launch(Dispatchers.IO) {
            keyStore.deleteApiKey()
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        hasApiKey = false,
                        maskedKeyPreview = "",
                        apiKeyStatus = ApiKeyStatus.MISSING,
                        apiKeyMessage = "API key deleted. Phone controls continue working offline."
                    )
                }
            }
        }
    }

    private suspend fun refreshGeminiModels(apiKey: String) {
        val loaded = geminiClient.fetchModels(apiKey).getOrNull().orEmpty()
        if (loaded.isNotEmpty()) {
            _uiState.update { st ->
                st.copy(settings = st.settings.copy(availableModels = loaded))
            }
        }
    }

    fun setLanguage(language: JarvisLanguage) {
        viewModelScope.launch {
            preferences.setLanguage(language)
            _uiState.update {
                it.copy(settings = it.settings.copy(voice = it.settings.voice.copy(language = language)))
            }
        }
    }

    fun setModelId(modelId: String) {
        viewModelScope.launch { preferences.setModelId(modelId) }
    }

    fun setVoicePitch(pitch: Float) {
        viewModelScope.launch { preferences.setVoicePitch(pitch) }
    }

    fun setVoiceSpeed(speed: Float) {
        viewModelScope.launch { preferences.setVoiceSpeed(speed) }
    }

    fun setRoboticEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setRoboticEnabled(enabled) }
    }

    fun setEffectStrength(strength: Float) {
        viewModelScope.launch { preferences.setEffectStrength(strength) }
    }

    fun setVoiceName(language: JarvisLanguage, voiceName: String) {
        viewModelScope.launch { preferences.setVoiceName(language, voiceName) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setWakeWordEnabled(enabled)
            if (enabled && isAppVisible && _uiState.value.micPermissionGranted &&
                _uiState.value.assistantState == AssistantState.IDLE
            ) {
                ensureSpeechRecognizer().startListening(_uiState.value.settings.voice.language, true)
            } else if (!enabled && _uiState.value.assistantState != AssistantState.LISTENING) {
                speechRecognizer?.stopListening()
            }
        }
    }

    fun setBackgroundModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBackgroundModeEnabled(enabled)
            if (enabled && isAppVisible && _uiState.value.micPermissionGranted) {
                val ok = JarvisForegroundService.start(appContext)
                _uiState.update { it.copy(backgroundServiceRunning = ok) }
            } else {
                JarvisForegroundService.stop(appContext)
                _uiState.update { it.copy(backgroundServiceRunning = false) }
            }
        }
    }

    fun setCity(city: String) {
        viewModelScope.launch { preferences.setCity(city) }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            preferences.setOnboardingComplete(true)
            _uiState.update { it.copy(activeScreen = ActiveScreen.MAIN) }
            if (_uiState.value.settings.wakeWordEnabled && _uiState.value.micPermissionGranted) {
                ensureSpeechRecognizer().startListening(_uiState.value.settings.voice.language, true)
            }
        }
    }

    fun testVoice() {
        val lang = _uiState.value.settings.voice.language
        activeTaskJob?.cancel()
        activeTaskJob = viewModelScope.launch {
            speakSingleMessage(LocalizedMessages.voiceTestSample(lang))
        }
    }

    fun refreshTtsVoices() {
        viewModelScope.launch {
            val (voices, missing) = ttsEngine.inspectVoices()
            _uiState.update { st ->
                st.copy(
                    settings = st.settings.copy(
                        voice = st.settings.voice.copy(
                            availableVoices = voices,
                            missingVoiceLanguages = missing
                        )
                    )
                )
            }
        }
    }

    fun getVoiceInstallIntent(): Intent = ttsEngine.openVoiceInstallIntent()

    // ---- History & Notes ----

    fun updateHistoryQuery(query: String) {
        _historyQuery.value = query
    }

    fun deleteChatMessage(id: Long) {
        viewModelScope.launch { repository.deleteMessage(id) }
    }

    fun deleteAllChatHistory() {
        viewModelScope.launch {
            repository.deleteAllMessages()
            conversationHistory.clear()
        }
    }

    fun addVoiceNote(content: String) {
        viewModelScope.launch {
            repository.saveNote(content, _uiState.value.settings.voice.language.code)
        }
    }

    fun deleteVoiceNote(id: Long) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    fun readNoteAloud(content: String) {
        activeTaskJob?.cancel()
        activeTaskJob = viewModelScope.launch {
            speakSingleMessage(content)
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeTaskJob?.cancel()
        demoJob?.cancel()
        speechRecognizer?.release()
        ttsEngine.shutdown()
    }
}
