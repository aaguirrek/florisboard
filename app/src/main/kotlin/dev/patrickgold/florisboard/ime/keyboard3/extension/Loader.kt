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

package dev.patrickgold.florisboard.ime.keyboard3.extension

import android.net.Uri
import dev.patrickgold.florisboard.ime.io.FlorisRef
import dev.patrickgold.florisboard.ime.io.Storage
import dev.patrickgold.florisboard.ime.io.readText
import dev.patrickgold.florisboard.ime.keyboard3.ImeController
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.lib.devtools.flogError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.meta.source.TextSourceFile
import org.k3lp.lib.text.K3Descriptor
import org.k3lp.lib.text.WillRequireMigrationToRichErrors
import org.k3lp.model.K3CompileResult
import org.k3lp.model.K3ImpliedImports
import org.k3lp.model.K3ImportResolver
import org.k3lp.model.K3Model
import org.k3lp.model.compileToModel
import java.util.concurrent.ConcurrentHashMap

private val SCOPE_FOUNDATION = K3Descriptor("fl", "ext", "org.florisboard.k3.foundation")
private val compiledModelCache = ConcurrentHashMap<String, K3Model>()

/**
 * Resolves the bundled foundation K3 keyboard XML asset path for the given [locale].
 *
 * - Spanish (`es`, `es-ES`, `es-PE`, `es-419`, ...) -> Spanish QWERTY with `ñ` and Spanish accents
 * - German (`de`, `de-DE`, `de-AT`, ...) -> German QWERTZ
 * - English and other Latin locales -> Standard QWERTY
 */
fun resolveFoundationKeyboardAsset(locale: FlorisLocale): String {
    return when (locale.language.lowercase()) {
        "es" -> "keyboard/qwerty_es.xml"
        "de" -> "keyboard/qwertz.xml"
        else -> "keyboard/qwerty.xml"
    }
}

@OptIn(WillRequireMigrationToRichErrors::class)
suspend fun loadFoundationKeyboard(
    imeController: ImeController,
    storage: Storage,
    locale: FlorisLocale = FlorisLocale.default(),
) {
    val assetPath = resolveFoundationKeyboardAsset(locale)
    val cached = compiledModelCache[assetPath]
    if (cached != null) {
        imeController.updateState {
            switchModel(cached)
        }
        return
    }

    suspend fun loadAssetFile(path: String): TextSourceFile {
        val xml = withContext(Dispatchers.IO) {
            val ref = FlorisRef.assets("extensions/org.florisboard.k3.foundation/$path")
            storage.readText(ref)
        }
        return TextSourceFile(
            ref = object : SourceFileRef {
                override fun toString(): String = path
            },
            content = xml,
        )
    }

    val importResolver = K3ImportResolver { path, _ ->
        val relPath = "import/" + runCatching { Uri.parse(path).path?.removePrefix("/") ?: "" }.getOrDefault(path)
        loadAssetFile(relPath)
    }
    val impliedImports = K3ImpliedImports(
        displays = listOf("flex://org.florisboard.k3.foundation/displays-implied.xml"),
        keys = listOf("flex://org.florisboard.k3.foundation/keys-implied.xml"),
    )

    val file = loadAssetFile(assetPath)
    val result = file.compileToModel(importResolver, impliedImports)
    for (report in result.reports) {
        flogError { report.cause?.stackTraceToString() ?: report.toString() }
    }
    if (result is K3CompileResult.Success) {
        compiledModelCache[assetPath] = result.model
        imeController.updateState {
            switchModel(result.model)
        }
    }
}
