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

package dev.patrickgold.florisboard.ime.media.gif

import android.content.Context
import dev.patrickgold.florisboard.BuildConfig
import dev.patrickgold.florisboard.ime.media.emoji.foldDiacritics
import dev.patrickgold.florisboard.ime.media.sticker.StickerFormatUtils
import dev.patrickgold.florisboard.ime.media.sticker.StickerRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GifSearchClient {
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 8000
    private const val MAX_GIF_BYTES = 8 * 1024 * 1024

    private val jsonParser = Json { ignoreUnknownKeys = true }

    val BuiltInReactions: List<GifItem> = listOf(
        GifItem("offline_risa", "Risa", "", "", fallbackEmoji = "😂", keywords = listOf("risa", "jaja", "funny", "lol", "laugh", "trending")),
        GifItem("offline_amor", "Amor", "", "", fallbackEmoji = "❤️", keywords = listOf("amor", "love", "corazón", "corazon", "heart", "trending")),
        GifItem("offline_aplausos", "Aplausos", "", "", fallbackEmoji = "👏", keywords = listOf("aplausos", "bravo", "clap", "congrats", "trending")),
        GifItem("offline_fuego", "Fuego", "", "", fallbackEmoji = "🔥", keywords = listOf("fuego", "fire", "lit", "brutal", "trending")),
        GifItem("offline_cafe", "Café", "", "", fallbackEmoji = "☕", keywords = listOf("café", "cafe", "coffee", "mañana", "morning")),
        GifItem("offline_ok", "OK", "", "", fallbackEmoji = "👌", keywords = listOf("ok", "listo", "vale", "perfect", "trending")),
        GifItem("offline_gg", "GG", "", "", fallbackEmoji = "🎮", keywords = listOf("gg", "game", "win", "victoria", "gaming")),
        GifItem("offline_fiesta", "Fiesta", "", "", fallbackEmoji = "🥳", keywords = listOf("fiesta", "party", "celebrar", "cumple", "trending")),
        GifItem("offline_pensando", "Pensando", "", "", fallbackEmoji = "🤔", keywords = listOf("pensando", "hmm", "thinking", "duda")),
        GifItem("offline_sorpresa", "Sorpresa", "", "", fallbackEmoji = "😮", keywords = listOf("sorpresa", "wow", "omg", "shock")),
        GifItem("offline_genial", "Genial", "", "", fallbackEmoji = "😎", keywords = listOf("genial", "cool", "pro", "crack", "trending")),
        GifItem("offline_saludo", "Saludos", "", "", fallbackEmoji = "👋", keywords = listOf("hola", "saludos", "hello", "hi", "wave")),
    )

    fun searchOffline(query: String): List<GifItem> {
        val q = foldDiacritics(query).trim()
        if (q.isEmpty() || q == "trending") return BuiltInReactions
        val matches = BuiltInReactions.filter { item ->
            foldDiacritics(item.title).contains(q) ||
                item.keywords.any { foldDiacritics(it).contains(q) }
        }
        return matches.ifEmpty { BuiltInReactions }
    }

    internal fun buildGiphyRequestUrl(
        query: String,
        apiKey: String,
        limit: Int = 24,
    ): String? {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) return null
        val encKey = URLEncoder.encode(trimmedKey, "UTF-8")
        val trimmedQuery = query.trim()
        val safeLimit = limit.coerceIn(1, 50)
        return if (trimmedQuery.isEmpty() || trimmedQuery.equals("trending", ignoreCase = true)) {
            "https://api.giphy.com/v1/gifs/trending?api_key=$encKey&limit=$safeLimit&rating=g"
        } else {
            val encQ = URLEncoder.encode(trimmedQuery, "UTF-8")
            "https://api.giphy.com/v1/gifs/search?api_key=$encKey&q=$encQ&limit=$safeLimit&rating=g&lang=es"
        }
    }

    fun parseTenorResponse(json: String): List<GifItem> {
        return runCatching {
            val root = jsonParser.parseToJsonElement(json).jsonObject
            val results = root["results"]?.jsonArray ?: return emptyList()
            results.mapIndexedNotNull { index, element ->
                val obj = element.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: "tenor_$index"
                val title = obj["content_description"]?.jsonPrimitive?.content?.ifBlank { null }
                    ?: obj["title"]?.jsonPrimitive?.content?.ifBlank { null }
                    ?: "GIF"
                val formats = obj["media_formats"]?.jsonObject ?: return@mapIndexedNotNull null
                val gifNode = formats["tinygif"]?.jsonObject ?: formats["gif"]?.jsonObject ?: return@mapIndexedNotNull null
                val previewNode = formats["nanogif"]?.jsonObject ?: formats["tinygif"]?.jsonObject ?: gifNode
                val gifUrl = gifNode["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                    ?: return@mapIndexedNotNull null
                val previewUrl = previewNode["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                    ?: gifUrl
                val dims = gifNode["dims"]?.jsonArray
                val w = dims?.getOrNull(0)?.jsonPrimitive?.intOrNull ?: 240
                val h = dims?.getOrNull(1)?.jsonPrimitive?.intOrNull ?: 180
                GifItem(
                    id = id,
                    title = title,
                    previewUrl = previewUrl,
                    gifUrl = gifUrl,
                    width = w,
                    height = h,
                    fallbackEmoji = "🎞️",
                )
            }
        }.getOrDefault(emptyList())
    }

    fun parseGiphyResponse(json: String): List<GifItem> {
        return runCatching {
            val root = jsonParser.parseToJsonElement(json).jsonObject
            val data = root["data"]?.jsonArray ?: return emptyList()
            data.mapIndexedNotNull { index, element ->
                val obj = element.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: "giphy_$index"
                val title = obj["title"]?.jsonPrimitive?.content?.ifBlank { null } ?: "GIF"
                val images = obj["images"]?.jsonObject ?: return@mapIndexedNotNull null
                val downsized = images["fixed_height"]?.jsonObject
                    ?: images["downsized"]?.jsonObject
                    ?: images["original"]?.jsonObject
                    ?: return@mapIndexedNotNull null
                val preview = images["fixed_height_small"]?.jsonObject
                    ?: images["preview_gif"]?.jsonObject
                    ?: downsized
                val gifUrl = downsized["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                    ?: return@mapIndexedNotNull null
                val previewUrl = preview["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                    ?: gifUrl
                val w = downsized["width"]?.jsonPrimitive?.intOrNull ?: 240
                val h = downsized["height"]?.jsonPrimitive?.intOrNull ?: 180
                GifItem(
                    id = id,
                    title = title,
                    previewUrl = previewUrl,
                    gifUrl = gifUrl,
                    width = w,
                    height = h,
                    fallbackEmoji = "🎞️",
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun search(
        query: String,
        isIncognito: Boolean,
        apiKey: String = BuildConfig.GIPHY_API_KEY,
    ): Pair<List<GifItem>, Boolean> {
        if (isIncognito) {
            return searchOffline(query) to false
        }
        val requestUrl = buildGiphyRequestUrl(query, apiKey) ?: return searchOffline(query) to false
        return withContext(Dispatchers.IO) {
            val online = runCatching {
                val conn = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "FlorisBoard-Android")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val raw = conn.inputStream.bufferedReader().use { it.readText() }
                        parseGiphyResponse(raw)
                    } else {
                        emptyList()
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(emptyList())

            if (online.isNotEmpty()) {
                online to true
            } else {
                searchOffline(query) to false
            }
        }
    }

    suspend fun prepareMediaFile(
        context: Context,
        item: GifItem,
        isIncognito: Boolean,
    ): Pair<File, String> = withContext(Dispatchers.IO) {
        if (!isIncognito && item.gifUrl.startsWith("https://")) {
            val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
            val safeId = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val targetFile = File(dir, "gif_$safeId.gif")
            if (targetFile.exists() && targetFile.length() > 0L) {
                return@withContext targetFile to "image/gif"
            }
            val downloaded = runCatching {
                val conn = (URL(item.gifUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "FlorisBoard-Android")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val tmp = File(dir, "${targetFile.name}.tmp")
                        conn.inputStream.use { input ->
                            FileOutputStream(tmp).use { output ->
                                val buf = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    total += read
                                    if (total > MAX_GIF_BYTES) {
                                        tmp.delete()
                                        return@runCatching false
                                    }
                                    output.write(buf, 0, read)
                                }
                            }
                        }
                        val saved = if (tmp.renameTo(targetFile)) {
                            true
                        } else {
                            tmp.copyTo(targetFile, overwrite = true)
                            tmp.delete()
                            targetFile.exists()
                        }
                        if (saved) {
                            StickerFormatUtils.trimCacheDirectory(dir)
                        }
                        saved
                    } else {
                        false
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
            if (downloaded && targetFile.exists()) {
                return@withContext targetFile to "image/gif"
            }
        }

        val fallbackFile = StickerRenderer.renderReactionPngFile(
            context = context,
            id = item.id,
            glyph = item.fallbackEmoji,
            title = item.title,
        )
        fallbackFile to "image/png"
    }
}
