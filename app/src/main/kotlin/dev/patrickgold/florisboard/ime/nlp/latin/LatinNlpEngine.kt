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

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Result of a pure-Kotlin suggestion lookup before wrapping into [WordSuggestionCandidate].
 */
data class ScoredWordSuggestion(
    val word: String,
    val confidence: Double,
    val isEligibleForAutoCommit: Boolean,
    val isFromUserDictionary: Boolean = false,
)

/**
 * Result of a pure-Kotlin spellcheck lookup before wrapping into [SpellingResult].
 */
data class SpellCheckOutcome(
    val isValid: Boolean,
    val suggestions: List<String>,
    val isHighConfidence: Boolean,
)

/**
 * Fast, pure-Kotlin multilingual NLP engine supporting prefix completion, diacritic restoration,
 * Damerau-Levenshtein typo correction, bilingual spell checking, case preservation,
 * user dictionary shortcuts, context language affinity, and privacy-respecting adaptive boosts.
 */
class LatinNlpEngine {
    private data class WordEntry(
        val word: String,
        val lower: String,
        val folded: String,
        val freq: Int,
        val lang: String,
    )

    private class LanguageIndex(
        val lang: String,
        val entriesByFirstChar: Map<Char, List<WordEntry>>,
        val entriesByLength: Map<Int, List<WordEntry>>,
        val exactLookup: Map<String, WordEntry>,
        val foldedLookup: Map<String, List<WordEntry>>,
        val allWords: List<String>,
    )

    private val languageIndices = LinkedHashMap<String, LanguageIndex>()
    private val learnedBoosts = mutableMapOf<String, Int>()
    private val blacklistedWords = mutableSetOf<String>()

    val isLoaded: Boolean
        get() = languageIndices.isNotEmpty()

    @Synchronized
    fun isLanguageLoaded(langCode: String): Boolean {
        return languageIndices.containsKey(normalizeLang(langCode))
    }

    @Synchronized
    fun loadDictionary(wordFrequencies: Map<String, Int>) {
        loadDictionary("en", wordFrequencies)
    }

    @Synchronized
    fun loadDictionary(langCode: String, wordFrequencies: Map<String, Int>) {
        if (wordFrequencies.isEmpty()) return
        val normalizedLang = normalizeLang(langCode)
        val entries = wordFrequencies.entries
            .asSequence()
            .filter { it.key.isNotBlank() }
            .map { (word, freq) ->
                val lower = word.lowercase(Locale.ROOT)
                WordEntry(
                    word = word,
                    lower = lower,
                    folded = foldDiacritics(lower),
                    freq = freq.coerceIn(1, 255),
                    lang = normalizedLang,
                )
            }
            .sortedByDescending { it.freq }
            .toList()

        val exact = entries.associateBy { it.lower }
        val folded = entries.groupBy { it.folded }
        val byFirstChar = entries.groupBy { it.folded.first() }
        val byLength = entries.groupBy { it.folded.length }
        val allWords = entries.map { it.word }

        languageIndices[normalizedLang] = LanguageIndex(
            lang = normalizedLang,
            entriesByFirstChar = byFirstChar,
            entriesByLength = byLength,
            exactLookup = exact,
            foldedLookup = folded,
            allWords = allWords,
        )
    }

    @Synchronized
    fun getWords(activeLanguages: List<String> = emptyList()): List<String> {
        val indices = resolveActiveIndices(activeLanguages)
        if (indices.isEmpty()) return emptyList()
        if (indices.size == 1) return indices.first().allWords
        val merged = LinkedHashSet<String>()
        for (idx in indices) {
            merged.addAll(idx.allWords)
        }
        return merged.toList()
    }

    @Synchronized
    fun getFrequency(word: String, activeLanguages: List<String> = emptyList()): Double {
        val lower = word.lowercase(Locale.ROOT)
        val indices = resolveActiveIndices(activeLanguages)
        var maxBase = 0
        for (idx in indices) {
            val base = idx.exactLookup[lower]?.freq ?: 0
            if (base > maxBase) maxBase = base
        }
        val boost = learnedBoosts[lower] ?: 0
        return ((maxBase + boost).coerceAtMost(255)) / 255.0
    }

    @Synchronized
    fun recordAcceptedWord(word: String, isPrivateSession: Boolean) {
        if (isPrivateSession) return
        val lower = word.trim().lowercase(Locale.ROOT)
        if (lower.length < 2) return
        blacklistedWords.remove(lower)
        val current = learnedBoosts[lower] ?: 0
        learnedBoosts[lower] = (current + 8).coerceAtMost(120)
    }

    @Synchronized
    fun blacklistWord(word: String): Boolean {
        val lower = word.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false
        learnedBoosts.remove(lower)
        return blacklistedWords.add(lower)
    }

    @Synchronized
    fun suggest(
        rawQuery: String,
        maxCandidateCount: Int,
        userDictionaryWords: List<Pair<String, Double>> = emptyList(),
        autocorrectEnabled: Boolean = true,
        locale: Locale = Locale.ROOT,
        activeLanguages: List<String> = emptyList(),
        precedingWords: List<String> = emptyList(),
    ): List<ScoredWordSuggestion> {
        if (maxCandidateCount <= 0) return emptyList()
        val query = rawQuery.trim()
        if (query.isEmpty()) return emptyList()

        val indices = resolveActiveIndices(activeLanguages)
        val langBoosts = computeLanguageContextBoosts(indices, precedingWords)

        val lowerQuery = query.lowercase(Locale.ROOT)
        val foldedQuery = foldDiacritics(lowerQuery)
        val caseStyle = detectCaseStyle(query)
        val scored = LinkedHashMap<String, ScoredCandidate>()

        fun putOrUpgrade(candidate: ScoredCandidate) {
            val prev = scored[candidate.lower]
            if (prev == null || candidate.score > prev.score) {
                scored[candidate.lower] = candidate
            }
        }

        // 1. User dictionary & text shortcuts get top priority
        for ((userWord, confidence) in userDictionaryWords) {
            val trimmed = userWord.trim()
            if (trimmed.isEmpty()) continue
            val lower = trimmed.lowercase(Locale.ROOT)
            if (lower in blacklistedWords) continue
            val formatted = if (trimmed.any { it.isUpperCase() } || trimmed.contains(' ') || trimmed.contains('@')) {
                trimmed
            } else {
                applyCaseStyle(trimmed, caseStyle, locale)
            }
            putOrUpgrade(
                ScoredCandidate(
                    word = formatted,
                    lower = lower,
                    score = 1.05 + confidence.coerceIn(0.0, 1.0) * 0.5,
                    editDistance = 0,
                    isExactMatch = lower == lowerQuery,
                    isDiacriticRestore = false,
                    isUserDict = true,
                )
            )
        }

        var isExactKnownInAnyActive = scored.values.any { it.isUserDict && it.isExactMatch }

        // 2. Exact match & diacritic restoration across active languages
        for (idx in indices) {
            val langBoost = langBoosts[idx.lang] ?: 0.0
            val exact = idx.exactLookup[lowerQuery]
            if (exact != null && exact.lower !in blacklistedWords) {
                isExactKnownInAnyActive = true
                val freqScore = effectiveFreq(exact) / 255.0
                putOrUpgrade(
                    ScoredCandidate(
                        word = applyCaseStyle(exact.word, caseStyle, locale),
                        lower = exact.lower,
                        score = 0.96 + freqScore * 0.25 + langBoost,
                        editDistance = 0,
                        isExactMatch = true,
                        isDiacriticRestore = false,
                        isUserDict = false,
                    )
                )
            }

            // Diacritic restoration (e.g., "espanol" -> "español", "tambien" -> "también")
            val foldedMatches = idx.foldedLookup[foldedQuery].orEmpty()
            for (entry in foldedMatches) {
                if (entry.lower in blacklistedWords || entry.lower == lowerQuery) continue
                val freqScore = effectiveFreq(entry) / 255.0
                putOrUpgrade(
                    ScoredCandidate(
                        word = applyCaseStyle(entry.word, caseStyle, locale),
                        lower = entry.lower,
                        score = 0.97 + freqScore * 0.22 + langBoost,
                        editDistance = 0,
                        isExactMatch = false,
                        isDiacriticRestore = true,
                        isUserDict = false,
                    )
                )
            }
        }

        // 3. Prefix completions from first-char bucket across active languages
        if (foldedQuery.isNotEmpty()) {
            val firstChar = foldedQuery.first()
            for (idx in indices) {
                val langBoost = langBoosts[idx.lang] ?: 0.0
                val bucket = idx.entriesByFirstChar[firstChar].orEmpty()
                var prefixFound = 0
                for (entry in bucket) {
                    if (entry.lower in blacklistedWords) continue
                    if (entry.lower == lowerQuery || entry.folded == foldedQuery) continue
                    if (entry.folded.startsWith(foldedQuery)) {
                        val freqScore = effectiveFreq(entry) / 255.0
                        val lengthPenalty = (entry.folded.length - foldedQuery.length) * 0.015
                        val score = (0.80 + freqScore * 0.18 - lengthPenalty + langBoost).coerceIn(0.1, 1.05)
                        putOrUpgrade(
                            ScoredCandidate(
                                word = applyCaseStyle(entry.word, caseStyle, locale),
                                lower = entry.lower,
                                score = score,
                                editDistance = 0,
                                isExactMatch = false,
                                isDiacriticRestore = false,
                                isUserDict = false,
                            )
                        )
                        prefixFound++
                        if (prefixFound >= maxCandidateCount * 3) break
                    }
                }
            }
        }

        // 4. Typo corrections (Damerau-Levenshtein) when query has >= 2 chars
        if (foldedQuery.length >= 2) {
            val maxDist = if (foldedQuery.length <= 3) 1 else 2
            val minLen = (foldedQuery.length - maxDist).coerceAtLeast(1)
            val maxLen = foldedQuery.length + maxDist
            val maxChecksPerLang = (4500 / indices.size.coerceAtLeast(1)).coerceAtLeast(1500)
            for (idx in indices) {
                val langBoost = langBoosts[idx.lang] ?: 0.0
                var checked = 0
                for (len in minLen..maxLen) {
                    if (checked >= maxChecksPerLang) break
                    val candidatesOfLen = idx.entriesByLength[len].orEmpty()
                    for (entry in candidatesOfLen) {
                        if (entry.lower in blacklistedWords || entry.lower in scored) continue
                        if (entry.lower == lowerQuery || entry.folded == foldedQuery || entry.folded.startsWith(foldedQuery)) continue
                        if (!passesFastEditFilter(foldedQuery, entry.folded)) continue
                        checked++
                        if (checked > maxChecksPerLang) break
                        val dist = damerauLevenshtein(foldedQuery, entry.folded, maxDist)
                        if (dist in 1..maxDist) {
                            val freqScore = effectiveFreq(entry) / 255.0
                            val distBase = if (dist == 1) 0.68 else 0.48
                            val score = (distBase + freqScore * 0.17 + langBoost).coerceIn(0.1, 0.95)
                            putOrUpgrade(
                                ScoredCandidate(
                                    word = applyCaseStyle(entry.word, caseStyle, locale),
                                    lower = entry.lower,
                                    score = score,
                                    editDistance = dist,
                                    isExactMatch = false,
                                    isDiacriticRestore = false,
                                    isUserDict = false,
                                )
                            )
                        }
                    }
                }
            }
        }

        val sorted = scored.values.sortedByDescending { it.score }.take(maxCandidateCount)

        return sorted.mapIndexed { index, candidate ->
            val autoCommit = autocorrectEnabled &&
                index == 0 &&
                !isExactKnownInAnyActive &&
                lowerQuery.length >= 2 &&
                !candidate.isExactMatch &&
                (candidate.isUserDict || candidate.isDiacriticRestore || (candidate.editDistance == 1 && candidate.score >= 0.76))
            ScoredWordSuggestion(
                word = candidate.word,
                confidence = candidate.score.coerceIn(0.0, 1.0),
                isEligibleForAutoCommit = autoCommit,
                isFromUserDictionary = candidate.isUserDict,
            )
        }
    }

    @Synchronized
    fun spellWord(
        rawWord: String,
        maxSuggestionCount: Int,
        isInUserDictionary: Boolean = false,
        locale: Locale = Locale.ROOT,
        activeLanguages: List<String> = emptyList(),
    ): SpellCheckOutcome {
        val word = rawWord.trim()
        if (word.length <= 1 || isInUserDictionary) {
            return SpellCheckOutcome(isValid = true, suggestions = emptyList(), isHighConfidence = false)
        }
        // Ignore pure numbers, URLs, emails, and all-symbol tokens
        if (word.all { !it.isLetter() } || word.contains('@') || word.contains("://")) {
            return SpellCheckOutcome(isValid = true, suggestions = emptyList(), isHighConfidence = false)
        }
        val lower = word.lowercase(Locale.ROOT)
        val indices = resolveActiveIndices(activeLanguages)
        if (lower in learnedBoosts || indices.any { lower in it.exactLookup }) {
            return SpellCheckOutcome(isValid = true, suggestions = emptyList(), isHighConfidence = false)
        }

        val suggestions = suggest(
            rawQuery = word,
            maxCandidateCount = maxSuggestionCount.coerceAtLeast(1),
            autocorrectEnabled = true,
            locale = locale,
            activeLanguages = activeLanguages,
        )
        val topHighConfidence = suggestions.firstOrNull()?.isEligibleForAutoCommit == true
        return SpellCheckOutcome(
            isValid = false,
            suggestions = suggestions.map { it.word },
            isHighConfidence = topHighConfidence,
        )
    }

    private fun resolveActiveIndices(activeLanguages: List<String>): List<LanguageIndex> {
        if (activeLanguages.isEmpty()) {
            return languageIndices.values.toList()
        }
        val resolved = ArrayList<LanguageIndex>(activeLanguages.size)
        val seen = HashSet<String>(activeLanguages.size)
        for (raw in activeLanguages) {
            val lang = normalizeLang(raw)
            if (seen.add(lang)) {
                languageIndices[lang]?.let { resolved.add(it) }
            }
        }
        return if (resolved.isNotEmpty()) resolved else languageIndices.values.toList()
    }

    private fun computeLanguageContextBoosts(
        indices: List<LanguageIndex>,
        precedingWords: List<String>,
    ): Map<String, Double> {
        if (indices.size <= 1 || precedingWords.isEmpty()) return emptyMap()
        val window = precedingWords.takeLast(3)
        val hits = HashMap<String, Int>(indices.size)
        for (rawWord in window) {
            val lower = rawWord.trim().lowercase(Locale.ROOT)
            if (lower.length < 2) continue
            val folded = foldDiacritics(lower)
            val matchingLangs = indices.filter { lower in it.exactLookup || folded in it.foldedLookup }
            val weight = if (matchingLangs.size == 1) 2 else 1
            for (idx in matchingLangs) {
                hits[idx.lang] = (hits[idx.lang] ?: 0) + weight
            }
        }
        if (hits.isEmpty()) return emptyMap()
        val maxHits = hits.values.max().coerceAtLeast(1)
        return hits.mapValues { (_, score) ->
            (0.08 * (score.toDouble() / maxHits)).coerceIn(0.0, 0.08)
        }
    }

    private fun effectiveFreq(entry: WordEntry): Int {
        return (entry.freq + (learnedBoosts[entry.lower] ?: 0)).coerceAtMost(255)
    }

    private fun normalizeLang(langCode: String): String {
        return langCode.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    }

    private data class ScoredCandidate(
        val word: String,
        val lower: String,
        val score: Double,
        val editDistance: Int,
        val isExactMatch: Boolean,
        val isDiacriticRestore: Boolean,
        val isUserDict: Boolean,
    )

    private enum class CaseStyle {
        LOWER,
        TITLE,
        UPPER,
    }

    private fun detectCaseStyle(text: String): CaseStyle {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return CaseStyle.LOWER
        return when {
            letters.length > 1 && letters.all { it.isUpperCase() } -> CaseStyle.UPPER
            letters.first().isUpperCase() -> CaseStyle.TITLE
            else -> CaseStyle.LOWER
        }
    }

    private fun applyCaseStyle(word: String, style: CaseStyle, locale: Locale): String {
        return when (style) {
            CaseStyle.LOWER -> word
            CaseStyle.UPPER -> word.uppercase(locale)
            CaseStyle.TITLE -> word.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        }
    }

    private fun passesFastEditFilter(a: String, b: String): Boolean {
        if (a[0] == b[0]) return true
        if (a[a.lastIndex] == b[b.lastIndex]) return true
        if (a.length >= 2 && b.length >= 2 && a[0] == b[1] && a[1] == b[0]) return true
        if (a.length >= 2 && a[1] == b[0]) return true
        if (b.length >= 2 && a[0] == b[1]) return true
        return false
    }

    companion object {
        private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")

        fun foldDiacritics(input: String): String {
            if (input.isEmpty()) return input
            val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
            return COMBINING_MARKS_REGEX.replace(normalized, "")
        }

        /**
         * Bounded Optimal String Alignment (Damerau-Levenshtein) distance.
         * Returns `maxDistance + 1` early if the distance exceeds [maxDistance].
         */
        fun damerauLevenshtein(a: String, b: String, maxDistance: Int = 2): Int {
            val lenA = a.length
            val lenB = b.length
            if (abs(lenA - lenB) > maxDistance) return maxDistance + 1
            if (a == b) return 0

            val dp = Array(lenA + 1) { IntArray(lenB + 1) }
            for (i in 0..lenA) dp[i][0] = i
            for (j in 0..lenB) dp[0][j] = j

            for (i in 1..lenA) {
                var rowMin = Int.MAX_VALUE
                for (j in 1..lenB) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    var best = min(
                        min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost,
                    )
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                        best = min(best, dp[i - 2][j - 2] + 1)
                    }
                    dp[i][j] = best
                    if (best < rowMin) rowMin = best
                }
                if (rowMin > maxDistance) return maxDistance + 1
            }
            return dp[lenA][lenB]
        }
    }
}
