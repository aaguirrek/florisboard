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

import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.keyboard3.extension.resolveFoundationKeyboardAsset
import dev.patrickgold.florisboard.ime.nlp.latin.LatinLanguageProvider
import dev.patrickgold.florisboard.lib.FlorisLocale
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.meta.source.TextSourceFile
import org.k3lp.lib.text.K3String
import org.k3lp.lib.text.WillRequireMigrationToRichErrors
import org.k3lp.model.K3CompileResult
import org.k3lp.model.K3ImpliedImports
import org.k3lp.model.K3ImportResolver
import org.k3lp.model.K3Model
import org.k3lp.model.compileToModel
import org.k3lp.model.key.K3KeyId
import org.k3lp.model.layer.K3LayerId
import java.io.File

@OptIn(WillRequireMigrationToRichErrors::class)
class FoundationKeyboardLayoutTest {
    private val foundationRoot = File("src/main/assets/extensions/org.florisboard.k3.foundation")

    private fun compileFoundationLayout(assetPath: String): K3Model = runBlocking {
        fun loadFile(relPath: String): TextSourceFile {
            val file = File(foundationRoot, relPath)
            assertTrue(file.exists(), "Expected foundation asset to exist: ${file.absolutePath}")
            return TextSourceFile(
                ref = object : SourceFileRef {
                    override fun toString(): String = relPath
                },
                content = file.readText(),
            )
        }

        val importResolver = K3ImportResolver { path, _ ->
            val fileName = path.substringAfterLast('/')
            loadFile("import/$fileName")
        }
        val impliedImports = K3ImpliedImports(
            displays = listOf("flex://org.florisboard.k3.foundation/displays-implied.xml"),
            keys = listOf("flex://org.florisboard.k3.foundation/keys-implied.xml"),
        )

        val result = loadFile(assetPath).compileToModel(importResolver, impliedImports)
        assertTrue(
            result is K3CompileResult.Success,
            "Failed to compile $assetPath: ${result.reports.joinToString { it.toString() }}",
        )
        (result as K3CompileResult.Success).model
    }

    @Test
    fun `resolveFoundationKeyboardAsset picks Spanish QWERTY, English QWERTY, and German QWERTZ`() {
        assertEquals("keyboard/qwerty_es.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("es", "PE")))
        assertEquals("keyboard/qwerty_es.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("es", "ES")))
        assertEquals("keyboard/qwerty_es.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("es")))
        assertEquals("keyboard/qwerty.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("en", "US")))
        assertEquals("keyboard/qwerty.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("pt", "BR")))
        assertEquals("keyboard/qwertz.xml", resolveFoundationKeyboardAsset(FlorisLocale.from("de", "DE")))
    }

    @Test
    fun `Spanish QWERTY layout compiles cleanly with QWERTY order and ñ key`() {
        val model = compileFoundationLayout("keyboard/qwerty_es.xml")
        val touchLayers = model.layersByForm.touch.first().layers
        val baseLayer = touchLayers[K3LayerId("base")]!!
        val shiftLayer = touchLayers[K3LayerId("shift")]!!

        val row0 = baseLayer.rows[0].map { it.value }
        val row1 = baseLayer.rows[1].map { it.value }
        val row2 = baseLayer.rows[2].map { it.value }

        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), row0)
        assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "n-tilde"), row1)
        assertEquals(listOf("base-to-shift", "z", "x", "c", "v", "b", "n", "m", "bksp"), row2)
        assertTrue(shiftLayer.rows[1].any { it.value == "N-tilde" })

        assertEquals("ñ", java.text.Normalizer.normalize((model.keys.byKeyId[K3KeyId("n-tilde")]?.output as? K3String)?.toText(), java.text.Normalizer.Form.NFC))
        assertEquals("Ñ", java.text.Normalizer.normalize((model.keys.byKeyId[K3KeyId("N-tilde")]?.output as? K3String)?.toText(), java.text.Normalizer.Form.NFC))
        assertEquals("¿", (model.keys.byKeyId[K3KeyId("inverted-question")]?.output as? K3String)?.toText())
        assertEquals("¡", (model.keys.byKeyId[K3KeyId("inverted-bang")]?.output as? K3String)?.toText())
        assertEquals("a-acute", model.keys.byKeyId[K3KeyId("a")]?.longPressDefaultKeyId?.value)
        assertEquals("e-acute", model.keys.byKeyId[K3KeyId("e")]?.longPressDefaultKeyId?.value)
    }

    @Test
    fun `English QWERTY and German QWERTZ layouts both compile cleanly`() {
        val enModel = compileFoundationLayout("keyboard/qwerty.xml")
        val enBase = enModel.layersByForm.touch.first().layers[K3LayerId("base")]!!
        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), enBase.rows[0].map { it.value })
        assertEquals(listOf("base-to-shift", "z", "x", "c", "v", "b", "n", "m", "bksp"), enBase.rows[2].map { it.value })

        val deModel = compileFoundationLayout("keyboard/qwertz.xml")
        val deBase = deModel.layersByForm.touch.first().layers[K3LayerId("base")]!!
        assertEquals(listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p"), deBase.rows[0].map { it.value })
    }

    @Test
    fun `Spanish-only subtype resolves strictly Spanish in LatinLanguageProvider`() {
        val spanishOnly = Subtype.DEFAULT.copy(
            id = 1L,
            primaryLocale = FlorisLocale.from("es", "PE"),
            secondaryLocales = emptyList(),
        )
        assertEquals(
            listOf("es"),
            LatinLanguageProvider.resolveActiveLanguagesForSubtypes(spanishOnly, listOf(spanishOnly)),
        )

        val spanishWithEnglish = spanishOnly.copy(
            secondaryLocales = listOf(FlorisLocale.from("en", "US")),
        )
        assertEquals(
            listOf("es", "en"),
            LatinLanguageProvider.resolveActiveLanguagesForSubtypes(spanishWithEnglish, listOf(spanishWithEnglish)),
        )
    }

    @Test
    fun `compiled Spanish layout resolves display icons for globe and IME picker actions`() {
        val model = compileFoundationLayout("keyboard/qwerty_es.xml")
        assertNotNull(model.displays.byOutput[ImeActions.ShowInputMethodPicker])
        assertNotNull(model.displays.byOutput[ImeActions.ShowSubtypePicker])
        assertNotNull(model.displays.byOutput[ImeActions.SwitchToNextSubtype])
        assertNotNull(model.displays.byOutput[ImeActions.SwitchToPrevSubtype])
    }
}
