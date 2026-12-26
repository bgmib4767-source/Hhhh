package com.example.control

import com.example.model.JarvisLanguage
import java.util.Locale

enum class VolumeAction { UP, DOWN, MUTE, UNMUTE, SET }
enum class VolumeStream { MEDIA, RING, ALARM }
enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS }
enum class SettingsPanel { WIFI, BLUETOOTH, MOBILE_DATA }
enum class DeviceInfoType { BATTERY, TIME, DATE }

sealed interface ParsedCommand {
    data class SwitchLanguage(val language: JarvisLanguage) : ParsedCommand
    data class OpenApp(val appName: String) : ParsedCommand
    data class YouTubeSearch(val query: String) : ParsedCommand
    data class Volume(val action: VolumeAction, val percent: Int? = null, val stream: VolumeStream = VolumeStream.MEDIA) : ParsedCommand
    data class Media(val action: MediaAction) : ParsedCommand
    data class Flashlight(val enabled: Boolean) : ParsedCommand
    data class Brightness(val percent: Int) : ParsedCommand
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "JARVIS Alarm") : ParsedCommand
    data class SetTimer(val seconds: Int, val label: String = "JARVIS Timer") : ParsedCommand
    data class SetReminder(val message: String) : ParsedCommand
    data class Dial(val target: String) : ParsedCommand
    data class PrepareMessage(val channel: String, val recipient: String, val message: String) : ParsedCommand
    data object OpenCamera : ParsedCommand
    data class NavigateMaps(val destination: String) : ParsedCommand
    data class WebSearch(val query: String) : ParsedCommand
    data class DeviceInfo(val info: DeviceInfoType) : ParsedCommand
    data class OpenPanel(val panel: SettingsPanel) : ParsedCommand
    data object GoodMorning : ParsedCommand
    data class SaveNote(val content: String) : ParsedCommand
}

/**
 * Pure Kotlin fast on-device command parser supporting English, Telugu, Hindi, and mixed phrases.
 * Runs instantaneously offline without needing a Gemini API key.
 */
object CommandParser {

    private val numberRegex = Regex("(\\d{1,3})")

    fun parse(rawInput: String): ParsedCommand? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)

        // 1. Language switch
        parseLanguageSwitch(text, lower)?.let { return it }

        // 2. Good morning briefing
        if (lower.contains("good morning") ||
            text.contains("శుభోదయం") ||
            text.contains("सुप्रभात") ||
            text.contains("गुड मॉर्निंग")
        ) {
            return ParsedCommand.GoodMorning
        }

        // 3. Voice note
        parseSaveNote(text, lower)?.let { return it }

        // 4. YouTube search / play (handles "YouTube లో Telugu songs వెతుకు" and English/Hindi)
        parseYouTube(text, lower)?.let { return it }

        // 5. Volume control
        parseVolume(text, lower)?.let { return it }

        // 6. Flashlight
        parseFlashlight(text, lower)?.let { return it }

        // 7. Brightness
        parseBrightness(text, lower)?.let { return it }

        // 8. System settings panels (Wi-Fi, Bluetooth, mobile data)
        parseSettingsPanel(text, lower)?.let { return it }

        // 9. Alarms & timers & reminders
        parseTimer(text, lower)?.let { return it }
        parseAlarm(text, lower)?.let { return it }
        parseReminder(text, lower)?.let { return it }

        // 10. Calls & messages
        parseWhatsAppOrSms(text, lower)?.let { return it }
        parseDial(text, lower)?.let { return it }

        // 11. Camera
        if (lower == "open camera" || lower == "camera" || lower.contains("take a photo") ||
            lower.contains("take photo") || text.contains("కెమెరా తెరువు") || text.contains("कैमरा खोलो")
        ) {
            return ParsedCommand.OpenCamera
        }

        // 12. Maps navigation
        parseMaps(text, lower)?.let { return it }

        // 13. Media playback controls
        parseMedia(text, lower)?.let { return it }

        // 14. Battery / Time / Date
        parseDeviceInfo(text, lower)?.let { return it }

        // 15. Explicit web search
        parseWebSearch(text, lower)?.let { return it }

        // 16. Open app by name (English / Telugu / Hindi)
        parseOpenApp(text, lower)?.let { return it }

        return null
    }

    private fun parseLanguageSwitch(text: String, lower: String): ParsedCommand.SwitchLanguage? {
        if (lower.contains("speak in telugu") || lower.contains("switch to telugu") ||
            lower.contains("talk in telugu") || text.contains("తెలుగులో మాట్లాడు") ||
            text.contains("తెలుగులో చెప్పు") || text.contains("तेलुगु में बोलो")
        ) {
            return ParsedCommand.SwitchLanguage(JarvisLanguage.TELUGU)
        }
        if (lower.contains("speak in hindi") || lower.contains("switch to hindi") ||
            lower.contains("talk in hindi") || text.contains("हिंदी में बोलो") ||
            text.contains("हिन्दी में बोलो") || text.contains("హిందీలో మాట్లాడు")
        ) {
            return ParsedCommand.SwitchLanguage(JarvisLanguage.HINDI)
        }
        if (lower.contains("speak in english") || lower.contains("switch to english") ||
            lower.contains("talk in english") || text.contains("ఇంగ్లీష్‌లో మాట్లాడు") ||
            text.contains("अंग्रेजी में बोलो") || text.contains("इंग्लिश में बोलो")
        ) {
            return ParsedCommand.SwitchLanguage(JarvisLanguage.ENGLISH)
        }
        return null
    }

    private fun parseSaveNote(text: String, lower: String): ParsedCommand.SaveNote? {
        val prefixes = listOf(
            "take a note ", "take note ", "save a note ", "save note ",
            "voice note ", "note down ", "remember that ", "నోట్ సేవ్ చేయి ",
            "నోట్ రాయండి ", "नोट सेव करो ", "नोट लिखो "
        )
        for (p in prefixes) {
            val idx = if (p.any { it.code > 127 }) text.indexOf(p) else lower.indexOf(p)
            if (idx >= 0) {
                val content = text.substring(idx + p.length).trim()
                if (content.isNotEmpty()) return ParsedCommand.SaveNote(content)
            }
        }
        return null
    }

    private fun parseYouTube(text: String, lower: String): ParsedCommand.YouTubeSearch? {
        val hasYt = lower.contains("youtube") || lower.contains("you tube") ||
            text.contains("యూట్యూబ్") || text.contains("यूट्यूब")
        if (!hasYt) {
            // Standalone "play X" if clearly music/song/video request
            val playMatch = Regex("^play\\s+(.+?)\\s+(?:song|songs|music|video)$", RegexOption.IGNORE_CASE).find(text)
            if (playMatch != null) {
                return ParsedCommand.YouTubeSearch(playMatch.groupValues[1].trim())
            }
            return null
        }

        // Handle "YouTube లో Telugu songs వెతుకు" or "యూట్యూబ్ లో X ప్లే చెయ్యి"
        val teluguPattern = Regex("(?:youtube|you tube|యూట్యూబ్)\\s*లో\\s+(.+?)\\s*(?:వెతుకు|సెర్చ్|ప్లే|పెట్టు|చూపించు|చూడు)?$", RegexOption.IGNORE_CASE)
        teluguPattern.find(text)?.let { m ->
            val q = m.groupValues[1].replace(Regex("\\s*(వెతుకు|సెర్చ్ చేయి|ప్లే చెయ్యి|పెట్టు|చూపించు)$"), "").trim()
            if (q.isNotEmpty()) return ParsedCommand.YouTubeSearch(q)
        }

        // Handle "YouTube पर X चलाओ / खोजो / ढूंढो"
        val hindiPattern = Regex("(?:youtube|you tube|यूट्यूब)\\s*(?:पर|में)\\s+(.+?)\\s*(?:चलाओ|खोजो|ढूंढो|सर्च करो|बजाओ)?$", RegexOption.IGNORE_CASE)
        hindiPattern.find(text)?.let { m ->
            val q = m.groupValues[1].replace(Regex("\\s*(चलाओ|खोजो|ढूंढो|सर्च करो|बजाओ)$"), "").trim()
            if (q.isNotEmpty()) return ParsedCommand.YouTubeSearch(q)
        }

        // Handle "search X on YouTube" / "play X on YouTube" / "find X on YouTube"
        val enPattern1 = Regex("(?:search(?: for)?|play|find|watch)\\s+(.+?)\\s+(?:on|in)\\s+(?:youtube|you tube)", RegexOption.IGNORE_CASE)
        enPattern1.find(text)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty()) return ParsedCommand.YouTubeSearch(q)
        }

        // Handle "youtube search X" / "open youtube and search X"
        val enPattern2 = Regex("(?:youtube|you tube)\\s+(?:search(?: for)?|play|find)\\s+(.+)", RegexOption.IGNORE_CASE)
        enPattern2.find(text)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty()) return ParsedCommand.YouTubeSearch(q)
        }

        // If user just said "open youtube", let OpenApp handle it
        if (lower.contains("open youtube") || lower == "youtube" ||
            text.contains("యూట్యూబ్ తెరువు") || text.contains("यूट्यूब खोलो")
        ) {
            return null
        }

        val cleaned = text
            .replace(Regex("(?i)(?:on|in)?\\s*(?:youtube|you tube)"), "")
            .replace(Regex("(?i)\\b(search|play|find|for|open|watch)\\b"), "")
            .replace(Regex("(లో|వెతుకు|పర్|पर|में|चलाओ|खोजो)"), "")
            .trim()
        return if (cleaned.isNotEmpty()) ParsedCommand.YouTubeSearch(cleaned) else null
    }

    private fun parseVolume(text: String, lower: String): ParsedCommand.Volume? {
        val hasVol = lower.contains("volume") || lower.contains("sound") ||
            lower.contains("mute") || lower.contains("unmute") ||
            text.contains("వాల్యూమ్") || text.contains("సౌండ్") ||
            text.contains("आवाज") || text.contains("आवाज़") || text.contains("वॉल्यूम")
        if (!hasVol) return null

        val stream = when {
            lower.contains("ring") || text.contains("రింగ్") || text.contains("रिंग") -> VolumeStream.RING
            lower.contains("alarm") || text.contains("అలారం") || text.contains("अलार्म") -> VolumeStream.ALARM
            else -> VolumeStream.MEDIA
        }

        if (lower.contains("unmute") || text.contains("అన్‌మ్యూట్") || text.contains("अनम्यूट")) {
            return ParsedCommand.Volume(VolumeAction.UNMUTE, stream = stream)
        }
        if (lower.contains("mute") || text.contains("మ్యూట్") || text.contains("म्यूट")) {
            return ParsedCommand.Volume(VolumeAction.MUTE, stream = stream)
        }

        val numMatch = numberRegex.find(text)
        if (numMatch != null) {
            val pct = numMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
            if (pct != null) {
                return ParsedCommand.Volume(VolumeAction.SET, percent = pct, stream = stream)
            }
        }
        if (lower.contains("half") || text.contains("సగం") || text.contains("आधा")) {
            return ParsedCommand.Volume(VolumeAction.SET, percent = 50, stream = stream)
        }
        if (lower.contains("max") || lower.contains("full") || text.contains("ఫుల్") || text.contains("फुल")) {
            return ParsedCommand.Volume(VolumeAction.SET, percent = 100, stream = stream)
        }
        if (lower.contains("up") || lower.contains("increase") || lower.contains("louder") ||
            text.contains("పెంచు") || text.contains("బढ़ाओ") || text.contains("तेज")
        ) {
            return ParsedCommand.Volume(VolumeAction.UP, stream = stream)
        }
        if (lower.contains("down") || lower.contains("decrease") || lower.contains("lower") ||
            text.contains("తగ్గించు") || text.contains("कम करो") || text.contains("घटाओ")
        ) {
            return ParsedCommand.Volume(VolumeAction.DOWN, stream = stream)
        }
        return null
    }

    private fun parseFlashlight(text: String, lower: String): ParsedCommand.Flashlight? {
        val hasFlash = lower.contains("flashlight") || lower.contains("torch") ||
            text.contains("టార్చ్") || text.contains("ఫ్లాష్") ||
            text.contains("टॉर्च") || text.contains("फ्लैश")
        if (!hasFlash) return null

        val off = lower.contains("off") || lower.contains("disable") || lower.contains("stop") ||
            text.contains("ఆఫ్") || text.contains("బంద్") || text.contains("बंद")
        val on = lower.contains("on") || lower.contains("enable") || lower.contains("start") ||
            text.contains("ఆన్") || text.contains("चालू") || text.contains("जलाओ")
        return when {
            off -> ParsedCommand.Flashlight(false)
            on -> ParsedCommand.Flashlight(true)
            else -> ParsedCommand.Flashlight(true)
        }
    }

    private fun parseBrightness(text: String, lower: String): ParsedCommand.Brightness? {
        val hasBright = lower.contains("brightness") || text.contains("బ్రైట్‌నెస్") || text.contains("ब्राइटनेस")
        if (!hasBright) return null
        val pct = numberRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
            ?: when {
                lower.contains("max") || lower.contains("full") -> 100
                lower.contains("half") || lower.contains("medium") -> 50
                lower.contains("low") || lower.contains("dim") -> 20
                lower.contains("high") -> 85
                else -> 60
            }
        return ParsedCommand.Brightness(pct)
    }

    private fun parseSettingsPanel(text: String, lower: String): ParsedCommand.OpenPanel? {
        val hasAction = lower.contains("turn on") || lower.contains("turn off") ||
            lower.contains("enable") || lower.contains("disable") || lower.contains("open") ||
            lower.contains("toggle") || lower.contains("switch") ||
            text.contains("ఆన్") || text.contains("ఆఫ్") || text.contains("తెరువు") ||
            text.contains("चालू") || text.contains("बंद") || text.contains("खोलो")
        if (!hasAction) return null

        return when {
            lower.contains("wifi") || lower.contains("wi-fi") || text.contains("వైఫై") || text.contains("वाईफाई") ->
                ParsedCommand.OpenPanel(SettingsPanel.WIFI)
            lower.contains("bluetooth") || text.contains("బ్లూటూత్") || text.contains("ब्लूटूथ") ->
                ParsedCommand.OpenPanel(SettingsPanel.BLUETOOTH)
            lower.contains("mobile data") || lower.contains("cellular") || lower.contains("hotspot") ||
                text.contains("మొబైల్ డేటా") || text.contains("मोबाइल डेटा") ->
                ParsedCommand.OpenPanel(SettingsPanel.MOBILE_DATA)
            else -> null
        }
    }

    private fun parseTimer(text: String, lower: String): ParsedCommand.SetTimer? {
        val hasTimer = lower.contains("timer") || text.contains("టైమర్") || text.contains("टाइमर")
        if (!hasTimer) return null
        val num = numberRegex.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val seconds = when {
            lower.contains("hour") || lower.contains("hr") || text.contains("గంట") || text.contains("घंट") -> num * 3600
            lower.contains("sec") || text.contains("సెక") || text.contains("सेक") -> num
            else -> num * 60 // default minutes
        }
        return ParsedCommand.SetTimer(seconds.coerceAtLeast(1))
    }

    private fun parseAlarm(text: String, lower: String): ParsedCommand.SetAlarm? {
        val hasAlarm = lower.contains("alarm") || text.contains("అలారం") || text.contains("अलार्म")
        if (!hasAlarm) return null
        val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?", RegexOption.IGNORE_CASE).find(text)
            ?: return null
        var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val mer = timeMatch.groupValues[3].lowercase(Locale.ROOT)
        if (mer.startsWith("p") && hour in 1..11) hour += 12
        if (mer.startsWith("a") && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null
        return ParsedCommand.SetAlarm(hour, minute)
    }

    private fun parseReminder(text: String, lower: String): ParsedCommand.SetReminder? {
        val m = Regex("^(?:set a?\\s*reminder|remind me(?: to)?)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (m != null) {
            return ParsedCommand.SetReminder(m.groupValues[1].trim())
        }
        return null
    }

    private fun parseWhatsAppOrSms(text: String, lower: String): ParsedCommand.PrepareMessage? {
        val waMatch = Regex("(?:send(?: a)?\\s+)?whatsapp\\s+(?:message\\s+)?to\\s+(.+?)\\s+(?:saying|that|:)\\s*(.+)", RegexOption.IGNORE_CASE).find(text)
        if (waMatch != null) {
            return ParsedCommand.PrepareMessage("whatsapp", waMatch.groupValues[1].trim(), waMatch.groupValues[2].trim())
        }
        val smsMatch = Regex("(?:send(?: a)?\\s+)?(?:sms|text|message)\\s+to\\s+(.+?)\\s+(?:saying|that|:)\\s*(.+)", RegexOption.IGNORE_CASE).find(text)
        if (smsMatch != null) {
            val channel = if (lower.contains("whatsapp")) "whatsapp" else "sms"
            return ParsedCommand.PrepareMessage(channel, smsMatch.groupValues[1].trim(), smsMatch.groupValues[2].trim())
        }
        return null
    }

    private fun parseDial(text: String, lower: String): ParsedCommand.Dial? {
        val m = Regex("^(?:call|dial|phone)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (m != null) {
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && !lower.startsWith("call me")) {
                return ParsedCommand.Dial(target)
            }
        }
        return null
    }

    private fun parseMaps(text: String, lower: String): ParsedCommand.NavigateMaps? {
        val m = Regex("(?:navigate to|directions to|take me to|route to|maps to)\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
        if (m != null) {
            return ParsedCommand.NavigateMaps(m.groupValues[1].trim())
        }
        return null
    }

    private fun parseMedia(text: String, lower: String): ParsedCommand.Media? {
        return when {
            lower in listOf("pause", "pause music", "stop music", "pause media") || text.contains("పాజ్") || text.contains("रोको") ->
                ParsedCommand.Media(MediaAction.PAUSE)
            lower in listOf("resume", "resume music", "continue music", "play music") ->
                ParsedCommand.Media(MediaAction.PLAY)
            lower in listOf("next", "next song", "next track", "skip", "skip song") || text.contains("తర్వాత పాట") || text.contains("अगला गाना") ->
                ParsedCommand.Media(MediaAction.NEXT)
            lower in listOf("previous", "previous song", "prev song", "last song") || text.contains("ముందు పాట") || text.contains("पिछला गाना") ->
                ParsedCommand.Media(MediaAction.PREVIOUS)
            else -> null
        }
    }

    private fun parseDeviceInfo(text: String, lower: String): ParsedCommand.DeviceInfo? {
        if (lower.contains("battery") || text.contains("బ్యాటరీ") || text.contains("बैटरी")) {
            return ParsedCommand.DeviceInfo(DeviceInfoType.BATTERY)
        }
        if (lower.contains("what time") || lower.contains("current time") || lower == "time" ||
            lower.contains("tell me the time") || text.contains("సమయం") || text.contains("టైమ్") ||
            text.contains("समय") || text.contains("कितने बजे")
        ) {
            return ParsedCommand.DeviceInfo(DeviceInfoType.TIME)
        }
        if (lower.contains("what date") || lower.contains("today's date") || lower.contains("what day") ||
            lower == "date" || text.contains("తేదీ") || text.contains("తారీఖు") ||
            text.contains("तारीख") || text.contains("आज क्या दिन")
        ) {
            return ParsedCommand.DeviceInfo(DeviceInfoType.DATE)
        }
        return null
    }

    private fun parseWebSearch(text: String, lower: String): ParsedCommand.WebSearch? {
        val m = Regex("^(?:search(?: the web)? for|google|look up)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (m != null) {
            return ParsedCommand.WebSearch(m.groupValues[1].trim())
        }
        return null
    }

    private fun parseOpenApp(text: String, lower: String): ParsedCommand.OpenApp? {
        // English: "open WhatsApp", "launch Chrome"
        Regex("^(?:please\\s+)?(?:open|launch|start)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val name = m.groupValues[1].trim()
                if (name.isNotEmpty() && !name.equals("settings panel", ignoreCase = true)) {
                    return ParsedCommand.OpenApp(name)
                }
            }
        // Telugu: "వాట్సాప్ తెరువు" / "క్రోమ్ ఓపెన్ చేయి"
        Regex("^(.+?)\\s*(?:యాప్\\s*)?(?:తెరువు|ఓపెన్ చేయి|ఓపెన్ చెయ్యి|ఓపెన్|ప్రారంభించు)$")
            .find(text)?.let { m ->
                val name = m.groupValues[1].trim()
                if (name.isNotEmpty()) return ParsedCommand.OpenApp(name)
            }
        // Hindi: "व्हाट्सएप खोलो" / "क्रोम ओपन करो"
        Regex("^(.+?)\\s*(?:ऐप\\s*)?(?:खोलो|खोलें|ओपन करो|चालू करो)$")
            .find(text)?.let { m ->
                val name = m.groupValues[1].trim()
                if (name.isNotEmpty()) return ParsedCommand.OpenApp(name)
            }
        return null
    }
}
