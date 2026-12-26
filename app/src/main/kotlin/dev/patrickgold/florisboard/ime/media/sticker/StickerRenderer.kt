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
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

object StickerRenderer {
    private const val STICKER_SIZE_PX = StickerFormatUtils.STICKER_SIZE_PX

    fun renderToPngFile(context: Context, item: StickerItem): File {
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeId = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(dir, "sticker_$safeId.png")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }
        return renderBitmapToFile(
            outFile = outFile,
            glyph = item.glyph,
            badgeText = item.badgeText,
            bgHex = item.bgHex,
            accentHex = item.accentHex,
        )
    }

    fun renderToWebpFile(context: Context, item: StickerItem): File {
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeId = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(dir, "sticker_$safeId.webp")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }
        val bitmap = drawSharpStickerBitmap(
            glyph = item.glyph,
            badgeText = item.badgeText,
            bgHex = item.bgHex,
            accentHex = item.accentHex,
        )
        try {
            StickerFormatUtils.encodeBitmapToWebpFile(bitmap, outFile)
            StickerFormatUtils.trimCacheDirectory(dir)
        } finally {
            bitmap.recycle()
        }
        return outFile
    }

    fun ensureAssetStickerFile(context: Context, item: StickerItem): File? {
        val assetPath = item.assetPath?.trim().orEmpty()
        if (assetPath.isEmpty() || !assetPath.startsWith("stickers/") || assetPath.contains("..") || assetPath.contains('\\')) {
            return null
        }
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeId = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64).ifEmpty { "asset" }
        val ext = StickerFormatUtils.extensionForMime(item.mimeType)
        val outFile = File(dir, "asset_$safeId.$ext")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }
        return runCatching {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            if (bytes.isEmpty()) return@runCatching null
            if (!StickerFormatUtils.writeBytesAtomically(outFile, bytes)) return@runCatching null
            StickerFormatUtils.trimCacheDirectory(dir)
            outFile
        }.getOrNull()
    }

    fun ensurePngTwinForFile(context: Context, sourceFile: File, cacheKey: String): File? {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return null
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeKey = cacheKey.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64).ifEmpty { "sticker" }
        val outFile = File(dir, "twin_$safeKey.png")
        if (outFile.exists() && outFile.length() > 0L && outFile.lastModified() >= sourceFile.lastModified()) {
            return outFile
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > STICKER_SIZE_PX * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return null
        val maxSide = maxOf(decoded.width, decoded.height)
        val scaled = if (maxSide > STICKER_SIZE_PX) {
            val factor = STICKER_SIZE_PX.toFloat() / maxSide.toFloat()
            val w = maxOf(1, (decoded.width * factor).toInt())
            val h = maxOf(1, (decoded.height * factor).toInt())
            Bitmap.createScaledBitmap(decoded, w, h, true)
        } else {
            decoded
        }
        return try {
            val ok = StickerFormatUtils.encodeBitmapToPngFile(scaled, outFile)
            StickerFormatUtils.trimCacheDirectory(dir)
            if (ok) outFile else null
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    fun renderReactionPngFile(
        context: Context,
        id: String,
        glyph: String,
        title: String,
        bgHex: Long = 0xFF001D54L,
        accentHex: Long = 0xFF0050EFL,
    ): File {
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val safeId = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(dir, "reaction_$safeId.png")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }
        return renderBitmapToFile(
            outFile = outFile,
            glyph = glyph,
            badgeText = title.uppercase().take(14),
            bgHex = bgHex,
            accentHex = accentHex,
        )
    }

    private fun drawSharpStickerBitmap(
        glyph: String,
        badgeText: String,
        bgHex: Long,
        accentHex: Long,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(STICKER_SIZE_PX, STICKER_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val pad = 20f
        val cardRect = RectF(pad, pad, STICKER_SIZE_PX - pad, STICKER_SIZE_PX - pad)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgHex.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRect(cardRect, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentHex.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        canvas.drawRect(cardRect, borderPaint)

        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 212f
            textAlign = Paint.Align.CENTER
            color = Color.WHITE
        }
        canvas.drawText(glyph, STICKER_SIZE_PX / 2f, 274f, glyphPaint)

        val pillRect = RectF(56f, 344f, STICKER_SIZE_PX - 56f, 444f)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentHex.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRect(pillRect, pillPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 52f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textY = pillRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText(badgeText, STICKER_SIZE_PX / 2f, textY, labelPaint)
        return bitmap
    }

    private fun renderBitmapToFile(
        outFile: File,
        glyph: String,
        badgeText: String,
        bgHex: Long,
        accentHex: Long,
    ): File {
        val bitmap = Bitmap.createBitmap(STICKER_SIZE_PX, STICKER_SIZE_PX, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.TRANSPARENT)

            val pad = 24f
            val cardRect = RectF(pad, pad, STICKER_SIZE_PX - pad, STICKER_SIZE_PX - pad)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgHex.toInt()
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(cardRect, 40f, 40f, bgPaint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentHex.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 10f
            }
            canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

            val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 210f
                textAlign = Paint.Align.CENTER
                color = Color.WHITE
            }
            canvas.drawText(glyph, STICKER_SIZE_PX / 2f, 275f, glyphPaint)

            val pillRect = RectF(72f, 344f, STICKER_SIZE_PX - 72f, 444f)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentHex.toInt()
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(pillRect, 18f, 18f, pillPaint)

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 52f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val textY = pillRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(badgeText, STICKER_SIZE_PX / 2f, textY, labelPaint)

            val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
            FileOutputStream(tmpFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        } finally {
            bitmap.recycle()
        }
        return outFile
    }
}
