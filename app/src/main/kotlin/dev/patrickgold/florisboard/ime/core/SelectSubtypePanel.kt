/*
 * Copyright (C) 2025-2026 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.ime.core

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.subtypeManager
import org.florisboard.lib.compose.stringRes
import org.florisboard.lib.snygg.ui.SnyggBox
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggListItem
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText

private val QuickSwitchBuiltInLocales = listOf(
    FlorisLocale.from("es", "PE"),
    FlorisLocale.from("es", "ES"),
    FlorisLocale.from("en", "US"),
    FlorisLocale.from("de", "DE"),
)

@Composable
fun SelectSubtypePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val subtypeManager by context.subtypeManager()

    val listState = rememberLazyListState()
    val subtypes by subtypeManager.subtypesFlow.collectAsState()
    val activeSubtype by subtypeManager.activeSubtypeFlow.collectAsState()
    val currentlySelected = activeSubtype.id

    val quickSwitchLocales = remember(subtypes) {
        val configuredTags = subtypes.map { it.primaryLocale.languageTag().lowercase() }.toSet()
        QuickSwitchBuiltInLocales.filter { it.languageTag().lowercase() !in configuredTags }
    }

    SnyggColumn(FlorisImeUi.SubtypePanel.elementName, modifier = modifier.safeDrawingPadding()) {
        SnyggRow(
            elementName = FlorisImeUi.SubtypePanelHeader.elementName,
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SnyggText(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(false) {},
                text = stringRes(R.string.select_subtype_panel__header),
            )
        }

        SnyggBox(FlorisImeUi.SubtypePanelList.elementName) {
            LazyColumn(
                state = listState,
            ) {
                items(
                    subtypes,
                    key = { it.id },
                ) { subtype ->
                    SnyggListItem(
                        elementName = FlorisImeUi.SubtypePanelListItem.elementName,
                        onClick = {
                            subtypeManager.switchToSubtypeById(subtype.id)
                            imeController.updateStateBlocking {
                                state = state.copy(
                                    flags = state.flags.withSubtypeSelectionVisible(false),
                                )
                            }
                        },
                        leadingImageVector = when {
                            currentlySelected == subtype.id -> Icons.Default.RadioButtonChecked
                            else -> Icons.Default.RadioButtonUnchecked
                        },
                        text = subtype.primaryLocale.displayName(),
                    )
                }

                items(
                    quickSwitchLocales,
                    key = { "quick-${it.languageTag()}" },
                ) { locale ->
                    SnyggListItem(
                        elementName = FlorisImeUi.SubtypePanelListItem.elementName,
                        onClick = {
                            subtypeManager.selectOrAddLocale(locale)
                            imeController.updateStateBlocking {
                                state = state.copy(
                                    flags = state.flags.withSubtypeSelectionVisible(false),
                                )
                            }
                        },
                        leadingImageVector = if (subtypes.isEmpty() &&
                            activeSubtype.primaryLocale.languageTag().equals(locale.languageTag(), ignoreCase = true)
                        ) {
                            Icons.Default.RadioButtonChecked
                        } else {
                            Icons.Default.Add
                        },
                        text = locale.displayName(),
                    )
                }

                item(key = "configure-languages") {
                    SnyggListItem(
                        elementName = FlorisImeUi.SubtypePanelListItem.elementName,
                        onClick = {
                            imeController.updateStateBlocking {
                                state = state.copy(
                                    flags = state.flags.withSubtypeSelectionVisible(false),
                                )
                            }
                            FlorisImeService.launchSettings()
                        },
                        leadingImageVector = Icons.Default.Settings,
                        text = "Configurar idiomas…",
                    )
                }
            }
        }
    }
}
