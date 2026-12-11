/*
 * Copyright (C) 2022-2026 The FlorisBoard Contributors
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
import dev.patrickgold.florisboard.FlorisApplication
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.appContext
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.dictionary.DictionaryManager
import dev.patrickgold.florisboard.ime.nlp.SpellingProvider
import dev.patrickgold.florisboard.ime.nlp.SpellingResult
import dev.patrickgold.florisboard.ime.nlp.SuggestionCandidate
import dev.patrickgold.florisboard.ime.nlp.SuggestionProvider
import dev.patrickgold.florisboard.ime.nlp.WordSuggestionCandidate
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.lib.devtools.flogDebug
import dev.patrickgold.florisboard.lib.devtools.flogError
import dev.patrickgold.florisboard.subtypeManager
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

        private val BUNDLED_DICTIONARIES = mapOf(
            "en" to "ime/dict/data.json",
            "es" to "ime/dict/es.json",
        )

        internal fun resolveActiveLanguagesForSubtypes(
            subtype: Subtype,
            configuredSubtypes: List<Subtype>,
        ): List<String> {
            val primary = subtype.locales()
            val extra = if (configuredSubtypes.size > 1) {
                configuredSubtypes.flatMap { it.locales() }
            } else {
                emptyList()
            }
            val resolved = (primary + extra)
                .map { it.language.lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
            return resolved.ifEmpty { listOf("en") }
        }
    }

    private val appContext by context.appContext()
    private val prefs by FlorisPreferenceStore
    private val subtypeManager by context.subtypeManager()
    private val engine = LatinNlpEngine()
    private val loadGuard = guardedByLock { mutableSetOf<String>() }
    private val wordDataSerializer = MapSerializer(String.serializer(), Int.serializer())

    override val providerId = ProviderId

    override suspend fun create() {
        // Engine is lightweight; dictionaries are loaded in preload()
    }

    override suspend fun preload(subtype: Subtype) = withContext(Dispatchers.IO) {
        val languagesToLoad = resolveActiveLanguages(subtype)
        loadGuard.withLock { loaded ->
            for (lang in languagesToLoad) {
                if (lang in loaded || engine.isLanguageLoaded(lang)) continue
                val assetPath = BUNDLED_DICTIONARIES[lang] ?: continue
                runCatching {
                    val rawData = appContext.assets.readText(assetPath)
                    val jsonData = Json.decodeFromString(wordDataSerializer, rawData)
                    engine.loadDictionary(lang, jsonData)
                    loaded.add(lang)
                }.onFailure { err ->
                    flogError { "Failed to preload '$lang' dictionary ($assetPath): $err" }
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
        val activeLanguages = resolveActiveLanguages(subtype)
        if (!engine.isLoaded || activeLanguages.any { it in BUNDLED_DICTIONARIES && !engine.isLanguageLoaded(it) }) {
            preload(subtype)
        }
        val inUserDict = runCatching {
            if (prefs.spelling.useUdmEntries.get()) {
                subtype.locales().any { loc ->
                    DictionaryManager.default().spell(word, loc)
                }
            } else {
                false
            }
        }.getOrDefault(false)

        val outcome = engine.spellWord(
            rawWord = word,
            maxSuggestionCount = maxSuggestionCount,
            isInUserDictionary = inUserDict,
            locale = subtype.primaryLocale.base,
            activeLanguages = activeLanguages,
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
        val activeLanguages = resolveActiveLanguages(subtype)
        if (!engine.isLoaded || activeLanguages.any { it in BUNDLED_DICTIONARIES && !engine.isLanguageLoaded(it) }) {
            preload(subtype)
        }
        val query = extractActiveWord(content)
        if (query.isBlank()) return emptyList()

        val precedingWords = extractPrecedingWords(content, query)
        val userDictMatches = runCatching {
            val dm = DictionaryManager.default()
            subtype.locales()
                .flatMap { loc -> dm.queryUserDictionary(query, loc) }
                .distinctBy { it.text.toString() }
                .map { it.text.toString() to it.confidence }
        }.getOrDefault(emptyList())

        val autocorrectEnabled = runCatching { prefs.correction.autoCorrect.get() }.getOrDefault(false)
        val scored = engine.suggest(
            rawQuery = query,
            maxCandidateCount = maxCandidateCount,
            userDictionaryWords = userDictMatches,
            autocorrectEnabled = autocorrectEnabled,
            locale = subtype.primaryLocale.base,
            activeLanguages = activeLanguages,
            precedingWords = precedingWords,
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
        val isIncognito = runCatching {
            FlorisApplication.getHack().imeController.snapshotState().flags.isIncognitoMode
        }.getOrDefault(false)
        engine.recordAcceptedWord(candidate.text.toString(), isPrivateSession = isIncognito)
    }

    override suspend fun notifySuggestionReverted(subtype: Subtype, candidate: SuggestionCandidate) {
        flogDebug { "Reverted candidate: $candidate" }
    }

    override suspend fun removeSuggestion(subtype: Subtype, candidate: SuggestionCandidate): Boolean {
        flogDebug { "Removing candidate: $candidate" }
        return engine.blacklistWord(candidate.text.toString())
    }

    override suspend fun getListOfWords(subtype: Subtype): List<String> {
        val activeLanguages = resolveActiveLanguages(subtype)
        if (!engine.isLoaded) {
            preload(subtype)
        }
        return engine.getWords(activeLanguages)
    }

    override suspend fun getFrequencyForWord(subtype: Subtype, word: String): Double {
        val activeLanguages = resolveActiveLanguages(subtype)
        if (!engine.isLoaded) {
            preload(subtype)
        }
        return engine.getFrequency(word, activeLanguages)
    }

    override suspend fun destroy() {
        // Nothing to free explicitly; JVM GC handles in-memory maps
    }

    private fun resolveActiveLanguages(subtype: Subtype): List<String> {
        val configuredSubtypes = runCatching { subtypeManager.subtypes }.getOrDefault(emptyList())
        return resolveActiveLanguagesForSubtypes(subtype, configuredSubtypes)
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

    private fun extractPrecedingWords(content: K3Content, activeWord: String): List<String> {
        val before = content.surroundingText.textBefore
        if (before.length <= activeWord.length) return emptyList()
        val prefix = before.substring(0, before.length - activeWord.length).trim()
        if (prefix.isEmpty()) return emptyList()
        return prefix.split(Regex("[^\\p{L}0-9']+"))
            .filter { it.length >= 2 }
            .takeLast(3)
    }
}
