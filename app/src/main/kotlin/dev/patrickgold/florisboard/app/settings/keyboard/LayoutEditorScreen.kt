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

package dev.patrickgold.florisboard.app.settings.keyboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.components.FlorisScreenNg
import dev.patrickgold.florisboard.app.components.ScrollableScreenColumn
import dev.patrickgold.florisboard.app.components.resetColors
import dev.patrickgold.florisboard.ime.keyboard3.touch.CustomLayoutOverrides
import dev.patrickgold.florisboard.ime.keyboard3.touch.KeyOverride
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import kotlinx.coroutines.launch
import org.florisboard.lib.compose.stringRes
import kotlin.math.roundToInt

private val QwertyRows = listOf(
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
    listOf("z", "x", "c", "v", "b", "n", "m"),
)

private val QuickSymbolPalette = listOf(
    "@", "_", "/", "#", "!", "?", "-", ":", "$", "ñ", "(", ")",
)

@Composable
fun LayoutEditorScreen() {
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val overrides by prefs.keyboard.customLayoutOverrides.collectAsState()

    var editingKeyId by remember { mutableStateOf<String?>(null) }
    var resetRequested by remember { mutableStateOf(false) }

    fun updateOverrides(transform: (CustomLayoutOverrides) -> CustomLayoutOverrides) {
        scope.launch {
            prefs.keyboard.customLayoutOverrides.set(transform(overrides))
        }
    }

    val title = "Visual layout editor"
    FlorisScreenNg(
        title = title,
        previewFieldVisible = true,
        actions = {
            FilledTonalIconButton(
                onClick = { resetRequested = true },
                enabled = overrides != CustomLayoutOverrides.Default,
                colors = IconButtonDefaults.resetColors(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_reset_settings),
                    contentDescription = stringRes(R.string.action__reset),
                )
            }
        },
    ) { contentPadding ->
        ScrollableScreenColumn(contentPadding) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { updateOverrides { it.copy(enabled = !it.enabled) } },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable custom layout overrides",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Apply key remaps, extra symbol row, and width adjustments",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = overrides.enabled,
                                onCheckedChange = { checked ->
                                    updateOverrides { it.copy(enabled = checked) }
                                },
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    updateOverrides {
                                        it.copy(autoSplitOnTabletLandscape = !it.autoSplitOnTabletLandscape)
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-split on tablet landscape",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Automatically open thumb split layout on wide tablets",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = overrides.autoSplitOnTabletLandscape,
                                onCheckedChange = { checked ->
                                    updateOverrides { it.copy(autoSplitOnTabletLandscape = checked) }
                                },
                            )
                        }

                        val thumbPercent = (overrides.splitHalfWidth.coerceIn(0.36f, 0.46f) * 100f).roundToInt()
                        Column {
                            Text(
                                text = "Split thumb half width: $thumbPercent%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Slider(
                                value = overrides.splitHalfWidth.coerceIn(0.36f, 0.46f),
                                onValueChange = { value ->
                                    updateOverrides { it.copy(splitHalfWidth = value.coerceIn(0.36f, 0.46f)) }
                                },
                                valueRange = 0.36f..0.46f,
                                steps = 9,
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Extra quick-symbol row (${overrides.extraSymbolRow.size}/8)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Tap symbols to pin a custom top row above QWERTY (requires custom layout enabled).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    for (chunk in QuickSymbolPalette.chunked(6)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (sym in chunk) {
                                val selected = sym in overrides.extraSymbolRow
                                FilterChip(
                                    selected = selected,
                                    enabled = overrides.enabled || selected,
                                    onClick = {
                                        updateOverrides { current ->
                                            val updated = if (sym in current.extraSymbolRow) {
                                                current.extraSymbolRow - sym
                                            } else if (current.extraSymbolRow.size < 8) {
                                                current.extraSymbolRow + sym
                                            } else {
                                                current.extraSymbolRow
                                            }
                                            current.copy(enabled = true, extraSymbolRow = updated)
                                        }
                                    },
                                    label = { Text(text = sym) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Interactive key customizer",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Tap any key to customize its label, output, long-press symbol, or width.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (overrides.enabled && overrides.extraSymbolRow.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    for (sym in overrides.extraSymbolRow.take(8)) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(32.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = sym,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            for (row in QwertyRows) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (row.size < 10) {
                                        Spacer(modifier = Modifier.weight(if (row.size == 9) 0.5f else 1.5f))
                                    }
                                    for (keyChar in row) {
                                        val keyOverride = overrides.keyOverrides[keyChar]
                                        val isCustomized = keyOverride != null
                                        val weight = keyOverride?.widthMultiplier?.coerceIn(0.7f, 1.5f) ?: 1f
                                        val effectiveLabel = keyOverride?.label?.takeIf { it.isNotBlank() }
                                            ?: keyOverride?.output?.takeIf { it.isNotBlank() }
                                            ?: keyChar
                                        val lpHint = keyOverride?.longPressOutput?.takeIf { it.isNotBlank() }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isCustomized) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            border = if (isCustomized) {
                                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                            } else {
                                                null
                                            },
                                            modifier = Modifier
                                                .weight(weight)
                                                .height(48.dp)
                                                .clickable { editingKeyId = keyChar },
                                        ) {
                                            Box(modifier = Modifier.padding(2.dp)) {
                                                if (lpHint != null) {
                                                    Text(
                                                        text = lpHint,
                                                        fontSize = 9.sp,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Clip,
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(end = 2.dp),
                                                    )
                                                }
                                                Text(
                                                    text = effectiveLabel,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isCustomized) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.align(Alignment.Center),
                                                )
                                            }
                                        }
                                    }
                                    if (row.size < 10) {
                                        Spacer(modifier = Modifier.weight(if (row.size == 9) 0.5f else 1.5f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            editingKeyId?.let { targetKey ->
                KeyOverrideEditorDialog(
                    keyId = targetKey,
                    initialOverride = overrides.keyOverrides[targetKey],
                    onSave = { newOverride ->
                        updateOverrides { current ->
                            val updatedMap = current.keyOverrides.toMutableMap()
                            val isEmptyOverride = newOverride.label.isNullOrBlank() &&
                                newOverride.output.isNullOrBlank() &&
                                newOverride.longPressOutput.isNullOrBlank() &&
                                kotlin.math.abs(newOverride.widthMultiplier - 1.0f) < 0.01f
                            if (isEmptyOverride) {
                                updatedMap.remove(targetKey)
                            } else {
                                updatedMap[targetKey] = newOverride
                            }
                            current.copy(enabled = true, keyOverrides = updatedMap)
                        }
                        editingKeyId = null
                    },
                    onResetKey = {
                        updateOverrides { current ->
                            current.copy(keyOverrides = current.keyOverrides - targetKey)
                        }
                        editingKeyId = null
                    },
                    onDismiss = { editingKeyId = null },
                )
            }

            if (resetRequested) {
                JetPrefAlertDialog(
                    title = stringRes(R.string.action__reset_confirm_title),
                    confirmLabel = stringRes(R.string.action__reset),
                    confirmColors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    onConfirm = {
                        scope.launch {
                            prefs.keyboard.customLayoutOverrides.reset()
                            resetRequested = false
                        }
                    },
                    dismissLabel = stringRes(R.string.action__cancel),
                    onDismiss = { resetRequested = false },
                ) {
                    Text(text = "Reset all custom key overrides, symbol row, and split width to defaults?")
                }
            }
        }
    }
}

@Composable
private fun KeyOverrideEditorDialog(
    keyId: String,
    initialOverride: KeyOverride?,
    onSave: (KeyOverride) -> Unit,
    onResetKey: () -> Unit,
    onDismiss: () -> Unit,
) {
    var label by remember(keyId) { mutableStateOf(initialOverride?.label ?: "") }
    var output by remember(keyId) { mutableStateOf(initialOverride?.output ?: "") }
    var longPressOutput by remember(keyId) { mutableStateOf(initialOverride?.longPressOutput ?: "") }
    var widthMultiplier by remember(keyId) {
        mutableFloatStateOf((initialOverride?.widthMultiplier ?: 1.0f).coerceIn(0.7f, 1.5f))
    }

    JetPrefAlertDialog(
        title = "Customize key \"$keyId\"",
        confirmLabel = stringRes(R.string.action__save),
        onConfirm = {
            onSave(
                KeyOverride(
                    label = label.trim().takeIf { it.isNotEmpty() },
                    output = output.takeIf { it.isNotEmpty() },
                    longPressOutput = longPressOutput.trim().takeIf { it.isNotEmpty() },
                    widthMultiplier = (widthMultiplier * 10f).roundToInt() / 10f,
                )
            )
        },
        dismissLabel = stringRes(R.string.action__cancel),
        onDismiss = onDismiss,
        neutralLabel = stringRes(R.string.action__reset),
        onNeutral = onResetKey,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = label,
                onValueChange = { if (it.length <= 6) label = it },
                label = { Text("Display label (optional)") },
                placeholder = { Text(keyId) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = output,
                onValueChange = { if (it.length <= 16) output = it },
                label = { Text("Output text (optional)") },
                placeholder = { Text(keyId) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = longPressOutput,
                onValueChange = { if (it.length <= 8) longPressOutput = it },
                label = { Text("Primary long-press symbol (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val widthDisplay = ((widthMultiplier * 10f).roundToInt() / 10f)
            Column {
                Text(
                    text = "Key width multiplier: ${widthDisplay}x",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = widthMultiplier,
                    onValueChange = { widthMultiplier = it.coerceIn(0.7f, 1.5f) },
                    valueRange = 0.7f..1.5f,
                    steps = 7,
                )
            }
        }
    }
}
