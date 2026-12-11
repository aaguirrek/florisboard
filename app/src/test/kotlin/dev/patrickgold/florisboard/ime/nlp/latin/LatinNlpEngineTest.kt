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
import io.kotest.matchers.shouldBe

class LatinNlpEngineTest : FreeSpec({
    fun createSampleEngine(): LatinNlpEngine {
        return LatinNlpEngine().apply {
            loadDictionary(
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
                )
            )
        }
    }

    "prefix completions are ranked by frequency and preserve case" {
        val engine = createSampleEngine()

        val lower = engine.suggest("hel", maxCandidateCount = 5)
        lower.map { it.word } shouldContain "hello"
        lower.first().word shouldBe "hello"

        val title = engine.suggest("Hel", maxCandidateCount = 5)
        title.first().word shouldBe "Hello"

        val upper = engine.suggest("HEL", maxCandidateCount = 5)
        upper.first().word shouldBe "HELLO"
    }

    "typo corrections handle transposition, omission, insertion, and substitution" {
        val engine = createSampleEngine()

        val transposed = engine.suggest("teh", maxCandidateCount = 5)
        transposed.first().word shouldBe "the"
        transposed.first().isEligibleForAutoCommit.shouldBeTrue()

        val omitted = engine.suggest("helo", maxCandidateCount = 5)
        omitted.first().word shouldBe "hello"
        omitted.first().isEligibleForAutoCommit.shouldBeTrue()

        val inserted = engine.suggest("helllo", maxCandidateCount = 5)
        inserted.first().word shouldBe "hello"

        val substituted = engine.suggest("halp", maxCandidateCount = 5)
        substituted.map { it.word } shouldContain "help"

        val transposedLong = engine.suggest("recieve", maxCandidateCount = 5)
        transposedLong.first().word shouldBe "receive"
    }

    "valid dictionary words do not trigger auto-commit replacement" {
        val engine = createSampleEngine()
        val exact = engine.suggest("help", maxCandidateCount = 5)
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
})
