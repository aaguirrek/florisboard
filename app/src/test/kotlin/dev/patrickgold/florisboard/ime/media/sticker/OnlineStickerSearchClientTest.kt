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

package dev.patrickgold.florisboard.ime.media.sticker

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OnlineStickerSearchClientTest : FunSpec({
    test("parseGetStickerSearchHtml ranks matching packs, skips unrelated fallbacks and spam titles, and parses anim flag") {
        val html = """
            <html><head></head><body>
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "data": [
                    {
                      "shortId": "ESXphM",
                      "name": "Cute Pikachu",
                      "anim": 1,
                      "aiTags": ["pikachu", "cute", "anime"],
                      "stickers": [
                        {"thumb": "https://img.zthd.io/us/t1.webp", "original": "https://img.zthd.io/us/o1.webp"},
                        {"thumb": "https://img.zthd.io/us/t2.webp", "original": "https://img.zthd.io/us/o2.webp"}
                      ]
                    },
                    {
                      "shortId": "vWEZGO",
                      "name": "Meow meow | Pikachu!",
                      "anim": 0,
                      "aiTags": null,
                      "stickers": [
                        {"thumb": "https://img.zthd.io/us/cat.webp", "original": "https://img.zthd.io/us/cat.webp"}
                      ]
                    },
                    {
                      "shortId": "NO_MATCH",
                      "name": "Buenos días",
                      "anim": 0,
                      "aiTags": ["morning"],
                      "stickers": [
                        {"thumb": "https://img.zthd.io/us/gm.webp", "original": "https://img.zthd.io/us/gm.webp"}
                      ]
                    }
                  ]
                }
              }
            }
            </script>
            </body></html>
        """.trimIndent()

        val parsed = OnlineStickerSearchClient.parseGetStickerSearchHtml(html, "pikachu")
        parsed shouldHaveSize 2
        parsed[0].id shouldBe "gs_ESXphM_0"
        parsed[0].source shouldBe StickerOnlineSource.GETSTICKER
        parsed[0].isAnimated shouldBe true
        parsed[0].mediaUrl shouldBe "https://img.zthd.io/us/o1.webp"
        parsed.none { it.packName.contains("Buenos") } shouldBe true
        parsed.none { it.packName.contains("Meow") } shouldBe true

        OnlineStickerSearchClient.parseGetStickerSearchHtml("<html>no next data</html>", "pikachu").shouldBeEmpty()
    }

    test("WiStickers sitemap XML parsing and slug matching with ES/EN aliases") {
        val indexXml = """
            <sitemapindex>
              <sitemap><loc>https://www.wistickers.com/blog-posts-sitemap.xml</loc></sitemap>
              <sitemap><loc>https://www.wistickers.com/dynamic-stickers_p_abc_0_5000-sitemap.xml</loc></sitemap>
            </sitemapindex>
        """.trimIndent()
        OnlineStickerSearchClient.extractWiStickersSubSitemapUrl(indexXml) shouldBe
            "https://www.wistickers.com/dynamic-stickers_p_abc_0_5000-sitemap.xml"

        val subXml = """
            <urlset>
              <url><loc>https://www.wistickers.com/stickers/pikachu</loc></url>
              <url><loc>https://www.wistickers.com/stickers/michis</loc></url>
              <url><loc>https://www.wistickers.com/stickers/gatoscute</loc></url>
              <url><loc>https://www.wistickers.com/stickers/bobesponja</loc></url>
            </urlset>
        """.trimIndent()
        val slugs = OnlineStickerSearchClient.parseWiStickersSitemapSlugs(subXml)
        slugs shouldContain "pikachu"
        slugs shouldContain "michis"
        OnlineStickerSearchClient.matchWiStickersSlugs(slugs, "pokemon") shouldBe listOf("pikachu")
        OnlineStickerSearchClient.matchWiStickersSlugs(slugs, "gato", limit = 2) shouldBe listOf("gatoscute", "michis")
        OnlineStickerSearchClient.matchWiStickersSlugs(slugs, "spongebob") shouldBe listOf("bobesponja")
    }

    test("extractWiStickersDriveFileId reads JSON-escaped linkDeDescarga and anchor href") {
        val jsonEscaped = """{"linkDeDescarga":"https:\/\/drive.google.com\/open?id=1wZLvRr1HzDFvwvliP9GGsHH6qEOGxUhb"}"""
        OnlineStickerSearchClient.extractWiStickersDriveFileId(jsonEscaped) shouldBe "1wZLvRr1HzDFvwvliP9GGsHH6qEOGxUhb"

        val fileLink = """<a href="https://drive.google.com/file/d/1h-MJ-DROkrQqTIeo0FlVPzMIQ0F8E4ph/view?usp=sharing">dl</a>"""
        OnlineStickerSearchClient.extractWiStickersDriveFileId(fileLink) shouldBe "1h-MJ-DROkrQqTIeo0FlVPzMIQ0F8E4ph"

        OnlineStickerSearchClient.extractWiStickersDriveFileId("<html>no drive link</html>").shouldBeNull()
    }

    test("extractWastickersZipToDir handles leading slash entries, skips metadata/tray, and blocks zip-slip") {
        val webpHeader = ByteArray(32).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8 ".toByteArray().copyInto(this, 12)
        }
        val zipOut = ByteArrayOutputStream()
        ZipOutputStream(zipOut).use { zos ->
            zos.putNextEntry(ZipEntry("/title.txt"))
            zos.write("PIKACHU".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("/tray.png"))
            zos.write(webpHeader)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("/../evil.webp"))
            zos.write(webpHeader)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("/1582702350.webp"))
            zos.write(webpHeader)
            zos.closeEntry()
        }

        val dir = kotlin.io.path.createTempDirectory("ws_test_").toFile()
        try {
            val extracted = OnlineStickerSearchClient.extractWastickersZipToDir(
                zipStream = zipOut.toByteArray().inputStream(),
                targetDir = dir,
            )
            extracted shouldHaveSize 1
            extracted[0].name.endsWith(".webp") shouldBe true
            extracted.map { it.name }.shouldNotContain("evil.webp")
        } finally {
            dir.deleteRecursively()
        }
    }
})
