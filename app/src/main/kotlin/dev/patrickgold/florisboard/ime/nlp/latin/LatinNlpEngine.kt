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
 * Fast, pure-Kotlin NLP engine supporting prefix completion, Damerau-Levenshtein typo correction,
 * spell checking, case preservation, user dictionary shortcuts, and privacy-respecting adaptive boosts.
 */
class LatinNlpEngine {
    private data class WordEntry(
        val word: String,
        val lower: String,
        val freq: Int,
    )

    private var entriesByFirstChar: Map<Char, List<WordEntry>> = emptyMap()
    private var entriesByLength: Map<Int, List<WordEntry>> = emptyMap()
    private var exactLookup: Map<String, WordEntry> = emptyMap()
    private var allWords: List<String> = emptyList()

    private val learnedBoosts = mutableMapOf<String, Int>()
    private val blacklistedWords = mutableSetOf<String>()

    val isLoaded: Boolean
        get() = exactLookup.isNotEmpty()

    @Synchronized
    fun loadDictionary(wordFrequencies: Map<String, Int>) {
        if (wordFrequencies.isEmpty()) return
        val entries = wordFrequencies.entries
            .asSequence()
            .filter { it.key.isNotBlank() }
            .map { (word, freq) ->
                WordEntry(
                    word = word,
                    lower = word.lowercase(Locale.ROOT),
                    freq = freq.coerceIn(1, 255),
                )
            }
            .sortedByDescending { it.freq }
            .toList()

        exactLookup = entries.associateBy { it.lower }
        entriesByFirstChar = entries.groupBy { it.lower.first() }
        entriesByLength = entries.groupBy { it.lower.length }
        allWords = entries.map { it.word }
    }

    @Synchronized
    fun getWords(): List<String> = allWords

    @Synchronized
    fun getFrequency(word: String): Double {
        val lower = word.lowercase(Locale.ROOT)
        val base = exactLookup[lower]?.freq ?: 0
        val boost = learnedBoosts[lower] ?: 0
        return ((base + boost).coerceAtMost(255)) / 255.0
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
    ): List<ScoredWordSuggestion> {
        if (maxCandidateCount <= 0) return emptyList()
        val query = rawQuery.trim()
        if (query.isEmpty()) return emptyList()

        val lowerQuery = query.lowercase(Locale.ROOT)
        val caseStyle = detectCaseStyle(query)
        val scored = LinkedHashMap<String, ScoredCandidate>()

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
            scored[lower] = ScoredCandidate(
                word = formatted,
                lower = lower,
                score = 1.0 + confidence.coerceIn(0.0, 1.0) * 0.5,
                editDistance = 0,
                isExactMatch = lower == lowerQuery,
                isUserDict = true,
            )
        }

        // 2. Exact match in base dictionary
        val exact = exactLookup[lowerQuery]
        if (exact != null && exact.lower !in blacklistedWords && exact.lower !in scored) {
            val freqScore = effectiveFreq(exact) / 255.0
            scored[exact.lower] = ScoredCandidate(
                word = applyCaseStyle(exact.word, caseStyle, locale),
                lower = exact.lower,
                score = 0.95 + freqScore * 0.25,
                editDistance = 0,
                isExactMatch = true,
                isUserDict = false,
            )
        }

        // 3. Prefix completions from first-char bucket
        val firstChar = lowerQuery.first()
        val bucket = entriesByFirstChar[firstChar].orEmpty()
        var prefixFound = 0
        for (entry in bucket) {
            if (entry.lower in blacklistedWords || entry.lower in scored) continue
            if (entry.lower.startsWith(lowerQuery)) {
                val freqScore = effectiveFreq(entry) / 255.0
                val lengthPenalty = (entry.lower.length - lowerQuery.length) * 0.015
                val score = (0.72 + freqScore * 0.25 - lengthPenalty).coerceIn(0.1, 0.99)
                scored[entry.lower] = ScoredCandidate(
                    word = applyCaseStyle(entry.word, caseStyle, locale),
                    lower = entry.lower,
                    score = score,
                    editDistance = 0,
                    isExactMatch = false,
                    isUserDict = false,
                )
                prefixFound++
                if (prefixFound >= maxCandidateCount * 3) break
            }
        }

        // 4. Typo corrections (Damerau-Levenshtein) when query has >= 2 chars
        if (lowerQuery.length >= 2) {
            val maxDist = if (lowerQuery.length <= 3) 1 else 2
            val minLen = (lowerQuery.length - maxDist).coerceAtLeast(1)
            val maxLen = lowerQuery.length + maxDist
            var checked = 0
            for (len in minLen..maxLen) {
                val candidatesOfLen = entriesByLength[len].orEmpty()
                for (entry in candidatesOfLen) {
                    if (entry.lower in blacklistedWords || entry.lower in scored) continue
                    // Fast filter: share first or last character, or transposed first two characters
                    if (!passesFastEditFilter(lowerQuery, entry.lower)) continue
                    checked++
                    if (checked > 4500) break
                    val dist = damerauLevenshtein(lowerQuery, entry.lower, maxDist)
                    if (dist in 1..maxDist) {
                        val freqScore = effectiveFreq(entry) / 255.0
                        val distBase = if (dist == 1) 0.78 else 0.50
                        val score = (distBase + freqScore * 0.20).coerceIn(0.1, 0.98)
                        scored[entry.lower] = ScoredCandidate(
                            word = applyCaseStyle(entry.word, caseStyle, locale),
                            lower = entry.lower,
                            score = score,
                            editDistance = dist,
                            isExactMatch = false,
                            isUserDict = false,
                        )
                    }
                }
            }
        }

        val sorted = scored.values.sortedByDescending { it.score }.take(maxCandidateCount)
        val isTypedWordKnown = exact != null || scored.values.any { it.isUserDict && it.isExactMatch }

        return sorted.mapIndexed { index, candidate ->
            val autoCommit = autocorrectEnabled &&
                index == 0 &&
                !isTypedWordKnown &&
                lowerQuery.length >= 2 &&
                !candidate.isExactMatch &&
                (candidate.isUserDict || (candidate.editDistance == 1 && candidate.score >= 0.80))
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
        if (lower in exactLookup || lower in learnedBoosts) {
            return SpellCheckOutcome(isValid = true, suggestions = emptyList(), isHighConfidence = false)
        }

        val suggestions = suggest(
            rawQuery = word,
            maxCandidateCount = maxSuggestionCount.coerceAtLeast(1),
            autocorrectEnabled = true,
            locale = locale,
        )
        val topHighConfidence = suggestions.firstOrNull()?.isEligibleForAutoCommit == true
        return SpellCheckOutcome(
            isValid = false,
            suggestions = suggestions.map { it.word },
            isHighConfidence = topHighConfidence,
        )
    }

    private fun effectiveFreq(entry: WordEntry): Int {
        return (entry.freq + (learnedBoosts[entry.lower] ?: 0)).coerceAtMost(255)
    }

    private data class ScoredCandidate(
        val word: String,
        val lower: String,
        val score: Double,
        val editDistance: Int,
        val isExactMatch: Boolean,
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
        // Transposition of first two letters (e.g. "hte" vs "the")
        if (a.length >= 2 && b.length >= 2 && a[0] == b[1] && a[1] == b[0]) return true
        // Omission/insertion of first letter (e.g. "he" vs "the")
        if (a.length >= 2 && a[1] == b[0]) return true
        if (b.length >= 2 && a[0] == b[1]) return true
        return false
    }

    companion object {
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
