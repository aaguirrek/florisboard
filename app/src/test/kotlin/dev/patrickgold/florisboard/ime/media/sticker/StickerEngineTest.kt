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
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StickerEngineTest : FunSpec({

    fun makeStaticWebpBytes(): ByteArray {
        return byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x14, 0x00, 0x00, 0x00,
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(),
            'V'.code.toByte(), 'P'.code.toByte(), '8'.code.toByte(), ' '.code.toByte(),
            0x08, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        )
    }

    fun makeAnimatedWebpBytes(): ByteArray {
        return byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x1A, 0x00, 0x00, 0x00,
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(),
            'V'.code.toByte(), 'P'.code.toByte(), '8'.code.toByte(), 'X'.code.toByte(),
            0x0A, 0x00, 0x00, 0x00,
            0x02, 0x00, 0x00, 0x00, // bit 0x02 = animation flag
            0xFF.toByte(), 0x01, 0x00,
            0xFF.toByte(), 0x01, 0x00,
        )
    }

    fun makeAnimatedWebpViaAnimChunk(): ByteArray {
        return byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x1E, 0x00, 0x00, 0x00,
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(),
            'V'.code.toByte(), 'P'.code.toByte(), '8'.code.toByte(), 'X'.code.toByte(),
            0x0A, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            'A'.code.toByte(), 'N'.code.toByte(), 'I'.code.toByte(), 'M'.code.toByte(),
            0x06, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        )
    }

    fun makeGifBytes(): ByteArray = "GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.ISO_8859_1)

    fun makePngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D,
    )

    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun createTempDir(): File = Files.createTempDirectory("sticker_engine_test").toFile()

    test("StickerFormatUtils detects static WebP, animated WebP, GIF, PNG, and unknown bytes") {
        val staticWebp = makeStaticWebpBytes()
        val animWebp = makeAnimatedWebpBytes()
        val animChunkWebp = makeAnimatedWebpViaAnimChunk()
        val gif = makeGifBytes()
        val png = makePngBytes()
        val unknown = "not-an-image".toByteArray()

        StickerFormatUtils.isWebp(staticWebp).shouldBeTrue()
        StickerFormatUtils.isAnimatedWebp(staticWebp).shouldBeFalse()
        StickerFormatUtils.detectStickerMimeAndAnimation(staticWebp) shouldBe ("image/webp" to false)

        StickerFormatUtils.isWebp(animWebp).shouldBeTrue()
        StickerFormatUtils.isAnimatedWebp(animWebp).shouldBeTrue()
        StickerFormatUtils.detectStickerMimeAndAnimation(animWebp) shouldBe ("image/webp" to true)

        StickerFormatUtils.isAnimatedWebp(animChunkWebp).shouldBeTrue()
        StickerFormatUtils.detectStickerMimeAndAnimation(animChunkWebp) shouldBe ("image/webp" to true)

        StickerFormatUtils.isGif(gif).shouldBeTrue()
        StickerFormatUtils.detectStickerMimeAndAnimation(gif) shouldBe ("image/gif" to true)

        StickerFormatUtils.isPng(png).shouldBeTrue()
        StickerFormatUtils.detectStickerMimeAndAnimation(png) shouldBe ("image/png" to false)

        StickerFormatUtils.detectStickerMimeAndAnimation(unknown).shouldBeNull()
    }

    test("StickerFormatUtils sanitizes names and trims cache directory") {
        StickerFormatUtils.sanitizePackName("   Mi\tPack\nEspecial   ") shouldBe "Mi Pack Especial"
        StickerFormatUtils.sanitizePackName("   ") shouldBe "Mis stickers"
        StickerFormatUtils.sanitizeFileSlug("Pika_Sticker (1).webp") shouldBe "pika_sticker_1"
        StickerFormatUtils.sanitizeFileSlug("...").shouldBe("sticker")

        val dir = createTempDir()
        try {
            for (i in 0 until 6) {
                val f = File(dir, "item_$i.webp")
                f.writeBytes(ByteArray(100) { i.toByte() })
                f.setLastModified(1_000L + i * 100L)
            }
            StickerFormatUtils.trimCacheDirectory(dir, maxFiles = 3, maxTotalBytes = 10_000L)
            val remaining = dir.listFiles()?.map { it.name }?.sorted().orEmpty()
            remaining shouldBe listOf("item_3.webp", "item_4.webp", "item_5.webp")
        } finally {
            dir.deleteRecursively()
        }
    }

    test("solid background BFS clears black exterior while preserving interior black ear enclosed by white outline") {
        val w = 32
        val h = 32
        val black = argb(255, 0, 0, 0)
        val white = argb(255, 255, 255, 255)
        val yellow = argb(255, 255, 210, 0)
        val pixels = IntArray(w * h) { black }

        // Draw white die-cut outline ring from (8..23, 8..23)
        for (y in 8..23) {
            for (x in 8..23) {
                pixels[y * w + x] = white
            }
        }
        // Fill body yellow inside outline
        for (y in 10..21) {
            for (x in 10..21) {
                pixels[y * w + x] = yellow
            }
        }
        // Interior black ear tips / eyes surrounded by yellow + white outline
        pixels[12 * w + 12] = black
        pixels[12 * w + 13] = black
        pixels[13 * w + 12] = black
        pixels[13 * w + 13] = black

        val mask = StickerCutoutEngine.removeSolidBackgroundFromBorders(pixels, w, h, tolerance = 25)
        // Exterior corners become fully transparent
        (mask[0].toInt() and 0xFF) shouldBe 0
        (mask[w - 1].toInt() and 0xFF) shouldBe 0
        (mask[(h - 1) * w].toInt() and 0xFF) shouldBe 0
        // White outline remains opaque
        (mask[8 * w + 15].toInt() and 0xFF) shouldBe 255
        // Interior black detail MUST stay 100% opaque
        (mask[12 * w + 12].toInt() and 0xFF) shouldBe 255
        (mask[13 * w + 13].toInt() and 0xFF) shouldBe 255
    }

    test("solid background BFS clears 2-tone fake checkerboard exterior") {
        val w = 32
        val h = 32
        val lightGray = argb(255, 238, 238, 238)
        val darkGray = argb(255, 200, 200, 200)
        val subjectRed = argb(255, 220, 40, 40)

        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if (((x / 4) + (y / 4)) % 2 == 0) lightGray else darkGray
        }
        for (y in 10..21) {
            for (x in 10..21) {
                pixels[y * w + x] = subjectRed
            }
        }

        val mask = StickerCutoutEngine.removeSolidBackgroundFromBorders(pixels, w, h, tolerance = 22)
        (mask[0].toInt() and 0xFF) shouldBe 0
        (mask[4].toInt() and 0xFF) shouldBe 0
        (mask[15 * w + 15].toInt() and 0xFF) shouldBe 255
    }

    test("applyBrushStrokesToMask supports erase, restore, and undo") {
        val w = 24
        val h = 24
        val baseMask = ByteArray(w * h) { 255.toByte() }
        val eraseStroke = BrushStroke(isErase = true, radiusNorm = 0.2f, points = listOf(0.5f to 0.5f))
        val erased = StickerCutoutEngine.applyBrushStrokesToMask(baseMask, w, h, listOf(eraseStroke))
        (erased[12 * w + 12].toInt() and 0xFF) shouldBe 0

        val restoreStroke = BrushStroke(isErase = false, radiusNorm = 0.2f, points = listOf(0.5f to 0.5f))
        val restored = StickerCutoutEngine.applyBrushStrokesToMask(baseMask, w, h, listOf(eraseStroke, restoreStroke))
        (restored[12 * w + 12].toInt() and 0xFF) shouldBe 255
    }

    test("composeStickerPixels generates smooth white die-cut outline around foreground") {
        val w = 48
        val h = 48
        val red = argb(255, 220, 30, 30)
        val pixels = IntArray(w * h) { 0 }
        for (y in 18..29) {
            for (x in 18..29) {
                pixels[y * w + x] = red
            }
        }

        val composed = StickerCutoutEngine.composeStickerPixels(
            sourcePixels = pixels,
            mask = null,
            width = w,
            height = h,
            addWhiteOutline = true,
            outlinePx = 4,
            autoCenterAndPad = false,
        )
        // Center stays red
        composed[24 * w + 24] shouldBe red
        // Pixel 2px outside edge (16, 24) should become white outline
        val haloPixel = composed[24 * w + 16]
        ((haloPixel ushr 24) and 0xFF) shouldBe 255
        ((haloPixel ushr 16) and 0xFF) shouldBe 255
        ((haloPixel ushr 8) and 0xFF) shouldBe 255
        (haloPixel and 0xFF) shouldBe 255
        // Far corner stays transparent
        ((composed[0] ushr 24) and 0xFF) shouldBe 0
    }

    test("StickerPackStore persists packs, imports animated WebP/GIF, handles zip-slip, backup recovery, favorites, recents, and incognito") {
        val dir = createTempDir()
        try {
            val store = StickerPackStore(dir)
            val pack = store.createPack("Favoritos Test")
            store.renamePack(pack.id, "Mis Memes").shouldBeTrue()

            val animWebp = store.importRawStickerBytes(pack.id, makeAnimatedWebpBytes(), "bailando.webp", label = "Bailando Café", keywords = listOf("fiesta"))
            animWebp.shouldNotBeNull()
            animWebp.isAnimated.shouldBeTrue()
            animWebp.mimeType shouldBe "image/webp"

            val gif = store.importRawStickerBytes(pack.id, makeGifBytes(), "risa.gif", label = "Risa")
            gif.shouldNotBeNull()
            gif.isAnimated.shouldBeTrue()
            gif.mimeType shouldBe "image/gif"

            // Unsupported bytes rejected
            store.importRawStickerBytes(pack.id, "invalid".toByteArray(), "bad.txt").shouldBeNull()

            // Search with diacritics folded across custom + built-in packs
            val searchHits = store.searchAll("cafe")
            searchHits.any { it.id == animWebp.id }.shouldBeTrue()

            // Favorites & recents (respecting incognito)
            store.toggleFavorite(animWebp.id).shouldBeTrue()
            store.libraryState.value.favoriteIds shouldContain animWebp.id
            store.recordRecent(animWebp.id, isIncognito = true)
            store.libraryState.value.recentIds.shouldNotContain(animWebp.id)
            for (i in 0 until 30) {
                store.recordRecent("fake_$i", isIncognito = false)
            }
            store.libraryState.value.recentIds.size shouldBe StickerPackStore.MAX_RECENTS

            // Canonical path traversal guard
            val escapeItem = animWebp.copy(filePath = "../../etc/passwd")
            store.resolveStickerFile(escapeItem).shouldBeNull()

            // Reload from disk and verify persistence
            val reloaded = StickerPackStore(dir)
            reloaded.ensureLoaded()
            reloaded.libraryState.value.customPacks.first().name shouldBe "Mis Memes"
            reloaded.libraryState.value.customPacks.first().stickers.size shouldBe 2

            // Corrupt primary library.json and confirm automatic .bak recovery
            val primaryJson = File(dir, StickerPackStore.LIBRARY_FILE_NAME)
            val bakJson = File(dir, StickerPackStore.LIBRARY_BAK_FILE_NAME)
            bakJson.exists().shouldBeTrue()
            primaryJson.writeText("{corrupt json")
            val recovered = StickerPackStore(dir)
            recovered.ensureLoaded()
            recovered.libraryState.value.customPacks.size shouldBe 1

            // Zip import with title.txt, tray.png skip, and zip-slip entry rejection
            val zipOut = ByteArrayOutputStream()
            ZipOutputStream(zipOut).use { zos ->
                zos.putNextEntry(ZipEntry("title.txt"))
                zos.write("Pack ZIP".toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("tray.png"))
                zos.write(makePngBytes())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("../evil.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("uno.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("dos.png"))
                zos.write(makePngBytes())
                zos.closeEntry()
            }
            val zipResult = recovered.importStickerArchiveZip(zipOut.toByteArray().inputStream())
            zipResult.shouldNotBeNull()
            zipResult.first.name shouldBe "Pack ZIP"
            zipResult.second shouldBe 2
            zipResult.first.stickers.size shouldBeGreaterThan 0

            // Delete pack removes directory and clears its favorites
            val firstPackId = pack.id
            recovered.deletePack(firstPackId).shouldBeTrue()
            recovered.libraryState.value.favoriteIds.shouldNotContain(animWebp.id)
        } finally {
            dir.deleteRecursively()
        }
    }

    test("StickerPackStore stops scanning zip archives exceeding MAX_ZIP_SCAN_ENTRIES") {
        val dir = createTempDir()
        try {
            val store = StickerPackStore(dir)
            val zipOut = ByteArrayOutputStream()
            ZipOutputStream(zipOut).use { zos ->
                repeat(StickerPackStore.MAX_ZIP_SCAN_ENTRIES + 10) { idx ->
                    zos.putNextEntry(ZipEntry("dummy_$idx.txt"))
                    zos.write("x".toByteArray())
                    zos.closeEntry()
                }
                zos.putNextEntry(ZipEntry("late_valid.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()
            }
            store.importStickerArchiveZip(zipOut.toByteArray().inputStream()).shouldBeNull()
        } finally {
            dir.deleteRecursively()
        }
    }

    test("ImeUiMode.STICKERS and ImeUiMode.GIFS round-trip cleanly through ImeStateFlags") {
        val stickersFlags = dev.patrickgold.florisboard.ime.keyboard3.ImeStateFlags()
            .withImeUiMode(dev.patrickgold.florisboard.ime.ImeUiMode.STICKERS)
        stickersFlags.imeUiMode shouldBe dev.patrickgold.florisboard.ime.ImeUiMode.STICKERS

        val gifsFlags = dev.patrickgold.florisboard.ime.keyboard3.ImeStateFlags()
            .withImeUiMode(dev.patrickgold.florisboard.ime.ImeUiMode.GIFS)
        gifsFlags.imeUiMode shouldBe dev.patrickgold.florisboard.ime.ImeUiMode.GIFS
    }

    test("QuickActionArrangement puts IA, Clipboard, Stickers, GIF first with sticky Mic and upgrades legacy arrangements") {
        val aiAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ShowWritingAssistPanel,
        )
        val stickersAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ShowStickersPanel,
        )
        val gifsAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ShowGifsPanel,
        )
        val clipboardAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ShowClipboardPanel,
        )
        val micAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ExternalVoiceInput,
        )
        val settingsAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.Settings,
        )
        val mediaAction = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction.InsertK3Descriptor(
            dev.patrickgold.florisboard.ime.keyboard3.ImeActions.ShowMediaPanel,
        )
        val defaultArrangement = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement.Default
        defaultArrangement.stickyAction shouldBe micAction
        defaultArrangement.dynamicActions[0] shouldBe aiAction
        defaultArrangement.dynamicActions[1] shouldBe clipboardAction
        defaultArrangement.dynamicActions[2] shouldBe stickersAction
        defaultArrangement.dynamicActions[3] shouldBe gifsAction

        // Version 2 migration promotes IA, Clipboard, Stickers, GIF, pins Mic sticky, and retains prior sticky/other tools
        val beta10Saved = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement(
            stickyAction = settingsAction,
            dynamicActions = listOf(aiAction, stickersAction, gifsAction, mediaAction, clipboardAction),
            hiddenActions = emptyList(),
        )
        val upgradedOrder = beta10Saved.applySamsungToolbarOrder()
        upgradedOrder.stickyAction shouldBe micAction
        upgradedOrder.dynamicActions.take(4) shouldBe listOf(aiAction, clipboardAction, stickersAction, gifsAction)
        upgradedOrder.dynamicActions shouldContain settingsAction
        upgradedOrder.dynamicActions shouldContain mediaAction
        upgradedOrder.hiddenActions.shouldNotContain(clipboardAction)

        // Legacy saved arrangement without ShowStickersPanel/ShowGifsPanel gets both prepended
        val legacy = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement(
            stickyAction = null,
            dynamicActions = listOf(mediaAction),
            hiddenActions = emptyList(),
        )
        val legacyJson = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement.Serializer.serialize(legacy)
        val upgraded = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement.Serializer.deserialize(legacyJson)
        upgraded.dynamicActions[0] shouldBe stickersAction
        upgraded.dynamicActions[1] shouldBe gifsAction
        upgraded.dynamicActions shouldContain mediaAction

        // User intentionally hiding ShowStickersPanel and ShowGifsPanel keeps them hidden
        val userHidden = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement(
            stickyAction = null,
            dynamicActions = listOf(mediaAction),
            hiddenActions = listOf(stickersAction, gifsAction),
        )
        val hiddenJson = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement.Serializer.serialize(userHidden)
        val reloadedHidden = dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickActionArrangement.Serializer.deserialize(hiddenJson)
        reloadedHidden.hiddenActions shouldContain stickersAction
        reloadedHidden.hiddenActions shouldContain gifsAction
        reloadedHidden.dynamicActions.shouldNotContain(stickersAction)
        reloadedHidden.dynamicActions.shouldNotContain(gifsAction)
    }

    test("StickerCatalog preloads verified Pikachu WebP pack as first BuiltInPack") {
        val firstPack = StickerCatalog.BuiltInPacks.first()
        firstPack.id shouldBe "pikachu_builtin"
        firstPack.name shouldBe "Pikachu"
        firstPack.stickers.size shouldBe 59
        val assetsRoot = File("src/main/assets")
        firstPack.stickers.forEach { item ->
            item.isBundledAsset.shouldBeTrue()
            val path = item.assetPath!!
            File(assetsRoot, path).let { f ->
                f.isFile.shouldBeTrue()
                (f.length() > 1000L).shouldBeTrue()
            }
        }
        val hits = StickerCatalog.search("pikachu")
        hits.size shouldBe 59
    }

    test("StickerPackStore imports real .wastickers archives with single leading slash and rejects traversal or double slash") {
        val dir = createTempDir()
        try {
            val store = StickerPackStore(dir)
            val zipOut = ByteArrayOutputStream()
            ZipOutputStream(zipOut).use { zos ->
                zos.putNextEntry(ZipEntry("/title.txt"))
                zos.write("PIKACHU WS".toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("/../evil.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("//double.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("/1582702350.webp"))
                zos.write(makeStaticWebpBytes())
                zos.closeEntry()
            }
            val imported = store.importStickerArchiveZip(zipOut.toByteArray().inputStream())
            imported.shouldNotBeNull()
            imported.first.name shouldBe "PIKACHU WS"
            imported.second shouldBe 1
        } finally {
            dir.deleteRecursively()
        }
    }
})
