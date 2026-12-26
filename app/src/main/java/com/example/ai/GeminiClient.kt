package com.example.ai

import com.example.model.ChatTurn
import com.example.model.GeminiModelOption
import com.example.model.JarvisLanguage
import com.example.model.JarvisSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class ToolCallSpec(
    val name: String,
    val args: JSONObject,
    val originalModelParts: JSONArray
)

sealed interface GeminiError {
    data object MissingKey : GeminiError
    data object InvalidKey : GeminiError
    data object RateLimited : GeminiError
    data object NoInternet : GeminiError
    data object Timeout : GeminiError
    data class HttpError(val code: Int, val detail: String) : GeminiError
    data class Unknown(val message: String) : GeminiError
}

sealed interface GeminiResult {
    data class Success(val fullText: String) : GeminiResult
    data class Failure(val error: GeminiError) : GeminiResult
}

data class KeyTestResult(
    val ok: Boolean,
    val message: String,
    val models: List<GeminiModelOption> = emptyList(),
    val error: GeminiError? = null
)

/**
 * Pure OkHttp SSE client for Gemini REST API v1beta.
 * Sends API key exclusively via x-goog-api-key header, never logs keys,
 * never validates by prefix or length (supports "AQ." keys),
 * preserves previous model parts verbatim (including thoughtSignature) across tool calls,
 * falls back cleanly on 404 model errors, and handles Google Search grounding separately
 * if the API rejects combining google_search with function_declarations.
 */
class GeminiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedModels: List<GeminiModelOption> = emptyList()

    suspend fun fetchModels(apiKey: String): Result<List<GeminiModelOption>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("missing_key"))
        val request = Request.Builder()
            .url("${BASE_URL}models")
            .header(API_KEY_HEADER, apiKey)
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP ${response.code}"))
                }
                val parsed = parseModelsResponse(body)
                if (parsed.isNotEmpty()) {
                    cachedModels = parsed
                }
                Result.success(parsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testApiKey(apiKey: String): KeyTestResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext KeyTestResult(false, "Enter an API key first.", error = GeminiError.MissingKey)
        }
        val request = Request.Builder()
            .url("${BASE_URL}models")
            .header(API_KEY_HEADER, apiKey)
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when (response.code) {
                    in 200..299 -> {
                        val models = parseModelsResponse(body)
                        if (models.isNotEmpty()) cachedModels = models
                        KeyTestResult(
                            ok = true,
                            message = "Key verified · ${models.size} models available.",
                            models = models
                        )
                    }
                    401, 403 -> KeyTestResult(
                        ok = false,
                        message = "Key rejected (${response.code}). Check the key in Google AI Studio.",
                        error = GeminiError.InvalidKey
                    )
                    429 -> KeyTestResult(
                        ok = false,
                        message = "Rate limit reached (429). Key exists, try again shortly.",
                        error = GeminiError.RateLimited
                    )
                    else -> KeyTestResult(
                        ok = false,
                        message = "Server returned HTTP ${response.code}.",
                        error = GeminiError.HttpError(response.code, extractErrorMessage(body))
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: UnknownHostException) {
            KeyTestResult(false, "No internet connection.", error = GeminiError.NoInternet)
        } catch (_: SocketTimeoutException) {
            KeyTestResult(false, "Connection timed out.", error = GeminiError.Timeout)
        } catch (e: IOException) {
            KeyTestResult(false, "Network error: ${e.message ?: "unreachable"}", error = GeminiError.NoInternet)
        }
    }

    suspend fun streamReplyWithTools(
        apiKey: String,
        preferredModelId: String,
        language: JarvisLanguage,
        history: List<ChatTurn>,
        userMessage: String,
        onSentenceReady: suspend (String) -> Unit,
        onPartialText: (String) -> Unit,
        onExecuteTool: suspend (name: String, args: JSONObject) -> JSONObject
    ): GeminiResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext GeminiResult.Failure(GeminiError.MissingKey)

        val contents = JSONArray()
        // Keep last 10 turns as context
        history.takeLast(10).forEach { turn ->
            contents.put(
                JSONObject().apply {
                    put("role", if (turn.role == "user") "user" else "model")
                    put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                }
            )
        }
        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            }
        )

        var activeModel = preferredModelId.ifBlank { JarvisSettings.DEFAULT_FAST_MODEL }
        var includeThinkingLow = true
        var includeCombinedGrounding = true
        var modelFallbackTried = false
        var retriesLeft = 1

        val fullAccum = StringBuilder()
        var toolRounds = 0

        while (toolRounds < 4) {
            val payload = buildGeneratePayload(
                contents = contents,
                language = language,
                includeThinkingLow = includeThinkingLow,
                includeCombinedGrounding = includeCombinedGrounding
            )

            val turnResult = executeStreamRequest(
                apiKey = apiKey,
                modelId = activeModel,
                payload = payload,
                emitSentences = true,
                onSentenceReady = onSentenceReady,
                onPartialText = { partial ->
                    onPartialText((fullAccum.toString() + partial).trim())
                }
            )

            when (turnResult) {
                is StreamTurnResult.Done -> {
                    val toolCall = turnResult.toolCall
                    if (toolCall == null) {
                        fullAccum.append(turnResult.text)
                        return@withContext GeminiResult.Success(fullAccum.toString().trim())
                    }

                    // Preserve exact model parts array verbatim (including thoughtSignature)
                    contents.put(
                        JSONObject().apply {
                            put("role", "model")
                            put("parts", toolCall.originalModelParts)
                        }
                    )

                    val toolOutput: JSONObject = if (toolCall.name == "web_search") {
                        val query = toolCall.args.optString("query", userMessage)
                        runGroundedWebSearch(apiKey, activeModel, language, query)
                    } else {
                        onExecuteTool(toolCall.name, toolCall.args)
                    }

                    contents.put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "parts",
                                JSONArray().put(
                                    JSONObject().put(
                                        "functionResponse",
                                        JSONObject().apply {
                                            put("name", toolCall.name)
                                            put("response", toolOutput)
                                        }
                                    )
                                )
                            )
                        }
                    )
                    toolRounds++
                }

                is StreamTurnResult.HttpFailure -> {
                    val code = turnResult.code
                    val msg = turnResult.message

                    // Handle API rejecting combining google_search with function_declarations
                    if (code == 400 && includeCombinedGrounding &&
                        (msg.contains("google_search", ignoreCase = true) ||
                            msg.contains("tool", ignoreCase = true) ||
                            msg.contains("multiple", ignoreCase = true) ||
                            msg.contains("search", ignoreCase = true))
                    ) {
                        includeCombinedGrounding = false
                        continue
                    }

                    // Handle model not supporting thinkingLevel
                    if (code == 400 && includeThinkingLow &&
                        msg.contains("thinking", ignoreCase = true)
                    ) {
                        includeThinkingLow = false
                        continue
                    }

                    // Handle 404 model fallback
                    if (code == 404 && !modelFallbackTried) {
                        modelFallbackTried = true
                        val fallback = pickFallbackModel(apiKey, activeModel)
                        if (fallback != null && fallback != activeModel) {
                            activeModel = fallback
                            continue
                        }
                    }

                    return@withContext GeminiResult.Failure(
                        when (code) {
                            401, 403 -> GeminiError.InvalidKey
                            429 -> GeminiError.RateLimited
                            else -> GeminiError.HttpError(code, msg)
                        }
                    )
                }

                is StreamTurnResult.NetworkFailure -> {
                    if (retriesLeft > 0) {
                        retriesLeft--
                        continue
                    }
                    return@withContext GeminiResult.Failure(turnResult.error)
                }
            }
        }

        return@withContext GeminiResult.Success(fullAccum.toString().trim())
    }

    private suspend fun runGroundedWebSearch(
        apiKey: String,
        modelId: String,
        language: JarvisLanguage,
        query: String
    ): JSONObject {
        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Answer concisely in ${language.systemPromptName} with up-to-date grounded facts. No markdown or emojis."
                        )
                    )
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", query)))
                    }
                )
            )
            put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            put("generationConfig", JSONObject().put("temperature", 0.3))
        }

        val request = Request.Builder()
            .url("${BASE_URL}models/$modelId:generateContent")
            .header(API_KEY_HEADER, apiKey)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        return try {
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    JSONObject().put("ok", false).put("error", "Search failed (${resp.code})")
                } else {
                    val json = JSONObject(body)
                    val text = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        .orEmpty()
                    JSONObject().put("ok", true).put("result", text.ifBlank { "No results found." })
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            JSONObject().put("ok", false).put("error", "Network error while searching.")
        }
    }

    private suspend fun pickFallbackModel(apiKey: String, failedModel: String): String? {
        val models = cachedModels.ifEmpty {
            fetchModels(apiKey).getOrNull().orEmpty()
        }
        return models.firstOrNull { it.id != failedModel && it.id.contains("flash-lite", ignoreCase = true) }?.id
            ?: models.firstOrNull { it.id != failedModel && it.id.contains("flash", ignoreCase = true) }?.id
            ?: models.firstOrNull { it.id != failedModel }?.id
            ?: "gemini-2.5-flash".takeIf { failedModel != "gemini-2.5-flash" }
    }

    private sealed interface StreamTurnResult {
        data class Done(val text: String, val toolCall: ToolCallSpec?) : StreamTurnResult
        data class HttpFailure(val code: Int, val message: String) : StreamTurnResult
        data class NetworkFailure(val error: GeminiError) : StreamTurnResult
    }

    private suspend fun executeStreamRequest(
        apiKey: String,
        modelId: String,
        payload: JSONObject,
        emitSentences: Boolean,
        onSentenceReady: suspend (String) -> Unit,
        onPartialText: (String) -> Unit
    ): StreamTurnResult {
        val request = Request.Builder()
            .url("${BASE_URL}models/$modelId:streamGenerateContent?alt=sse")
            .header(API_KEY_HEADER, apiKey)
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    return StreamTurnResult.HttpFailure(response.code, extractErrorMessage(errBody))
                }

                val source = response.body?.source()
                    ?: return StreamTurnResult.NetworkFailure(GeminiError.Unknown("Empty response"))

                val fullText = StringBuilder()
                val sentenceBuf = StringBuilder()
                val accumulatedParts = JSONArray()
                var detectedToolName: String? = null
                var detectedToolArgs: JSONObject? = null

                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue

                    val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    val candidate = chunk.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                    val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: continue

                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        // Keep raw part intact including thoughtSignature
                        accumulatedParts.put(JSONObject(part.toString()))

                        val fc = part.optJSONObject("functionCall")
                        if (fc != null && detectedToolName == null) {
                            detectedToolName = fc.optString("name").takeIf { it.isNotBlank() }
                            detectedToolArgs = fc.optJSONObject("args") ?: JSONObject()
                        }

                        val isThought = part.optBoolean("thought", false)
                        val txt = part.optString("text", "")
                        if (!isThought && txt.isNotEmpty()) {
                            fullText.append(txt)
                            sentenceBuf.append(txt)
                            onPartialText(fullText.toString())

                            if (emitSentences) {
                                flushCompleteSentences(sentenceBuf, onSentenceReady)
                            }
                        }
                    }
                }

                val toolCall = if (detectedToolName != null) {
                    ToolCallSpec(
                        name = detectedToolName,
                        args = detectedToolArgs ?: JSONObject(),
                        originalModelParts = accumulatedParts
                    )
                } else {
                    val trailing = sentenceBuf.toString().trim()
                    if (emitSentences && trailing.isNotEmpty()) {
                        onSentenceReady(stripMarkdownAndEmoji(trailing))
                    }
                    null
                }

                StreamTurnResult.Done(stripMarkdownAndEmoji(fullText.toString()), toolCall)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: UnknownHostException) {
            StreamTurnResult.NetworkFailure(GeminiError.NoInternet)
        } catch (_: SocketTimeoutException) {
            StreamTurnResult.NetworkFailure(GeminiError.Timeout)
        } catch (e: IOException) {
            StreamTurnResult.NetworkFailure(GeminiError.NoInternet)
        } catch (e: Exception) {
            StreamTurnResult.NetworkFailure(GeminiError.Unknown(e.message ?: "error"))
        }
    }

    private suspend fun flushCompleteSentences(
        buffer: StringBuilder,
        onSentenceReady: suspend (String) -> Unit
    ) {
        while (true) {
            val content = buffer.toString()
            val boundary = findSentenceBoundary(content)
            if (boundary < 0) break
            val sentence = stripMarkdownAndEmoji(content.substring(0, boundary + 1).trim())
            buffer.delete(0, boundary + 1)
            if (sentence.isNotEmpty()) {
                onSentenceReady(sentence)
            }
        }
    }

    internal fun findSentenceBoundary(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '।' || ch == '\n') {
                // Avoid splitting tiny decimals like "3.5"
                if (ch == '.' && i > 0 && i + 1 < text.length && text[i - 1].isDigit() && text[i + 1].isDigit()) {
                    continue
                }
                if (i >= 12) return i
            }
        }
        return -1
    }

    private fun stripMarkdownAndEmoji(raw: String): String {
        return raw
            .replace(Regex("[*_`#~>]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun buildGeneratePayload(
        contents: JSONArray,
        language: JarvisLanguage,
        includeThinkingLow: Boolean,
        includeCombinedGrounding: Boolean
    ): JSONObject {
        val systemText = buildString {
            append(SYSTEM_INSTRUCTION)
            append("\nSelected language: ${language.systemPromptName} (${language.code}).")
        }

        val tools = JSONArray()
        tools.put(JSONObject().put("functionDeclarations", buildFunctionDeclarations()))
        if (includeCombinedGrounding) {
            tools.put(JSONObject().put("google_search", JSONObject()))
        }

        val genConfig = JSONObject().apply {
            put("temperature", 0.45)
            put("maxOutputTokens", 400)
            if (includeThinkingLow) {
                put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
            }
        }

        return JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText)))
            )
            put("contents", contents)
            put("tools", tools)
            put("generationConfig", genConfig)
        }
    }

    private fun buildFunctionDeclarations(): JSONArray = JSONArray().apply {
        put(
            fnDecl(
                name = "open_app",
                description = "Open an installed Android app by name.",
                props = JSONObject().put("app_name", strProp("App name to launch")),
                required = listOf("app_name")
            )
        )
        put(
            fnDecl(
                name = "youtube_search",
                description = "Search or play a video/song on YouTube.",
                props = JSONObject().put("query", strProp("Search query for YouTube")),
                required = listOf("query")
            )
        )
        put(
            fnDecl(
                name = "set_volume",
                description = "Adjust media, ring, or alarm volume.",
                props = JSONObject()
                    .put("action", strProp("up, down, mute, unmute, or set"))
                    .put("percent", JSONObject().put("type", "INTEGER").put("description", "0 to 100 when action is set"))
                    .put("stream", strProp("media, ring, or alarm")),
                required = listOf("action")
            )
        )
        put(
            fnDecl(
                name = "media_control",
                description = "Control media playback: play, pause, next, previous.",
                props = JSONObject().put("action", strProp("play, pause, next, or previous")),
                required = listOf("action")
            )
        )
        put(
            fnDecl(
                name = "set_flashlight",
                description = "Turn the camera flashlight on or off.",
                props = JSONObject().put("enabled", JSONObject().put("type", "BOOLEAN").put("description", "true for on, false for off")),
                required = listOf("enabled")
            )
        )
        put(
            fnDecl(
                name = "set_brightness",
                description = "Set screen brightness percentage 0 to 100.",
                props = JSONObject().put("percent", JSONObject().put("type", "INTEGER").put("description", "Brightness 0 to 100")),
                required = listOf("percent")
            )
        )
        put(
            fnDecl(
                name = "set_alarm",
                description = "Set an alarm using the Clock app.",
                props = JSONObject()
                    .put("hour", JSONObject().put("type", "INTEGER").put("description", "24-hour 0-23"))
                    .put("minute", JSONObject().put("type", "INTEGER").put("description", "Minute 0-59"))
                    .put("label", strProp("Optional alarm label")),
                required = listOf("hour", "minute")
            )
        )
        put(
            fnDecl(
                name = "set_timer",
                description = "Set a countdown timer.",
                props = JSONObject()
                    .put("seconds", JSONObject().put("type", "INTEGER").put("description", "Duration in seconds"))
                    .put("label", strProp("Optional timer label")),
                required = listOf("seconds")
            )
        )
        put(
            fnDecl(
                name = "dial_contact",
                description = "Open the phone dialer with a contact or number.",
                props = JSONObject().put("target", strProp("Contact name or phone number")),
                required = listOf("target")
            )
        )
        put(
            fnDecl(
                name = "prepare_message",
                description = "Prepare a WhatsApp or SMS message for the user to review and send.",
                props = JSONObject()
                    .put("channel", strProp("whatsapp or sms"))
                    .put("recipient", strProp("Contact name or phone number"))
                    .put("message", strProp("Message text")),
                required = listOf("channel", "message")
            )
        )
        put(
            fnDecl(
                name = "open_settings_panel",
                description = "Open system settings panel for wifi, bluetooth, or mobile_data.",
                props = JSONObject().put("panel", strProp("wifi, bluetooth, or mobile_data")),
                required = listOf("panel")
            )
        )
        put(
            fnDecl(
                name = "navigate_maps",
                description = "Open Maps navigation to a destination.",
                props = JSONObject().put("destination", strProp("Place or address")),
                required = listOf("destination")
            )
        )
        put(
            fnDecl(
                name = "get_device_status",
                description = "Get battery level, current time, or current date.",
                props = JSONObject().put("info", strProp("battery, time, or date")),
                required = listOf("info")
            )
        )
        put(
            fnDecl(
                name = "open_camera",
                description = "Open the camera app.",
                props = JSONObject(),
                required = emptyList()
            )
        )
        put(
            fnDecl(
                name = "switch_language",
                description = "Switch JARVIS speaking and reply language to en-IN, te-IN, or hi-IN.",
                props = JSONObject().put("language_code", strProp("en-IN, te-IN, or hi-IN")),
                required = listOf("language_code")
            )
        )
        put(
            fnDecl(
                name = "web_search",
                description = "Search the live web for current news, weather, sports scores, or prices.",
                props = JSONObject().put("query", strProp("Web search query")),
                required = listOf("query")
            )
        )
        put(
            fnDecl(
                name = "save_voice_note",
                description = "Save a local voice note for the user.",
                props = JSONObject().put("content", strProp("Note content")),
                required = listOf("content")
            )
        )
    }

    private fun fnDecl(
        name: String,
        description: String,
        props: JSONObject,
        required: List<String>
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put(
            "parameters",
            JSONObject().apply {
                put("type", "OBJECT")
                put("properties", props)
                if (required.isNotEmpty()) put("required", JSONArray(required))
            }
        )
    }

    private fun strProp(desc: String): JSONObject =
        JSONObject().put("type", "STRING").put("description", desc)

    internal fun parseModelsResponse(body: String): List<GeminiModelOption> {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = json.optJSONArray("models") ?: return emptyList()
        val list = mutableListOf<GeminiModelOption>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val methods = obj.optJSONArray("supportedGenerationMethods")
            var supportsGen = false
            if (methods != null) {
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGen = true
                        break
                    }
                }
            }
            if (!supportsGen) continue
            val rawName = obj.optString("name")
            val id = rawName.removePrefix("models/").trim()
            if (!id.startsWith("gemini", ignoreCase = true)) continue
            val display = obj.optString("displayName", id).ifBlank { id }
            list.add(GeminiModelOption(id = id, displayName = "$display · $id"))
        }
        return list.sortedWith(
            compareByDescending<GeminiModelOption> { it.id == JarvisSettings.DEFAULT_FAST_MODEL }
                .thenByDescending { it.id == JarvisSettings.DEFAULT_SMART_MODEL }
                .thenByDescending { it.id.contains("flash", ignoreCase = true) }
                .thenBy { it.id }
        )
    }

    private fun extractErrorMessage(body: String): String {
        return runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault(body.take(180))
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/"
        private const val API_KEY_HEADER = "x-goog-api-key"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        const val SYSTEM_INSTRUCTION =
            "You are JARVIS, a fast, polite voice assistant. Reply in the selected language in 1–3 short spoken sentences unless the user asks for detail. No markdown or emojis. If you are not sure, say so. Never invent facts or claim an action happened unless the tool confirms it."
    }
}
