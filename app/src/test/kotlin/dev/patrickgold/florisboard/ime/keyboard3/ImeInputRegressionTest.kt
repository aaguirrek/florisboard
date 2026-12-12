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

package dev.patrickgold.florisboard.ime.keyboard3

import android.view.inputmethod.InputConnection
import androidx.compose.ui.geometry.Rect
import dev.patrickgold.florisboard.ime.editor.FlorisEditorInfo
import dev.patrickgold.florisboard.ime.keyboard3.hint.LongPressKeyHintPlacement
import dev.patrickgold.florisboard.ime.keyboard3.interaction.shouldStartGlide
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchKey
import dev.patrickgold.florisboard.ime.nlp.shouldExtractClipboardEntities
import dev.patrickgold.florisboard.ime.smartbar.formatClipboardPreviewText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.text.asK3String
import org.k3lp.model.key.K3Key
import org.k3lp.model.key.K3KeyId
import org.k3lp.runtime.K3Content
import org.k3lp.runtime.K3SurroundingText
import org.k3lp.runtime.K3TextRange
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy

private object RegressionTestSourceRef : SourceFileRef {
    override fun toString() = "RegressionTestSourceRef"
}

private fun makeTestKey(id: String, output: String): TouchKey {
    val k3 = K3Key(
        id = K3KeyId(id),
        output = output.asK3String(),
        origin = RegressionTestSourceRef,
    )
    return TouchKey(
        bounds = Rect(0f, 0f, 0.1f, 0.25f),
        hitbox = Rect(0f, 0f, 0.1f, 0.25f),
        display = output.asK3String(),
        attrs = k3,
        flick = null,
        isShiftKey = false,
        isRepeatable = false,
        isSuitableForSpaceBarDisplayOverride = output == " ",
        isSuitableForSimplePopup = output != " ",
        isSuitableForExtendedPopup = false,
        extendedPopupKeys = emptyList(),
        longPressKeyHint = null,
        longPressKeyHintPlacement = LongPressKeyHintPlacement.TOP_END,
        shouldOverrideDisplayWithMultiTapKeys = false,
        shouldHighlightPendingMultiTapKey = false,
        multiTapKeys = emptyList(),
    )
}

private fun contentAt(cursor: Int): K3Content {
    return K3Content(
        selection = K3TextRange(cursor, cursor),
        composition = null,
        surroundingText = K3SurroundingText.Empty,
    )
}

class ImeInputRegressionTest {
    @Test
    fun `ExpectedContentQueue popUntilOrNull removes matched item and avoids stale deduplication`() {
        val queue = ExpectedContentQueue()
        queue.push(contentAt(4))
        queue.push(contentAt(5))
        queue.push(contentAt(6))

        val matched = queue.popUntilOrNull { it.selection == K3TextRange(5, 5) }
        assertNotNull(matched)
        assertEquals(K3TextRange(5, 5), matched!!.selection)

        // Second lookup for the same selection must NOT match again (earlier entries including 5 were popped)
        assertNull(queue.popUntilOrNull { it.selection == K3TextRange(5, 5) })
        // Item 6 remained? Note the second call missed and cleared queue, so push again to check capacity & trailing items
        queue.push(contentAt(6))
        queue.push(contentAt(7))
        assertNotNull(queue.popUntilOrNull { it.selection == K3TextRange(6, 6) })
        assertNotNull(queue.popUntilOrNull { it.selection == K3TextRange(7, 7) })
        assertNull(queue.popUntilOrNull { it.selection == K3TextRange(7, 7) })
    }

    @Test
    fun `ExpectedContentQueue caps capacity at 32 items`() {
        val queue = ExpectedContentQueue()
        for (i in 1..40) {
            queue.push(contentAt(i))
        }
        // Items 1..8 were evicted; item 9 is the oldest retained
        assertNull(queue.popUntilOrNull { it.selection == K3TextRange(8, 8) })
        queue.push(contentAt(41))
        assertNotNull(queue.popUntilOrNull { it.selection == K3TextRange(41, 41) })
    }

    @Test
    fun `shouldStartGlide requires crossing threshold distance onto a different letter key`() {
        val keyA = makeTestKey("k_a", "a")
        val keyS = makeTestKey("k_s", "s")
        val keySpace = makeTestKey("k_space", " ")

        assertFalse(shouldStartGlide(keyA, keyS, distSq = 100f, minDistSq = 400f))
        assertFalse(shouldStartGlide(keyA, keyA, distSq = 500f, minDistSq = 400f))
        assertFalse(shouldStartGlide(keyA, null, distSq = 500f, minDistSq = 400f))
        assertFalse(shouldStartGlide(keyA, keySpace, distSq = 500f, minDistSq = 400f))
        assertTrue(shouldStartGlide(keyA, keyS, distSq = 400f, minDistSq = 400f))
    }

    @Test
    fun `shouldExtractClipboardEntities skips multiline and code snippets with http URLs`() {
        val multilineCode = """
            val client = HttpClient {
                url("https://api.example.com/v1/items");
            }
        """.trimIndent()
        assertFalse(shouldExtractClipboardEntities(multilineCode))
        assertFalse(shouldExtractClipboardEntities("https://a.com\nhttps://b.com"))
        assertFalse(shouldExtractClipboardEntities("fetch('http://localhost:8080/test');"))

        assertTrue(shouldExtractClipboardEntities("Visita https://example.com"))
        assertTrue(shouldExtractClipboardEntities("Correo: soporte@ejemplo.com"))
    }

    @Test
    fun `formatClipboardPreviewText collapses multiline code into clean single line`() {
        val raw = "fun main() {\r\n\tprintln(\"http://example.com\")\n    return\n}"
        assertEquals(
            "fun main() { println(\"http://example.com\") return }",
            formatClipboardPreviewText(raw),
        )

        val longText = "x".repeat(120)
        val formatted = formatClipboardPreviewText(longText)
        assertEquals(80, formatted.length)
        assertTrue(formatted.endsWith("…"))
    }

    @Test
    fun `commitTextAtCursor appends characters even when an active composing region exists`() {
        val fake = FakeInputConnectionState(initialText = "h", initialCursor = 1, composingStart = 0, composingEnd = 1)
        val editor = ImeEditor(WeakReference(fake.ic), FlorisEditorInfo.Unspecified)

        editor.commitTextAtCursor("o")
        editor.commitTextAtCursor("l")
        editor.commitTextAtCursor("a")

        assertEquals("hola", fake.buffer.toString())
        assertEquals(4, fake.cursor)
    }

    @Test
    fun `replaceBeforeCursor replaces only target word before cursor cleanly`() {
        val fake = FakeInputConnectionState(initialText = "hola", initialCursor = 4, composingStart = 0, composingEnd = 4)
        val editor = ImeEditor(WeakReference(fake.ic), FlorisEditorInfo.Unspecified)

        editor.replaceBeforeCursor(charsBefore = 4, replacement = "holograma ")

        assertEquals("holograma ", fake.buffer.toString())
        assertEquals(10, fake.cursor)
    }
}

private class FakeInputConnectionState(
    initialText: String,
    initialCursor: Int,
    var composingStart: Int = -1,
    var composingEnd: Int = -1,
) {
    val buffer = StringBuilder(initialText)
    var cursor = initialCursor

    val ic: InputConnection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java),
    ) { _, method, args ->
        when (method.name) {
            "beginBatchEdit", "endBatchEdit" -> true
            "setComposingRegion" -> {
                val start = (args?.get(0) as Int).coerceIn(0, buffer.length)
                val end = (args[1] as Int).coerceIn(0, buffer.length)
                composingStart = minOf(start, end)
                composingEnd = maxOf(start, end)
                true
            }
            "finishComposingText" -> {
                composingStart = -1
                composingEnd = -1
                true
            }
            "commitText" -> {
                val insert = (args?.get(0) as? CharSequence)?.toString().orEmpty()
                if (composingStart >= 0 && composingEnd >= composingStart) {
                    val safeStart = composingStart.coerceIn(0, buffer.length)
                    val safeEnd = composingEnd.coerceIn(safeStart, buffer.length)
                    buffer.replace(safeStart, safeEnd, insert)
                    cursor = safeStart + insert.length
                    composingStart = -1
                    composingEnd = -1
                } else {
                    val safeCursor = cursor.coerceIn(0, buffer.length)
                    buffer.insert(safeCursor, insert)
                    cursor = safeCursor + insert.length
                }
                true
            }
            "deleteSurroundingText" -> {
                val before = (args?.get(0) as Int).coerceAtLeast(0)
                val after = (args[1] as Int).coerceAtLeast(0)
                val safeCursor = cursor.coerceIn(0, buffer.length)
                val delStart = (safeCursor - before).coerceAtLeast(0)
                val delEnd = (safeCursor + after).coerceAtMost(buffer.length)
                if (delEnd > safeCursor) {
                    buffer.delete(safeCursor, delEnd)
                }
                if (safeCursor > delStart) {
                    buffer.delete(delStart, safeCursor)
                }
                cursor = delStart
                true
            }
            else -> when (method.returnType) {
                Boolean::class.javaPrimitiveType -> true
                Int::class.javaPrimitiveType -> 0
                CharSequence::class.java -> ""
                else -> null
            }
        }
    } as InputConnection
}
