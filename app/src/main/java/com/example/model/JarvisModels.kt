package com.example.model

enum class AssistantState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class JarvisLanguage(
    val code: String,
    val label: String,
    val nativeLabel: String,
    val shortCode: String,
    val systemPromptName: String
) {
    ENGLISH("en-IN", "English", "English", "EN", "English (India)"),
    TELUGU("te-IN", "Telugu", "తెలుగు", "TE", "Telugu (తెలుగు)"),
    HINDI("hi-IN", "Hindi", "हिन्दी", "HI", "Hindi (हिन्दी)");

    companion object {
        fun fromCode(code: String?): JarvisLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}

enum class CaptionSpeaker {
    USER,
    JARVIS
}

data class CaptionState(
    val text: String = "",
    val speaker: CaptionSpeaker = CaptionSpeaker.JARVIS,
    val activeWordIndex: Int = -1,
    val version: Long = 0L
)

data class GeminiModelOption(
    val id: String,
    val displayName: String,
    val isPreset: Boolean = false
)

enum class ApiKeyStatus {
    MISSING,
    CONFIGURED,
    TESTING,
    VALID,
    INVALID,
    ERROR
}

data class VoiceSettings(
    val language: JarvisLanguage = JarvisLanguage.ENGLISH,
    val pitch: Float = 0.75f,
    val speed: Float = 1.05f,
    val roboticEnabled: Boolean = true,
    val effectStrength: Float = 0.30f,
    val selectedVoiceNames: Map<String, String> = emptyMap(),
    val missingVoiceLanguages: Set<String> = emptySet(),
    val availableVoices: Map<String, List<String>> = emptyMap()
)

data class JarvisSettings(
    val voice: VoiceSettings = VoiceSettings(),
    val selectedModelId: String = DEFAULT_FAST_MODEL,
    val availableModels: List<GeminiModelOption> = defaultModelOptions(),
    val wakeWordEnabled: Boolean = true,
    val backgroundModeEnabled: Boolean = false,
    val city: String = "",
    val onboardingComplete: Boolean = false
) {
    companion object {
        const val DEFAULT_FAST_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_SMART_MODEL = "gemini-3.8-flash"

        fun defaultModelOptions(): List<GeminiModelOption> = listOf(
            GeminiModelOption(DEFAULT_FAST_MODEL, "Fast · gemini-3.5-flash-lite", isPreset = true),
            GeminiModelOption(DEFAULT_SMART_MODEL, "Smart · gemini-3.8-flash", isPreset = true)
        )
    }
}

enum class ActiveScreen {
    MAIN,
    SETTINGS,
    HISTORY,
    ONBOARDING
}

data class JarvisUiState(
    val assistantState: AssistantState = AssistantState.IDLE,
    val audioLevel: Float = 0f,
    val caption: CaptionState = CaptionState(),
    val statusBanner: String? = null,
    val statusBannerIsError: Boolean = false,
    val activeScreen: ActiveScreen = ActiveScreen.MAIN,
    val settings: JarvisSettings = JarvisSettings(),
    val hasApiKey: Boolean = false,
    val maskedKeyPreview: String = "",
    val apiKeyStatus: ApiKeyStatus = ApiKeyStatus.MISSING,
    val apiKeyMessage: String? = null,
    val showTextInput: Boolean = false,
    val isOffline: Boolean = false,
    val pendingAppChoices: List<AppLaunchCandidate> = emptyList(),
    val awaitingCityPrompt: Boolean = false,
    val demoModeActive: Boolean = false,
    val micPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val contactsPermissionGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val fpsEstimate: Int = 60,
    val particleCount: Int = 5000,
    val backgroundServiceRunning: Boolean = false
)

data class AppLaunchCandidate(
    val label: String,
    val packageName: String
)

data class ChatTurn(
    val role: String, // "user" or "model"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class QuickCommand(
    val id: String,
    val label: String,
    val spokenPrompt: String
)

fun quickCommandsFor(language: JarvisLanguage): List<QuickCommand> = when (language) {
    JarvisLanguage.ENGLISH -> listOf(
        QuickCommand("morning", "Good morning", "Good morning Jarvis"),
        QuickCommand("battery", "Battery", "What is my battery level"),
        QuickCommand("time", "Time", "What time is it"),
        QuickCommand("youtube", "YouTube music", "Search Telugu songs on YouTube"),
        QuickCommand("flashlight", "Flashlight", "Turn on flashlight"),
        QuickCommand("volume", "Volume 50%", "Volume 50 percent")
    )
    JarvisLanguage.TELUGU -> listOf(
        QuickCommand("morning", "శుభోదయం", "Good morning Jarvis"),
        QuickCommand("battery", "బ్యాటరీ", "బ్యాటరీ ఎంత ఉంది"),
        QuickCommand("time", "సమయం", "సమయం ఎంత"),
        QuickCommand("youtube", "YouTube", "YouTube లో Telugu songs వెతుకు"),
        QuickCommand("flashlight", "టార్చ్", "టార్చ్ ఆన్ చెయ్యి"),
        QuickCommand("hindi", "हिन्दी", "Speak in Hindi")
    )
    JarvisLanguage.HINDI -> listOf(
        QuickCommand("morning", "सुप्रभात", "Good morning Jarvis"),
        QuickCommand("battery", "बैटरी", "बैटरी कितनी है"),
        QuickCommand("time", "समय", "समय क्या हुआ है"),
        QuickCommand("youtube", "YouTube", "YouTube पर गाने चलाओ"),
        QuickCommand("flashlight", "टॉर्च", "टॉर्च चालू करो"),
        QuickCommand("telugu", "తెలుగు", "తెలుగులో మాట్లాడు")
    )
}
