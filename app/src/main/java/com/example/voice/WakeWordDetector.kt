package com.example.voice

import java.util.Locale

data class WakeWordResult(
    val detected: Boolean,
    val command: String,
    val matchedPhrase: String = ""
)

/**
 * Matches JARVIS wake words in English, Telugu, Hindi, and common speech-recognition near-misses.
 * Extracts any command spoken in the same sentence.
 */
object WakeWordDetector {

    private val latinVariants = listOf(
        "hey jarvis", "ok jarvis", "okay jarvis", "hi jarvis",
        "hey jarves", "ok jarves", "hey jervis", "ok jervis",
        "jarvis", "jarves", "jervis", "jarvish", "jarviz", "javis", "jarvice", "charvis"
    )

    private val indicVariants = listOf(
        "హే జార్విస్", "ఓకే జార్విస్", "జార్విస్", "జార్వీస్", "జర్విస్",
        "हे जार्विस", "ओके जार्विस", "जार्विस", "जारविस", "जरविस"
    )

    private val leadingPunctuation = Regex("^[\\s,.:;!?\\-—]+")

    fun detect(rawTranscript: String): WakeWordResult {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return WakeWordResult(false, "")

        val lower = trimmed.lowercase(Locale.ROOT)

        // Check Indic variants first (exact substring match preserving Unicode)
        for (phrase in indicVariants) {
            val idx = trimmed.indexOf(phrase)
            if (idx >= 0) {
                val after = trimmed.substring(idx + phrase.length).replace(leadingPunctuation, "").trim()
                return WakeWordResult(
                    detected = true,
                    command = after,
                    matchedPhrase = phrase
                )
            }
        }

        // Check Latin variants on word boundaries
        for (phrase in latinVariants) {
            val pattern = Regex("(?<!\\p{L})${Regex.escape(phrase)}(?!\\p{L})", RegexOption.IGNORE_CASE)
            val match = pattern.find(lower)
            if (match != null) {
                val after = trimmed.substring(match.range.last + 1)
                    .replace(leadingPunctuation, "")
                    .trim()
                return WakeWordResult(
                    detected = true,
                    command = after,
                    matchedPhrase = trimmed.substring(match.range)
                )
            }
        }

        return WakeWordResult(false, "")
    }
}
