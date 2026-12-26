package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.model.JarvisLanguage

/**
 * Single-instance safe SpeechRecognizer wrapper.
 * Supports partial results, prefers on-device recognition when available,
 * never runs two recognizers at once, and exposes normalized RMS audio level (0..1).
 */
class JarvisSpeechRecognizer(
    context: Context,
    private val onRmsLevel: (Float) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (errorCode: Int, isTimeoutOrNoMatch: Boolean) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var isListening = false
    private var isPausedForSpeech = false
    private var restartRunnable: Runnable? = null
    private var backoffAttempts = 0
    private var currentLanguage: JarvisLanguage = JarvisLanguage.ENGLISH
    private var continuousMode = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(language: JarvisLanguage, continuousWakeMode: Boolean) {
        mainHandler.post {
            currentLanguage = language
            continuousMode = continuousWakeMode
            isPausedForSpeech = false
            cancelPendingRestart()
            startInternal()
        }
    }

    fun stopListening() {
        mainHandler.post {
            continuousMode = false
            isListening = false
            backoffAttempts = 0
            cancelPendingRestart()
            destroyRecognizer()
            onRmsLevel(0f)
        }
    }

    fun pauseForSpeaking() {
        mainHandler.post {
            isPausedForSpeech = true
            isListening = false
            cancelPendingRestart()
            destroyRecognizer()
            onRmsLevel(0f)
        }
    }

    fun resumeAfterSpeaking(language: JarvisLanguage, continuousWakeMode: Boolean) {
        mainHandler.post {
            isPausedForSpeech = false
            currentLanguage = language
            continuousMode = continuousWakeMode
            if (continuousWakeMode) {
                scheduleRestart(delayMs = 260L)
            }
        }
    }

    fun release() {
        mainHandler.post {
            continuousMode = false
            isListening = false
            isPausedForSpeech = false
            cancelPendingRestart()
            destroyRecognizer()
        }
    }

    private fun startInternal() {
        if (isPausedForSpeech) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError(SpeechRecognizer.ERROR_CLIENT, false)
            return
        }

        // Never run two recognizers at once
        destroyRecognizer()

        val instance = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        } catch (_: Exception) {
            try {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            } catch (_: Exception) {
                null
            }
        } ?: run {
            onError(SpeechRecognizer.ERROR_CLIENT, false)
            return
        }

        instance.setRecognitionListener(listener)
        recognizer = instance
        isListening = true

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguage.code)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, currentLanguage.code)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

        try {
            instance.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            destroyRecognizer()
            onError(SpeechRecognizer.ERROR_CLIENT, false)
        }
    }

    private fun destroyRecognizer() {
        recognizer?.let { r ->
            runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        recognizer = null
    }

    private fun cancelPendingRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelPendingRestart()
        val runnable = Runnable {
            if (continuousMode && !isPausedForSpeech) {
                startInternal()
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            backoffAttempts = 0
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Typical rmsdB ranges roughly from -2 dB (quiet) to 10+ dB (loud)
            val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onRmsLevel(norm)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            isListening = false
            onRmsLevel(0f)
        }

        override fun onError(error: Int) {
            isListening = false
            onRmsLevel(0f)
            destroyRecognizer()

            val isNoMatchOrTimeout = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

            if (continuousMode && !isPausedForSpeech) {
                val hardStop = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                    error == SpeechRecognizer.ERROR_AUDIO
                if (!hardStop) {
                    backoffAttempts = (backoffAttempts + 1).coerceAtMost(5)
                    val backoffMs = if (isNoMatchOrTimeout) {
                        350L
                    } else {
                        (450L * (1L shl (backoffAttempts - 1))).coerceAtMost(5000L)
                    }
                    scheduleRestart(backoffMs)
                    return
                }
            }
            onError(error, isNoMatchOrTimeout)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            onRmsLevel(0f)
            backoffAttempts = 0
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            destroyRecognizer()
            if (text.isNotEmpty()) {
                onFinalResult(text)
            } else if (continuousMode && !isPausedForSpeech) {
                scheduleRestart(350L)
            } else {
                onError(SpeechRecognizer.ERROR_NO_MATCH, true)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                onPartialResult(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
