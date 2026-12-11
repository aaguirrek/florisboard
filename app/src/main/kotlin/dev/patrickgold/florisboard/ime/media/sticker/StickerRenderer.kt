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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

object StickerRenderer {
    private const val STICKER_SIZE_PX = 512

    fun renderToPngFile(context: Context, item: StickerItem): File {
        val dir = File(context.cacheDir, "media_share").apply { mkdirs() }
        val outFile = File(dir, "sticker_${item.id}.png")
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
