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

package dev.patrickgold.florisboard.ime.text

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import org.florisboard.lib.snygg.SnyggSelector
import org.florisboard.lib.snygg.ui.SnyggBox
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText
import org.k3lp.lib.text.K3Descriptor

@Composable
fun TextEditPanelLayout(
    modifier: Modifier = Modifier,
) {
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val imeState by imeController.activeState.collectAsState()
    val isSelectionActive = imeState.flags.isManualSelectionMode

    fun triggerAction(action: K3Descriptor) {
        interactionController.performFeedback(InteractionKind.KeyPress)
        imeController.updateStateBlocking {
            emitDescriptor(action)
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
                .height(FlorisImeSizing.keyboardRowBaseHeight * 0.78f)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TextEditActionBox(
                label = "Select all",
                onClick = { triggerAction(ImeActions.SelectAll) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TextEditActionBox(
                label = "Cut",
                onClick = { triggerAction(ImeActions.ClipboardCut) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TextEditActionBox(
                label = "Copy",
                onClick = { triggerAction(ImeActions.ClipboardCopy) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TextEditActionBox(
                label = "Paste",
                onClick = { triggerAction(ImeActions.ClipboardPaste) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextEditActionBox(
                    label = "Home",
                    onClick = { triggerAction(ImeActions.MoveCursorStartOfLine) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                ImeKeyButton(
                    elementName = FlorisImeUi.Key.elementName,
                    output = ImeActions.Undo,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }

            Column(
                modifier = Modifier
                    .weight(2.2f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    ImeKeyButton(
                        elementName = FlorisImeUi.Key.elementName,
                        output = ImeActions.ArrowUp,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImeKeyButton(
                        elementName = FlorisImeUi.Key.elementName,
                        output = ImeActions.ArrowLeft,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    TextEditActionBox(
                        label = if (isSelectionActive) "Select ✓" else "Select",
                        selected = isSelectionActive,
                        onClick = { triggerAction(ImeActions.ToggleSelectionMode) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    ImeKeyButton(
                        elementName = FlorisImeUi.Key.elementName,
                        output = ImeActions.ArrowRight,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    ImeKeyButton(
                        elementName = FlorisImeUi.Key.elementName,
                        output = ImeActions.ArrowDown,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextEditActionBox(
                    label = "End",
                    onClick = { triggerAction(ImeActions.MoveCursorEndOfLine) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                ImeKeyButton(
                    elementName = FlorisImeUi.Key.elementName,
                    output = ImeActions.Redo,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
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
                output = ImeActions.Delete,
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
private fun TextEditActionBox(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SnyggBox(
        elementName = FlorisImeUi.Key.elementName,
        selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
        modifier = modifier,
        clickAndSemanticsModifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SnyggText(
            elementName = FlorisImeUi.Key.elementName,
            selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
            text = label,
        )
    }
}
