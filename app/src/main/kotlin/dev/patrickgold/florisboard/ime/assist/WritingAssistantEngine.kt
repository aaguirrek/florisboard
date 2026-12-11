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

import java.text.Normalizer
import java.util.Locale

enum class WritingTone(val label: String) {
    FIX_GRAMMAR("Grammar"),
    PROFESSIONAL("Formal"),
    CASUAL("Casual"),
    POLITE("Polite"),
    CONCISE("Concise"),
    SOCIAL("Social"),
}

data class WritingAssistResult(
    val original: String,
    val rewritten: String,
    val changed: Boolean,
    val detectedLang: String,
)

object WritingAssistantEngine {
    private val spanishSignals = setOf(
        "hola", "que", "qué", "como", "cómo", "el", "la", "los", "las", "de", "del",
        "para", "por", "con", "sin", "muy", "mas", "más", "pero", "porque", "gracias",
        "buenos", "buenas", "dias", "días", "favor", "quiero", "puedo", "tengo", "estoy",
        "esta", "está", "esto", "tambien", "también", "manana", "mañana", "espanol",
        "español", "aqui", "aquí", "asi", "así", "despues", "después", "ahora",
    )

    private val englishSignals = setOf(
        "the", "is", "are", "was", "were", "have", "has", "hello", "hey", "hi",
        "please", "thanks", "thank", "with", "for", "from", "you", "your", "that",
        "this", "what", "where", "when", "want", "need", "today", "tomorrow", "meeting",
        "good", "morning", "would", "could", "should", "dont", "cant", "wont",
    )

    private val spanishAccents = mapOf(
        "tambien" to "también",
        "espanol" to "español",
        "manana" to "mañana",
        "telefono" to "teléfono",
        "corazon" to "corazón",
        "facil" to "fácil",
        "dificil" to "difícil",
        "rapido" to "rápido",
        "rapida" to "rápida",
        "numero" to "número",
        "musica" to "música",
        "pais" to "país",
        "dia" to "día",
        "dias" to "días",
        "informacion" to "información",
        "reunion" to "reunión",
        "envia" to "envía",
        "codigo" to "código",
        "publico" to "público",
        "ultimo" to "último",
        "proximo" to "próximo",
        "aqui" to "aquí",
        "asi" to "así",
        "despues" to "después",
        "ademas" to "además",
        "todavia" to "todavía",
        "cancion" to "canción",
        "pagina" to "página",
        "camara" to "cámara",
        "avion" to "avión",
        "razon" to "razón",
    )

    private val englishReplacements = mapOf(
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "arent" to "aren't",
        "shouldnt" to "shouldn't",
        "couldnt" to "couldn't",
        "wouldnt" to "wouldn't",
        "im" to "I'm",
        "ive" to "I've",
        "youre" to "you're",
        "theyre" to "they're",
        "teh" to "the",
        "recieve" to "receive",
        "seperate" to "separate",
        "definately" to "definitely",
        "becuase" to "because",
    )

    private val tokenRegex = Regex("([\\p{L}']+)")
    private val multiSpacesRegex = Regex("[ \\t]+")
    private val spaceBeforePunctRegex = Regex("\\s+([,.!?;:])")
    private val missingSpaceAfterPunctRegex = Regex("([,.!?;:])([\\p{L}0-9])")

    fun detectLanguage(text: String): String {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        if (nfc.any { it in setOf('á', 'é', 'í', 'ó', 'ú', 'ñ', 'ü', '¿', '¡', 'Á', 'É', 'Í', 'Ó', 'Ú', 'Ñ') }) {
            return "es"
        }
        val words = tokenRegex.findAll(nfc.lowercase(Locale.ROOT)).map { it.value }.toList()
        var esCount = 0
        var enCount = 0
        for (w in words) {
            if (w in spanishSignals) esCount++
            if (spanishAccents.containsKey(w)) esCount++
            if (w in englishSignals) enCount++
            if (englishReplacements.containsKey(w)) enCount++
        }
        return if (esCount > enCount) "es" else "en"
    }

    fun rewrite(text: String, tone: WritingTone): WritingAssistResult {
        val rawTrimmed = text.trim()
        if (rawTrimmed.isEmpty()) {
            return WritingAssistResult(text, text, changed = false, detectedLang = "en")
        }
        val trimmed = Normalizer.normalize(rawTrimmed, Normalizer.Form.NFC)
        val lang = detectLanguage(trimmed)
        val grammarFixed = applyGrammarAndSpelling(trimmed, lang)

        val rewritten = when (tone) {
            WritingTone.FIX_GRAMMAR -> grammarFixed
            WritingTone.PROFESSIONAL -> makeProfessional(grammarFixed, lang)
            WritingTone.CASUAL -> makeCasual(grammarFixed, lang)
            WritingTone.POLITE -> makePolite(grammarFixed, lang)
            WritingTone.CONCISE -> makeConcise(grammarFixed, lang)
            WritingTone.SOCIAL -> makeSocial(grammarFixed)
        }

        return WritingAssistResult(
            original = text,
            rewritten = rewritten,
            changed = rewritten != text,
            detectedLang = lang,
        )
    }

    private fun applyGrammarAndSpelling(input: String, lang: String): String {
        var text = input.replace(multiSpacesRegex, " ")
            .replace(spaceBeforePunctRegex, "$1")
            .replace(missingSpaceAfterPunctRegex, "$1 $2")
            .trim()

        text = tokenRegex.replace(text) { match ->
            val word = match.value
            val lower = word.lowercase(Locale.ROOT)
            val replaced = when {
                lang == "es" && spanishAccents.containsKey(lower) -> {
                    matchWordCase(word, spanishAccents.getValue(lower))
                }
                lang == "en" && lower == "i" -> "I"
                lang == "en" && englishReplacements.containsKey(lower) -> {
                    val target = englishReplacements.getValue(lower)
                    if (target.startsWith("I'")) target else matchWordCase(word, target)
                }
                else -> word
            }
            replaced
        }

        return capitalizeSentences(text)
    }

    private fun makeProfessional(text: String, lang: String): String {
        var out = text
        if (lang == "es") {
            out = out.replace(Regex("\\b[Hh]ola\\b"), "Estimado/a")
                .replace(Regex("\\bporfa\\b", RegexOption.IGNORE_CASE), "por favor")
        } else {
            out = out.replace(Regex("\\b[Hh]ey\\b"), "Hello")
                .replace(Regex("\\b(?:pls|plz)\\b", RegexOption.IGNORE_CASE), "please")
                .replace(Regex("\\bthx\\b", RegexOption.IGNORE_CASE), "thank you")
                .replace(Regex("\\bdon't\\b", RegexOption.IGNORE_CASE), "do not")
                .replace(Regex("\\bcan't\\b", RegexOption.IGNORE_CASE), "cannot")
                .replace(Regex("\\bwon't\\b", RegexOption.IGNORE_CASE), "will not")
                .replace(Regex("\\bI'm\\b"), "I am")
        }
        out = capitalizeSentences(out)
        if (out.last() !in charArrayOf('.', '!', '?')) {
            out += "."
        }
        return out
    }

    private fun makeCasual(text: String, lang: String): String {
        var out = text
        if (lang == "es") {
            out = out.replace(Regex("\\bEstimado/a\\b", RegexOption.IGNORE_CASE), "¡Hola")
                .replace(Regex("\\bmuchas gracias\\b", RegexOption.IGNORE_CASE), "mil gracias")
        } else {
            out = out.replace(Regex("\\bHello\\b", RegexOption.IGNORE_CASE), "Hey")
                .replace(Regex("\\bthank you\\b", RegexOption.IGNORE_CASE), "thanks")
        }
        out = capitalizeSentences(out)
        if (out.endsWith(".")) {
            out = out.dropLast(1)
        }
        return out
    }

    private fun makePolite(text: String, lang: String): String {
        var out = text
        val lower = out.lowercase(Locale.ROOT)
        if (lang == "es") {
            if (!lower.contains("por favor") && !lower.contains("gracias")) {
                val base = out.trimEnd('.', '!', '?')
                out = "Por favor, ${base.replaceFirstChar { it.lowercase(Locale.ROOT) }}."
            }
        } else {
            if (!lower.contains("please") && !lower.contains("thank you") && !lower.contains("thanks")) {
                val base = out.trimEnd('.', '!', '?')
                out = "Please ${base.replaceFirstChar { it.lowercase(Locale.ROOT) }}."
            }
        }
        return capitalizeSentences(out)
    }

    private fun makeConcise(text: String, lang: String): String {
        var out = text
        val fillers = if (lang == "es") {
            listOf("en realidad", "básicamente", "basicamente", "por así decirlo", "o sea")
        } else {
            listOf("basically", "actually", "literally", "kind of", "sort of")
        }
        for (filler in fillers) {
            out = out.replace(Regex("\\b$filler,?\\s*", RegexOption.IGNORE_CASE), "")
        }
        out = out.replace(Regex("\\bin order to\\b", RegexOption.IGNORE_CASE), "to")
            .replace(Regex("\\bdebido a que\\b", RegexOption.IGNORE_CASE), "porque")
            .replace(multiSpacesRegex, " ")
            .replace(spaceBeforePunctRegex, "$1")
            .trim()
        return capitalizeSentences(out.ifEmpty { text })
    }

    private fun makeSocial(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        val suffix = when {
            lower.contains("gracias") || lower.contains("thank") -> " 🙏"
            lower.contains("café") || lower.contains("cafe") || lower.contains("coffee") -> " ☕"
            lower.contains("fuego") || lower.contains("fire") || lower.contains("brutal") -> " 🔥"
            lower.contains("hola") || lower.contains("hello") || lower.contains("hey") -> " 👋"
            lower.contains("amor") || lower.contains("love") || lower.contains("corazón") -> " ❤️"
            else -> " ✨"
        }
        val base = capitalizeSentences(text)
        return if (base.endsWith(suffix.trim())) base else "$base$suffix"
    }

    private fun matchWordCase(template: String, replacement: String): String {
        return when {
            template.length > 1 && template.all { !it.isLetter() || it.isUpperCase() } -> {
                replacement.uppercase(Locale.ROOT)
            }
            template.firstOrNull()?.isUpperCase() == true -> {
                replacement.replaceFirstChar { it.titlecase(Locale.ROOT) }
            }
            else -> replacement
        }
    }

    private fun capitalizeSentences(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var capNext = true
        for (ch in text) {
            if (capNext && ch.isLetter()) {
                sb.append(ch.titlecaseChar())
                capNext = false
            } else {
                sb.append(ch)
                if (ch in charArrayOf('.', '!', '?', '¡', '¿', '\n')) {
                    capNext = true
                } else if (!ch.isWhitespace()) {
                    capNext = false
                }
            }
        }
        return sb.toString()
    }
}
