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

package dev.patrickgold.florisboard.ime.voice

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.subtypeManager
import org.florisboard.lib.snygg.ui.SnyggButton
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggIcon
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText
import org.k3lp.lib.text.asK3String

@Composable
fun VoiceInputPanel(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val subtypeManager by context.subtypeManager()
    val activeSubtype by subtypeManager.activeSubtypeFlow.collectAsState()
    val localeTag = activeSubtype.primaryLocale.languageTag()
    var externalFallbackNotice by remember { mutableStateOf<String?>(null) }

    val voiceController = remember(context) {
        VoiceInputController(context) { rawTranscript ->
            imeController.updateStateBlocking {
                val content = state.content
                val formatted = VoiceTranscriptFormatter.formatForInsertion(
                    rawTranscript = rawTranscript,
                    textBefore = content.surroundingText.textBefore,
                    textAfter = content.surroundingText.textAfter,
                    locale = subtypeManager.activeSubtype.primaryLocale.base,
                )
                if (formatted.isNotEmpty()) {
                    emitText(formatted.asK3String())
                }
            }
        }
    }

    val voiceState by voiceController.state.collectAsState()

    LaunchedEffect(localeTag) {
        externalFallbackNotice = null
        voiceController.startListening(localeTag)
    }

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.destroy()
        }
    }

    val targetScale = when (val state = voiceState) {
        is VoiceInputState.Listening -> (1f + (state.rmsDb.coerceIn(0f, 10f) / 10f) * 0.25f)
        else -> 1f
    }
    val micScale by animateFloatAsState(targetValue = targetScale, label = "VoiceMicPulse")

    SnyggColumn(
        elementName = FlorisImeUi.Media.elementName,
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SnyggButton(
                onClick = {
                    voiceController.cancel()
                    imeController.updateStateBlocking {
                        emitDescriptor(ImeActions.ShowTextPanel)
                    }
                },
            ) {
                SnyggIcon(imageVector = Icons.AutoMirrored.Filled.ArrowBack)
            }
            Spacer(modifier = Modifier.width(8.dp))
            SnyggText(
                text = localeTag.uppercase(),
            )
            Spacer(modifier = Modifier.weight(1f))
            SnyggButton(
                onClick = {
                    voiceController.cancel()
                    val switched = FlorisImeService.switchToVoiceInputMethod()
                    if (!switched) {
                        externalFallbackNotice = "No external voice IME enabled on device."
                    }
                },
            ) {
                SnyggIcon(imageVector = Icons.Default.RecordVoiceOver)
                Spacer(modifier = Modifier.width(4.dp))
                SnyggText(text = "System IME")
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val statusText = when {
                externalFallbackNotice != null -> externalFallbackNotice!!
                else -> when (val state = voiceState) {
                    is VoiceInputState.Idle -> {
                        if (state.lastCommitted.isNotEmpty()) {
                            "Committed: \"${state.lastCommitted}\" — Tap mic to dictate more"
                        } else {
                            "Tap microphone to start dictating"
                        }
                    }
                    is VoiceInputState.Listening -> {
                        state.partialText.ifBlank { "Listening..." }
                    }
                    is VoiceInputState.Processing -> {
                        state.partialText.ifBlank { "Processing speech..." }
                    }
                    is VoiceInputState.Error -> state.message
                }
            }

            SnyggText(
                text = statusText,
            )

            Spacer(modifier = Modifier.height(14.dp))

            SnyggButton(
                modifier = Modifier
                    .size(64.dp)
                    .scale(micScale),
                onClick = {
                    externalFallbackNotice = null
                    when (voiceState) {
                        is VoiceInputState.Listening -> voiceController.stopListening()
                        is VoiceInputState.Processing -> voiceController.cancel()
                        is VoiceInputState.Idle, is VoiceInputState.Error -> {
                            voiceController.startListening(localeTag)
                        }
                    }
                },
            ) {
                SnyggIcon(
                    imageVector = if (voiceState is VoiceInputState.Listening) {
                        Icons.Default.Stop
                    } else {
                        Icons.Default.KeyboardVoice
                    },
                )
            }

            if ((voiceState as? VoiceInputState.Error)?.needsPermission == true) {
                Spacer(modifier = Modifier.height(10.dp))
                SnyggButton(
                    onClick = {
                        FlorisImeService.hideUi()
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                ) {
                    SnyggText(text = "Grant Microphone Permission")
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
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = " ".asK3String(),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                SnyggIcon(imageVector = Icons.Default.SpaceBar)
            }
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.Enter,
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
