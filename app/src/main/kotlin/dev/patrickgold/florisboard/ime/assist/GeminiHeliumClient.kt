/*
 * Copyright (C) 2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.ime.assist

import dev.patrickgold.florisboard.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

sealed interface AudioTranscriptionResult {
    data class Success(val text: String) : AudioTranscriptionResult
    data object NoSpeech : AudioTranscriptionResult
    data class Unavailable(val reason: String) : AudioTranscriptionResult
}

/**
 * Minimal pure-Kotlin client for Gemini Developer API (`gemini-helium`) with
 * non-reasoning `thinkingLevel: "MINIMAL"` configuration for low-latency IME tasks.
 */
object GeminiHeliumClient {
    const val MODEL_ID = "gemini-helium"
    private const val ENDPOINT_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 18_000
    private const val MAX_RESPONSE_BYTES = 128 * 1024

    private val jsonParser = Json { ignoreUnknownKeys = true }
    private val codeFenceRegex = Regex("^```[a-zA-Z0-9_-]*\\s*\\n([\\s\\S]*?)\\n```$")

    fun buildTextRequestJson(
        systemInstruction: String,
        userText: String,
        temperature: Double = 0.2,
        maxOutputTokens: Int = 1024,
    ): String {
        val payload = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(
                        buildJsonObject {
                            put("text", systemInstruction)
                        },
                    )
                }
            }
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(
                                buildJsonObject {
                                    put("text", userText)
                                },
                            )
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("temperature", temperature)
                put("maxOutputTokens", maxOutputTokens)
                putJsonObject("thinkingConfig") {
                    put("thinkingLevel", "MINIMAL")
                }
            }
        }
        return payload.toString()
    }

    fun buildAudioTranscribeRequestJson(
        localeTag: String,
        audioBase64: String,
        mimeType: String = "audio/wav",
    ): String {
        val langHint = localeTag.trim().ifEmpty { "es" }
        val prompt = buildString {
            append("Transcribe el audio literalmente en el idioma hablado ")
            append("(idioma probable: $langHint). ")
            append("Usa puntuación y mayúsculas naturales. ")
            append("Devuelve ÚNICAMENTE el texto transcrito, sin comillas, etiquetas ni explicaciones. ")
            append("Si solo hay silencio o ruido ininteligible, responde exactamente: NONE")
        }
        val payload = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(
                                buildJsonObject {
                                    put("text", prompt)
                                },
                            )
                            add(
                                buildJsonObject {
                                    putJsonObject("inlineData") {
                                        put("mimeType", mimeType)
                                        put("data", audioBase64)
                                    }
                                },
                            )
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.0)
                put("maxOutputTokens", 1024)
                putJsonObject("thinkingConfig") {
                    put("thinkingLevel", "MINIMAL")
                }
            }
        }
        return payload.toString()
    }

    fun parseGenerateContentText(responseJson: String): String? {
        val rawText = runCatching {
            val root = jsonParser.parseToJsonElement(responseJson).jsonObject
            val candidates = root["candidates"]?.jsonArray ?: return null
            val firstCandidate = candidates.firstOrNull()?.jsonObject ?: return null
            val parts = firstCandidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return null
            val builder = StringBuilder()
            for (element in parts) {
                val partObj = element.jsonObject
                if (partObj["thought"]?.jsonPrimitive?.booleanOrNull == true) {
                    continue
                }
                val chunk = partObj["text"]?.jsonPrimitive?.contentOrNull ?: continue
                builder.append(chunk)
            }
            builder.toString()
        }.getOrNull() ?: return null

        return sanitizeModelOutput(rawText)
    }

    private fun sanitizeModelOutput(raw: String): String? {
        var cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val fenceMatch = codeFenceRegex.matchEntire(cleaned)
        if (fenceMatch != null) {
            cleaned = fenceMatch.groupValues[1].trim()
        }
        if (cleaned.length >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
            val inner = cleaned.substring(1, cleaned.length - 1)
            if (!inner.contains('"')) {
                cleaned = inner.trim()
            }
        }
        return cleaned.takeIf { it.isNotEmpty() }
    }

    suspend fun generateText(
        systemInstruction: String,
        userText: String,
        isIncognito: Boolean,
        temperature: Double = 0.2,
        apiKey: String = BuildConfig.GEMINI_API_KEY,
    ): String? {
        if (isIncognito || apiKey.isBlank() || userText.isBlank()) {
            return null
        }
        val body = buildTextRequestJson(
            systemInstruction = systemInstruction,
            userText = userText,
            temperature = temperature,
        )
        return postGenerateContent(body = body, apiKey = apiKey)
    }

    suspend fun transcribeAudio(
        wavBytes: ByteArray,
        localeTag: String,
        isIncognito: Boolean,
        apiKey: String = BuildConfig.GEMINI_API_KEY,
    ): AudioTranscriptionResult {
        if (isIncognito || apiKey.isBlank() || wavBytes.isEmpty()) {
            return AudioTranscriptionResult.Unavailable("incognito_or_no_key")
        }
        val audioBase64 = Base64.getEncoder().encodeToString(wavBytes)
        val body = buildAudioTranscribeRequestJson(
            localeTag = localeTag,
            audioBase64 = audioBase64,
        )
        val text = postGenerateContent(body = body, apiKey = apiKey)
            ?: return AudioTranscriptionResult.Unavailable("request_failed")
        val normalizedToken = text.trim().trimEnd('.', '!', '?', ',', ';', ':')
        return if (normalizedToken.equals("NONE", ignoreCase = true) || normalizedToken.isEmpty()) {
            AudioTranscriptionResult.NoSpeech
        } else {
            AudioTranscriptionResult.Success(text)
        }
    }

    private suspend fun postGenerateContent(
        body: String,
        apiKey: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val url = URL("$ENDPOINT_BASE/$MODEL_ID:generateContent?key=$encodedKey")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }
            try {
                connection.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }
                if (connection.responseCode !in 200..299) {
                    return@runCatching null
                }
                val rawResponse = readBoundedUtf8(connection.inputStream, MAX_RESPONSE_BYTES)
                parseGenerateContentText(rawResponse)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun readBoundedUtf8(stream: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var remaining = maxBytes
        stream.use { input ->
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read <= 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
