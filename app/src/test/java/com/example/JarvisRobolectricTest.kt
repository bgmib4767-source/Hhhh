package com.example

import com.example.ai.GeminiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JarvisRobolectricTest {

    @Test
    fun geminiClient_parsesAvailableModels() {
        val client = GeminiClient()
        val json = """
            {
              "models": [
                {"name": "models/gemini-3.5-flash-lite", "displayName": "Gemini 3.5 Flash Lite", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash", "displayName": "Gemini 3.8 Flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/embedding-001", "displayName": "Embedding", "supportedGenerationMethods": ["embedContent"]}
              ]
            }
        """.trimIndent()
        val models = client.parseModelsResponse(json)
        assertEquals(2, models.size)
        assertNotNull(models.firstOrNull { it.id == "gemini-3.5-flash-lite" })
        assertNotNull(models.firstOrNull { it.id == "gemini-3.8-flash" })
    }
}
