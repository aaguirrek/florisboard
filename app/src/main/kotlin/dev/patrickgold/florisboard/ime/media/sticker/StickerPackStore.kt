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

import android.content.Context
import android.graphics.Bitmap
import dev.patrickgold.florisboard.ime.media.emoji.foldDiacritics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

class StickerPackStore internal constructor(
    private val stickersRootDir: File,
) {
    constructor(context: Context) : this(File(context.filesDir, "stickers"))

    companion object {
        const val LIBRARY_FILE_NAME = "library.json"
        const val LIBRARY_BAK_FILE_NAME = "library.json.bak"
        const val MAX_RECENTS = 24
        const val MAX_ZIP_ENTRIES = 60
        const val MAX_ZIP_SCAN_ENTRIES = 500
        const val MAX_ZIP_TOTAL_BYTES = 64L * 1024 * 1024
        private const val DEFAULT_CUSTOM_BG = 0xFF000000L
        private const val DEFAULT_CUSTOM_ACCENT = 0xFF0050EFL
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val mutex = Mutex()
    private val _libraryState = MutableStateFlow(StickerLibraryState())
    val libraryState: StateFlow<StickerLibraryState> = _libraryState.asStateFlow()

    @Volatile
    private var isLoaded = false

    private val libraryFile: File
        get() = File(stickersRootDir, LIBRARY_FILE_NAME)

    private val backupFile: File
        get() = File(stickersRootDir, LIBRARY_BAK_FILE_NAME)

    suspend fun ensureLoaded() {
        if (isLoaded) return
        mutex.withLock {
            if (isLoaded) return
            withContext(Dispatchers.IO) {
                stickersRootDir.mkdirs()
                val loaded = readStateFile(libraryFile) ?: readStateFile(backupFile) ?: StickerLibraryState()
                _libraryState.value = loaded
                isLoaded = true
            }
        }
    }

    fun allPacks(state: StickerLibraryState = _libraryState.value): List<StickerPack> {
        return state.customPacks + StickerCatalog.BuiltInPacks
    }

    fun findStickerById(id: String, state: StickerLibraryState = _libraryState.value): StickerItem? {
        for (pack in state.customPacks) {
            pack.stickers.firstOrNull { it.id == id }?.let { return it }
        }
        return StickerCatalog.allStickers().firstOrNull { it.id == id }
    }

    fun favoriteStickers(state: StickerLibraryState = _libraryState.value): List<StickerItem> {
        return state.favoriteIds.mapNotNull { findStickerById(it, state) }
    }

    fun recentStickers(state: StickerLibraryState = _libraryState.value): List<StickerItem> {
        return state.recentIds.mapNotNull { findStickerById(it, state) }
    }

    fun searchAll(query: String, state: StickerLibraryState = _libraryState.value): List<StickerItem> {
        val q = foldDiacritics(query).trim()
        val all = allPacks(state).flatMap { it.stickers }
        if (q.isEmpty()) return all
        return all.filter { item ->
            foldDiacritics(item.label).contains(q) ||
                foldDiacritics(item.badgeText).contains(q) ||
                item.keywords.any { foldDiacritics(it).contains(q) }
        }
    }

    fun resolveStickerFile(item: StickerItem): File? {
        val rel = item.filePath ?: return null
        if (rel.isBlank() || rel.contains("..") || rel.startsWith("/") || rel.contains("\\")) {
            return null
        }
        return try {
            val rootCanonical = stickersRootDir.canonicalPath + File.separator
            val candidate = File(stickersRootDir, rel).canonicalFile
            if (!candidate.path.startsWith(rootCanonical)) {
                null
            } else {
                candidate.takeIf { it.isFile && it.length() > 0L }
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun createPack(
        name: String,
        icon: String = "⭐",
        source: String = "studio",
    ): StickerPack {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val safeName = StickerFormatUtils.sanitizePackName(name)
                val slug = StickerFormatUtils.sanitizeFileSlug(safeName)
                val packId = "pack_${slug}_${shortUuid()}"
                val now = System.currentTimeMillis()
                val newPack = StickerPack(
                    id = packId,
                    name = safeName,
                    icon = icon.ifBlank { "⭐" },
                    stickers = emptyList(),
                    isCustom = true,
                    source = source,
                    createdAtMs = now,
                )
                packDir(packId).mkdirs()
                val current = _libraryState.value
                val updated = current.copy(customPacks = current.customPacks + newPack)
                persistStateLocked(updated)
                newPack
            }
        }
    }

    suspend fun renamePack(packId: String, newName: String): Boolean {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                val safeName = StickerFormatUtils.sanitizePackName(newName)
                var changed = false
                val updatedPacks = current.customPacks.map { pack ->
                    if (pack.id == packId) {
                        changed = true
                        pack.copy(name = safeName)
                    } else {
                        pack
                    }
                }
                if (changed) {
                    persistStateLocked(current.copy(customPacks = updatedPacks))
                }
                changed
            }
        }
    }

    suspend fun deletePack(packId: String): Boolean {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                val target = current.customPacks.firstOrNull { it.id == packId } ?: return@withContext false
                val removedIds = target.stickers.mapTo(hashSetOf()) { it.id }
                val updated = current.copy(
                    customPacks = current.customPacks.filterNot { it.id == packId },
                    favoriteIds = current.favoriteIds.filterNot { it in removedIds },
                    recentIds = current.recentIds.filterNot { it in removedIds },
                )
                val dir = packDir(packId)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
                persistStateLocked(updated)
                true
            }
        }
    }

    suspend fun saveCustomStickerBitmap(
        packId: String,
        bitmap: Bitmap,
        label: String = "",
        keywords: List<String> = emptyList(),
    ): StickerItem? {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                if (current.customPacks.none { it.id == packId }) return@withContext null
                val now = System.currentTimeMillis()
                val safeLabel = label.trim().take(36).ifEmpty { "Sticker" }
                val slug = StickerFormatUtils.sanitizeFileSlug(safeLabel)
                val stickerId = "stk_${slug}_${shortUuid()}"
                val fileName = "$stickerId.webp"
                val outFile = File(packDir(packId), fileName)
                val ok = StickerFormatUtils.encodeBitmapToWebpFile(bitmap, outFile)
                if (!ok) return@withContext null
                val item = StickerItem(
                    id = stickerId,
                    label = safeLabel,
                    glyph = "🏷️",
                    badgeText = safeLabel.uppercase(Locale.ROOT).take(14),
                    bgHex = DEFAULT_CUSTOM_BG,
                    accentHex = DEFAULT_CUSTOM_ACCENT,
                    keywords = normalizeKeywords(keywords, safeLabel),
                    filePath = relativePath(packId, fileName),
                    mimeType = "image/webp",
                    isAnimated = false,
                    createdAtMs = now,
                )
                appendStickerToPackLocked(current, packId, item)
                item
            }
        }
    }

    suspend fun importRawStickerBytes(
        packId: String,
        bytes: ByteArray,
        originalName: String = "sticker",
        label: String = "",
        keywords: List<String> = emptyList(),
    ): StickerItem? {
        if (bytes.isEmpty() || bytes.size > StickerFormatUtils.MAX_IMPORT_BYTES) return null
        val (mime, animated) = StickerFormatUtils.detectStickerMimeAndAnimation(bytes) ?: return null
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                if (current.customPacks.none { it.id == packId }) return@withContext null
                val ext = StickerFormatUtils.extensionForMime(mime)
                val safeLabel = label.trim().take(36).ifEmpty {
                    StickerFormatUtils.sanitizePackName(originalName.substringBeforeLast('.')).take(24)
                }
                val slug = StickerFormatUtils.sanitizeFileSlug(originalName)
                val stickerId = "stk_${slug}_${shortUuid()}"
                val fileName = "$stickerId.$ext"
                val outFile = File(packDir(packId), fileName)
                if (!StickerFormatUtils.writeBytesAtomically(outFile, bytes)) {
                    return@withContext null
                }
                val item = StickerItem(
                    id = stickerId,
                    label = safeLabel,
                    glyph = if (animated) "🎞️" else "🏷️",
                    badgeText = safeLabel.uppercase(Locale.ROOT).take(14),
                    bgHex = DEFAULT_CUSTOM_BG,
                    accentHex = DEFAULT_CUSTOM_ACCENT,
                    keywords = normalizeKeywords(keywords, safeLabel),
                    filePath = relativePath(packId, fileName),
                    mimeType = mime,
                    isAnimated = animated,
                    createdAtMs = System.currentTimeMillis(),
                )
                appendStickerToPackLocked(current, packId, item)
                item
            }
        }
    }

    suspend fun saveRawStickerToSavedPack(
        bytes: ByteArray,
        originalName: String = "sticker",
        label: String = "",
        keywords: List<String> = emptyList(),
    ): StickerItem? {
        ensureLoaded()
        val existingPack = _libraryState.value.customPacks.firstOrNull {
            it.source == "online" && it.name.equals("Guardados", ignoreCase = true)
        }
        val targetPack = existingPack ?: createPack(
            name = "Guardados",
            icon = "⭐",
            source = "online",
        )
        return importRawStickerBytes(
            packId = targetPack.id,
            bytes = bytes,
            originalName = originalName,
            label = label,
            keywords = keywords,
        )
    }

    suspend fun importStickerArchiveZip(
        inputStream: InputStream,
        defaultPackName: String = "Pack importado",
    ): Pair<StickerPack, Int>? {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                var discoveredTitle: String? = null
                val staged = mutableListOf<Triple<String, ByteArray, Pair<String, Boolean>>>()
                var totalBytes = 0L
                var scannedEntries = 0

                ZipInputStream(inputStream.buffered()).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (++scannedEntries > MAX_ZIP_SCAN_ENTRIES) {
                            runCatching { zis.closeEntry() }
                            break
                        }
                        try {
                            val rawName = entry.name ?: continue
                            val normalizedName = rawName.removePrefix("/")
                            if (entry.isDirectory || !isSafeZipEntryName(normalizedName)) {
                                continue
                            }
                            val baseName = normalizedName.substringAfterLast('/')
                            val lowerBase = baseName.lowercase(Locale.ROOT)
                            if (baseName.startsWith(".") || normalizedName.contains("__MACOSX/", ignoreCase = true)) {
                                continue
                            }
                            if (lowerBase == "title.txt" && discoveredTitle == null) {
                                val titleBytes = readEntryBounded(zis, 256) ?: continue
                                discoveredTitle = titleBytes.toString(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
                                continue
                            }
                            if (lowerBase.startsWith("tray.")) {
                                continue
                            }
                            if (staged.size >= MAX_ZIP_ENTRIES) {
                                break
                            }
                            val entryBytes = readEntryBounded(zis, StickerFormatUtils.MAX_IMPORT_BYTES) ?: continue
                            totalBytes += entryBytes.size.toLong()
                            if (totalBytes > MAX_ZIP_TOTAL_BYTES) {
                                break
                            }
                            val detected = StickerFormatUtils.detectStickerMimeAndAnimation(entryBytes) ?: continue
                            staged.add(Triple(baseName, entryBytes, detected))
                        } finally {
                            runCatching { zis.closeEntry() }
                        }
                    }
                }

                if (staged.isEmpty()) return@withContext null

                val packName = StickerFormatUtils.sanitizePackName(discoveredTitle ?: defaultPackName)
                val slug = StickerFormatUtils.sanitizeFileSlug(packName)
                val packId = "pack_${slug}_${shortUuid()}"
                val dir = packDir(packId)
                dir.mkdirs()
                val dirCanonical = dir.canonicalPath + File.separator
                val importedItems = mutableListOf<StickerItem>()
                val now = System.currentTimeMillis()

                for ((index, triple) in staged.withIndex()) {
                    val (baseName, bytes, detected) = triple
                    val (mime, animated) = detected
                    val ext = StickerFormatUtils.extensionForMime(mime)
                    val itemSlug = StickerFormatUtils.sanitizeFileSlug(baseName)
                    val stickerId = "stk_${itemSlug}_${shortUuid()}"
                    val fileName = "$stickerId.$ext"
                    val outFile = File(dir, fileName).canonicalFile
                    if (!outFile.path.startsWith(dirCanonical)) continue
                    if (StickerFormatUtils.writeBytesAtomically(outFile, bytes)) {
                        val label = baseName.substringBeforeLast('.').replace('_', ' ').trim().take(28)
                            .ifEmpty { "Sticker ${index + 1}" }
                        importedItems.add(
                            StickerItem(
                                id = stickerId,
                                label = label,
                                glyph = if (animated) "🎞️" else "🏷️",
                                badgeText = label.uppercase(Locale.ROOT).take(14),
                                bgHex = DEFAULT_CUSTOM_BG,
                                accentHex = DEFAULT_CUSTOM_ACCENT,
                                keywords = normalizeKeywords(emptyList(), label),
                                filePath = relativePath(packId, fileName),
                                mimeType = mime,
                                isAnimated = animated,
                                createdAtMs = now + index,
                            ),
                        )
                    }
                }

                if (importedItems.isEmpty()) {
                    dir.deleteRecursively()
                    return@withContext null
                }

                val pack = StickerPack(
                    id = packId,
                    name = packName,
                    icon = "📦",
                    stickers = importedItems,
                    isCustom = true,
                    source = "zip",
                    createdAtMs = now,
                )
                val current = _libraryState.value
                persistStateLocked(current.copy(customPacks = current.customPacks + pack))
                pack to importedItems.size
            }
        }
    }

    suspend fun deleteSticker(packId: String, stickerId: String): Boolean {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                var removed: StickerItem? = null
                val updatedPacks = current.customPacks.map { pack ->
                    if (pack.id == packId) {
                        val kept = mutableListOf<StickerItem>()
                        for (item in pack.stickers) {
                            if (item.id == stickerId) {
                                removed = item
                            } else {
                                kept.add(item)
                            }
                        }
                        pack.copy(stickers = kept)
                    } else {
                        pack
                    }
                }
                val item = removed ?: return@withContext false
                resolveStickerFile(item)?.delete()
                val updated = current.copy(
                    customPacks = updatedPacks,
                    favoriteIds = current.favoriteIds.filterNot { it == stickerId },
                    recentIds = current.recentIds.filterNot { it == stickerId },
                )
                persistStateLocked(updated)
                true
            }
        }
    }

    suspend fun toggleFavorite(stickerId: String): Boolean {
        ensureLoaded()
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                val exists = stickerId in current.favoriteIds
                val updatedFavs = if (exists) {
                    current.favoriteIds.filterNot { it == stickerId }
                } else {
                    listOf(stickerId) + current.favoriteIds
                }
                persistStateLocked(current.copy(favoriteIds = updatedFavs))
                !exists
            }
        }
    }

    suspend fun recordRecent(stickerId: String, isIncognito: Boolean) {
        if (isIncognito) return
        ensureLoaded()
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = _libraryState.value
                if (current.recentIds.firstOrNull() == stickerId) return@withContext
                val updatedRecents = (listOf(stickerId) + current.recentIds.filterNot { it == stickerId })
                    .take(MAX_RECENTS)
                persistStateLocked(current.copy(recentIds = updatedRecents))
            }
        }
    }

    private fun appendStickerToPackLocked(current: StickerLibraryState, packId: String, item: StickerItem) {
        val updatedPacks = current.customPacks.map { pack ->
            if (pack.id == packId) {
                pack.copy(stickers = listOf(item) + pack.stickers)
            } else {
                pack
            }
        }
        persistStateLocked(current.copy(customPacks = updatedPacks))
    }

    private fun persistStateLocked(newState: StickerLibraryState) {
        stickersRootDir.mkdirs()
        val encoded = json.encodeToString(StickerLibraryState.serializer(), newState)
        val tmpFile = File(stickersRootDir, "$LIBRARY_FILE_NAME.tmp")
        tmpFile.writeText(encoded, Charsets.UTF_8)
        if (libraryFile.exists() && libraryFile.length() > 0L) {
            runCatching {
                libraryFile.copyTo(backupFile, overwrite = true)
            }
        }
        if (!tmpFile.renameTo(libraryFile)) {
            tmpFile.copyTo(libraryFile, overwrite = true)
            tmpFile.delete()
        }
        _libraryState.value = newState
    }

    private fun readStateFile(file: File): StickerLibraryState? {
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            json.decodeFromString(StickerLibraryState.serializer(), raw)
        }.getOrNull()
    }

    private fun packDir(packId: String): File {
        val safePackId = packId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(stickersRootDir, "packs/$safePackId")
    }

    private fun relativePath(packId: String, fileName: String): String {
        val safePackId = packId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "packs/$safePackId/$fileName"
    }

    private fun normalizeKeywords(keywords: List<String>, label: String): List<String> {
        val merged = buildList {
            addAll(keywords.map { it.trim() }.filter { it.isNotEmpty() })
            label.split(Regex("\\s+")).filter { it.length >= 2 }.forEach { add(it) }
        }
        return merged.distinctBy { foldDiacritics(it) }.take(16)
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.startsWith("/") || name.contains("\\") || name.contains('\u0000')) return false
        val segments = name.split('/')
        return segments.none { it == ".." }
    }

    private fun readEntryBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun shortUuid(): String = UUID.randomUUID().toString().replace("-", "").take(8)
}
