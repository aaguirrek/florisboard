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

package dev.patrickgold.florisboard.ime.text.gestures

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

data class GlideKeyCenter(
    val char: Char,
    val x: Float,
    val y: Float,
)

data class GlidePoint(
    val x: Float,
    val y: Float,
)

/**
 * Pure-Kotlin SHARK2-style gesture classifier operating in keyboard3 normalized [0, 1] coordinates.
 */
class K3GlideClassifier {
    private data class WordTemplate(
        val word: String,
        val firstChar: Char,
        val lastChar: Char,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val pathLength: Float,
        val locationPoints: FloatArray, // length = SAMPLE_COUNT * 2 (x, y interleaved)
        val shapePoints: FloatArray,    // mean-centered, unit-scale
        val frequency: Double,
    )

    private var keyCenters: Map<Char, GlideKeyCenter> = emptyMap()
    private var templates: List<WordTemplate> = emptyList()
    private val gesturePoints = ArrayList<GlidePoint>(64)

    val isReady: Boolean
        get() = keyCenters.isNotEmpty() && templates.isNotEmpty()

    @Synchronized
    fun setLayoutAndDictionary(
        keys: List<GlideKeyCenter>,
        wordFrequencies: Map<String, Double>,
    ) {
        val map = HashMap<Char, GlideKeyCenter>(keys.size)
        for (k in keys) {
            map[k.char.lowercaseChar()] = k
        }
        keyCenters = map
        buildTemplates(wordFrequencies)
    }

    @Synchronized
    fun addPoint(x: Float, y: Float) {
        if (gesturePoints.isNotEmpty()) {
            val last = gesturePoints[gesturePoints.lastIndex]
            val dx = x - last.x
            val dy = y - last.y
            if (dx * dx + dy * dy < MIN_POINT_DIST_SQ) return
        }
        gesturePoints.add(GlidePoint(x, y))
    }

    @Synchronized
    fun clear() {
        gesturePoints.clear()
    }

    @Synchronized
    fun classify(maxSuggestions: Int = 5): List<Pair<String, Double>> {
        if (!isReady || gesturePoints.size < 2 || maxSuggestions <= 0) return emptyList()

        val rawLength = computePathLength(gesturePoints)
        if (rawLength < MIN_GESTURE_LENGTH) return emptyList()

        val start = gesturePoints.first()
        val end = gesturePoints.last()
        val sampledLocation = resample(gesturePoints, SAMPLE_COUNT)
        val sampledShape = normalizeShape(sampledLocation)

        val scored = ArrayList<Pair<String, Double>>(32)
        for (tpl in templates) {
            // Fast spatial pruning by start and end proximity
            val startDist = hypot(start.x - tpl.startX, start.y - tpl.startY)
            if (startDist > MAX_ENDPOINT_DIST) continue
            val endDist = hypot(end.x - tpl.endX, end.y - tpl.endY)
            if (endDist > MAX_ENDPOINT_DIST) continue

            // Length ratio pruning
            val lenRatio = rawLength / max(tpl.pathLength, 0.05f)
            if (lenRatio < 0.40f || lenRatio > 2.40f) continue

            val locErr = meanPointDistance(sampledLocation, tpl.locationPoints)
            val shapeErr = meanPointDistance(sampledShape, tpl.shapePoints)

            val locScore = exp(-(locErr * locErr) / (2.0 * LOCATION_SIGMA * LOCATION_SIGMA))
            val shapeScore = exp(-(shapeErr * shapeErr) / (2.0 * SHAPE_SIGMA * SHAPE_SIGMA))
            val endpointScore = exp(-((startDist * startDist + endDist * endDist) / (2.0 * ENDPOINT_SIGMA * ENDPOINT_SIGMA)))
            val freqPrior = 0.75 + 0.25 * tpl.frequency.coerceIn(0.0, 1.0)

            val totalScore = (0.45 * locScore + 0.35 * shapeScore + 0.20 * endpointScore) * freqPrior
            scored.add(tpl.word to totalScore.coerceIn(0.0, 1.0))
        }

        scored.sortByDescending { it.second }
        return scored.take(maxSuggestions)
    }

    private fun buildTemplates(wordFrequencies: Map<String, Double>) {
        if (keyCenters.isEmpty() || wordFrequencies.isEmpty()) {
            templates = emptyList()
            return
        }
        val built = ArrayList<WordTemplate>(wordFrequencies.size)
        for ((word, freq) in wordFrequencies) {
            if (word.length < 2) continue
            val lower = word.lowercase(Locale.ROOT)
            val pts = ArrayList<GlidePoint>(lower.length)
            var valid = true
            var prevChar = '\u0000'
            for (ch in lower) {
                if (ch == prevChar) continue // collapse repeated consecutive letters in swipe path
                prevChar = ch
                val center = keyCenters[ch]
                if (center == null) {
                    valid = false
                    break
                }
                pts.add(GlidePoint(center.x, center.y))
            }
            if (!valid || pts.isEmpty()) continue
            if (pts.size == 1) {
                pts.add(pts[0])
            }
            val length = computePathLength(pts)
            val loc = resample(pts, SAMPLE_COUNT)
            val shape = normalizeShape(loc)
            built.add(
                WordTemplate(
                    word = word,
                    firstChar = lower.first(),
                    lastChar = lower.last(),
                    startX = pts.first().x,
                    startY = pts.first().y,
                    endX = pts.last().x,
                    endY = pts.last().y,
                    pathLength = length,
                    locationPoints = loc,
                    shapePoints = shape,
                    frequency = freq.coerceIn(0.0, 1.0),
                )
            )
        }
        templates = built
    }

    companion object {
        private const val SAMPLE_COUNT = 32
        private const val MIN_POINT_DIST_SQ = 0.0001f // ~1% of keyboard width
        private const val MIN_GESTURE_LENGTH = 0.04f
        private const val MAX_ENDPOINT_DIST = 0.24f
        private const val LOCATION_SIGMA = 0.14
        private const val SHAPE_SIGMA = 0.55
        private const val ENDPOINT_SIGMA = 0.12

        internal fun computePathLength(points: List<GlidePoint>): Float {
            var total = 0f
            for (i in 1 until points.size) {
                total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            }
            return total
        }

        internal fun resample(points: List<GlidePoint>, n: Int): FloatArray {
            val out = FloatArray(n * 2)
            if (points.isEmpty()) return out
            val totalLen = computePathLength(points)
            if (totalLen <= 1e-6f || points.size == 1) {
                val p = points.first()
                for (i in 0 until n) {
                    out[i * 2] = p.x
                    out[i * 2 + 1] = p.y
                }
                return out
            }

            val step = totalLen / (n - 1)
            out[0] = points[0].x
            out[1] = points[0].y
            var outIdx = 1
            var accum = 0f
            var prevX = points[0].x
            var prevY = points[0].y
            var i = 1

            while (i < points.size && outIdx < n) {
                val curX = points[i].x
                val curY = points[i].y
                val segLen = hypot(curX - prevX, curY - prevY)
                if (accum + segLen >= step && segLen > 1e-6f) {
                    val t = (step - accum) / segLen
                    val nx = prevX + t * (curX - prevX)
                    val ny = prevY + t * (curY - prevY)
                    out[outIdx * 2] = nx
                    out[outIdx * 2 + 1] = ny
                    outIdx++
                    prevX = nx
                    prevY = ny
                    accum = 0f
                } else {
                    accum += segLen
                    prevX = curX
                    prevY = curY
                    i++
                }
            }
            val last = points.last()
            while (outIdx < n) {
                out[outIdx * 2] = last.x
                out[outIdx * 2 + 1] = last.y
                outIdx++
            }
            return out
        }

        internal fun normalizeShape(points: FloatArray): FloatArray {
            val n = points.size / 2
            var meanX = 0f
            var meanY = 0f
            for (i in 0 until n) {
                meanX += points[i * 2]
                meanY += points[i * 2 + 1]
            }
            meanX /= n
            meanY /= n

            var sumSq = 0f
            val centered = FloatArray(points.size)
            for (i in 0 until n) {
                val cx = points[i * 2] - meanX
                val cy = points[i * 2 + 1] - meanY
                centered[i * 2] = cx
                centered[i * 2 + 1] = cy
                sumSq += cx * cx + cy * cy
            }
            val scale = sqrt(sumSq / n).coerceAtLeast(1e-4f)
            for (i in centered.indices) {
                centered[i] /= scale
            }
            return centered
        }

        internal fun meanPointDistance(a: FloatArray, b: FloatArray): Double {
            val n = a.size / 2
            var sum = 0.0
            for (i in 0 until n) {
                val dx = (a[i * 2] - b[i * 2]).toDouble()
                val dy = (a[i * 2 + 1] - b[i * 2 + 1]).toDouble()
                sum += hypot(dx, dy)
            }
            return sum / n
        }
    }
}
