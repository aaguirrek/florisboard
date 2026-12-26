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

import android.graphics.Bitmap
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object StickerFormatUtils {
    const val STICKER_SIZE_PX = 512
    const val MAX_STATIC_WEBP_BYTES = 500_000
    const val MAX_IMPORT_BYTES = 10 * 1024 * 1024

    private val PngSignature = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    fun isWebp(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
    }

    fun isAnimatedWebp(bytes: ByteArray): Boolean {
        if (!isWebp(bytes) || bytes.size < 21) return false
        // Check VP8X extended file format chunk animation flag (bit 1 -> 0x02)
        if (bytes[12] == 'V'.code.toByte() &&
            bytes[13] == 'P'.code.toByte() &&
            bytes[14] == '8'.code.toByte() &&
            bytes[15] == 'X'.code.toByte()
        ) {
            val flags = bytes[20].toInt() and 0xFF
            if ((flags and 0x02) != 0) return true
        }
        // Fallback: walk RIFF chunks looking for an ANIM chunk
        var offset = 12
        val limit = minOf(bytes.size, 4096)
        while (offset + 8 <= limit) {
            val isAnim = bytes[offset] == 'A'.code.toByte() &&
                bytes[offset + 1] == 'N'.code.toByte() &&
                bytes[offset + 2] == 'I'.code.toByte() &&
                bytes[offset + 3] == 'M'.code.toByte()
            if (isAnim) return true
            val chunkSize = (bytes[offset + 4].toInt() and 0xFF) or
                ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 6].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 7].toInt() and 0xFF) shl 24)
            if (chunkSize < 0) break
            val next = offset.toLong() + 8L + chunkSize.toLong() + (chunkSize.toLong() and 1L)
            if (next <= offset || next > Int.MAX_VALUE) break
            offset = next.toInt()
        }
        return false
    }

    fun isGif(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        val isGifPrefix = bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            bytes[5] == 'a'.code.toByte()
        return isGifPrefix && (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte())
    }

    fun isPng(bytes: ByteArray): Boolean {
        if (bytes.size < PngSignature.size) return false
        for (i in PngSignature.indices) {
            if (bytes[i] != PngSignature[i]) return false
        }
        return true
    }

    fun detectStickerMimeAndAnimation(bytes: ByteArray): Pair<String, Boolean>? {
        return when {
            isWebp(bytes) -> "image/webp" to isAnimatedWebp(bytes)
            isGif(bytes) -> "image/gif" to true
            isPng(bytes) -> "image/png" to false
            else -> null
        }
    }

    fun extensionForMime(mimeType: String): String {
        return when (mimeType.lowercase(Locale.ROOT)) {
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/png" -> "png"
            else -> "webp"
        }
    }

    fun sanitizePackName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
            .trim()
        return cleaned.ifEmpty { "Mis stickers" }
    }

    fun sanitizeFileSlug(raw: String): String {
        val lowered = raw
            .lowercase(Locale.ROOT)
            .substringBeforeLast('.')
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
            .trim('_')
        return lowered.ifEmpty { "sticker" }
    }

    fun trimCacheDirectory(
        dir: File,
        maxFiles: Int = 96,
        maxTotalBytes: Long = 24L * 1024 * 1024,
    ) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var totalBytes = files.sumOf { it.length() }
        var remaining = files.size
        if (remaining <= maxFiles && totalBytes <= maxTotalBytes) return
        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (file in sortedOldestFirst) {
            if (remaining <= maxFiles && totalBytes <= maxTotalBytes) break
            val size = file.length()
            if (file.delete()) {
                remaining--
                totalBytes -= size
            }
        }
    }

    fun writeBytesAtomically(outFile: File, bytes: ByteArray): Boolean {
        val parent = outFile.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmpFile = File(parent, "${outFile.name}.tmp")
        return try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
            outFile.exists() && outFile.length() > 0L
        } catch (_: Throwable) {
            tmpFile.delete()
            false
        }
    }

    fun encodeBitmapToWebpFile(
        bitmap: Bitmap,
        outFile: File,
        maxBytes: Int = MAX_STATIC_WEBP_BYTES,
    ): Boolean {
        val parent = outFile.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmpFile = File(parent, "${outFile.name}.tmp")
        return try {
            var encoded = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                FileOutputStream(tmpFile).use { fos ->
                    encoded = bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, fos)
                }
                if (encoded && tmpFile.length() in 1L..maxBytes.toLong()) {
                    return finalizeAtomicWrite(tmpFile, outFile)
                }
            }
            val qualities = intArrayOf(92, 84, 75, 65)
            val lossyFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            for (quality in qualities) {
                FileOutputStream(tmpFile).use { fos ->
                    encoded = bitmap.compress(lossyFormat, quality, fos)
                }
                if (encoded && tmpFile.length() in 1L..maxBytes.toLong()) {
                    break
                }
            }
            if (encoded && tmpFile.length() > 0L) {
                finalizeAtomicWrite(tmpFile, outFile)
            } else {
                tmpFile.delete()
                false
            }
        } catch (_: Throwable) {
            tmpFile.delete()
            false
        }
    }

    fun encodeBitmapToPngFile(bitmap: Bitmap, outFile: File): Boolean {
        val parent = outFile.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmpFile = File(parent, "${outFile.name}.tmp")
        return try {
            val ok = FileOutputStream(tmpFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            if (ok && tmpFile.length() > 0L) {
                finalizeAtomicWrite(tmpFile, outFile)
            } else {
                tmpFile.delete()
                false
            }
        } catch (_: Throwable) {
            tmpFile.delete()
            false
        }
    }

    private fun finalizeAtomicWrite(tmpFile: File, outFile: File): Boolean {
        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
        }
        return outFile.exists() && outFile.length() > 0L
    }
}
