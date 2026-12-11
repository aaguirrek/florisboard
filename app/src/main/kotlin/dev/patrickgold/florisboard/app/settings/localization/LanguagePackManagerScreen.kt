/*
 * Copyright (C) 2021-2026 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.app.settings.localization

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.components.FlorisScreenNg
import dev.patrickgold.florisboard.app.components.ScrollableScreenColumn
import dev.patrickgold.florisboard.app.components.SegmentedListColumn
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.subtypeManager
import dev.patrickgold.jetpref.datastore.ui.Preference
import org.florisboard.lib.compose.stringRes

enum class LanguagePackManagerScreenAction(val id: String) {
    MANAGE("manage-installed-language-packs");
}

private data class BuiltInLanguagePack(
    val locale: FlorisLocale,
    val title: String,
    val details: String,
)

private val BuiltInLanguagePacks = listOf(
    BuiltInLanguagePack(
        locale = FlorisLocale.from("es", "PE"),
        title = "Español (Perú / Latinoamérica)",
        details = "Incluido offline · Diccionario ES (4,485 palabras) · Teclado QWERTY con ñ",
    ),
    BuiltInLanguagePack(
        locale = FlorisLocale.from("es", "ES"),
        title = "Español (España)",
        details = "Incluido offline · Diccionario ES (4,485 palabras) · Teclado QWERTY con ñ",
    ),
    BuiltInLanguagePack(
        locale = FlorisLocale.from("en", "US"),
        title = "English (US)",
        details = "Built-in offline · English dictionary · QWERTY layout",
    ),
    BuiltInLanguagePack(
        locale = FlorisLocale.from("de", "DE"),
        title = "Deutsch (Deutschland)",
        details = "Built-in offline · QWERTZ layout",
    ),
)

@Composable
fun LanguagePackManagerScreen(action: LanguagePackManagerScreenAction?) {
    val context = LocalContext.current
    val subtypeManager by context.subtypeManager()
    val subtypes by subtypeManager.subtypesFlow.collectAsState()
    val activeSubtype by subtypeManager.activeSubtypeFlow.collectAsState()

    FlorisScreenNg(
        title = stringRes(R.string.settings__localization__language_pack_title),
        previewFieldVisible = true,
    ) { contentPadding ->
        ScrollableScreenColumn(contentPadding) {
            SegmentedListColumn(title = "Paquetes de idioma incluidos (Offline)") {
                BuiltInLanguagePacks.forEachIndexed { index, pack ->
                    val isSoleActive = subtypes.size == 1 &&
                        activeSubtype.primaryLocale.languageTag().equals(pack.locale.languageTag(), ignoreCase = true)
                    val isLangActive = activeSubtype.primaryLocale.language.equals(pack.locale.language, ignoreCase = true)
                    val statusSuffix = when {
                        isSoleActive -> " · ✓ Idioma único activo"
                        isLangActive -> " · Activo"
                        else -> " · Tocar para usar como único idioma"
                    }
                    Preference(
                        shapes = ListItemDefaults.segmentedShapes(index, BuiltInLanguagePacks.size),
                        title = pack.title,
                        summary = "${pack.details}$statusSuffix",
                        onClick = {
                            subtypeManager.setOnlySubtype(
                                Subtype.DEFAULT.copy(
                                    id = System.currentTimeMillis(),
                                    primaryLocale = pack.locale,
                                    secondaryLocales = emptyList(),
                                )
                            )
                            Toast.makeText(
                                context,
                                "${pack.title} activado como único idioma",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }

            SegmentedListColumn(title = "Idiomas configurados actualmente") {
                if (subtypes.isEmpty()) {
                    Text(
                        modifier = Modifier.padding(16.dp),
                        text = "Idioma del sistema activo: ${activeSubtype.primaryLocale.displayName()} (${layoutLabelForLocale(activeSubtype.primaryLocale.language)})",
                    )
                } else {
                    subtypes.forEachIndexed { index, subtype ->
                        val isActive = subtype.id == activeSubtype.id
                        Preference(
                            shapes = ListItemDefaults.segmentedShapes(index, subtypes.size),
                            title = subtype.primaryLocale.displayName() + if (isActive) " · ✓" else "",
                            summary = "${layoutLabelForLocale(subtype.primaryLocale.language)} · NLP: ${subtype.nlpProviders.suggestion}",
                            onClick = {
                                subtypeManager.switchToSubtypeById(subtype.id)
                            },
                        )
                    }
                }
            }
        }
    }
}
