package com.example

import com.example.ai.GeminiClient
import com.example.control.CommandParser
import com.example.control.ParsedCommand
import com.example.control.SettingsPanel
import com.example.control.VolumeAction
import com.example.control.VolumeStream
import com.example.model.JarvisLanguage
import com.example.voice.RoboticAudioProcessor
import com.example.voice.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class JarvisUnitTest {

    @Test
    fun wakeWord_heyJarvisOpenWhatsApp() {
        val wake = WakeWordDetector.detect("Hey Jarvis, open WhatsApp")
        assertTrue(wake.detected)
        assertEquals("open WhatsApp", wake.command)

        val cmd = CommandParser.parse(wake.command)
        assertTrue(cmd is ParsedCommand.OpenApp)
        assertEquals("WhatsApp", (cmd as ParsedCommand.OpenApp).appName)
    }

    @Test
    fun wakeWord_teluguYoutubeSearch() {
        val wake = WakeWordDetector.detect("OK Jarvis, YouTube లో Telugu songs వెతుకు")
        assertTrue(wake.detected)
        assertEquals("YouTube లో Telugu songs వెతుకు", wake.command)

        val cmd = CommandParser.parse(wake.command)
        assertTrue(cmd is ParsedCommand.YouTubeSearch)
        assertEquals("Telugu songs", (cmd as ParsedCommand.YouTubeSearch).query)
    }

    @Test
    fun wakeWord_volume50Percent() {
        val wake = WakeWordDetector.detect("Jarvis, volume 50 percent")
        assertTrue(wake.detected)
        val cmd = CommandParser.parse(wake.command)
        assertTrue(cmd is ParsedCommand.Volume)
        val vol = cmd as ParsedCommand.Volume
        assertEquals(VolumeAction.SET, vol.action)
        assertEquals(50, vol.percent)
        assertEquals(VolumeStream.MEDIA, vol.stream)
    }

    @Test
    fun wakeWord_indicAndNearMisses() {
        assertTrue(WakeWordDetector.detect("జార్విస్ టార్చ్ ఆన్ చెయ్యి").detected)
        assertTrue(WakeWordDetector.detect("जार्विस बैटरी कितनी है").detected)
        assertTrue(WakeWordDetector.detect("hey jarves time").detected)
        assertTrue(WakeWordDetector.detect("ok jervis").detected)
        assertFalse(WakeWordDetector.detect("what is the weather today").detected)
    }

    @Test
    fun commandParser_languageSwitching() {
        val hi = CommandParser.parse("Speak in Hindi")
        assertEquals(ParsedCommand.SwitchLanguage(JarvisLanguage.HINDI), hi)

        val te = CommandParser.parse("తెలుగులో మాట్లాడు")
        assertEquals(ParsedCommand.SwitchLanguage(JarvisLanguage.TELUGU), te)

        val hiNative = CommandParser.parse("हिंदी में बोलो")
        assertEquals(ParsedCommand.SwitchLanguage(JarvisLanguage.HINDI), hiNative)
    }

    @Test
    fun commandParser_settingsPanelsAndHonestControls() {
        assertEquals(ParsedCommand.OpenPanel(SettingsPanel.WIFI), CommandParser.parse("turn on wifi"))
        assertEquals(ParsedCommand.OpenPanel(SettingsPanel.BLUETOOTH), CommandParser.parse("open bluetooth"))
        assertEquals(ParsedCommand.Flashlight(true), CommandParser.parse("turn on flashlight"))
        assertEquals(ParsedCommand.Flashlight(false), CommandParser.parse("టార్చ్ ఆఫ్ చెయ్యి"))
        assertEquals(ParsedCommand.GoodMorning, CommandParser.parse("Good morning Jarvis"))
    }

    @Test
    fun roboticDsp_modulatesAndBuildsEnvelope() {
        val sampleRate = 16000
        val samples = ShortArray(sampleRate / 2) { i ->
            (sin(2.0 * PI * 220.0 * i / sampleRate) * 18000.0).toInt().toShort()
        }
        val processed = RoboticAudioProcessor.applyRoboticEffect(samples, sampleRate, 0.30f)
        assertEquals(samples.size, processed.size)

        val diffs = samples.indices.count { samples[it] != processed[it] }
        assertTrue("Expected DSP to transform audio samples", diffs > samples.size / 2)

        val env = RoboticAudioProcessor.computeRmsEnvelope(processed, sampleRate)
        assertTrue(env.isNotEmpty())
        assertTrue(env.all { it in 0f..1f })
    }

    @Test
    fun geminiClient_sentenceBoundary() {
        val client = GeminiClient()
        val idx = client.findSentenceBoundary("Systems are online. Ready to help!")
        assertTrue(idx > 12)
    }
}
