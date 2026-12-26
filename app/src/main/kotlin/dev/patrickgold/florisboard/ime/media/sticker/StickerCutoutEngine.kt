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
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class StickerCutoutMode {
    SMART_AI,
    SOLID_BACKGROUND,
    FULL_MEME,
}

enum class StickerBrushTool {
    PAN_ZOOM,
    ERASE,
    RESTORE,
}

data class BrushStroke(
    val isErase: Boolean,
    val radiusNorm: Float,
    val points: List<Pair<Float, Float>>,
)

sealed interface SmartCutoutOutcome {
    data class Success(val alphaMask: ByteArray) : SmartCutoutOutcome
    data class Unavailable(val reason: String) : SmartCutoutOutcome
}

object StickerCutoutEngine {
    const val OUTPUT_SIZE_PX = StickerFormatUtils.STICKER_SIZE_PX
    const val DEFAULT_TOLERANCE = 32
    const val DEFAULT_OUTLINE_PX = 14

    private data class Rgb(val r: Float, val g: Float, val b: Float)

    private class ColorBucket {
        var count: Int = 0
        var sumR: Long = 0L
        var sumG: Long = 0L
        var sumB: Long = 0L

        fun add(r: Int, g: Int, b: Int) {
            count++
            sumR += r
            sumG += g
            sumB += b
        }

        fun meanRgb(): Rgb = Rgb(
            r = sumR.toFloat() / count.toFloat(),
            g = sumG.toFloat() / count.toFloat(),
            b = sumB.toFloat() / count.toFloat(),
        )
    }

    /**
     * Pure-JVM perimeter flood-fill background removal.
     *
     * Clusters up to 2 dominant border colors (handling solid backgrounds and 2-tone fake
     * transparency checkerboards) and runs an iterative 4-connected BFS starting strictly from
     * exterior borders. Interior details (such as black ear tips enclosed by a thin white
     * outline) remain 100% opaque.
     */
    fun removeSolidBackgroundFromBorders(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int = DEFAULT_TOLERANCE,
    ): ByteArray {
        val total = width * height
        if (width <= 0 || height <= 0 || pixels.size < total) {
            return ByteArray(0)
        }
        val buckets = HashMap<Int, ColorBucket>()
        var opaqueBorderCount = 0

        fun sampleBorder(x: Int, y: Int) {
            val argb = pixels[y * width + x]
            val a = (argb ushr 24) and 0xFF
            if (a < 16) return
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val key = ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)
            buckets.getOrPut(key) { ColorBucket() }.add(r, g, b)
            opaqueBorderCount++
        }

        for (x in 0 until width) {
            sampleBorder(x, 0)
            if (height > 1) sampleBorder(x, height - 1)
        }
        for (y in 1 until height - 1) {
            sampleBorder(0, y)
            if (width > 1) sampleBorder(width - 1, y)
        }

        val sortedBuckets = buckets.values.sortedByDescending { it.count }
        val dominantColors = mutableListOf<Rgb>()
        if (sortedBuckets.isNotEmpty()) {
            val bg1 = sortedBuckets.first().meanRgb()
            dominantColors.add(bg1)
            val minSecondCount = maxOf(4, (opaqueBorderCount * 0.12f).roundToInt())
            for (i in 1 until sortedBuckets.size) {
                val bucket = sortedBuckets[i]
                if (bucket.count < minSecondCount) break
                val candidate = bucket.meanRgb()
                if (colorDistanceSq(candidate, bg1) > 28f * 28f) {
                    dominantColors.add(candidate)
                    break
                }
            }
        }

        val maxDist = tolerance.coerceIn(5, 80) * 2.4f
        val maxDistSq = maxDist * maxDist
        val featherDistSq = (maxDist * 1.35f) * (maxDist * 1.35f)

        val bgRemoved = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun minDistSqToBg(argb: Int): Float {
            if (dominantColors.isEmpty()) return Float.MAX_VALUE
            val r = ((argb ushr 16) and 0xFF).toFloat()
            val g = ((argb ushr 8) and 0xFF).toFloat()
            val b = (argb and 0xFF).toFloat()
            var best = Float.MAX_VALUE
            for (c in dominantColors) {
                val dr = r - c.r
                val dg = g - c.g
                val db = b - c.b
                val dSq = dr * dr + dg * dg + db * db
                if (dSq < best) best = dSq
            }
            return best
        }

        fun matchesBackground(idx: Int): Boolean {
            val argb = pixels[idx]
            val a = (argb ushr 24) and 0xFF
            if (a < 16) return true
            return minDistSqToBg(argb) <= maxDistSq
        }

        fun tryEnqueue(x: Int, y: Int) {
            val idx = y * width + x
            if (bgRemoved[idx]) return
            if (matchesBackground(idx)) {
                bgRemoved[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until width) {
            tryEnqueue(x, 0)
            if (height > 1) tryEnqueue(x, height - 1)
        }
        for (y in 1 until height - 1) {
            tryEnqueue(0, y)
            if (width > 1) tryEnqueue(width - 1, y)
        }

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % width
            val y = idx / width
            if (x > 0) {
                val n = idx - 1
                if (!bgRemoved[n] && matchesBackground(n)) {
                    bgRemoved[n] = true
                    queue[tail++] = n
                }
            }
            if (x + 1 < width) {
                val n = idx + 1
                if (!bgRemoved[n] && matchesBackground(n)) {
                    bgRemoved[n] = true
                    queue[tail++] = n
                }
            }
            if (y > 0) {
                val n = idx - width
                if (!bgRemoved[n] && matchesBackground(n)) {
                    bgRemoved[n] = true
                    queue[tail++] = n
                }
            }
            if (y + 1 < height) {
                val n = idx + width
                if (!bgRemoved[n] && matchesBackground(n)) {
                    bgRemoved[n] = true
                    queue[tail++] = n
                }
            }
        }

        val mask = ByteArray(total)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                if (bgRemoved[idx]) {
                    mask[idx] = 0
                } else {
                    val touchesRemoved = (x > 0 && bgRemoved[idx - 1]) ||
                        (x + 1 < width && bgRemoved[idx + 1]) ||
                        (y > 0 && bgRemoved[idx - width]) ||
                        (y + 1 < height && bgRemoved[idx + width])
                    if (touchesRemoved) {
                        val dSq = minDistSqToBg(pixels[idx])
                        if (dSq < featherDistSq && featherDistSq > maxDistSq) {
                            val d = sqrt(dSq)
                            val maxD = sqrt(maxDistSq)
                            val featherD = sqrt(featherDistSq)
                            val t = ((d - maxD) / (featherD - maxD)).coerceIn(0f, 1f)
                            // Keep subtle minimum opacity on anti-aliased border pixels
                            mask[idx] = ((0.25f + 0.75f * t) * 255f).roundToInt().coerceIn(0, 255).toByte()
                        } else {
                            mask[idx] = 255.toByte()
                        }
                    } else {
                        mask[idx] = 255.toByte()
                    }
                }
            }
        }
        return mask
    }

    fun applyBrushStrokesToMask(
        baseMask: ByteArray,
        width: Int,
        height: Int,
        strokes: List<BrushStroke>,
    ): ByteArray {
        val result = baseMask.copyOf()
        val total = width * height
        if (width <= 0 || height <= 0 || result.size < total || strokes.isEmpty()) {
            return result
        }
        val minDim = minOf(width, height).toFloat()
        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val radiusPx = (stroke.radiusNorm * minDim).coerceAtLeast(2f)
            val innerRadius = radiusPx * 0.75f
            val fadeSpan = (radiusPx - innerRadius).coerceAtLeast(0.5f)
            val targetVal = if (stroke.isErase) 0f else 255f
            val stepPx = maxOf(1f, radiusPx * 0.25f)

            if (stroke.points.size == 1) {
                val (nx, ny) = stroke.points.first()
                paintBrushDisc(result, width, height, nx * width, ny * height, radiusPx, innerRadius, fadeSpan, targetVal)
            } else {
                for (i in 0 until stroke.points.size - 1) {
                    val (ax, ay) = stroke.points[i]
                    val (bx, by) = stroke.points[i + 1]
                    val x0 = ax * width
                    val y0 = ay * height
                    val x1 = bx * width
                    val y1 = by * height
                    val dist = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
                    val steps = maxOf(1, ceil(dist / stepPx).toInt())
                    for (s in 0..steps) {
                        val t = s.toFloat() / steps.toFloat()
                        val cx = x0 + (x1 - x0) * t
                        val cy = y0 + (y1 - y0) * t
                        paintBrushDisc(result, width, height, cx, cy, radiusPx, innerRadius, fadeSpan, targetVal)
                    }
                }
            }
        }
        return result
    }

    private fun paintBrushDisc(
        mask: ByteArray,
        width: Int,
        height: Int,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        innerRadius: Float,
        fadeSpan: Float,
        targetVal: Float,
    ) {
        val minX = maxOf(0, floor(cx - radiusPx).toInt())
        val maxX = minOf(width - 1, ceil(cx + radiusPx).toInt())
        val minY = maxOf(0, floor(cy - radiusPx).toInt())
        val maxY = minOf(height - 1, ceil(cy + radiusPx).toInt())
        val rSq = radiusPx * radiusPx

        for (y in minY..maxY) {
            val dy = y + 0.5f - cy
            val rowOffset = y * width
            for (x in minX..maxX) {
                val dx = x + 0.5f - cx
                val dSq = dx * dx + dy * dy
                if (dSq > rSq) continue
                val d = sqrt(dSq)
                val strength = if (d <= innerRadius) {
                    1f
                } else {
                    ((radiusPx - d) / fadeSpan).coerceIn(0f, 1f)
                }
                val idx = rowOffset + x
                val current = (mask[idx].toInt() and 0xFF).toFloat()
                val updated = current + (targetVal - current) * strength
                mask[idx] = updated.roundToInt().coerceIn(0, 255).toByte()
            }
        }
    }

    fun composeStickerPixels(
        sourcePixels: IntArray,
        mask: ByteArray?,
        width: Int,
        height: Int,
        addWhiteOutline: Boolean,
        outlinePx: Int = DEFAULT_OUTLINE_PX,
        autoCenterAndPad: Boolean = true,
    ): IntArray {
        val total = width * height
        if (width <= 0 || height <= 0 || sourcePixels.size < total) {
            return IntArray(0)
        }
        if (mask == null && !addWhiteOutline && !autoCenterAndPad) {
            return sourcePixels.copyOf(total)
        }

        val masked = IntArray(total)
        for (i in 0 until total) {
            val argb = sourcePixels[i]
            val srcA = (argb ushr 24) and 0xFF
            val maskA = if (mask != null && i < mask.size) (mask[i].toInt() and 0xFF) else 255
            val outA = (srcA * maskA) / 255
            masked[i] = if (outA == 0) 0 else ((outA shl 24) or (argb and 0x00FFFFFF))
        }

        val working = if (autoCenterAndPad) {
            centerAndPadForeground(
                pixels = masked,
                width = width,
                height = height,
                padPx = minOf(
                    minOf(width, height) / 4,
                    (if (addWhiteOutline) outlinePx.coerceAtLeast(0) else 0) + maxOf(2, (width * 14) / 512),
                ),
            )
        } else {
            masked
        }

        if (!addWhiteOutline || outlinePx <= 0) {
            return working
        }

        val distScaled = computeChamferDistance(working, width, height)
        val outlineScaled = outlinePx * 3f
        val out = IntArray(total)

        for (i in 0 until total) {
            val fg = working[i]
            val fgA = ((fg ushr 24) and 0xFF) / 255f
            val dScaled = distScaled[i].toFloat()
            val outlineA = when {
                dScaled <= (outlineScaled - 3f) -> 1f
                dScaled < outlineScaled -> ((outlineScaled - dScaled) / 3f).coerceIn(0f, 1f)
                else -> 0f
            }
            if (outlineA <= 0f && fgA <= 0f) {
                out[i] = 0
                continue
            }
            // Porter-Duff src-over: foreground over pure white (#FFFFFF) outline
            val fgR = (fg ushr 16) and 0xFF
            val fgG = (fg ushr 8) and 0xFF
            val fgB = fg and 0xFF

            val outA = fgA + outlineA * (1f - fgA)
            if (outA <= 0.001f) {
                out[i] = 0
            } else {
                val outR = ((fgR * fgA + 255f * outlineA * (1f - fgA)) / outA).roundToInt().coerceIn(0, 255)
                val outG = ((fgG * fgA + 255f * outlineA * (1f - fgA)) / outA).roundToInt().coerceIn(0, 255)
                val outB = ((fgB * fgA + 255f * outlineA * (1f - fgA)) / outA).roundToInt().coerceIn(0, 255)
                val aByte = (outA * 255f).roundToInt().coerceIn(0, 255)
                out[i] = (aByte shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return out
    }

    private fun centerAndPadForeground(
        pixels: IntArray,
        width: Int,
        height: Int,
        padPx: Int,
    ): IntArray {
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val a = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (a >= 16) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return pixels
        }

        val boxW = (maxX - minX + 1).toFloat()
        val boxH = (maxY - minY + 1).toFloat()
        val targetW = (width - padPx * 2).coerceAtLeast(1).toFloat()
        val targetH = (height - padPx * 2).coerceAtLeast(1).toFloat()
        val scale = minOf(targetW / boxW, targetH / boxH)
        val drawW = boxW * scale
        val drawH = boxH * scale
        val offsetX = (width - drawW) * 0.5f
        val offsetY = (height - drawH) * 0.5f

        val dst = IntArray(width * height)
        for (dy in 0 until height) {
            val sy = minY + (dy + 0.5f - offsetY) / scale - 0.5f
            if (sy < -0.5f || sy > height - 0.5f) continue
            val dstRow = dy * width
            for (dx in 0 until width) {
                val sx = minX + (dx + 0.5f - offsetX) / scale - 0.5f
                if (sx < -0.5f || sx > width - 0.5f) continue
                dst[dstRow + dx] = sampleBilinear(pixels, width, height, sx, sy)
            }
        }
        return dst
    }

    private fun sampleBilinear(pixels: IntArray, width: Int, height: Int, sx: Float, sy: Float): Int {
        val x0 = floor(sx).toInt().coerceIn(0, width - 1)
        val y0 = floor(sy).toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = (sx - floor(sx)).coerceIn(0f, 1f)
        val fy = (sy - floor(sy)).coerceIn(0f, 1f)

        val p00 = pixels[y0 * width + x0]
        val p10 = pixels[y0 * width + x1]
        val p01 = pixels[y1 * width + x0]
        val p11 = pixels[y1 * width + x1]

        // Premultiplied interpolation avoids dark halos along transparent edges
        val a00 = ((p00 ushr 24) and 0xFF) / 255f
        val a10 = ((p10 ushr 24) and 0xFF) / 255f
        val a01 = ((p01 ushr 24) and 0xFF) / 255f
        val a11 = ((p11 ushr 24) and 0xFF) / 255f
        val outA = (a00 + (a10 - a00) * fx) * (1f - fy) + (a01 + (a11 - a01) * fx) * fy
        if (outA <= 0.004f) return 0

        fun interpChannel(shift: Int): Float {
            val c00 = ((p00 ushr shift) and 0xFF) * a00
            val c10 = ((p10 ushr shift) and 0xFF) * a10
            val c01 = ((p01 ushr shift) and 0xFF) * a01
            val c11 = ((p11 ushr shift) and 0xFF) * a11
            val top = c00 + (c10 - c00) * fx
            val bot = c01 + (c11 - c01) * fx
            return top + (bot - top) * fy
        }

        val outR = (interpChannel(16) / outA).roundToInt().coerceIn(0, 255)
        val outG = (interpChannel(8) / outA).roundToInt().coerceIn(0, 255)
        val outB = (interpChannel(0) / outA).roundToInt().coerceIn(0, 255)
        val aByte = (outA * 255f).roundToInt().coerceIn(0, 255)
        return (aByte shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    private fun computeChamferDistance(pixels: IntArray, width: Int, height: Int): IntArray {
        val total = width * height
        val inf = 1_000_000
        val orth = 3
        val diag = 4
        val dist = IntArray(total) { i ->
            val a = (pixels[i] ushr 24) and 0xFF
            if (a >= 128) 0 else inf
        }

        // Forward pass
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                var d = dist[idx]
                if (d == 0) continue
                if (x > 0) d = minOf(d, dist[idx - 1] + orth)
                if (y > 0) {
                    d = minOf(d, dist[idx - width] + orth)
                    if (x > 0) d = minOf(d, dist[idx - width - 1] + diag)
                    if (x + 1 < width) d = minOf(d, dist[idx - width + 1] + diag)
                }
                dist[idx] = d
            }
        }

        // Backward pass
        for (y in height - 1 downTo 0) {
            val row = y * width
            for (x in width - 1 downTo 0) {
                val idx = row + x
                var d = dist[idx]
                if (d == 0) continue
                if (x + 1 < width) d = minOf(d, dist[idx + 1] + orth)
                if (y + 1 < height) {
                    d = minOf(d, dist[idx + width] + orth)
                    if (x + 1 < width) d = minOf(d, dist[idx + width + 1] + diag)
                    if (x > 0) d = minOf(d, dist[idx + width - 1] + diag)
                }
                dist[idx] = d
            }
        }
        return dist
    }

    private fun colorDistanceSq(a: Rgb, b: Rgb): Float {
        val dr = a.r - b.r
        val dg = a.g - b.g
        val db = a.b - b.b
        return dr * dr + dg * dg + db * db
    }

    fun loadOrientedSampledBitmap(
        context: Context,
        uri: Uri,
        maxSidePx: Int = 1536,
    ): Bitmap? {
        return try {
            val resolver = context.contentResolver
            val orientation = resolver.openInputStream(uri)?.use { stream ->
                runCatching {
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxSidePx) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
            }
            if (matrix.isIdentity) {
                decoded
            } else {
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun renderCroppedSquare512(
        source: Bitmap,
        scale: Float = 1f,
        offsetXNorm: Float = 0f,
        offsetYNorm: Float = 0f,
    ): Bitmap {
        val out = Bitmap.createBitmap(OUTPUT_SIZE_PX, OUTPUT_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.TRANSPARENT)

        val fitScale = OUTPUT_SIZE_PX.toFloat() / maxOf(source.width, source.height).toFloat()
        val effectiveScale = fitScale * scale.coerceIn(0.4f, 4f)
        val drawW = source.width * effectiveScale
        val drawH = source.height * effectiveScale
        val left = (OUTPUT_SIZE_PX - drawW) * 0.5f + offsetXNorm * OUTPUT_SIZE_PX
        val top = (OUTPUT_SIZE_PX - drawH) * 0.5f + offsetYNorm * OUTPUT_SIZE_PX

        val matrix = Matrix().apply {
            postScale(effectiveScale, effectiveScale)
            postTranslate(left, top)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    suspend fun computeSmartSubjectMask(bitmap512: Bitmap): SmartCutoutOutcome {
        val client = try {
            val options = SubjectSegmenterOptions.Builder()
                .enableForegroundConfidenceMask()
                .build()
            SubjectSegmentation.getClient(options)
        } catch (e: MlKitException) {
            return SmartCutoutOutcome.Unavailable(e.message ?: "ML Kit unavailable")
        } catch (e: LinkageError) {
            return SmartCutoutOutcome.Unavailable(e.message ?: "ML Kit linkage error")
        } catch (e: Exception) {
            return SmartCutoutOutcome.Unavailable(e.message ?: "ML Kit init error")
        }

        return try {
            val inputImage = InputImage.fromBitmap(bitmap512, 0)
            val width = bitmap512.width
            val height = bitmap512.height
            suspendCancellableCoroutine { cont ->
                client.process(inputImage)
                    .addOnSuccessListener { result ->
                        val buffer = result.foregroundConfidenceMask
                        if (buffer == null) {
                            if (cont.isActive) {
                                cont.resume(SmartCutoutOutcome.Unavailable("Empty foreground mask"))
                            }
                            return@addOnSuccessListener
                        }
                        buffer.rewind()
                        val expected = width * height
                        val mask = ByteArray(expected)
                        var idx = 0
                        while (idx < expected && buffer.hasRemaining()) {
                            val conf = buffer.get()
                            // Smoothstep remap across 0.35..0.65 for clean anti-aliased cutout edges
                            val t = ((conf - 0.35f) / 0.30f).coerceIn(0f, 1f)
                            val smooth = t * t * (3f - 2f * t)
                            mask[idx] = (smooth * 255f).roundToInt().coerceIn(0, 255).toByte()
                            idx++
                        }
                        if (cont.isActive) {
                            cont.resume(SmartCutoutOutcome.Success(mask))
                        }
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) {
                            cont.resume(SmartCutoutOutcome.Unavailable(e.message ?: "Segmentation failed"))
                        }
                    }
            }
        } catch (e: MlKitException) {
            SmartCutoutOutcome.Unavailable(e.message ?: "ML Kit error")
        } catch (e: LinkageError) {
            SmartCutoutOutcome.Unavailable(e.message ?: "ML Kit linkage error")
        } catch (e: Exception) {
            SmartCutoutOutcome.Unavailable(e.message ?: "Segmentation error")
        } finally {
            runCatching { client.close() }
        }
    }
}
