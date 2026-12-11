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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.components.FlorisScreenNg
import dev.patrickgold.florisboard.app.components.ScrollableScreenColumn
import dev.patrickgold.florisboard.app.components.SegmentedListColumn
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.subtypeManager
import dev.patrickgold.jetpref.datastore.ui.Preference
import org.florisboard.lib.compose.stringRes

private val CommonLocales = listOf(
    FlorisLocale.from("es", "PE"),
    FlorisLocale.from("es", "ES"),
    FlorisLocale.from("es", "MX"),
    FlorisLocale.from("en", "US"),
    FlorisLocale.from("pt", "BR"),
    FlorisLocale.from("fr", "FR"),
    FlorisLocale.from("de", "DE"),
    FlorisLocale.from("it", "IT"),
)

@Composable
fun SubtypeEditorScreen(id: Long?) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val subtypeManager by context.subtypeManager()

    val existingSubtype = remember(id) { id?.let { subtypeManager.getSubtypeById(it) } }
    val defaultLocale = remember {
        val sys = FlorisLocale.default()
        CommonLocales.firstOrNull { it.languageTag().equals(sys.languageTag(), ignoreCase = true) }
            ?: CommonLocales.firstOrNull { it.language.equals(sys.language, ignoreCase = true) }
            ?: FlorisLocale.from("es", "ES")
    }
    var selectedLocale by remember(existingSubtype) {
        mutableStateOf(existingSubtype?.primaryLocale ?: defaultLocale)
    }
    var secondaryLocales by remember(existingSubtype) {
        mutableStateOf(existingSubtype?.secondaryLocales?.toSet() ?: emptySet())
    }

    FlorisScreenNg(
        title = stringRes(
            if (id == null) {
                R.string.settings__localization__subtype_add_title
            } else {
                R.string.settings__localization__subtype_edit_title
            }
        ),
        previewFieldVisible = false,
        actions = {
            if (existingSubtype != null) {
                IconButton(onClick = {
                    subtypeManager.removeSubtype(existingSubtype)
                    navController.popBackStack()
                }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringRes(R.string.action__delete),
                    )
                }
            }
        },
    ) { contentPadding ->
        ScrollableScreenColumn(contentPadding) {
            SegmentedListColumn(title = stringRes(R.string.settings__localization__subtype_locale)) {
                CommonLocales.forEachIndexed { index, locale ->
                    val layout = layoutLabelForLocale(locale.language)
                    Preference(
                        shapes = ListItemDefaults.segmentedShapes(index, CommonLocales.size),
                        title = locale.displayName(),
                        summary = if (locale == selectedLocale) {
                            "✓ $layout (${locale.languageTag()})"
                        } else {
                            "$layout (${locale.languageTag()})"
                        },
                        onClick = {
                            selectedLocale = locale
                            secondaryLocales = secondaryLocales - locale
                        },
                    )
                }
            }

            val availableSecondary = remember(selectedLocale) {
                CommonLocales.filter { it != selectedLocale }
            }
            SegmentedListColumn(title = "Secondary languages (Optional multilingual)") {
                availableSecondary.forEachIndexed { index, locale ->
                    val enabled = locale in secondaryLocales
                    Preference(
                        shapes = ListItemDefaults.segmentedShapes(index, availableSecondary.size),
                        title = locale.displayName(),
                        summary = if (enabled) "Enabled (${locale.languageTag()})" else locale.languageTag(),
                        onClick = {
                            secondaryLocales = if (enabled) {
                                secondaryLocales - locale
                            } else {
                                secondaryLocales + locale
                            }
                        },
                    )
                }
            }

            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                onClick = {
                    val sole = Subtype.DEFAULT.copy(
                        id = System.currentTimeMillis(),
                        primaryLocale = selectedLocale,
                        secondaryLocales = emptyList(),
                    )
                    subtypeManager.setOnlySubtype(sole)
                    navController.popBackStack()
                },
            ) {
                Text("Use ${selectedLocale.displayName()} as only language")
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { navController.popBackStack() },
                ) {
                    Text(stringRes(R.string.action__cancel))
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val updated = (existingSubtype ?: Subtype.DEFAULT).copy(
                            id = existingSubtype?.id ?: System.currentTimeMillis(),
                            primaryLocale = selectedLocale,
                            secondaryLocales = secondaryLocales.filter { it != selectedLocale },
                        )
                        if (existingSubtype != null) {
                            subtypeManager.modifySubtypeWithSameId(updated)
                        } else {
                            subtypeManager.addSubtype(updated)
                        }
                        navController.popBackStack()
                    },
                ) {
                    Text(stringRes(R.string.action__save))
                }
            }
        }
    }
}
