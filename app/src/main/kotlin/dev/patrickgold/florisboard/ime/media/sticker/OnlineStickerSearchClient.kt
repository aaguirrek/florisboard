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
import dev.patrickgold.florisboard.ime.media.emoji.foldDiacritics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.ZipInputStream

enum class StickerOnlineSource(val badge: String, val displayName: String) {
    GETSTICKER("GS", "GetSticker"),
    WISTICKERS("WS", "WiStickers"),
}

data class RemoteStickerResult(
    val id: String,
    val label: String,
    val packName: String,
    val source: StickerOnlineSource,
    val previewUrl: String,
    val mediaUrl: String,
    val localFilePath: String? = null,
    val isAnimated: Boolean = false,
    val mimeType: String = "image/webp",
)

/**
 * Dual-source live sticker search client querying both GetSticker (`__NEXT_DATA__`)
 * and WiStickers (sitemap index + public `.wastickers` ZIP cache) with zero network in incognito.
 */
object OnlineStickerSearchClient {
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_HTML_BYTES = 2 * 1024 * 1024
    private const val MAX_ZIP_BYTES = 8 * 1024 * 1024
    private const val MAX_SINGLE_STICKER_BYTES = 2 * 1024 * 1024
    private const val MAX_CACHED_PACKS = 12
    private const val MAX_QUERY_CACHE_SIZE = 24
    private const val SITEMAP_TTL_MS = 60L * 60L * 1000L
    private const val QUERY_CACHE_TTL_MS = 10L * 60L * 1000L

    private val jsonParser = Json { ignoreUnknownKeys = true }
    private val nextDataRegex = Regex(
        """<script\s+id=["']__NEXT_DATA__["']\s+type=["']application/json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val locRegex = Regex("""<loc>\s*([^<\s]+)\s*</loc>""", RegexOption.IGNORE_CASE)
    private val linkDeDescargaRegex = Regex(""""linkDeDescarga"\s*:\s*"([^"]+)"""")
    private val driveIdRegex = Regex(
        """drive\.google\.com/(?:open\?id=|file/d/|uc\?[^"'<>\s]*id=)([A-Za-z0-9_-]{20,})""",
        RegexOption.IGNORE_CASE,
    )

    private val aliasMap: Map<String, List<String>> = mapOf(
        "pokemon" to listOf("pikachu"),
        "pikachu" to listOf("pikachu"),
        "pika" to listOf("pikachu"),
        "gato" to listOf("michi", "gato"),
        "gatos" to listOf("michi", "gato"),
        "cat" to listOf("michi", "gato"),
        "cats" to listOf("michi", "gato"),
        "michi" to listOf("michi", "gato"),
        "perro" to listOf("perro", "cheems", "dog"),
        "dog" to listOf("perro", "cheems"),
        "sad" to listOf("triste", "llor"),
        "love" to listOf("amor", "coraz", "love"),
        "amor" to listOf("amor", "coraz", "love"),
        "spongebob" to listOf("bobesponja"),
        "bob" to listOf("bobesponja"),
        "simpsons" to listOf("lossimpsons"),
        "capybara" to listOf("capibara"),
        "capibara" to listOf("capibara"),
        "penguin" to listOf("pinwi"),
        "pinguino" to listOf("pinwi"),
    )

    private val cacheMutex = Mutex()
    private var cachedSlugs: List<String> = emptyList()
    private var cachedSlugsAtMs: Long = 0L
    private val queryCache = LinkedHashMap<String, Pair<Long, List<RemoteStickerResult>>>(16, 0.75f, true)

    fun parseGetStickerSearchHtml(
        html: String,
        query: String,
        maxResults: Int = 28,
    ): List<RemoteStickerResult> {
        val nextDataMatch = nextDataRegex.find(html) ?: return emptyList()
        val rawJson = nextDataMatch.groupValues[1]
        val foldedQuery = foldDiacritics(query).trim()
        val queryTokens = foldedQuery.split(Regex("\\s+")).filter { it.length >= 2 }

        val packs = runCatching {
            val root = jsonParser.parseToJsonElement(rawJson).jsonObject
            root["props"]?.jsonObject?.get("pageProps")?.jsonObject?.get("data")?.jsonArray
        }.getOrNull() ?: return emptyList()

        data class ScoredPack(
            val score: Int,
            val shortId: String,
            val name: String,
            val isAnimated: Boolean,
            val urls: List<String>,
            val previews: List<String>,
        )

        val scored = mutableListOf<ScoredPack>()
        for (element in packs) {
            val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
            val shortId = obj["shortId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: continue
            val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { "Pack" }
            val isAnimated = (obj["anim"]?.jsonPrimitive?.intOrNull ?: 0) == 1
            val foldedName = foldDiacritics(name)
            val tagsArray = runCatching { obj["aiTags"]?.jsonArray }.getOrNull()
            val tags = tagsArray?.mapNotNull { runCatching { foldDiacritics(it.jsonPrimitive.content) }.getOrNull() }
                .orEmpty()
            val stickersArray = runCatching { obj["stickers"]?.jsonArray }.getOrNull() ?: continue

            val urls = mutableListOf<String>()
            val previews = mutableListOf<String>()
            for (stElem in stickersArray) {
                val stObj = runCatching { stElem.jsonObject }.getOrNull() ?: continue
                val orig = stObj["original"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                val thumb = stObj["thumb"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                val media = orig ?: thumb ?: continue
                val preview = thumb ?: media
                urls.add(media)
                previews.add(preview)
            }
            if (urls.isEmpty()) continue

            var score = 0
            if (foldedQuery.isNotEmpty() && foldedName.contains(foldedQuery)) {
                score += 3
            } else if (queryTokens.isNotEmpty() && queryTokens.all { foldedName.contains(it) }) {
                score += 3
            }
            if (queryTokens.isNotEmpty() && tags.any { tag -> queryTokens.any { tag.contains(it) } }) {
                score += 2
            }
            // Downrank title-stuffed packs containing "|" with missing/unrelated tags (e.g. "Meow meow | Pikachu!")
            if (name.contains('|') && tags.none { tag -> queryTokens.any { tag.contains(it) } }) {
                score = (score - 3).coerceAtLeast(0)
            }
            scored.add(ScoredPack(score, shortId, name, isAnimated, urls, previews))
        }

        val matching = scored.filter { it.score > 0 }.sortedByDescending { it.score }
        val selectedPacks = if (matching.isNotEmpty()) matching else emptyList()

        val seenUrls = HashSet<String>()
        val results = mutableListOf<RemoteStickerResult>()
        for (pack in selectedPacks) {
            for (i in pack.urls.indices) {
                if (i >= 10) break
                val mediaUrl = pack.urls[i]
                if (!seenUrls.add(mediaUrl)) continue
                results.add(
                    RemoteStickerResult(
                        id = "gs_${pack.shortId}_$i",
                        label = pack.name,
                        packName = pack.name,
                        source = StickerOnlineSource.GETSTICKER,
                        previewUrl = pack.previews[i],
                        mediaUrl = mediaUrl,
                        isAnimated = pack.isAnimated,
                        mimeType = if (mediaUrl.lowercase(Locale.ROOT).contains(".gif")) "image/gif" else "image/webp",
                    ),
                )
                if (results.size >= maxResults) return results
            }
        }
        return results
    }

    fun extractWiStickersSubSitemapUrl(sitemapIndexXml: String): String? {
        return locRegex.findAll(sitemapIndexXml)
            .map { it.groupValues[1].trim() }
            .firstOrNull { it.contains("dynamic-stickers_") && it.startsWith("https://") }
    }

    fun parseWiStickersSitemapSlugs(subSitemapXml: String): List<String> {
        val seen = LinkedHashSet<String>()
        val prefix = "https://www.wistickers.com/stickers/"
        for (match in locRegex.findAll(subSitemapXml)) {
            val url = match.groupValues[1].trim()
            if (!url.startsWith(prefix, ignoreCase = true)) continue
            val slug = url.substring(prefix.length).trim('/').lowercase(Locale.ROOT)
            if (slug.isNotEmpty() && slug.matches(Regex("[a-z0-9_-]+"))) {
                seen.add(slug)
            }
        }
        return seen.toList()
    }

    fun matchWiStickersSlugs(
        slugs: List<String>,
        query: String,
        limit: Int = 2,
    ): List<String> {
        val folded = foldDiacritics(query).lowercase(Locale.ROOT).trim()
        if (folded.isEmpty()) return emptyList()
        val compact = folded.replace(Regex("[^a-z0-9]"), "")
        if (compact.length < 2) return emptyList()
        val tokens = folded.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }

        val expandedTerms = LinkedHashSet<String>()
        expandedTerms.add(compact)
        tokens.forEach { token ->
            expandedTerms.add(token)
            aliasMap[token]?.forEach { expandedTerms.add(it) }
        }
        aliasMap[compact]?.forEach { expandedTerms.add(it) }

        val scored = slugs.mapNotNull { slug ->
            val slugCompact = slug.replace(Regex("[^a-z0-9]"), "")
            var score = 0
            for (term in expandedTerms) {
                val isPrimary = term == compact
                when {
                    slugCompact == term -> score = maxOf(score, if (isPrimary) 100 else 85)
                    slugCompact.startsWith(term) -> score = maxOf(score, if (isPrimary) 80 else 65)
                    term.length >= 3 && slugCompact.contains(term) -> score = maxOf(score, if (isPrimary) 60 else 45)
                }
            }
            if (score > 0) slug to score else null
        }

        return scored
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length })
            .take(limit)
            .map { it.first }
    }

    fun extractWiStickersDriveFileId(packHtml: String): String? {
        val jsonField = linkDeDescargaRegex.find(packHtml)?.groupValues?.get(1)
        if (jsonField != null) {
            val unescaped = jsonField.replace("\\/", "/").replace("\\u002F", "/")
            driveIdRegex.find(unescaped)?.groupValues?.get(1)?.let { return it }
        }
        val normalized = packHtml.replace("\\/", "/").replace("\\u002F", "/")
        return driveIdRegex.find(normalized)?.groupValues?.get(1)
    }

    fun extractWastickersZipToDir(
        zipStream: InputStream,
        targetDir: File,
        maxEntries: Int = 30,
    ): List<File> {
        if (!targetDir.exists() && !targetDir.mkdirs()) return emptyList()
        val canonicalRoot = targetDir.canonicalPath + File.separator
        val extracted = mutableListOf<File>()
        var totalBytes = 0L
        var scannedEntries = 0

        ZipInputStream(zipStream.buffered()).use { zis ->
            while (extracted.size < maxEntries) {
                val entry = zis.nextEntry ?: break
                if (++scannedEntries > 200) {
                    runCatching { zis.closeEntry() }
                    break
                }
                try {
                    val normalizedName = (entry.name ?: continue).removePrefix("/")
                    if (entry.isDirectory || !isSafeEntryName(normalizedName)) continue
                    val baseName = normalizedName.substringAfterLast('/')
                    val lowerBase = baseName.lowercase(Locale.ROOT)
                    if (baseName.startsWith(".") ||
                        normalizedName.contains("__MACOSX/", ignoreCase = true) ||
                        lowerBase == "title.txt" ||
                        lowerBase == "author.txt" ||
                        lowerBase.startsWith("tray.")
                    ) {
                        continue
                    }
                    val bytes = readBoundedBytes(zis, MAX_SINGLE_STICKER_BYTES) ?: continue
                    totalBytes += bytes.size.toLong()
                    if (totalBytes > MAX_ZIP_BYTES) break
                    val (mime, _) = StickerFormatUtils.detectStickerMimeAndAnimation(bytes) ?: continue
                    val ext = StickerFormatUtils.extensionForMime(mime)
                    val safeSlug = StickerFormatUtils.sanitizeFileSlug(baseName)
                    val fileName = "${String.format(Locale.ROOT, "%02d", extracted.size + 1)}_$safeSlug.$ext"
                    val outFile = File(targetDir, fileName).canonicalFile
                    if (!outFile.path.startsWith(canonicalRoot)) continue
                    if (StickerFormatUtils.writeBytesAtomically(outFile, bytes)) {
                        extracted.add(outFile)
                    }
                } finally {
                    runCatching { zis.closeEntry() }
                }
            }
        }
        return extracted.sortedBy { it.name }
    }

    suspend fun searchBothSources(
        context: Context,
        query: String,
        isIncognito: Boolean,
    ): List<RemoteStickerResult> {
        val trimmed = query.trim()
        if (isIncognito || trimmed.length < 2) return emptyList()
        val cacheKey = foldDiacritics(trimmed).lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        cacheMutex.withLock {
            queryCache[cacheKey]?.let { (ts, items) ->
                if (now - ts < QUERY_CACHE_TTL_MS) {
                    return items
                }
            }
        }

        val combined = coroutineScope {
            val gsDeferred = async(Dispatchers.IO) {
                runCatching { searchGetSticker(trimmed) }.getOrDefault(emptyList())
            }
            val wsDeferred = async(Dispatchers.IO) {
                runCatching { searchWiStickers(context.applicationContext, trimmed) }.getOrDefault(emptyList())
            }
            val gsList = gsDeferred.await()
            val wsList = wsDeferred.await()
            interleaveResults(gsList, wsList, maxTotal = 48)
        }

        if (combined.isNotEmpty()) {
            cacheMutex.withLock {
                queryCache[cacheKey] = System.currentTimeMillis() to combined
                while (queryCache.size > MAX_QUERY_CACHE_SIZE) {
                    val oldestKey = queryCache.entries.firstOrNull()?.key ?: break
                    queryCache.remove(oldestKey)
                }
            }
        }
        return combined
    }

    suspend fun prepareRemoteStickerFile(
        context: Context,
        item: RemoteStickerResult,
        isIncognito: Boolean,
    ): Pair<File, String>? = withContext(Dispatchers.IO) {
        val localPath = item.localFilePath
        if (!localPath.isNullOrBlank()) {
            val localFile = File(localPath)
            if (localFile.isFile && localFile.length() > 0L) {
                return@withContext localFile to item.mimeType
            }
        }
        if (isIncognito || !item.mediaUrl.startsWith("https://")) {
            return@withContext null
        }
        val shareDir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeId = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64).ifEmpty { "remote" }
        val existingWebp = File(shareDir, "remote_$safeId.webp")
        val existingGif = File(shareDir, "remote_$safeId.gif")
        val existingPng = File(shareDir, "remote_$safeId.png")
        for (candidate in listOf(existingWebp to "image/webp", existingGif to "image/gif", existingPng to "image/png")) {
            if (candidate.first.isFile && candidate.first.length() > 0L) {
                return@withContext candidate
            }
        }
        val bytes = httpGetBytes(item.mediaUrl, MAX_SINGLE_STICKER_BYTES) ?: return@withContext null
        val (mime, _) = StickerFormatUtils.detectStickerMimeAndAnimation(bytes) ?: return@withContext null
        val ext = StickerFormatUtils.extensionForMime(mime)
        val outFile = File(shareDir, "remote_$safeId.$ext")
        if (!StickerFormatUtils.writeBytesAtomically(outFile, bytes)) return@withContext null
        StickerFormatUtils.trimCacheDirectory(shareDir)
        outFile to mime
    }

    private fun searchGetSticker(query: String): List<RemoteStickerResult> {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val url = "https://getsticker.com/p/search/$encoded"
        val html = httpGetString(url, MAX_HTML_BYTES) ?: return emptyList()
        return parseGetStickerSearchHtml(html, query, maxResults = 28)
    }

    private suspend fun searchWiStickers(context: Context, query: String): List<RemoteStickerResult> {
        val slugs = loadWiStickersSlugs()
        if (slugs.isEmpty()) return emptyList()
        val matchedSlugs = matchWiStickersSlugs(slugs, query, limit = 2)
        if (matchedSlugs.isEmpty()) return emptyList()

        val rootCache = File(context.cacheDir, "remote_stickers").apply { mkdirs() }
        val results = mutableListOf<RemoteStickerResult>()
        for (slug in matchedSlugs) {
            val packCacheDir = File(rootCache, "ws_$slug")
            val cachedFiles = packCacheDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L && it.extension.lowercase(Locale.ROOT) in setOf("webp", "png", "gif") }
                ?.sortedBy { it.name }
                .orEmpty()

            val files = if (cachedFiles.isNotEmpty()) {
                packCacheDir.setLastModified(System.currentTimeMillis())
                cachedFiles
            } else {
                val packHtml = httpGetString("https://www.wistickers.com/stickers/$slug", MAX_HTML_BYTES) ?: continue
                val driveId = extractWiStickersDriveFileId(packHtml) ?: continue
                val downloadUrl = "https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t"
                val zipBytes = httpGetBytes(downloadUrl, MAX_ZIP_BYTES) ?: continue
                val extracted = extractWastickersZipToDir(ByteArrayInputStream(zipBytes), packCacheDir, maxEntries = 28)
                trimPackCacheDirs(rootCache)
                extracted
            }

            val displayPack = slug.replace('_', ' ').replace('-', ' ')
                .replaceFirstChar { it.titlecase(Locale.ROOT) }
            files.take(20).forEachIndexed { idx, file ->
                val mime = when (file.extension.lowercase(Locale.ROOT)) {
                    "gif" -> "image/gif"
                    "png" -> "image/png"
                    else -> "image/webp"
                }
                results.add(
                    RemoteStickerResult(
                        id = "ws_${slug}_$idx",
                        label = displayPack,
                        packName = displayPack,
                        source = StickerOnlineSource.WISTICKERS,
                        previewUrl = "",
                        mediaUrl = "",
                        localFilePath = file.absolutePath,
                        isAnimated = mime == "image/gif",
                        mimeType = mime,
                    ),
                )
            }
        }
        return results
    }

    private suspend fun loadWiStickersSlugs(): List<String> {
        val now = System.currentTimeMillis()
        cacheMutex.withLock {
            if (cachedSlugs.isNotEmpty() && now - cachedSlugsAtMs < SITEMAP_TTL_MS) {
                return cachedSlugs
            }
        }
        val indexXml = httpGetString("https://www.wistickers.com/sitemap.xml", 256 * 1024) ?: return emptyList()
        val subUrl = extractWiStickersSubSitemapUrl(indexXml) ?: return emptyList()
        val subXml = httpGetString(subUrl, 512 * 1024) ?: return emptyList()
        val slugs = parseWiStickersSitemapSlugs(subXml)
        if (slugs.isNotEmpty()) {
            cacheMutex.withLock {
                cachedSlugs = slugs
                cachedSlugsAtMs = System.currentTimeMillis()
            }
        }
        return slugs
    }

    private fun interleaveResults(
        primary: List<RemoteStickerResult>,
        secondary: List<RemoteStickerResult>,
        maxTotal: Int,
    ): List<RemoteStickerResult> {
        val out = ArrayList<RemoteStickerResult>(minOf(maxTotal, primary.size + secondary.size))
        val seenKeys = HashSet<String>()
        val maxLen = maxOf(primary.size, secondary.size)
        for (i in 0 until maxLen) {
            if (i < primary.size) {
                val item = primary[i]
                val key = item.mediaUrl.ifEmpty { item.localFilePath.orEmpty() }
                if (key.isNotEmpty() && seenKeys.add(key)) out.add(item)
                if (out.size >= maxTotal) break
            }
            if (i < secondary.size) {
                val item = secondary[i]
                val key = item.localFilePath?.ifEmpty { item.mediaUrl }.orEmpty()
                if (key.isNotEmpty() && seenKeys.add(key)) out.add(item)
                if (out.size >= maxTotal) break
            }
        }
        return out
    }

    private fun trimPackCacheDirs(rootCache: File) {
        val dirs = rootCache.listFiles()?.filter { it.isDirectory } ?: return
        if (dirs.size <= MAX_CACHED_PACKS) return
        dirs.sortedBy { it.lastModified() }
            .take(dirs.size - MAX_CACHED_PACKS)
            .forEach { it.deleteRecursively() }
    }

    private fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.startsWith("/") || name.contains("\\") || name.contains('\u0000')) return false
        return name.split('/').none { it == ".." }
    }

    private fun httpGetString(url: String, maxBytes: Int): String? {
        val bytes = httpGetBytes(url, maxBytes) ?: return null
        return bytes.toString(Charsets.UTF_8)
    }

    private fun httpGetBytes(url: String, maxBytes: Int): ByteArray? {
        if (!url.startsWith("https://")) return null
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
                setRequestProperty("Accept", "*/*")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                readBoundedBytes(conn.inputStream, maxBytes)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
