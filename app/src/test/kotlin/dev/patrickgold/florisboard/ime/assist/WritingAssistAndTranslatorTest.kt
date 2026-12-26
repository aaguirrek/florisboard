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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class WritingAssistAndTranslatorTest : FunSpec({
    test("detectLanguage identifies Spanish and English reliably") {
        WritingAssistantEngine.detectLanguage("hola quiero un cafe manana") shouldBe "es"
        WritingAssistantEngine.detectLanguage("hello i want coffee tomorrow") shouldBe "en"
        WritingAssistantEngine.detectLanguage("¿Cómo estás?") shouldBe "es"
    }

    test("FIX_GRAMMAR restores Spanish accents, fixes English typos/contractions, and fixes punctuation spacing") {
        val esFix = WritingAssistantEngine.rewrite("hola,tambien   espanol manana por telefono .", WritingTone.FIX_GRAMMAR)
        esFix.detectedLang shouldBe "es"
        esFix.changed.shouldBeTrue()
        esFix.rewritten shouldBe "Hola, también español mañana por teléfono."

        val enFix = WritingAssistantEngine.rewrite("i cant recieve teh message becuase im busy", WritingTone.FIX_GRAMMAR)
        enFix.detectedLang shouldBe "en"
        enFix.changed.shouldBeTrue()
        enFix.rewritten shouldBe "I can't receive the message because I'm busy"
    }

    test("tone transformations rewrite text distinctly for Professional, Casual, Polite, Concise, and Social") {
        val prof = WritingAssistantEngine.rewrite("hey i cant join teh meeting", WritingTone.PROFESSIONAL)
        prof.rewritten shouldBe "Hello I cannot join the meeting."

        val politeEs = WritingAssistantEngine.rewrite("envia el codigo", WritingTone.POLITE)
        politeEs.rewritten shouldBe "Por favor, envía el código."

        val conciseEn = WritingAssistantEngine.rewrite("basically i actually need this in order to test", WritingTone.CONCISE)
        conciseEn.rewritten shouldBe "I need this to test"

        val social = WritingAssistantEngine.rewrite("muchas gracias por todo", WritingTone.SOCIAL)
        social.rewritten.shouldContain("🙏")

        val casual = WritingAssistantEngine.rewrite("Estimado/a, muchas gracias.", WritingTone.CASUAL)
        casual.rewritten.shouldContain("mil gracias")
    }

    test("SmartTranslatorEngine parses MyMemory API responses and rejects warning banners") {
        val validJson = """
            {
              "responseData": {
                "translatedText": "Good morning, friend"
              },
              "responseStatus": 200
            }
        """.trimIndent()
        SmartTranslatorEngine.parseMyMemoryResponse(validJson) shouldBe "Good morning, friend"

        val warningJson = """
            {
              "responseData": {
                "translatedText": "PLEASE SELECT TWO DISTINCT LANGUAGES"
              },
              "responseStatus": 403
            }
        """.trimIndent()
        SmartTranslatorEngine.parseMyMemoryResponse(warningJson).shouldBeNull()
        SmartTranslatorEngine.parseMyMemoryResponse("{bad json").shouldBeNull()
    }

    test("SmartTranslatorEngine translates offline ES<->EN and strictly avoids network in incognito") {
        val esToEn = SmartTranslatorEngine.translate(
            text = "Buenos días, muchas gracias",
            source = TranslateLang.AUTO,
            target = TranslateLang.ENGLISH,
            isIncognito = true,
        )
        esToEn.resolvedSource shouldBe "es"
        esToEn.target shouldBe "en"
        esToEn.usedOnlineApi.shouldBeFalse()
        esToEn.translatedText.lowercase() shouldContain "good morning"

        val enToEs = SmartTranslatorEngine.translate(
            text = "Good night my friend",
            source = TranslateLang.ENGLISH,
            target = TranslateLang.SPANISH,
            isIncognito = true,
        )
        enToEs.usedOnlineApi.shouldBeFalse()
        enToEs.usedAi.shouldBeFalse()
        enToEs.translatedText.lowercase() shouldContain "buenas noches"
    }

    test("GeminiHeliumClient builds non-reasoning MINIMAL thinking requests for text and audio") {
        val textReq = GeminiHeliumClient.buildTextRequestJson(
            systemInstruction = "Corrige ortografía.",
            userText = "hola mundo",
            temperature = 0.1,
        )
        textReq shouldContain "\"thinkingLevel\":\"MINIMAL\""
        textReq shouldContain "\"systemInstruction\""
        textReq shouldContain "hola mundo"

        val audioReq = GeminiHeliumClient.buildAudioTranscribeRequestJson(
            localeTag = "es-PE",
            audioBase64 = "UklGRg==",
        )
        audioReq shouldContain "\"thinkingLevel\":\"MINIMAL\""
        audioReq shouldContain "\"mimeType\":\"audio/wav\""
        audioReq shouldContain "\"data\":\"UklGRg==\""
        audioReq shouldContain "es-PE"
    }

    test("GeminiHeliumClient parses text parts, skips thought parts, strips fences, and handles bad JSON") {
        val withThought = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "thought": true, "text": "thinking trace should be ignored" },
                      { "text": "Hola, ¿qué tal?" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        GeminiHeliumClient.parseGenerateContentText(withThought) shouldBe "Hola, ¿qué tal?"

        val withFenceAndQuotes = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "```text\n\"Buenos días\"\n```" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        GeminiHeliumClient.parseGenerateContentText(withFenceAndQuotes) shouldBe "Buenos días"

        GeminiHeliumClient.parseGenerateContentText("{not json").shouldBeNull()
        GeminiHeliumClient.parseGenerateContentText("""{"candidates":[]}""").shouldBeNull()
    }

    test("WritingAssistantEngine rewriteWithAi and composeWithAi strictly honor incognito mode") {
        val rewritten = WritingAssistantEngine.rewriteWithAi(
            text = "hola,tambien manana",
            tone = WritingTone.FIX_GRAMMAR,
            isIncognito = true,
            apiKey = "fake-key-must-not-be-used",
        )
        rewritten.usedAi.shouldBeFalse()
        rewritten.rewritten shouldBe "Hola, también mañana"

        WritingAssistantEngine.composeWithAi(
            prompt = "avisar que llegaré tarde",
            tone = WritingTone.PROFESSIONAL,
            length = ComposeLength.SHORT,
            localeTag = "es-PE",
            isIncognito = true,
            apiKey = "fake-key-must-not-be-used",
        ).shouldBeNull()

        GeminiHeliumClient.transcribeAudio(
            wavBytes = ByteArray(100),
            localeTag = "es",
            isIncognito = true,
            apiKey = "fake-key-must-not-be-used",
        ) shouldBe AudioTranscriptionResult.Unavailable("incognito_or_no_key")
    }
})
