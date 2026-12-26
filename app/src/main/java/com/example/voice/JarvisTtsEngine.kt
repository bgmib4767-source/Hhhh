package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.JarvisLanguage
import com.example.model.VoiceSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lazy on-device Android TTS engine supporting Telugu, English (IN), and Hindi.
 * When robotic effect is enabled: synthesizes WAV, runs RoboticAudioProcessor (50 Hz ring mod + 15 ms echo),
 * plays via AudioTrack, drives orb loudness from RMS envelope, and spreads captions over clip length.
 * When off: speaks directly and syncs words with UtteranceProgressListener.onRangeStart.
 */
class JarvisTtsEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var tts: TextToSpeech? = null
    private val initDeferred = CompletableDeferred<Boolean>()
    private val initStarted = AtomicBoolean(false)

    private val utteranceCompletions = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val synthListeners = ConcurrentHashMap<String, (text: String, start: Int, end: Int) -> Unit>()

    @Volatile
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var activePlaybackJob: Job? = null
    private val stopRequested = AtomicBoolean(false)

    suspend fun ensureInitialized(): Boolean {
        if (initDeferred.isCompleted) return initDeferred.await()
        if (initStarted.compareAndSet(false, true)) {
            withContext(Dispatchers.Main) {
                try {
                    tts = TextToSpeech(appContext) { status ->
                        val ok = status == TextToSpeech.SUCCESS
                        if (ok) {
                            attachListener()
                        }
                        if (!initDeferred.isCompleted) {
                            initDeferred.complete(ok)
                        }
                    }
                } catch (_: Exception) {
                    if (!initDeferred.isCompleted) initDeferred.complete(false)
                }
            }
        }
        return initDeferred.await()
    }

    private fun attachListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) {
                    utteranceCompletions.remove(utteranceId)?.complete(true)
                    synthListeners.remove(utteranceId)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null) {
                    utteranceCompletions.remove(utteranceId)?.complete(false)
                    synthListeners.remove(utteranceId)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null) {
                    utteranceCompletions.remove(utteranceId)?.complete(false)
                    synthListeners.remove(utteranceId)
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId != null) {
                    synthListeners[utteranceId]?.invoke("", start, end)
                }
            }
        })
    }

    suspend fun inspectVoices(): Pair<Map<String, List<String>>, Set<String>> {
        if (!ensureInitialized()) return emptyMap<String, List<String>>() to JarvisLanguage.entries.map { it.code }.toSet()
        return withContext(Dispatchers.IO) {
            val engine = tts ?: return@withContext emptyMap<String, List<String>>() to emptySet()
            val allVoices: Set<Voice> = try {
                engine.voices ?: emptySet()
            } catch (_: Exception) {
                emptySet()
            }
            val available = mutableMapOf<String, List<String>>()
            val missing = mutableSetOf<String>()

            for (lang in JarvisLanguage.entries) {
                val locale = Locale.forLanguageTag(lang.code)
                val matching = allVoices.filter { v ->
                    v.locale.language.equals(locale.language, ignoreCase = true)
                }.sortedWith(
                    compareByDescending<Voice> { it.locale.country.equals(locale.country, ignoreCase = true) }
                        .thenByDescending { !it.isNetworkConnectionRequired }
                        .thenBy { it.name }
                )
                available[lang.code] = matching.map { it.name }

                val availCode = try {
                    engine.isLanguageAvailable(locale)
                } catch (_: Exception) {
                    TextToSpeech.LANG_MISSING_DATA
                }
                if (availCode == TextToSpeech.LANG_MISSING_DATA || availCode == TextToSpeech.LANG_NOT_SUPPORTED) {
                    if (matching.isEmpty()) missing.add(lang.code)
                }
            }
            available to missing
        }
    }

    private fun applyVoiceSettings(engine: TextToSpeech, settings: VoiceSettings) {
        val locale = Locale.forLanguageTag(settings.language.code)
        val voices = try {
            engine.voices ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }
        val preferredName = settings.selectedVoiceNames[settings.language.code]
        val chosen = voices.firstOrNull { it.name == preferredName }
            ?: voices.firstOrNull {
                it.locale.language.equals(locale.language, ignoreCase = true) &&
                    it.locale.country.equals(locale.country, ignoreCase = true) &&
                    !it.isNetworkConnectionRequired
            }
            ?: voices.firstOrNull { it.locale.language.equals(locale.language, ignoreCase = true) }

        if (chosen != null) {
            engine.voice = chosen
        } else {
            engine.language = locale
        }
        engine.setPitch(settings.pitch.coerceIn(0.4f, 1.8f))
        engine.setSpeechRate(settings.speed.coerceIn(0.5f, 2.0f))
    }

    suspend fun speakSentence(
        text: String,
        settings: VoiceSettings,
        onWordIndex: (Int) -> Unit,
        onAudioLevel: (Float) -> Unit
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!ensureInitialized()) return
        val engine = tts ?: return

        stopRequested.set(false)
        val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }

        withContext(Dispatchers.Main) {
            applyVoiceSettings(engine, settings)
        }

        if (settings.roboticEnabled && settings.effectStrength > 0.01f) {
            val ok = speakWithRoboticDsp(engine, clean, words, settings, onWordIndex, onAudioLevel)
            if (!ok && !stopRequested.get()) {
                speakDirect(engine, clean, words, onWordIndex, onAudioLevel)
            }
        } else {
            speakDirect(engine, clean, words, onWordIndex, onAudioLevel)
        }
        onAudioLevel(0f)
    }

    private suspend fun speakWithRoboticDsp(
        engine: TextToSpeech,
        text: String,
        words: List<String>,
        settings: VoiceSettings,
        onWordIndex: (Int) -> Unit,
        onAudioLevel: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val tempFile = File(appContext.cacheDir, "jarvis_tts_${UUID.randomUUID()}.wav")
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCompletions[utteranceId] = deferred

        return@withContext try {
            val synthRes = engine.synthesizeToFile(text, Bundle(), tempFile, utteranceId)
            if (synthRes != TextToSpeech.SUCCESS) {
                utteranceCompletions.remove(utteranceId)
                return@withContext false
            }

            val completed = deferred.await()
            if (!completed || stopRequested.get() || !tempFile.exists() || tempFile.length() < 44L) {
                return@withContext false
            }

            val processed = RoboticAudioProcessor.processWav(
                wavBytes = tempFile.readBytes(),
                effectStrength = settings.effectStrength
            ) ?: return@withContext false

            playProcessedWav(processed, words, onWordIndex, onAudioLevel)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            utteranceCompletions.remove(utteranceId)
            false
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun playProcessedWav(
        wav: ProcessedWav,
        words: List<String>,
        onWordIndex: (Int) -> Unit,
        onAudioLevel: (Float) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (stopRequested.get() || wav.pcmSamples.isEmpty()) return@withContext

        val byteCount = wav.pcmSamples.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
            wav.sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(wav.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf.coerceAtMost(byteCount.coerceAtLeast(minBuf)))
            .build()

        activeTrack = track
        val syncJob = scope.launch {
            val totalMs = wav.durationMs.coerceAtLeast(200L)
            val startTime = System.currentTimeMillis()
            val env = wav.rmsEnvelope
            val wordCount = words.size.coerceAtLeast(1)
            var lastWord = -1

            while (isActive && !stopRequested.get()) {
                val elapsed = System.currentTimeMillis() - startTime
                if (elapsed >= totalMs + 80L) break
                val frac = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                val envIdx = (frac * (env.size - 1)).toInt().coerceIn(0, env.lastIndex)
                onAudioLevel(env[envIdx])

                val wIdx = (frac * wordCount).toInt().coerceIn(0, wordCount - 1)
                if (wIdx != lastWord) {
                    lastWord = wIdx
                    onWordIndex(wIdx)
                }
                delay(28L)
            }
            onAudioLevel(0f)
        }
        activePlaybackJob = syncJob

        try {
            track.play()
            var written = 0
            val chunk = 1024
            while (written < wav.pcmSamples.size && !stopRequested.get() && isActive) {
                val len = chunk.coerceAtMost(wav.pcmSamples.size - written)
                val res = track.write(wav.pcmSamples, written, len)
                if (res <= 0) break
                written += res
            }
            // Wait gently for final audio buffer to drain
            if (!stopRequested.get()) {
                val remaining = (wav.durationMs - (written * 1000L / wav.sampleRate)).coerceAtLeast(40L)
                delay(remaining.coerceAtMost(350L))
            }
        } finally {
            syncJob.cancel()
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                track.flush()
                track.release()
            }
            if (activeTrack === track) activeTrack = null
            if (activePlaybackJob === syncJob) activePlaybackJob = null
        }
    }

    private suspend fun speakDirect(
        engine: TextToSpeech,
        text: String,
        words: List<String>,
        onWordIndex: (Int) -> Unit,
        onAudioLevel: (Float) -> Unit
    ) {
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceCompletions[utteranceId] = deferred

        val wordOffsets = buildList {
            var pos = 0
            for (w in words) {
                val idx = text.indexOf(w, pos)
                add(if (idx >= 0) idx else pos)
                pos = (if (idx >= 0) idx else pos) + w.length
            }
        }

        val rangeSeen = AtomicBoolean(false)
        synthListeners[utteranceId] = { _, start, _ ->
            rangeSeen.set(true)
            var matched = 0
            for (i in wordOffsets.indices) {
                if (start >= wordOffsets[i]) matched = i
            }
            onWordIndex(matched)
        }

        // Gentle level animation while direct TTS speaks
        val fallbackJob = scope.launch {
            var step = 0
            while (isActive && !stopRequested.get() && !deferred.isCompleted) {
                val pulse = 0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin(step * 0.42f))
                onAudioLevel(pulse)
                if (!rangeSeen.get() && words.isNotEmpty()) {
                    val estIdx = (step / 4).coerceAtMost(words.lastIndex)
                    onWordIndex(estIdx)
                }
                step++
                delay(70L)
            }
        }

        try {
            withContext(Dispatchers.Main) {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            }
            deferred.await()
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            fallbackJob.cancel()
            utteranceCompletions.remove(utteranceId)
            synthListeners.remove(utteranceId)
            onAudioLevel(0f)
        }
    }

    fun stop() {
        stopRequested.set(true)
        activePlaybackJob?.cancel()
        activePlaybackJob = null
        activeTrack?.let { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                track.flush()
            }
        }
        tts?.let { engine ->
            runCatching { engine.stop() }
        }
        utteranceCompletions.values.forEach { it.complete(false) }
        utteranceCompletions.clear()
        synthListeners.clear()
    }

    fun openVoiceInstallIntent(): Intent {
        return Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
