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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.BuildConfig
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.subtypeManager
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggIcon
import org.florisboard.lib.snygg.ui.SnyggRow
import org.k3lp.lib.text.asK3String

@Composable
fun VoiceInputPanel(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val themeController = LocalThemeController.current
    val subtypeManager by context.subtypeManager()
    val activeSubtype by subtypeManager.activeSubtypeFlow.collectAsState()
    val localeTag = activeSubtype.primaryLocale.languageTag()
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode
    val geminiActive = !isIncognito && BuildConfig.GEMINI_API_KEY.isNotBlank()

    val effectiveAccentColor by themeController.effectiveAccentColor.collectAsState()
    val effectiveThemeName by themeController.effectiveThemeName.collectAsState()
    val isLightTheme = remember(effectiveThemeName) {
        val id = effectiveThemeName.componentId
        id.contains("light", ignoreCase = true) || id.contains("day", ignoreCase = true)
    }
    val accent = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White
    val canvasColor = if (isLightTheme) Color.White else Color.Black
    val primaryText = if (isLightTheme) Color.Black else Color.White
    val secondaryText = if (isLightTheme) Color(0xFF4A4A4A) else Color(0xFFB8B8B8)
    val subtleBorder = if (isLightTheme) Color(0xFFD0D0D0) else Color(0xFF2E2E2E)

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

    LaunchedEffect(localeTag, isIncognito) {
        externalFallbackNotice = null
        voiceController.startListening(localeTag = localeTag, isIncognito = isIncognito)
    }

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.destroy()
        }
    }

    val targetScale = when (val state = voiceState) {
        is VoiceInputState.Listening -> 1f + (state.rmsDb.coerceIn(0f, 10f) / 10f) * 0.22f
        else -> 1f
    }
    val micScale by animateFloatAsState(targetValue = targetScale, label = "VoiceMicPulse")

    SnyggColumn(
        elementName = FlorisImeUi.Media.elementName,
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight())
            .background(canvasColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable {
                        voiceController.cancel()
                        imeController.updateStateBlocking {
                            emitDescriptor(ImeActions.ShowTextPanel)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = localeTag.uppercase(),
                color = primaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            if (geminiActive) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .border(1.dp, accent, RectangleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Cortana",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .border(1.dp, subtleBorder, RectangleShape)
                    .clickable {
                        voiceController.cancel()
                        val switched = FlorisImeService.switchToVoiceInputMethod()
                        if (!switched) {
                            externalFallbackNotice = "No hay un IME de voz externo habilitado."
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "IME del sistema",
                    color = primaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(subtleBorder, RectangleShape),
        )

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
                            "Dictado: \"${state.lastCommitted}\" — Toca para seguir"
                        } else {
                            "Toca el micrófono para dictar"
                        }
                    }
                    is VoiceInputState.Listening -> {
                        if (state.usingGemini) {
                            val mins = state.elapsedSeconds / 60
                            val secs = state.elapsedSeconds % 60
                            "Escuchando (Cortana) · $mins:${secs.toString().padStart(2, '0')}"
                        } else {
                            state.partialText.ifBlank { "Escuchando..." }
                        }
                    }
                    is VoiceInputState.Processing -> {
                        if (state.usingGemini) {
                            "Transcribiendo con Cortana..."
                        } else {
                            state.partialText.ifBlank { "Procesando audio..." }
                        }
                    }
                    is VoiceInputState.Error -> state.message
                }
            }

            Text(
                text = statusText,
                color = if (voiceState is VoiceInputState.Error) secondaryText else primaryText,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
            )

            Spacer(modifier = Modifier.height(14.dp))

            val isListening = voiceState is VoiceInputState.Listening
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .scale(micScale)
                    .background(if (isListening) accent else Color.Transparent, RectangleShape)
                    .border(2.dp, accent, RectangleShape)
                    .clickable {
                        externalFallbackNotice = null
                        when (voiceState) {
                            is VoiceInputState.Listening -> voiceController.stopListening()
                            is VoiceInputState.Processing -> voiceController.cancel()
                            is VoiceInputState.Idle, is VoiceInputState.Error -> {
                                voiceController.startListening(
                                    localeTag = localeTag,
                                    isIncognito = isIncognito,
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Default.Stop else Icons.Default.KeyboardVoice,
                    contentDescription = if (isListening) "Detener dictado" else "Iniciar dictado",
                    tint = if (isListening) onAccent else accent,
                    modifier = Modifier.size(30.dp),
                )
            }

            if ((voiceState as? VoiceInputState.Error)?.needsPermission == true) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .background(accent, RectangleShape)
                        .clickable {
                            FlorisImeService.hideUi()
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "Conceder permiso de micrófono",
                        color = onAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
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
