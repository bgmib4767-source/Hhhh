package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.JarvisLanguage
import com.example.model.JarvisSettings
import com.example.model.VoiceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "jarvis_settings")

class JarvisPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_code")
        val MODEL_ID = stringPreferencesKey("model_id")
        val PITCH = floatPreferencesKey("voice_pitch")
        val SPEED = floatPreferencesKey("voice_speed")
        val ROBOTIC_ENABLED = booleanPreferencesKey("robotic_enabled")
        val EFFECT_STRENGTH = floatPreferencesKey("effect_strength")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val BACKGROUND_MODE_ENABLED = booleanPreferencesKey("background_mode_enabled")
        val CITY = stringPreferencesKey("user_city")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val VOICE_EN = stringPreferencesKey("voice_name_en_in")
        val VOICE_TE = stringPreferencesKey("voice_name_te_in")
        val VOICE_HI = stringPreferencesKey("voice_name_hi_in")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        val selectedVoices = buildMap {
            prefs[Keys.VOICE_EN]?.let { put(JarvisLanguage.ENGLISH.code, it) }
            prefs[Keys.VOICE_TE]?.let { put(JarvisLanguage.TELUGU.code, it) }
            prefs[Keys.VOICE_HI]?.let { put(JarvisLanguage.HINDI.code, it) }
        }
        JarvisSettings(
            voice = VoiceSettings(
                language = JarvisLanguage.fromCode(prefs[Keys.LANGUAGE]),
                pitch = prefs[Keys.PITCH] ?: 0.75f,
                speed = prefs[Keys.SPEED] ?: 1.05f,
                roboticEnabled = prefs[Keys.ROBOTIC_ENABLED] ?: true,
                effectStrength = prefs[Keys.EFFECT_STRENGTH] ?: 0.30f,
                selectedVoiceNames = selectedVoices
            ),
            selectedModelId = prefs[Keys.MODEL_ID] ?: JarvisSettings.DEFAULT_FAST_MODEL,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            backgroundModeEnabled = prefs[Keys.BACKGROUND_MODE_ENABLED] ?: false,
            city = prefs[Keys.CITY] ?: "",
            onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false
        )
    }

    suspend fun setLanguage(language: JarvisLanguage) {
        context.jarvisDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setModelId(modelId: String) {
        context.jarvisDataStore.edit { it[Keys.MODEL_ID] = modelId }
    }

    suspend fun setVoicePitch(pitch: Float) {
        context.jarvisDataStore.edit { it[Keys.PITCH] = pitch.coerceIn(0.4f, 1.8f) }
    }

    suspend fun setVoiceSpeed(speed: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setRoboticEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.ROBOTIC_ENABLED] = enabled }
    }

    suspend fun setEffectStrength(strength: Float) {
        context.jarvisDataStore.edit { it[Keys.EFFECT_STRENGTH] = strength.coerceIn(0f, 1f) }
    }

    suspend fun setVoiceName(language: JarvisLanguage, voiceName: String) {
        val key = when (language) {
            JarvisLanguage.ENGLISH -> Keys.VOICE_EN
            JarvisLanguage.TELUGU -> Keys.VOICE_TE
            JarvisLanguage.HINDI -> Keys.VOICE_HI
        }
        context.jarvisDataStore.edit { it[key] = voiceName }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setBackgroundModeEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.BACKGROUND_MODE_ENABLED] = enabled }
    }

    suspend fun setCity(city: String) {
        context.jarvisDataStore.edit { it[Keys.CITY] = city.trim() }
    }

    suspend fun setOnboardingComplete(complete: Boolean) {
        context.jarvisDataStore.edit { it[Keys.ONBOARDING_COMPLETE] = complete }
    }
}
