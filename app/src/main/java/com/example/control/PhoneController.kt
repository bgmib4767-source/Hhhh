package com.example.control

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.ai.LocalizedMessages
import com.example.model.AppLaunchCandidate
import com.example.model.JarvisLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class ActionOutcome(
    val ok: Boolean,
    val message: String,
    val disambiguateApps: List<AppLaunchCandidate> = emptyList(),
    val switchedLanguage: JarvisLanguage? = null,
    val saveNoteContent: String? = null
)

/**
 * Executes real Android intents, system controls, launcher app fuzzy search
 * (with Telugu & Hindi aliases), contact lookup, weather briefing, and honest settings-panel fallbacks.
 */
class PhoneController(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Aliases mapping Telugu/Hindi/colloquial names to standard English app names
    private val appAliases = mapOf(
        "వాట్సాప్" to "whatsapp",
        "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp",
        "యూట్యూబ్" to "youtube",
        "यूट्यूब" to "youtube",
        "క్రోమ్" to "chrome",
        "क्रोम" to "chrome",
        "కెమెరా" to "camera",
        "कैमरा" to "camera",
        "మ్యాప్స్" to "maps",
        "मैप्स" to "maps",
        "సెట్టింగ్స్" to "settings",
        "सेटिंग्स" to "settings",
        "కాలిక్యులేటర్" to "calculator",
        "कैलकुलेटर" to "calculator",
        "ఫోటోస్" to "photos",
        "ఫోటోలు" to "photos",
        "फोटो" to "photos",
        "గैलरी" to "gallery",
        "గ్యాలరీ" to "gallery",
        "గూగుల్" to "google",
        "गूगल" to "google",
        "జీమెయిల్" to "gmail",
        "जीमेल" to "gmail",
        "ఇన్‌స్టాగ్రామ్" to "instagram",
        "इंस्टाग्राम" to "instagram",
        "ఫోన్" to "phone",
        "फोन" to "phone",
        "డయలర్" to "phone",
        "క్లాక్" to "clock",
        "अलार्म" to "clock",
        "మెసేజెస్" to "messages",
        "मैसेज" to "messages"
    )

    fun isOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun execute(command: ParsedCommand, language: JarvisLanguage): ActionOutcome {
        return when (command) {
            is ParsedCommand.SwitchLanguage -> ActionOutcome(
                ok = true,
                message = LocalizedMessages.languageSwitched(command.language),
                switchedLanguage = command.language
            )
            is ParsedCommand.OpenApp -> openAppByName(command.appName, language)
            is ParsedCommand.YouTubeSearch -> searchYouTube(command.query, language)
            is ParsedCommand.Volume -> adjustVolume(command, language)
            is ParsedCommand.Media -> controlMedia(command.action, language)
            is ParsedCommand.Flashlight -> setFlashlight(command.enabled, language)
            is ParsedCommand.Brightness -> setBrightness(command.percent, language)
            is ParsedCommand.SetAlarm -> setAlarm(command.hour, command.minute, command.label, language)
            is ParsedCommand.SetTimer -> setTimer(command.seconds, command.label, language)
            is ParsedCommand.SetReminder -> setReminder(command.message, language)
            is ParsedCommand.Dial -> dialContact(command.target, language)
            is ParsedCommand.PrepareMessage -> prepareMessage(command.channel, command.recipient, command.message, language)
            is ParsedCommand.OpenCamera -> openCamera(language)
            is ParsedCommand.NavigateMaps -> navigateMaps(command.destination, language)
            is ParsedCommand.WebSearch -> openWebSearch(command.query, language)
            is ParsedCommand.DeviceInfo -> getDeviceInfo(command.info, language)
            is ParsedCommand.OpenPanel -> openSettingsPanel(command.panel, language)
            is ParsedCommand.SaveNote -> ActionOutcome(
                ok = true,
                message = LocalizedMessages.noteSaved(language),
                saveNoteContent = command.content
            )
            is ParsedCommand.GoodMorning -> ActionOutcome(ok = true, message = "")
        }
    }

    suspend fun executeToolByName(name: String, args: JSONObject, language: JarvisLanguage): JSONObject {
        val outcome = when (name) {
            "open_app" -> openAppByName(args.optString("app_name"), language)
            "youtube_search" -> searchYouTube(args.optString("query"), language)
            "set_volume" -> {
                val action = when (args.optString("action").lowercase(Locale.ROOT)) {
                    "up" -> VolumeAction.UP
                    "down" -> VolumeAction.DOWN
                    "mute" -> VolumeAction.MUTE
                    "unmute" -> VolumeAction.UNMUTE
                    else -> VolumeAction.SET
                }
                val stream = when (args.optString("stream").lowercase(Locale.ROOT)) {
                    "ring" -> VolumeStream.RING
                    "alarm" -> VolumeStream.ALARM
                    else -> VolumeStream.MEDIA
                }
                val pct = if (args.has("percent")) args.optInt("percent", 50) else null
                adjustVolume(ParsedCommand.Volume(action, pct, stream), language)
            }
            "media_control" -> {
                val action = when (args.optString("action").lowercase(Locale.ROOT)) {
                    "pause" -> MediaAction.PAUSE
                    "next" -> MediaAction.NEXT
                    "previous" -> MediaAction.PREVIOUS
                    else -> MediaAction.PLAY
                }
                controlMedia(action, language)
            }
            "set_flashlight" -> setFlashlight(args.optBoolean("enabled", true), language)
            "set_brightness" -> setBrightness(args.optInt("percent", 50), language)
            "set_alarm" -> setAlarm(args.optInt("hour", 7), args.optInt("minute", 0), args.optString("label", "JARVIS Alarm"), language)
            "set_timer" -> setTimer(args.optInt("seconds", 60), args.optString("label", "JARVIS Timer"), language)
            "dial_contact" -> dialContact(args.optString("target"), language)
            "prepare_message" -> prepareMessage(
                args.optString("channel", "sms"),
                args.optString("recipient"),
                args.optString("message"),
                language
            )
            "open_settings_panel" -> {
                val panel = when (args.optString("panel").lowercase(Locale.ROOT)) {
                    "bluetooth" -> SettingsPanel.BLUETOOTH
                    "mobile_data" -> SettingsPanel.MOBILE_DATA
                    else -> SettingsPanel.WIFI
                }
                openSettingsPanel(panel, language)
            }
            "navigate_maps" -> navigateMaps(args.optString("destination"), language)
            "get_device_status" -> {
                val info = when (args.optString("info").lowercase(Locale.ROOT)) {
                    "battery" -> DeviceInfoType.BATTERY
                    "date" -> DeviceInfoType.DATE
                    else -> DeviceInfoType.TIME
                }
                getDeviceInfo(info, language)
            }
            "open_camera" -> openCamera(language)
            "switch_language" -> {
                val lang = JarvisLanguage.fromCode(args.optString("language_code"))
                ActionOutcome(true, LocalizedMessages.languageSwitched(lang), switchedLanguage = lang)
            }
            "save_voice_note" -> {
                val content = args.optString("content")
                ActionOutcome(true, LocalizedMessages.noteSaved(language), saveNoteContent = content)
            }
            else -> ActionOutcome(false, "Unknown tool: $name")
        }

        return JSONObject().apply {
            put("ok", outcome.ok)
            put("message", outcome.message)
            outcome.switchedLanguage?.let { put("switched_language", it.code) }
            outcome.saveNoteContent?.let { put("saved_note", it) }
        }
    }

    fun launchPackage(packageName: String, label: String, language: JarvisLanguage): ActionOutcome {
        val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return ActionOutcome(false, "Could not launch $label.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Opening $label."
                JarvisLanguage.TELUGU -> "$label తెరుస్తున్నాను."
                JarvisLanguage.HINDI -> "$label खोल रहा हूँ।"
            }
            ActionOutcome(true, msg)
        } catch (_: Exception) {
            ActionOutcome(false, "Android blocked opening $label.")
        }
    }

    private fun openAppByName(rawName: String, language: JarvisLanguage): ActionOutcome {
        val cleaned = rawName.trim()
        val normalized = (appAliases[cleaned] ?: appAliases[cleaned.lowercase(Locale.ROOT)] ?: cleaned)
            .lowercase(Locale.ROOT)

        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val scored = apps.mapNotNull { info ->
            val label = info.loadLabel(pm)?.toString().orEmpty()
            val pkg = info.activityInfo.packageName
            val score = fuzzyMatchScore(normalized, label.lowercase(Locale.ROOT), pkg.lowercase(Locale.ROOT))
            if (score > 0) Triple(score, label, pkg) else null
        }.distinctBy { it.third }
            .sortedByDescending { it.first }

        if (scored.isEmpty()) {
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "I could not find an app named $cleaned."
                JarvisLanguage.TELUGU -> "$cleaned అనే యాప్ కనిపించలేదు."
                JarvisLanguage.HINDI -> "$cleaned नाम का ऐप नहीं मिला।"
            }
            return ActionOutcome(false, msg)
        }

        val bestScore = scored.first().first
        val topMatches = scored.filter { it.first == bestScore && bestScore < 100 }
        if (topMatches.size > 1 && bestScore < 95) {
            val candidates = topMatches.take(4).map { AppLaunchCandidate(it.second, it.third) }
            val names = candidates.joinToString(", ") { it.label }
            return ActionOutcome(
                ok = false,
                message = LocalizedMessages.whichAppMatches(language, names),
                disambiguateApps = candidates
            )
        }

        val target = scored.first()
        return launchPackage(target.third, target.second, language)
    }

    private fun fuzzyMatchScore(query: String, label: String, pkg: String): Int {
        if (query.isBlank()) return 0
        val compactQ = query.replace(Regex("[^a-z0-9]"), "")
        val compactL = label.replace(Regex("[^a-z0-9]"), "")
        return when {
            label == query || compactL == compactQ -> 100
            label.startsWith(query) -> 90
            label.contains(query) -> 80
            compactQ.length >= 3 && pkg.contains(compactQ) -> 70
            compactQ.length >= 3 && levenshtein(compactQ, compactL) <= 2 -> 60
            else -> 0
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    private fun searchYouTube(query: String, language: JarvisLanguage): ActionOutcome {
        val clean = query.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val searchUrl = Uri.parse("https://www.youtube.com/results?search_query=$encoded")

        val appIntent = Intent(Intent.ACTION_VIEW, searchUrl).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackIntent = Intent(Intent.ACTION_VIEW, searchUrl).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = runCatching {
            appContext.startActivity(appIntent)
            true
        }.getOrElse {
            runCatching {
                appContext.startActivity(fallbackIntent)
                true
            }.getOrDefault(false)
        }

        if (!launched) {
            return ActionOutcome(false, "Could not open YouTube search for $clean.")
        }
        val msg = when (language) {
            JarvisLanguage.ENGLISH -> "Searching YouTube for $clean."
            JarvisLanguage.TELUGU -> "YouTube లో $clean వెతుకుతున్నాను."
            JarvisLanguage.HINDI -> "YouTube पर $clean खोज रहा हूँ।"
        }
        return ActionOutcome(true, msg)
    }

    private fun adjustVolume(cmd: ParsedCommand.Volume, language: JarvisLanguage): ActionOutcome {
        val streamType = when (cmd.stream) {
            VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
            VolumeStream.RING -> AudioManager.STREAM_RING
            VolumeStream.ALARM -> AudioManager.STREAM_ALARM
        }
        val label = when (cmd.stream) {
            VolumeStream.MEDIA -> "media"
            VolumeStream.RING -> "ring"
            VolumeStream.ALARM -> "alarm"
        }

        return try {
            when (cmd.action) {
                VolumeAction.UP -> {
                    audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    ActionOutcome(true, formatVolumeMsg(language, "$label volume increased."))
                }
                VolumeAction.DOWN -> {
                    audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    ActionOutcome(true, formatVolumeMsg(language, "$label volume decreased."))
                }
                VolumeAction.MUTE -> {
                    audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    ActionOutcome(true, formatVolumeMsg(language, "$label volume muted."))
                }
                VolumeAction.UNMUTE -> {
                    audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    ActionOutcome(true, formatVolumeMsg(language, "$label volume unmuted."))
                }
                VolumeAction.SET -> {
                    val pct = (cmd.percent ?: 50).coerceIn(0, 100)
                    val maxVol = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
                    val targetVol = ((pct / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
                    audioManager.setStreamVolume(streamType, targetVol, AudioManager.FLAG_SHOW_UI)
                    val msg = when (language) {
                        JarvisLanguage.ENGLISH -> "Set $label volume to $pct percent."
                        JarvisLanguage.TELUGU -> "$label వాల్యూమ్ $pct శాతానికి సెట్ చేశాను."
                        JarvisLanguage.HINDI -> "$label वॉल्यूम $pct प्रतिशत सेट कर दिया।"
                    }
                    ActionOutcome(true, msg)
                }
            }
        } catch (_: SecurityException) {
            ActionOutcome(false, "Android blocked changing $label volume. Check Do Not Disturb settings.")
        }
    }

    private fun formatVolumeMsg(language: JarvisLanguage, en: String): String = when (language) {
        JarvisLanguage.ENGLISH -> en
        JarvisLanguage.TELUGU -> when {
            en.contains("increased") -> "వాల్యూమ్ పెంచాను."
            en.contains("decreased") -> "వాల్యూమ్ తగ్గించాను."
            en.contains("unmuted") -> "అన్‌మ్యూట్ చేశాను."
            else -> "మ్యూట్ చేశాను."
        }
        JarvisLanguage.HINDI -> when {
            en.contains("increased") -> "वॉल्यूम बढ़ा दिया।"
            en.contains("decreased") -> "वॉल्यूम कम कर दिया।"
            en.contains("unmuted") -> "अनम्यूट कर दिया।"
            else -> "म्यूट कर दिया।"
        }
    }

    private fun controlMedia(action: MediaAction, language: JarvisLanguage): ActionOutcome {
        val keyCode = when (action) {
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        return try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            val label = action.name.lowercase(Locale.ROOT)
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Media $label."
                JarvisLanguage.TELUGU -> "మీడియా $label."
                JarvisLanguage.HINDI -> "मीडिया $label."
            }
            ActionOutcome(true, msg)
        } catch (_: Exception) {
            ActionOutcome(false, "No active media player responded.")
        }
    }

    private fun setFlashlight(enabled: Boolean, language: JarvisLanguage): ActionOutcome {
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionOutcome(false, "No flashlight found on this device.")

            cameraManager.setTorchMode(cameraId, enabled)
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> if (enabled) "Flashlight on." else "Flashlight off."
                JarvisLanguage.TELUGU -> if (enabled) "టార్చ్ ఆన్ చేశాను." else "టార్చ్ ఆఫ్ చేశాను."
                JarvisLanguage.HINDI -> if (enabled) "टॉर्च चालू कर दी।" else "टॉर्च बंद कर दी।"
            }
            ActionOutcome(true, msg)
        } catch (_: Exception) {
            ActionOutcome(false, "Could not toggle flashlight right now.")
        }
    }

    private fun setBrightness(percent: Int, language: JarvisLanguage): ActionOutcome {
        if (!Settings.System.canWrite(appContext)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(intent) }
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Please allow Modify system settings so I can adjust brightness. Opening settings."
                JarvisLanguage.TELUGU -> "బ్రైట్‌నెస్ మార్చడానికి Modify system settings అనుమతి ఇవ్వండి."
                JarvisLanguage.HINDI -> "ब्राइटनेस बदलने के लिए Modify system settings की अनुमति दें।"
            }
            return ActionOutcome(false, msg)
        }

        val clamped = percent.coerceIn(0, 100)
        val rawValue = ((clamped / 100f) * 255f).roundToInt().coerceIn(5, 255)
        return try {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, rawValue)
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Brightness set to $clamped percent."
                JarvisLanguage.TELUGU -> "బ్రైట్‌నెస్ $clamped శాతానికి సెట్ చేశాను."
                JarvisLanguage.HINDI -> "ब्राइटनेस $clamped प्रतिशत सेट कर दी।"
            }
            ActionOutcome(true, msg)
        } catch (_: Exception) {
            ActionOutcome(false, "Could not change brightness.")
        }
    }

    private fun setAlarm(hour: Int, minute: Int, label: String, language: JarvisLanguage): ActionOutcome {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Setting alarm for $formatted."
                JarvisLanguage.TELUGU -> "$formatted కి అలారం సెట్ చేస్తున్నాను."
                JarvisLanguage.HINDI -> "$formatted के लिए अलार्म सेट कर रहा हूँ।"
            }
            ActionOutcome(true, msg)
        } else {
            ActionOutcome(false, "No Clock app found to set an alarm.")
        }
    }

    private fun setTimer(seconds: Int, label: String, language: JarvisLanguage): ActionOutcome {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            val readable = if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} minutes" else "$seconds seconds"
            ActionOutcome(true, "Setting timer for $readable.")
        } else {
            ActionOutcome(false, "No Clock app found to set a timer.")
        }
    }

    private fun setReminder(message: String, language: JarvisLanguage): ActionOutcome {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = Uri.parse("content://com.android.calendar/events")
            putExtra("title", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            ActionOutcome(true, "Opening calendar to save reminder: $message.")
        } else {
            setTimer(3600, message, language)
        }
    }

    private fun lookupPhoneNumber(query: String): String? {
        val digits = query.filter { it.isDigit() || it == '+' }
        if (digits.length >= 6 && digits.length >= query.replace(" ", "").length - 2) {
            return digits
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return null

        return try {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(1) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun dialContact(target: String, language: JarvisLanguage): ActionOutcome {
        val number = lookupPhoneNumber(target)
        val uri = if (number != null) Uri.parse("tel:$number") else Uri.parse("tel:")
        val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            val msg = if (number != null) {
                when (language) {
                    JarvisLanguage.ENGLISH -> "Opening dialer for $target."
                    JarvisLanguage.TELUGU -> "$target కోసం డయలర్ తెరుస్తున్నాను."
                    JarvisLanguage.HINDI -> "$target के लिए डायलर खोल रहा हूँ।"
                }
            } else {
                "Contact number not found. Opening the dialer so you can choose $target."
            }
            ActionOutcome(true, msg)
        } else {
            ActionOutcome(false, "Could not open the dialer.")
        }
    }

    private fun prepareMessage(
        channel: String,
        recipient: String,
        message: String,
        language: JarvisLanguage
    ): ActionOutcome {
        val isWhatsApp = channel.equals("whatsapp", ignoreCase = true)
        val number = if (recipient.isNotBlank()) lookupPhoneNumber(recipient) else null
        val encodedMsg = URLEncoder.encode(message, "UTF-8")

        return if (isWhatsApp) {
            val waUrl = if (number != null) {
                val cleanNum = number.filter { it.isDigit() }
                "https://api.whatsapp.com/send?phone=$cleanNum&text=$encodedMsg"
            } else {
                "https://api.whatsapp.com/send?text=$encodedMsg"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
                ActionOutcome(true, "WhatsApp message prepared. Please review and press send.")
            } else {
                ActionOutcome(false, "Could not open WhatsApp.")
            }
        } else {
            val smsUri = if (number != null) Uri.parse("smsto:$number") else Uri.parse("smsto:")
            val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
                ActionOutcome(true, "SMS prepared. Please review and press send.")
            } else {
                ActionOutcome(false, "Could not open SMS app.")
            }
        }
    }

    private fun openCamera(language: JarvisLanguage): ActionOutcome {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            val msg = when (language) {
                JarvisLanguage.ENGLISH -> "Opening camera."
                JarvisLanguage.TELUGU -> "కెమెరా తెరుస్తున్నాను."
                JarvisLanguage.HINDI -> "कैमरा खोल रहा हूँ।"
            }
            ActionOutcome(true, msg)
        } else {
            ActionOutcome(false, "Could not open the camera app.")
        }
    }

    private fun navigateMaps(destination: String, language: JarvisLanguage): ActionOutcome {
        val encoded = URLEncoder.encode(destination, "UTF-8")
        val uri = Uri.parse("google.navigation:q=$encoded")
        val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val ok = runCatching { appContext.startActivity(mapsIntent); true }
            .getOrElse { runCatching { appContext.startActivity(webIntent); true }.getOrDefault(false) }
        return if (ok) {
            ActionOutcome(true, "Opening Maps navigation to $destination.")
        } else {
            ActionOutcome(false, "Could not open Maps.")
        }
    }

    private fun openWebSearch(query: String, language: JarvisLanguage): ActionOutcome {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) {
            ActionOutcome(true, "Searching the web for $query.")
        } else {
            ActionOutcome(false, "Could not open browser.")
        }
    }

    fun readBatteryPercent(): Int {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else -1
    }

    private fun getDeviceInfo(info: DeviceInfoType, language: JarvisLanguage): ActionOutcome {
        return when (info) {
            DeviceInfoType.BATTERY -> {
                val pct = readBatteryPercent()
                val msg = if (pct < 0) {
                    "Battery level is unavailable."
                } else when (language) {
                    JarvisLanguage.ENGLISH -> "Battery is at $pct percent."
                    JarvisLanguage.TELUGU -> "బ్యాటరీ $pct శాతం ఉంది."
                    JarvisLanguage.HINDI -> "बैटरी $pct प्रतिशत है।"
                }
                ActionOutcome(pct >= 0, msg)
            }
            DeviceInfoType.TIME -> {
                val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                val msg = when (language) {
                    JarvisLanguage.ENGLISH -> "It is $formatted."
                    JarvisLanguage.TELUGU -> "ఇప్పుడు సమయం $formatted."
                    JarvisLanguage.HINDI -> "अभी $formatted बजे हैं।"
                }
                ActionOutcome(true, msg)
            }
            DeviceInfoType.DATE -> {
                val formatted = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())
                val msg = when (language) {
                    JarvisLanguage.ENGLISH -> "Today is $formatted."
                    JarvisLanguage.TELUGU -> "ఈరోజు $formatted."
                    JarvisLanguage.HINDI -> "आज $formatted है।"
                }
                ActionOutcome(true, msg)
            }
        }
    }

    private fun openSettingsPanel(panel: SettingsPanel, language: JarvisLanguage): ActionOutcome {
        val action = when (panel) {
            SettingsPanel.WIFI -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_WIFI
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            SettingsPanel.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPanel.MOBILE_DATA -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_DATA_ROAMING_SETTINGS
            }
        }
        val label = when (panel) {
            SettingsPanel.WIFI -> "Wi-Fi"
            SettingsPanel.BLUETOOTH -> "Bluetooth"
            SettingsPanel.MOBILE_DATA -> "mobile data"
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
        return ActionOutcome(false, LocalizedMessages.cannotToggleSetting(language, label))
    }

    suspend fun buildGoodMorningBriefing(city: String, language: JarvisLanguage): String {
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val date = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())
        val battery = readBatteryPercent()
        val weatherLine = if (isOnline()) fetchWeatherSummary(city) else null

        val batteryPart = if (battery >= 0) "$battery percent battery" else "battery level ready"
        return when (language) {
            JarvisLanguage.ENGLISH -> buildString {
                append("Good morning. It is $time on $date. ")
                if (weatherLine != null) append("$weatherLine ")
                append("Your phone is at $batteryPart.")
            }
            JarvisLanguage.TELUGU -> buildString {
                append("శుభోదయం. ఇప్పుడు సమయం $time, $date. ")
                if (weatherLine != null) append("$weatherLine ")
                append("మీ ఫోన్ బ్యాటరీ $battery శాతం.")
            }
            JarvisLanguage.HINDI -> buildString {
                append("सुप्रभात। अभी $time हैं, $date। ")
                if (weatherLine != null) append("$weatherLine ")
                append("आपकी बैटरी $battery प्रतिशत है।")
            }
        }
    }

    private suspend fun fetchWeatherSummary(city: String): String? = withContext(Dispatchers.IO) {
        if (city.isBlank()) return@withContext null
        try {
            val encodedCity = URLEncoder.encode(city.trim(), "UTF-8")
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&format=json")
                .build()
            val (lat, lon, resolvedName) = httpClient.newCall(geoReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val first = JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("results")?.optJSONObject(0) ?: return@withContext null
                Triple(first.getDouble("latitude"), first.getDouble("longitude"), first.optString("name", city))
            }

            val wxReq = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code")
                .build()
            httpClient.newCall(wxReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val current = JSONObject(resp.body?.string().orEmpty()).optJSONObject("current")
                    ?: return@withContext null
                val temp = current.optDouble("temperature_2m").roundToInt()
                "In $resolvedName it is $temp degrees Celsius."
            }
        } catch (_: Exception) {
            null
        }
    }
}
