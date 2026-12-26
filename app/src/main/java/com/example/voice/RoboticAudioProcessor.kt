package com.example.voice

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

data class ProcessedWav(
    val sampleRate: Int,
    val pcmSamples: ShortArray,
    val rmsEnvelope: FloatArray,
    val durationMs: Long
)

/**
 * Pure-Kotlin PCM WAV processor for JARVIS robotic voice synthesis:
 * ring modulation near 50 Hz mixed by effectStrength (~30% default) plus a 15 ms echo.
 */
object RoboticAudioProcessor {

    private const val RING_MOD_HZ = 50.0
    private const val ECHO_DELAY_MS = 15
    private const val RMS_WINDOW_MS = 30

    fun processWav(wavBytes: ByteArray, effectStrength: Float): ProcessedWav? {
        if (wavBytes.size < 44) return null
        val parsed = parsePcm16Wav(wavBytes) ?: return null
        val strength = effectStrength.coerceIn(0f, 1f)
        val processed = applyRoboticEffect(
            samples = parsed.samples,
            sampleRate = parsed.sampleRate,
            effectStrength = strength
        )
        val envelope = computeRmsEnvelope(processed, parsed.sampleRate)
        val durationMs = ((processed.size.toLong() * 1000L) / parsed.sampleRate.coerceAtLeast(1))
        return ProcessedWav(
            sampleRate = parsed.sampleRate,
            pcmSamples = processed,
            rmsEnvelope = envelope,
            durationMs = durationMs
        )
    }

    internal data class ParsedWav(val sampleRate: Int, val samples: ShortArray)

    internal fun parsePcm16Wav(bytes: ByteArray): ParsedWav? {
        if (bytes.size < 44) return null
        if (readAscii(bytes, 0, 4) != "RIFF" || readAscii(bytes, 8, 4) != "WAVE") return null

        var offset = 12
        var sampleRate = 22050
        var numChannels = 1
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= bytes.size) {
            val chunkId = readAscii(bytes, offset, 4)
            val chunkSize = readIntLE(bytes, offset + 4)
            if (chunkSize < 0) break
            val contentStart = offset + 8
            when (chunkId) {
                "fmt " -> {
                    if (contentStart + 16 <= bytes.size) {
                        numChannels = readShortLE(bytes, contentStart + 2).toInt().coerceAtLeast(1)
                        sampleRate = readIntLE(bytes, contentStart + 4).coerceAtLeast(8000)
                        bitsPerSample = readShortLE(bytes, contentStart + 14).toInt()
                    }
                }
                "data" -> {
                    dataOffset = contentStart
                    dataSize = chunkSize.coerceAtMost(bytes.size - contentStart)
                    break
                }
            }
            val next = contentStart + chunkSize + (chunkSize and 1)
            if (next <= offset) break
            offset = next
        }

        if (dataOffset < 0 || dataSize < 2 || bitsPerSample != 16) return null

        val frameBytes = 2 * numChannels
        val frameCount = dataSize / frameBytes
        val mono = ShortArray(frameCount)
        var pos = dataOffset
        for (i in 0 until frameCount) {
            if (numChannels == 1) {
                mono[i] = readShortLE(bytes, pos)
            } else {
                var sum = 0
                for (c in 0 until numChannels) {
                    sum += readShortLE(bytes, pos + c * 2).toInt()
                }
                mono[i] = (sum / numChannels).toShort()
            }
            pos += frameBytes
        }
        return ParsedWav(sampleRate, mono)
    }

    fun applyRoboticEffect(
        samples: ShortArray,
        sampleRate: Int,
        effectStrength: Float
    ): ShortArray {
        val strength = effectStrength.coerceIn(0f, 1f)
        if (strength <= 0.001f || samples.isEmpty()) return samples.copyOf()

        val output = ShortArray(samples.size)
        val echoSamples = ((sampleRate * ECHO_DELAY_MS) / 1000).coerceAtLeast(1)
        val echoMix = (0.28f * (0.45f + strength * 0.85f)).coerceIn(0f, 0.45f)
        val ringMix = strength.coerceIn(0f, 0.85f)
        val dryMix = 1f - ringMix
        val phaseInc = (2.0 * PI * RING_MOD_HZ) / sampleRate.toDouble()
        val delayBuf = FloatArray(echoSamples)
        var delayIdx = 0

        for (i in samples.indices) {
            val dry = samples[i].toFloat() / 32768f
            val carrier = sin(i * phaseInc).toFloat()
            val modulated = dry * (dryMix + ringMix * carrier)

            val delayed = delayBuf[delayIdx]
            var mixed = modulated + delayed * echoMix
            delayBuf[delayIdx] = modulated
            delayIdx = (delayIdx + 1) % echoSamples

            // Soft knee clamp to avoid harsh clipping
            if (mixed > 0.96f) mixed = 0.96f + (mixed - 0.96f) * 0.15f
            if (mixed < -0.96f) mixed = -0.96f + (mixed + 0.96f) * 0.15f
            output[i] = (mixed.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return output
    }

    fun computeRmsEnvelope(samples: ShortArray, sampleRate: Int): FloatArray {
        if (samples.isEmpty()) return FloatArray(1) { 0f }
        val window = ((sampleRate * RMS_WINDOW_MS) / 1000).coerceAtLeast(1)
        val count = ((samples.size + window - 1) / window).coerceAtLeast(1)
        val env = FloatArray(count)
        var maxRms = 0.0001f

        for (w in 0 until count) {
            val start = w * window
            val end = (start + window).coerceAtMost(samples.size)
            var sumSq = 0.0
            for (i in start until end) {
                val n = samples[i].toDouble() / 32768.0
                sumSq += n * n
            }
            val rms = sqrt(sumSq / (end - start).coerceAtLeast(1)).toFloat()
            env[w] = rms
            if (rms > maxRms) maxRms = rms
        }

        // Normalize gently so quiet speech still animates the orb cleanly
        val norm = maxRms.coerceAtLeast(0.08f)
        for (w in env.indices) {
            env[w] = (env[w] / norm).coerceIn(0f, 1f)
        }
        return env
    }

    private fun readAscii(bytes: ByteArray, offset: Int, len: Int): String {
        if (offset + len > bytes.size) return ""
        return String(bytes, offset, len, Charsets.US_ASCII)
    }

    private fun readIntLE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readShortLE(bytes: ByteArray, offset: Int): Short {
        return ((bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)).toShort()
    }
}
