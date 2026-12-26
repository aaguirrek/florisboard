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
import dev.patrickgold.florisboard.ime.media.emoji.foldDiacritics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

enum class TranslateLang(val code: String, val label: String) {
    AUTO("auto", "Auto"),
    SPANISH("es", "Español"),
    ENGLISH("en", "English"),
    FRENCH("fr", "Français"),
    PORTUGUESE("pt", "Português"),
    GERMAN("de", "Deutsch"),
    ITALIAN("it", "Italiano"),
}

data class TranslationResult(
    val translatedText: String,
    val resolvedSource: String,
    val target: String,
    val usedOnlineApi: Boolean,
    val usedAi: Boolean = false,
)

object SmartTranslatorEngine {
    private const val CONNECT_TIMEOUT_MS = 3500
    private const val READ_TIMEOUT_MS = 3500
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private val esToEnPhrases = mapOf(
        "buenos dias" to "good morning",
        "buenas tardes" to "good afternoon",
        "buenas noches" to "good night",
        "como estas" to "how are you",
        "como esta" to "how are you",
        "muchas gracias" to "thank you very much",
        "de nada" to "you're welcome",
        "por favor" to "please",
        "te quiero" to "I love you",
        "nos vemos" to "see you later",
        "hasta luego" to "see you later",
        "lo siento" to "I'm sorry",
        "sin problema" to "no problem",
    )

    private val enToEsPhrases = mapOf(
        "good morning" to "buenos días",
        "good afternoon" to "buenas tardes",
        "good night" to "buenas noches",
        "how are you" to "cómo estás",
        "thank you very much" to "muchas gracias",
        "thank you" to "gracias",
        "you're welcome" to "de nada",
        "i love you" to "te quiero",
        "see you later" to "hasta luego",
        "i'm sorry" to "lo siento",
        "no problem" to "sin problema",
    )

    private val esToEnWords = mapOf(
        "hola" to "hello",
        "adios" to "goodbye",
        "gracias" to "thanks",
        "si" to "yes",
        "no" to "no",
        "bueno" to "good",
        "bien" to "well",
        "mal" to "bad",
        "hoy" to "today",
        "manana" to "tomorrow",
        "ayer" to "yesterday",
        "reunion" to "meeting",
        "mensaje" to "message",
        "ayuda" to "help",
        "trabajo" to "work",
        "amigo" to "friend",
        "amiga" to "friend",
        "tiempo" to "time",
        "agua" to "water",
        "cafe" to "coffee",
        "casa" to "house",
        "coche" to "car",
        "teclado" to "keyboard",
        "pantalla" to "screen",
        "ahora" to "now",
        "despues" to "later",
        "aqui" to "here",
        "donde" to "where",
        "cuando" to "when",
        "quiero" to "want",
        "necesito" to "need",
        "puedo" to "can",
        "tengo" to "have",
        "para" to "for",
        "con" to "with",
        "muy" to "very",
        "favor" to "please",
        "dia" to "day",
        "noche" to "night",
        "mundo" to "world",
    )

    private val enToEsWords = mapOf(
        "hello" to "hola",
        "hi" to "hola",
        "hey" to "hola",
        "goodbye" to "adiós",
        "bye" to "adiós",
        "thanks" to "gracias",
        "please" to "por favor",
        "yes" to "sí",
        "no" to "no",
        "good" to "bueno",
        "well" to "bien",
        "bad" to "mal",
        "today" to "hoy",
        "tomorrow" to "mañana",
        "yesterday" to "ayer",
        "meeting" to "reunión",
        "message" to "mensaje",
        "help" to "ayuda",
        "work" to "trabajo",
        "friend" to "amigo",
        "time" to "tiempo",
        "water" to "agua",
        "coffee" to "café",
        "house" to "casa",
        "car" to "coche",
        "keyboard" to "teclado",
        "screen" to "pantalla",
        "now" to "ahora",
        "later" to "después",
        "here" to "aquí",
        "where" to "dónde",
        "when" to "cuándo",
        "want" to "quiero",
        "need" to "necesito",
        "can" to "puedo",
        "have" to "tengo",
        "for" to "para",
        "with" to "con",
        "very" to "muy",
        "day" to "día",
        "night" to "noche",
        "world" to "mundo",
    )

    fun parseMyMemoryResponse(json: String): String? {
        return runCatching {
            val root = jsonParser.parseToJsonElement(json).jsonObject
            val status = root["responseStatus"]?.jsonPrimitive?.intOrNull
            if (status != null && status !in 200..299) {
                return null
            }
            val data = root["responseData"]?.jsonObject ?: return null
            val translated = data["translatedText"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            val upper = translated.uppercase(Locale.ROOT)
            if (upper.startsWith("PLEASE SELECT TWO DISTINCT LANGUAGES") ||
                upper.startsWith("INVALID LANGUAGE PAIR") ||
                upper.startsWith("MYMEMORY WARNING")
            ) {
                return null
            }
            translated
        }.getOrNull()
    }

    fun resolveLanguages(
        text: String,
        source: TranslateLang,
        target: TranslateLang,
    ): Pair<String, String> {
        val resolvedSource = if (source == TranslateLang.AUTO) {
            WritingAssistantEngine.detectLanguage(text)
        } else {
            source.code
        }
        val resolvedTarget = when {
            target != TranslateLang.AUTO && target.code != resolvedSource -> target.code
            resolvedSource == "es" -> "en"
            else -> "es"
        }
        return resolvedSource to resolvedTarget
    }

    fun translateOffline(
        text: String,
        sourceCode: String,
        targetCode: String,
    ): String {
        val rawTrimmed = text.trim()
        if (rawTrimmed.isEmpty()) return ""
        val trimmed = Normalizer.normalize(rawTrimmed, Normalizer.Form.NFC)
        val phrases = when {
            sourceCode == "es" && targetCode == "en" -> esToEnPhrases
            sourceCode == "en" && targetCode == "es" -> enToEsPhrases
            else -> emptyMap()
        }
        val words = when {
            sourceCode == "es" && targetCode == "en" -> esToEnWords
            sourceCode == "en" && targetCode == "es" -> enToEsWords
            else -> emptyMap()
        }
        val foldedWhole = foldDiacritics(trimmed)
        phrases[foldedWhole]?.let { exactPhrase ->
            return if (trimmed.firstOrNull()?.isUpperCase() == true) {
                exactPhrase.replaceFirstChar { it.titlecase(Locale.ROOT) }
            } else {
                exactPhrase
            }
        }

        var working = trimmed
        for ((srcPhrase, dstPhrase) in phrases) {
            val regex = Regex("(?i)\\b${Regex.escape(srcPhrase)}\\b")
            working = regex.replace(working) { match ->
                if (match.value.firstOrNull()?.isUpperCase() == true) {
                    dstPhrase.replaceFirstChar { it.titlecase(Locale.ROOT) }
                } else {
                    dstPhrase
                }
            }
            if (srcPhrase != foldedWhole) {
                val foldedInput = foldDiacritics(working)
                val idx = foldedInput.indexOf(srcPhrase)
                if (idx >= 0 && foldedInput.length == working.length && idx + srcPhrase.length <= working.length) {
                    val originalSub = working.substring(idx, idx + srcPhrase.length)
                    val replacement = if (originalSub.firstOrNull()?.isUpperCase() == true) {
                        dstPhrase.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    } else {
                        dstPhrase
                    }
                    working = working.replaceRange(idx, idx + srcPhrase.length, replacement)
                }
            }
        }

        val tokenRegex = Regex("([\\p{L}']+)")
        val translated = tokenRegex.replace(working) { match ->
            val token = match.value
            val folded = foldDiacritics(token)
            val hit = words[folded]
            if (hit != null) {
                if (token.firstOrNull()?.isUpperCase() == true) {
                    hit.replaceFirstChar { it.titlecase(Locale.ROOT) }
                } else {
                    hit
                }
            } else {
                token
            }
        }
        return translated
    }

    suspend fun translate(
        text: String,
        source: TranslateLang,
        target: TranslateLang,
        isIncognito: Boolean,
        apiKey: String = BuildConfig.GEMINI_API_KEY,
    ): TranslationResult {
        val (resolvedSource, resolvedTarget) = resolveLanguages(text, source, target)
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return TranslationResult("", resolvedSource, resolvedTarget, usedOnlineApi = false, usedAi = false)
        }
        if (isIncognito) {
            return TranslationResult(
                translatedText = translateOffline(trimmed, resolvedSource, resolvedTarget),
                resolvedSource = resolvedSource,
                target = resolvedTarget,
                usedOnlineApi = false,
                usedAi = false,
            )
        }
        if (apiKey.isNotBlank()) {
            val targetName = TranslateLang.entries.firstOrNull { it.code == resolvedTarget }?.label ?: resolvedTarget
            val sourceClause = if (source == TranslateLang.AUTO) {
                "Detecta automáticamente el idioma de origen."
            } else {
                val sourceName = source.label
                "El idioma de origen es $sourceName ($resolvedSource)."
            }
            val systemInstruction = buildString {
                append("Eres el traductor del teclado. ")
                append("Traduce el mensaje del usuario de forma natural al idioma $targetName ($resolvedTarget). ")
                append("$sourceClause ")
                append("Conserva emojis, saltos de línea, nombres propios y enlaces. ")
                append("Devuelve ÚNICAMENTE la traducción final, sin comillas ni notas adicionales.")
            }
            val aiTranslated = GeminiHeliumClient.generateText(
                systemInstruction = systemInstruction,
                userText = trimmed,
                isIncognito = false,
                temperature = 0.15,
                apiKey = apiKey,
            )
            if (aiTranslated != null) {
                return TranslationResult(
                    translatedText = aiTranslated,
                    resolvedSource = resolvedSource,
                    target = resolvedTarget,
                    usedOnlineApi = true,
                    usedAi = true,
                )
            }
        }
        return withContext(Dispatchers.IO) {
            val onlineText = runCatching {
                val encodedQ = URLEncoder.encode(trimmed, "UTF-8")
                val pair = URLEncoder.encode("$resolvedSource|$resolvedTarget", "UTF-8")
                val url = URL("https://api.mymemory.translated.net/get?q=$encodedQ&langpair=$pair")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val raw = conn.inputStream.bufferedReader().use { it.readText() }
                        parseMyMemoryResponse(raw)
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()

            if (onlineText != null) {
                TranslationResult(
                    translatedText = onlineText,
                    resolvedSource = resolvedSource,
                    target = resolvedTarget,
                    usedOnlineApi = true,
                    usedAi = false,
                )
            } else {
                TranslationResult(
                    translatedText = translateOffline(trimmed, resolvedSource, resolvedTarget),
                    resolvedSource = resolvedSource,
                    target = resolvedTarget,
                    usedOnlineApi = false,
                    usedAi = false,
                )
            }
        }
    }
}
