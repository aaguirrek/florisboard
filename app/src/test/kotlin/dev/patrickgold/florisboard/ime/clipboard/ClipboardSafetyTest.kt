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

package dev.patrickgold.florisboard.ime.clipboard

import dev.patrickgold.florisboard.ime.clipboard.provider.Converters
import dev.patrickgold.florisboard.lib.util.NetworkUtils
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ClipboardSafetyTest : FunSpec({
    val converters = Converters()

    test("Converters never emit or parse literal null or blank URIs") {
        converters.stringFromUri(null) shouldBe null
        converters.uriFromString(null) shouldBe null
        converters.uriFromString("") shouldBe null
        converters.uriFromString("   ") shouldBe null
        converters.uriFromString("null") shouldBe null
    }

    test("NetworkUtils rejects multiline and oversized clipboard snippets safely") {
        val multilineSnippet = "https://example.com\nconst a = 1;\nfoo@bar.com"
        NetworkUtils.isUrl(multilineSnippet) shouldBe false
        NetworkUtils.isEmailAddress(multilineSnippet) shouldBe false
        NetworkUtils.isPhoneNumber(multilineSnippet) shouldBe false

        val longUrl = "https://example.com/" + "a".repeat(5000)
        NetworkUtils.isUrl(longUrl) shouldBe false
        NetworkUtils.isEmailAddress(longUrl) shouldBe false
        NetworkUtils.isPhoneNumber(longUrl) shouldBe false
    }

    test("NetworkUtils still recognizes valid single-line URLs, emails, and phone numbers") {
        NetworkUtils.isUrl("https://getsticker.com/p/search/pikachu") shouldBe true
        NetworkUtils.isEmailAddress("usuario@example.com") shouldBe true
        NetworkUtils.isPhoneNumber("+51 987 654 321") shouldBe true
    }
})
