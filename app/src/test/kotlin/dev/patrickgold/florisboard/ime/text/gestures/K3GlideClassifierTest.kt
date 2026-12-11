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

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

class K3GlideClassifierTest : FreeSpec({
    val qwertyKeys = buildList {
        val row1 = "qwertyuiop"
        val row2 = "asdfghjkl"
        val row3 = "zxcvbnm"
        row1.forEachIndexed { idx, ch -> add(GlideKeyCenter(ch, (idx + 0.5f) / 10f, 0.15f)) }
        row2.forEachIndexed { idx, ch -> add(GlideKeyCenter(ch, (idx + 1.0f) / 10f, 0.45f)) }
        row3.forEachIndexed { idx, ch -> add(GlideKeyCenter(ch, (idx + 1.5f) / 10f, 0.75f)) }
    }
    val keyMap = qwertyKeys.associateBy { it.char }

    fun createClassifier(): K3GlideClassifier {
        return K3GlideClassifier().apply {
            setLayoutAndDictionary(
                keys = qwertyKeys,
                wordFrequencies = mapOf(
                    "the" to 1.0,
                    "hello" to 0.9,
                    "world" to 0.85,
                    "android" to 0.8,
                    "keyboard" to 0.75,
                    "help" to 0.8,
                    "water" to 0.7,
                )
            )
        }
    }

    fun simulateSwipe(classifier: K3GlideClassifier, word: String, jitter: Float = 0f) {
        classifier.clear()
        val centers = word.map { keyMap.getValue(it) }
        for (i in 0 until centers.lastIndex) {
            val a = centers[i]
            val b = centers[i + 1]
            for (step in 0..4) {
                val t = step / 4f
                val jx = if (step % 2 == 0) jitter else -jitter
                val jy = if (step % 2 == 0) -jitter else jitter
                classifier.addPoint(a.x + (b.x - a.x) * t + jx, a.y + (b.y - a.y) * t + jy)
            }
        }
    }

    "recognizes clean swipe gestures on QWERTY layout" {
        val classifier = createClassifier()

        simulateSwipe(classifier, "hello")
        classifier.classify().first().first shouldBe "hello"

        simulateSwipe(classifier, "the")
        classifier.classify().first().first shouldBe "the"

        simulateSwipe(classifier, "world")
        classifier.classify().first().first shouldBe "world"

        simulateSwipe(classifier, "keyboard")
        classifier.classify().first().first shouldBe "keyboard"
    }

    "tolerates realistic finger jitter along swipe path" {
        val classifier = createClassifier()
        simulateSwipe(classifier, "android", jitter = 0.025f)
        classifier.classify().first().first shouldBe "android"
    }

    "returns empty list for single tap or cleared gesture" {
        val classifier = createClassifier()
        classifier.addPoint(0.5f, 0.5f)
        classifier.classify().shouldBeEmpty()

        simulateSwipe(classifier, "hello")
        classifier.clear()
        classifier.classify().shouldBeEmpty()
    }
})
