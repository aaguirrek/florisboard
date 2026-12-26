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

package dev.patrickgold.florisboard.ime.media

import dev.patrickgold.florisboard.ime.media.gif.GifSearchClient
import dev.patrickgold.florisboard.ime.media.sticker.StickerCatalog
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

class MediaStickersGifsTest : FunSpec({
    test("StickerCatalog ships 4 built-in packs and searches diacritic-insensitively across ES and EN") {
        StickerCatalog.BuiltInPacks shouldHaveSize 4
        StickerCatalog.allStickers().size shouldBeGreaterThanOrEqual 80

        val heart = StickerCatalog.search("corazon")
        heart.map { it.id } shouldContain "react_love"

        val coffee = StickerCatalog.search("cafe")
        coffee.map { it.id } shouldContain "react_coffee"

        val metro = StickerCatalog.search("cobalto")
        metro.map { it.id } shouldContain "metro_cobalto"
    }

    test("GifSearchClient parses Tenor v2 JSON responses cleanly and rejects unsafe URLs") {
        val tenorJson = """
            {
              "results": [
                {
                  "id": "t123",
                  "content_description": "Happy Dance",
                  "media_formats": {
                    "tinygif": {
                      "url": "https://media.tenor.com/tiny.gif",
                      "dims": [220, 160]
                    },
                    "nanogif": {
                      "url": "https://media.tenor.com/nano.gif",
                      "dims": [110, 80]
                    }
                  }
                },
                {
                  "id": "bad_http",
                  "content_description": "Insecure HTTP",
                  "media_formats": {
                    "tinygif": {
                      "url": "http://insecure.example/a.gif",
                      "dims": [100, 100]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = GifSearchClient.parseTenorResponse(tenorJson)
        parsed shouldHaveSize 1
        parsed[0].id shouldBe "t123"
        parsed[0].title shouldBe "Happy Dance"
        parsed[0].gifUrl shouldBe "https://media.tenor.com/tiny.gif"
        parsed[0].previewUrl shouldBe "https://media.tenor.com/nano.gif"
        parsed[0].width shouldBe 220
        parsed[0].height shouldBe 160
    }

    test("GifSearchClient parses GIPHY JSON responses and handles malformed JSON gracefully") {
        val giphyJson = """
            {
              "data": [
                {
                  "id": "g456",
                  "title": "Thumbs Up",
                  "images": {
                    "fixed_height": {
                      "url": "https://media.giphy.com/full.gif",
                      "width": "200",
                      "height": "150"
                    },
                    "fixed_height_small": {
                      "url": "https://media.giphy.com/small.gif"
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = GifSearchClient.parseGiphyResponse(giphyJson)
        parsed shouldHaveSize 1
        parsed[0].id shouldBe "g456"
        parsed[0].title shouldBe "Thumbs Up"
        parsed[0].gifUrl shouldBe "https://media.giphy.com/full.gif"
        parsed[0].previewUrl shouldBe "https://media.giphy.com/small.gif"
        parsed[0].width shouldBe 200
        parsed[0].height shouldBe 150

        GifSearchClient.parseTenorResponse("{broken").shouldBeEmpty()
        GifSearchClient.parseGiphyResponse("not json").shouldBeEmpty()
    }

    test("GifSearchClient offline search supports ES and EN queries and stays strictly offline in incognito") {
        val fire = GifSearchClient.searchOffline("fuego")
        fire.shouldNotBeEmpty()
        fire.first().id shouldBe "offline_fuego"

        val coffee = GifSearchClient.searchOffline("cafe")
        coffee.shouldNotBeEmpty()
        coffee.first().id shouldBe "offline_cafe"

        val incognitoResult = GifSearchClient.search("amor", isIncognito = true)
        incognitoResult.second shouldBe false
        incognitoResult.first.shouldNotBeEmpty()
    }

    test("GifSearchClient builds GIPHY trending and search URLs safely and returns null without key") {
        GifSearchClient.buildGiphyRequestUrl("risa", "") shouldBe null
        GifSearchClient.buildGiphyRequestUrl("risa", "   ") shouldBe null

        GifSearchClient.buildGiphyRequestUrl("", "demo_key", limit = 16) shouldBe
            "https://api.giphy.com/v1/gifs/trending?api_key=demo_key&limit=16&rating=g"
        GifSearchClient.buildGiphyRequestUrl("Trending", "demo_key", limit = 24) shouldBe
            "https://api.giphy.com/v1/gifs/trending?api_key=demo_key&limit=24&rating=g"

        GifSearchClient.buildGiphyRequestUrl("café feliz", "demo_key", limit = 20) shouldBe
            "https://api.giphy.com/v1/gifs/search?api_key=demo_key&q=caf%C3%A9+feliz&limit=20&rating=g&lang=es"
    }
})
