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

package dev.patrickgold.florisboard.ime.media.emoji

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer

fun foldDiacritics(input: String): String {
    val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
    return buildString(normalized.length) {
        for (ch in normalized) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                append(ch.lowercaseChar())
            }
        }
    }
}

suspend fun List<Emoji>.searchByInput(
    query: String,
    limit: Long,
    exactOrPrefixOnly: Boolean = false,
): List<Emoji> = searchByInput(query, limit, exactOrPrefixOnly) { it }

suspend fun <R> List<Emoji>.searchByInput(
    query: String,
    limit: Long,
    exactOrPrefixOnly: Boolean = false,
    transform: (Emoji) -> R,
): List<R> {
    val limitInt = limit.toInt().coerceAtLeast(0)
    if (limitInt == 0) return emptyList()
    val foldedQuery = foldDiacritics(query).trim()
    if (foldedQuery.isEmpty()) {
        return distinctBy { it.value }.take(limitInt).map(transform)
    }
    return withContext(Dispatchers.Default) {
        val bestByValue = LinkedHashMap<String, Pair<Emoji, Double>>()
        for (emoji in this@searchByInput) {
            val totalScore = scoreEmoji(emoji, foldedQuery, exactOrPrefixOnly)
            if (totalScore > 0.0) {
                val existing = bestByValue[emoji.value]
                if (existing == null || totalScore > existing.second) {
                    bestByValue[emoji.value] = emoji to totalScore
                }
            }
        }
        bestByValue.values
            .sortedByDescending { (_, score) -> score }
            .take(limitInt)
            .map { (emoji, _) -> transform(emoji) }
    }
}

private fun scoreEmoji(
    emoji: Emoji,
    foldedQuery: String,
    exactOrPrefixOnly: Boolean,
): Double {
    val foldedName = foldDiacritics(emoji.name)
    val nameWords = foldedName.split(' ', '-')
    val nameScore = when {
        foldedName == foldedQuery -> 1.0
        nameWords.any { it == foldedQuery } -> {
            0.85 * (foldedQuery.length.toDouble() / foldedName.length.coerceAtLeast(1)) + 0.15
        }
        foldedName.startsWith(foldedQuery) || nameWords.any { it.startsWith(foldedQuery) } -> {
            (foldedQuery.length.toDouble() / foldedName.length.coerceAtLeast(1)) * 0.65
        }
        !exactOrPrefixOnly && foldedName.contains(foldedQuery) -> {
            (foldedQuery.length.toDouble() / foldedName.length.coerceAtLeast(1)) * 0.4
        }
        else -> 0.0
    }
    val keywordScore = when {
        emoji.keywords.any { foldDiacritics(it) == foldedQuery } -> 1.0
        emoji.keywords.any { kw ->
            val f = foldDiacritics(kw)
            f.startsWith(foldedQuery) || f.split(' ', '-').any { it.startsWith(foldedQuery) }
        } -> 0.7
        !exactOrPrefixOnly && emoji.keywords.any { foldDiacritics(it).contains(foldedQuery) } -> 0.35
        else -> 0.0
    }
    return if (nameScore > 0.0 || keywordScore > 0.0) {
        nameScore * 0.55 + keywordScore * 0.45
    } else {
        0.0
    }
}
