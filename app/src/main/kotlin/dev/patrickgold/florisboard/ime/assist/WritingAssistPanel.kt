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

package dev.patrickgold.florisboard.ime.assist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.interaction.InteractionKind
import dev.patrickgold.florisboard.ime.keyboard3.interaction.LocalInteractionController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import kotlinx.coroutines.delay
import org.florisboard.lib.snygg.SnyggSelector
import org.florisboard.lib.snygg.ui.SnyggBox
import org.florisboard.lib.snygg.ui.SnyggButton
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggIcon
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText
import org.k3lp.lib.text.asK3String

private enum class AssistTab {
    TRANSLATE,
    TONE_GRAMMAR,
}

private val TargetLanguages = listOf(
    TranslateLang.ENGLISH,
    TranslateLang.SPANISH,
    TranslateLang.FRENCH,
    TranslateLang.PORTUGUESE,
    TranslateLang.GERMAN,
    TranslateLang.ITALIAN,
)

@Composable
fun WritingAssistPanel(
    modifier: Modifier = Modifier,
) {
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode

    val activeSourceText = remember(imeState.content) {
        imeState.content.surroundingText.textSelected.takeIf { it.isNotBlank() }
            ?: imeState.content.surroundingText.textBefore.takeLast(300)
    }.trim()

    var activeTab by remember { mutableStateOf(AssistTab.TRANSLATE) }
    var sourceLang by remember { mutableStateOf(TranslateLang.AUTO) }
    var targetLang by remember { mutableStateOf(TranslateLang.ENGLISH) }
    var translationOutput by remember { mutableStateOf<TranslationResult?>(null) }

    var selectedTone by remember { mutableStateOf(WritingTone.FIX_GRAMMAR) }
    val assistResult = remember(activeSourceText, selectedTone) {
        WritingAssistantEngine.rewrite(activeSourceText, selectedTone)
    }

    LaunchedEffect(activeTab, activeSourceText, sourceLang, targetLang, isIncognito) {
        if (activeTab == AssistTab.TRANSLATE) {
            if (activeSourceText.isBlank()) {
                translationOutput = null
            } else {
                delay(220)
                translationOutput = SmartTranslatorEngine.translate(
                    text = activeSourceText,
                    source = sourceLang,
                    target = targetLang,
                    isIncognito = isIncognito,
                )
            }
        }
    }

    SnyggColumn(
        elementName = FlorisImeUi.Media.elementName,
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SnyggButton(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                onClick = {
                    imeController.updateStateBlocking {
                        emitDescriptor(ImeActions.ShowTextPanel)
                    }
                },
            ) {
                SnyggIcon(imageVector = Icons.AutoMirrored.Filled.ArrowBack)
            }
            AssistChipButton(
                label = "Translate",
                selected = activeTab == AssistTab.TRANSLATE,
                onClick = { activeTab = AssistTab.TRANSLATE },
            )
            AssistChipButton(
                label = "Tone & Grammar",
                selected = activeTab == AssistTab.TONE_GRAMMAR,
                onClick = { activeTab = AssistTab.TONE_GRAMMAR },
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isIncognito) {
                SnyggText(text = "🕶️ Offline")
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (activeTab == AssistTab.TRANSLATE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AssistChipButton(
                        label = "Src: ${sourceLang.label}",
                        selected = true,
                        onClick = {
                            sourceLang = when (sourceLang) {
                                TranslateLang.AUTO -> TranslateLang.SPANISH
                                TranslateLang.SPANISH -> TranslateLang.ENGLISH
                                else -> TranslateLang.AUTO
                            }
                        },
                    )
                    SnyggButton(
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        onClick = {
                            val currentTarget = targetLang
                            val resolvedSrc = translationOutput?.resolvedSource
                            targetLang = when (resolvedSrc) {
                                "es" -> TranslateLang.SPANISH
                                "en" -> TranslateLang.ENGLISH
                                else -> if (sourceLang == TranslateLang.AUTO) TranslateLang.SPANISH else sourceLang
                            }
                            sourceLang = currentTarget
                        },
                    ) {
                        SnyggIcon(imageVector = Icons.Default.SwapHoriz)
                    }
                    TargetLanguages.forEach { lang ->
                        AssistChipButton(
                            label = lang.label,
                            selected = lang == targetLang,
                            onClick = { targetLang = lang },
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    val previewText = when {
                        activeSourceText.isBlank() -> "Type or select text to translate..."
                        translationOutput == null -> "Translating..."
                        else -> translationOutput!!.translatedText
                    }
                    SnyggText(text = previewText)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val translated = translationOutput?.translatedText.orEmpty()
                    SnyggButton(
                        enabled = translated.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            interactionController.performFeedback(InteractionKind.KeyPress)
                            imeController.updateStateBlocking {
                                replaceActiveText(translated)
                                emitDescriptor(ImeActions.ShowTextPanel)
                            }
                        },
                    ) {
                        SnyggText(text = "Replace")
                    }
                    SnyggButton(
                        enabled = translated.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            interactionController.performFeedback(InteractionKind.KeyPress)
                            imeController.updateStateBlocking {
                                emitText(" $translated".asK3String())
                                emitDescriptor(ImeActions.ShowTextPanel)
                            }
                        },
                    ) {
                        SnyggText(text = "Insert")
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WritingTone.entries.forEach { tone ->
                        AssistChipButton(
                            label = tone.label,
                            selected = tone == selectedTone,
                            onClick = { selectedTone = tone },
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    val previewText = if (activeSourceText.isBlank()) {
                        "Type or select text to fix grammar or change tone..."
                    } else {
                        assistResult.rewritten
                    }
                    SnyggText(text = previewText)
                }

                SnyggButton(
                    enabled = activeSourceText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        interactionController.performFeedback(InteractionKind.KeyPress)
                        imeController.updateStateBlocking {
                            replaceActiveText(assistResult.rewritten)
                            emitDescriptor(ImeActions.ShowTextPanel)
                        }
                    },
                ) {
                    SnyggText(text = "Apply (${selectedTone.label})")
                }
            }
        }

        SnyggRow(
            elementName = FlorisImeUi.MediaBottomRow.elementName,
            modifier = Modifier
                .fillMaxWidth()
                .height(FlorisImeSizing.keyboardRowBaseHeight * 0.8f),
        ) {
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.ShowTextPanel,
                modifier = Modifier.fillMaxHeight(),
            )
            Spacer(modifier = Modifier.weight(1f))
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.Undo,
                modifier = Modifier.fillMaxHeight(),
            )
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.Backspace,
                modifier = Modifier.fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun AssistChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SnyggBox(
        elementName = FlorisImeUi.Key.elementName,
        selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
        modifier = modifier,
        clickAndSemanticsModifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnyggText(
            elementName = FlorisImeUi.Key.elementName,
            selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
            text = label,
        )
    }
}
