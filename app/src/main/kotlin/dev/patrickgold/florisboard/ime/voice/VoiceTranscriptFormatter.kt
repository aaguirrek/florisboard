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

package dev.patrickgold.florisboard.ime.voice

import java.util.Locale

object VoiceTranscriptFormatter {
    private val MULTIPLE_WHITESPACE = Regex("\\s+")
    private val PUNCTUATION_NO_LEADING_SPACE = charArrayOf('.', ',', '!', '?', ';', ':', ')')
    private val SENTENCE_END_CHARS = charArrayOf('.', '!', '?', '\n')

    fun formatForInsertion(
        rawTranscript: String,
        textBefore: String,
        textAfter: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val collapsed = rawTranscript.trim().replace(MULTIPLE_WHITESPACE, " ")
        if (collapsed.isEmpty()) return ""

        val beforeHorizontalTrimmed = textBefore.trimEnd { it == ' ' || it == '\t' }
        val atSentenceStart = beforeHorizontalTrimmed.isEmpty() ||
            beforeHorizontalTrimmed.last() in SENTENCE_END_CHARS

        val capitalized = if (atSentenceStart) {
            collapsed.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        } else {
            collapsed
        }

        val needsLeadingSpace = textBefore.isNotEmpty() &&
            !textBefore.last().isWhitespace() &&
            capitalized.first() !in PUNCTUATION_NO_LEADING_SPACE

        val needsTrailingSpace = textAfter.isNotEmpty() &&
            !textAfter.first().isWhitespace()

        return buildString {
            if (needsLeadingSpace) append(' ')
            append(capitalized)
            if (needsTrailingSpace) append(' ')
        }
    }
}
