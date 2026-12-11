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

import dev.patrickgold.florisboard.ime.media.emoticon.EmoticonLayoutData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File

class EmojiSearchMultilingualTest : FunSpec({
    fun assetFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/assets/$relativePath"),
            File("app/src/main/assets/$relativePath"),
        )
        return candidates.first { it.exists() }
    }

    test("foldDiacritics removes combining accent marks while keeping lowercase base characters") {
        foldDiacritics("corazón") shouldBe "corazon"
        foldDiacritics("CAFÉ") shouldBe "cafe"
        foldDiacritics("frío") shouldBe "frio"
        foldDiacritics("mañana") shouldBe "manana"
    }

    test("multilingual Spanish and English emoji assets support diacritic-insensitive search") {
        val esEmojis = assetFile("ime/media/emoji/es.txt").bufferedReader().useLines { lines ->
            EmojiData.parseFromLines(lines).bySkinTone[EmojiSkinTone.DEFAULT].orEmpty()
        }
        val enEmojis = assetFile("ime/media/emoji/en.txt").bufferedReader().useLines { lines ->
            EmojiData.parseFromLines(lines).bySkinTone[EmojiSkinTone.DEFAULT].orEmpty()
        }
        val merged = esEmojis + enEmojis
        merged.size shouldBeGreaterThanOrEqual 1000

        val heartResults = merged.searchByInput("corazon", limit = 10, exactOrPrefixOnly = true).map { it.value }
        heartResults.shouldContain("❤️")

        val fireResults = merged.searchByInput("fuego", limit = 10, exactOrPrefixOnly = true).map { it.value }
        fireResults.shouldContain("🔥")

        val coffeeResults = merged.searchByInput("cafe", limit = 10, exactOrPrefixOnly = true).map { it.value }
        coffeeResults.shouldContain("☕")

        val felizResults = merged.searchByInput("feliz", limit = 10, exactOrPrefixOnly = true).map { it.value }
        felizResults.shouldContain("😀")

        val happyResults = merged.searchByInput("happy", limit = 10, exactOrPrefixOnly = true).map { it.value }
        happyResults.shouldContain("😀")
    }

    test("exactOrPrefixOnly prevents mid-word substring false positives") {
        val emojis = listOf(
            Emoji("🎨", "artist palette", listOf("art", "painting")),
            Emoji("🏃", "person running", listOf("marathon", "sprint")),
        )
        val falsePositive = emojis.searchByInput("rat", limit = 5, exactOrPrefixOnly = true)
        falsePositive.shouldBeEmpty()

        val middleSubstring = emojis.searchByInput("thon", limit = 5, exactOrPrefixOnly = true)
        middleSubstring.shouldBeEmpty()

        val prefixMatch = emojis.searchByInput("paint", limit = 5, exactOrPrefixOnly = true)
        prefixMatch.map { it.value } shouldContain "🎨"
    }

    test("EmoticonLayoutData parses bundled emoticons json cleanly") {
        val rawJson = assetFile("ime/media/emoticon/emoticons.json").readText()
        val layout = EmoticonLayoutData.fromJsonString(rawJson)
        layout.shouldNotBeNull()
        layout.name shouldBe "emoticons"
        val flat = layout.arrangement.flatten()
        flat.shouldNotBeEmpty()
        flat.map { it.icon } shouldContain ":-)"
        flat.map { it.icon } shouldContain "B-)"
    }
})
