/*
 * Copyright (C) 2022-2025 The FlorisBoard Contributors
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

import android.content.Context
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.appContext
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.dictionary.DictionaryManager
import dev.patrickgold.florisboard.ime.nlp.SpellingProvider
import dev.patrickgold.florisboard.ime.nlp.SpellingResult
import dev.patrickgold.florisboard.ime.nlp.SuggestionCandidate
import dev.patrickgold.florisboard.ime.nlp.SuggestionProvider
import dev.patrickgold.florisboard.ime.nlp.WordSuggestionCandidate
import dev.patrickgold.florisboard.lib.devtools.flogDebug
import dev.patrickgold.florisboard.lib.devtools.flogError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.florisboard.lib.android.readText
import org.florisboard.lib.kotlin.guardedByLock
import org.k3lp.runtime.K3Content

class LatinLanguageProvider(context: Context) : SpellingProvider, SuggestionProvider {
    companion object {
        // Default user ID used for all subtypes, unless otherwise specified.
        // See `ime/core/Subtype.kt` Line 210 and 211 for the default usage
        const val ProviderId = "org.florisboard.nlp.providers.latin"
    }

    private val appContext by context.appContext()
    private val prefs by FlorisPreferenceStore
    private val engine = LatinNlpEngine()
    private val loadGuard = guardedByLock { false }
    private val wordDataSerializer = MapSerializer(String.serializer(), Int.serializer())

    override val providerId = ProviderId

    override suspend fun create() {
        // Engine is lightweight; dictionary data is loaded in preload()
    }

    override suspend fun preload(subtype: Subtype) = withContext(Dispatchers.IO) {
        loadGuard.withLock { loaded ->
            if (!loaded && !engine.isLoaded) {
                runCatching {
                    val rawData = appContext.assets.readText("ime/dict/data.json")
                    val jsonData = Json.decodeFromString(wordDataSerializer, rawData)
                    engine.loadDictionary(jsonData)
                }.onFailure { err ->
                    flogError { "Failed to preload Latin dictionary: $err" }
                }
            }
        }
    }

    override suspend fun spell(
        subtype: Subtype,
        word: String,
        precedingWords: List<String>,
        followingWords: List<String>,
        maxSuggestionCount: Int,
        allowPossiblyOffensive: Boolean,
        isPrivateSession: Boolean,
    ): SpellingResult {
        if (!engine.isLoaded) {
            preload(subtype)
        }
        val inUserDict = runCatching {
            if (prefs.spelling.useUdmEntries.get()) {
                DictionaryManager.default().spell(word, subtype.primaryLocale)
            } else {
                false
            }
        }.getOrDefault(false)

        val outcome = engine.spellWord(
            rawWord = word,
            maxSuggestionCount = maxSuggestionCount,
            isInUserDictionary = inUserDict,
            locale = subtype.primaryLocale.base,
        )
        return if (outcome.isValid) {
            SpellingResult.validWord()
        } else {
            SpellingResult.typo(
                suggestions = outcome.suggestions.toTypedArray(),
                isHighConfidenceResult = outcome.isHighConfidence,
            )
        }
    }

    override suspend fun suggest(
        subtype: Subtype,
        content: K3Content,
        maxCandidateCount: Int,
        allowPossiblyOffensive: Boolean,
        isPrivateSession: Boolean,
    ): List<SuggestionCandidate> {
        if (!engine.isLoaded) {
            preload(subtype)
        }
        val query = extractActiveWord(content)
        if (query.isBlank()) return emptyList()

        val userDictMatches = runCatching {
            DictionaryManager.default()
                .queryUserDictionary(query, subtype.primaryLocale)
                .map { it.text.toString() to it.confidence }
        }.getOrDefault(emptyList())

        val scored = engine.suggest(
            rawQuery = query,
            maxCandidateCount = maxCandidateCount,
            userDictionaryWords = userDictMatches,
            autocorrectEnabled = true,
            locale = subtype.primaryLocale.base,
        )
        return scored.map { item ->
            WordSuggestionCandidate(
                text = item.word,
                confidence = item.confidence,
                isEligibleForAutoCommit = item.isEligibleForAutoCommit,
                isEligibleForUserRemoval = true,
                sourceProvider = this@LatinLanguageProvider,
            )
        }
    }

    override suspend fun notifySuggestionAccepted(subtype: Subtype, candidate: SuggestionCandidate) {
        flogDebug { "Accepted candidate: $candidate" }
        engine.recordAcceptedWord(candidate.text.toString(), isPrivateSession = false)
    }

    override suspend fun notifySuggestionReverted(subtype: Subtype, candidate: SuggestionCandidate) {
        flogDebug { "Reverted candidate: $candidate" }
    }

    override suspend fun removeSuggestion(subtype: Subtype, candidate: SuggestionCandidate): Boolean {
        flogDebug { "Removing candidate: $candidate" }
        return engine.blacklistWord(candidate.text.toString())
    }

    override suspend fun getListOfWords(subtype: Subtype): List<String> {
        if (!engine.isLoaded) {
            preload(subtype)
        }
        return engine.getWords()
    }

    override suspend fun getFrequencyForWord(subtype: Subtype, word: String): Double {
        if (!engine.isLoaded) {
            preload(subtype)
        }
        return engine.getFrequency(word)
    }

    override suspend fun destroy() {
        // Nothing to free explicitly; JVM GC handles in-memory maps
    }

    private fun extractActiveWord(content: K3Content): String {
        val composing = content.compositionText
        if (!composing.isNullOrBlank()) {
            return composing
        }
        if (content.selection.isNotCollapsed()) {
            return ""
        }
        val before = content.surroundingText.textBefore
        if (before.isEmpty()) return ""
        var start = before.length
        while (start > 0) {
            val ch = before[start - 1]
            if (ch.isLetterOrDigit() || ch == '\'' || ch == '@' || ch == '-' || ch == '_') {
                start--
            } else {
                break
            }
        }
        return if (start < before.length) before.substring(start) else ""
    }
}
