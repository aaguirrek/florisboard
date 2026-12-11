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

package dev.patrickgold.florisboard.ime.nlp.latin

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

class LatinNlpEngineTest : FreeSpec({
    fun createSampleEngine(): LatinNlpEngine {
        return LatinNlpEngine().apply {
            loadDictionary(
                "en",
                mapOf(
                    "the" to 255,
                    "there" to 210,
                    "their" to 200,
                    "hello" to 220,
                    "help" to 190,
                    "held" to 150,
                    "helicopter" to 80,
                    "world" to 230,
                    "keyboard" to 170,
                    "receive" to 160,
                    "android" to 180,
                    "come" to 210,
                    "company" to 180,
                )
            )
            loadDictionary(
                "es",
                mapOf(
                    "hola" to 250,
                    "como" to 240,
                    "cómo" to 245,
                    "comida" to 210,
                    "español" to 244,
                    "también" to 248,
                    "teléfono" to 242,
                    "mañana" to 242,
                    "corazón" to 238,
                    "buenos" to 240,
                    "días" to 244,
                    "teclado" to 230,
                )
            )
        }
    }

    "prefix completions are ranked by frequency and preserve case" {
        val engine = createSampleEngine()

        val lower = engine.suggest("hel", maxCandidateCount = 5, activeLanguages = listOf("en"))
        lower.map { it.word } shouldContain "hello"
        lower.first().word shouldBe "hello"

        val title = engine.suggest("Hel", maxCandidateCount = 5, activeLanguages = listOf("en"))
        title.first().word shouldBe "Hello"

        val upper = engine.suggest("HEL", maxCandidateCount = 5, activeLanguages = listOf("en"))
        upper.first().word shouldBe "HELLO"
    }

    "typo corrections handle transposition, omission, insertion, and substitution" {
        val engine = createSampleEngine()

        val transposed = engine.suggest("teh", maxCandidateCount = 5, activeLanguages = listOf("en"))
        transposed.first().word shouldBe "the"
        transposed.first().isEligibleForAutoCommit.shouldBeTrue()

        val omitted = engine.suggest("helo", maxCandidateCount = 5, activeLanguages = listOf("en"))
        omitted.first().word shouldBe "hello"
        omitted.first().isEligibleForAutoCommit.shouldBeTrue()

        val inserted = engine.suggest("helllo", maxCandidateCount = 5, activeLanguages = listOf("en"))
        inserted.first().word shouldBe "hello"

        val substituted = engine.suggest("halp", maxCandidateCount = 5, activeLanguages = listOf("en"))
        substituted.map { it.word } shouldContain "help"

        val transposedLong = engine.suggest("recieve", maxCandidateCount = 5, activeLanguages = listOf("en"))
        transposedLong.first().word shouldBe "receive"
    }

    "valid dictionary words do not trigger auto-commit replacement" {
        val engine = createSampleEngine()
        val exact = engine.suggest("help", maxCandidateCount = 5, activeLanguages = listOf("en"))
        exact.first().word shouldBe "help"
        exact.first().isEligibleForAutoCommit.shouldBeFalse()
    }

    "spell checking validates known words, numbers, emails, user dictionary, and flags typos" {
        val engine = createSampleEngine()

        engine.spellWord("hello", maxSuggestionCount = 5).isValid.shouldBeTrue()
        engine.spellWord("Hello", maxSuggestionCount = 5).isValid.shouldBeTrue()
        engine.spellWord("12345", maxSuggestionCount = 5).isValid.shouldBeTrue()
        engine.spellWord("user@example.com", maxSuggestionCount = 5).isValid.shouldBeTrue()
        engine.spellWord("florisboard", maxSuggestionCount = 5, isInUserDictionary = true).isValid.shouldBeTrue()
        engine.spellWord("teclado", maxSuggestionCount = 5, activeLanguages = listOf("es", "en")).isValid.shouldBeTrue()

        val typo = engine.spellWord("helo", maxSuggestionCount = 5)
        typo.isValid.shouldBeFalse()
        typo.suggestions shouldContain "hello"
        typo.isHighConfidence.shouldBeTrue()
    }

    "user dictionary shortcuts take top priority" {
        val engine = createSampleEngine()
        val results = engine.suggest(
            rawQuery = "@@",
            maxCandidateCount = 5,
            userDictionaryWords = listOf("user@example.com" to 1.0),
        )
        results.first().word shouldBe "user@example.com"
        results.first().isFromUserDictionary.shouldBeTrue()
    }

    "adaptive learning respects private session and blacklisting removes suggestions" {
        val engine = createSampleEngine()
        val initialFreq = engine.getFrequency("helicopter")

        engine.recordAcceptedWord("helicopter", isPrivateSession = true)
        engine.getFrequency("helicopter") shouldBe initialFreq

        engine.recordAcceptedWord("helicopter", isPrivateSession = false)
        (engine.getFrequency("helicopter") > initialFreq).shouldBeTrue()

        engine.blacklistWord("helicopter").shouldBeTrue()
        val afterBlacklist = engine.suggest("helic", maxCandidateCount = 5)
        afterBlacklist.map { it.word } shouldNotContain "helicopter"
    }

    "simultaneous ES/EN typing restores Spanish accents and uses context affinity" {
        val engine = createSampleEngine()
        val langs = listOf("es", "en")

        val esp = engine.suggest("espanol", maxCandidateCount = 5, activeLanguages = langs)
        esp.first().word shouldBe "español"
        esp.first().isEligibleForAutoCommit.shouldBeTrue()

        val tamb = engine.suggest("tambien", maxCandidateCount = 5, activeLanguages = langs)
        tamb.first().word shouldBe "también"
        tamb.first().isEligibleForAutoCommit.shouldBeTrue()

        val tel = engine.suggest("telefono", maxCandidateCount = 5, activeLanguages = langs)
        tel.first().word shouldBe "teléfono"

        val cor = engine.suggest("corazon", maxCandidateCount = 5, activeLanguages = langs)
        cor.first().word shouldBe "corazón"

        // Spanish context boosts Spanish prefix/word candidates
        val esCtx = engine.suggest(
            rawQuery = "com",
            maxCandidateCount = 5,
            activeLanguages = langs,
            precedingWords = listOf("hola", "buenos"),
        )
        esCtx.first().word shouldBe "cómo"

        // Bilingual typing allows English mid-stream without switching subtype
        val switchEn = engine.suggest(
            rawQuery = "keyb",
            maxCandidateCount = 5,
            activeLanguages = langs,
            precedingWords = listOf("hola"),
        )
        switchEn.first().word shouldBe "keyboard"
    }

    "bundled data.json and es.json assets parse cleanly for bilingual ES/EN typing" {
        val serializer = MapSerializer(String.serializer(), Int.serializer())
        val enMap = Json.decodeFromString(serializer, File("src/main/assets/ime/dict/data.json").readText())
        val esMap = Json.decodeFromString(serializer, File("src/main/assets/ime/dict/es.json").readText())

        esMap.size shouldBeGreaterThanOrEqual 3500

        val engine = LatinNlpEngine().apply {
            loadDictionary("en", enMap)
            loadDictionary("es", esMap)
        }
        val langs = listOf("es", "en")

        engine.spellWord("teclado", 5, activeLanguages = langs).isValid.shouldBeTrue()
        engine.spellWord("keyboard", 5, activeLanguages = langs).isValid.shouldBeTrue()
        engine.suggest("manana", 5, activeLanguages = langs).first().word shouldBe "mañana"
        engine.suggest("hel", 5, activeLanguages = langs).map { it.word } shouldContain "hello"
    }
})
