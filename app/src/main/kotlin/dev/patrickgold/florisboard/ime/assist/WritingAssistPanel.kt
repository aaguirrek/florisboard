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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.BuildConfig
import dev.patrickgold.florisboard.ime.editor.FlorisEditorInfo
import dev.patrickgold.florisboard.ime.io.LocalStorageController
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.ImeController
import dev.patrickgold.florisboard.ime.keyboard3.ImeEditor
import dev.patrickgold.florisboard.ime.keyboard3.ImeState
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.interaction.InteractionKind
import dev.patrickgold.florisboard.ime.keyboard3.interaction.LocalInteractionController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyboardBox
import dev.patrickgold.florisboard.ime.media.emoji.getSurroundingText
import dev.patrickgold.florisboard.ime.media.emoji.toK3TextRange
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.subtypeManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggRow
import org.k3lp.lib.text.asK3String
import org.k3lp.runtime.K3TextRange
import java.lang.ref.WeakReference

private enum class AssistTab(val label: String) {
    STYLE_GRAMMAR("Estilo"),
    TRANSLATE("Traducir"),
    COMPOSE("Redactar"),
}

private val TargetLanguages = listOf(
    TranslateLang.ENGLISH,
    TranslateLang.SPANISH,
    TranslateLang.FRENCH,
    TranslateLang.PORTUGUESE,
    TranslateLang.GERMAN,
    TranslateLang.ITALIAN,
)

private val ComposeTones = listOf(
    WritingTone.PROFESSIONAL,
    WritingTone.CASUAL,
    WritingTone.POLITE,
    WritingTone.SOCIAL,
)

@Composable
fun WritingAssistPanel(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val storageController = LocalStorageController.current
    val interactionController = LocalInteractionController.current
    val themeController = LocalThemeController.current
    val subtypeManager by context.subtypeManager()
    val activeSubtype by subtypeManager.activeSubtypeFlow.collectAsState()
    val localeTag = activeSubtype.primaryLocale.languageTag()

    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode
    val hasGeminiKey = BuildConfig.GEMINI_API_KEY.isNotBlank()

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

    val activeSourceText = remember(imeState.content) {
        imeState.content.surroundingText.textSelected.takeIf { it.isNotBlank() }
            ?: imeState.content.surroundingText.textBefore.takeLast(400)
    }.trim()

    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(AssistTab.STYLE_GRAMMAR) }

    // Style & grammar state
    var selectedTone by remember { mutableStateOf(WritingTone.FIX_GRAMMAR) }
    var rewriteNonce by remember { mutableIntStateOf(0) }
    var isRewriting by remember { mutableStateOf(false) }
    var rewriteResult by remember { mutableStateOf<WritingAssistResult?>(null) }

    // Translate state
    var sourceLang by remember { mutableStateOf(TranslateLang.AUTO) }
    var targetLang by remember { mutableStateOf(TranslateLang.ENGLISH) }
    var isTranslating by remember { mutableStateOf(false) }
    var translationOutput by remember { mutableStateOf<TranslationResult?>(null) }

    // Composer state
    var composeTone by remember { mutableStateOf(WritingTone.PROFESSIONAL) }
    var composeLength by remember { mutableStateOf(ComposeLength.SHORT) }
    var isEditingPrompt by remember { mutableStateOf(false) }
    var isComposing by remember { mutableStateOf(false) }
    var composeResult by remember { mutableStateOf<WritingAssistResult?>(null) }
    var composeError by remember { mutableStateOf<String?>(null) }
    var composeJob by remember { mutableStateOf<Job?>(null) }

    val promptEditor = remember {
        object : ImeEditor(WeakReference(null), FlorisEditorInfo.Unspecified) {
            var value by mutableStateOf(
                TextFieldValue(
                    text = activeSourceText,
                    selection = TextRange(activeSourceText.length),
                ),
            )

            override fun replaceText(
                range: IntRange,
                text: String,
                newSelection: K3TextRange,
                newComposition: K3TextRange?,
            ) {
                value = value.copy(
                    text = value.text.replaceRange(range, text),
                    selection = newSelection.let { TextRange(it.start, it.end) },
                    composition = newComposition?.let { TextRange(it.start, it.end) },
                )
            }

            override fun setComposition(newComposition: K3TextRange?) {
                value = value.copy(
                    composition = newComposition?.let { TextRange(it.start, it.end) },
                )
            }
        }
    }
    val embeddedInputMethod = remember {
        ImeController(
            storageController,
            imeController.clipboardManager,
            ImeState(editor = promptEditor),
            imeController.touchModelCache,
        )
    }

    LaunchedEffect(imeState.model) {
        embeddedInputMethod.updateState {
            switchModel(imeState.model)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            composeJob?.cancel()
        }
    }

    LaunchedEffect(activeTab, activeSourceText, selectedTone, isIncognito, rewriteNonce) {
        if (activeTab == AssistTab.STYLE_GRAMMAR) {
            if (activeSourceText.isBlank()) {
                isRewriting = false
                rewriteResult = null
            } else {
                isRewriting = true
                delay(180)
                rewriteResult = WritingAssistantEngine.rewriteWithAi(
                    text = activeSourceText,
                    tone = selectedTone,
                    isIncognito = isIncognito,
                )
                isRewriting = false
            }
        }
    }

    LaunchedEffect(activeTab, activeSourceText, sourceLang, targetLang, isIncognito) {
        if (activeTab == AssistTab.TRANSLATE) {
            if (activeSourceText.isBlank()) {
                isTranslating = false
                translationOutput = null
            } else {
                isTranslating = true
                delay(200)
                translationOutput = SmartTranslatorEngine.translate(
                    text = activeSourceText,
                    source = sourceLang,
                    target = targetLang,
                    isIncognito = isIncognito,
                )
                isTranslating = false
            }
        }
    }

    fun triggerCompose() {
        val idea = promptEditor.value.text.trim()
        if (idea.isEmpty()) {
            composeError = "Escribe primero una idea para redactar el mensaje."
            return
        }
        if (isIncognito || !hasGeminiKey) {
            composeError = if (isIncognito) {
                "El redactor requiere desactivar el modo incógnito."
            } else {
                "Falta configurar la clave de Gemini."
            }
            return
        }
        composeJob?.cancel()
        composeError = null
        isEditingPrompt = false
        isComposing = true
        composeJob = scope.launch {
            val result = WritingAssistantEngine.composeWithAi(
                prompt = idea,
                tone = composeTone,
                length = composeLength,
                localeTag = localeTag,
                isIncognito = isIncognito,
            )
            composeResult = result
            if (result == null) {
                composeError = "No se pudo generar el texto. Revisa tu conexión e inténtalo de nuevo."
            }
            isComposing = false
        }
    }

    if (isEditingPrompt) {
        SnyggColumn(
            elementName = FlorisImeUi.Media.elementName,
            modifier = modifier
                .fillMaxWidth()
                .background(canvasColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MetroIconAction(
                    onClick = { isEditingPrompt = false },
                    tint = primaryText,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        tint = primaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, accent, RectangleShape)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (promptEditor.value.text.isEmpty()) {
                        Text(
                            text = "Ej: avisar que llegaré 10 min tarde",
                            color = secondaryText,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = promptEditor.value,
                        singleLine = true,
                        onValueChange = { newValue ->
                            scope.launch {
                                embeddedInputMethod.updateState {
                                    promptEditor.value = newValue
                                    resetContent(
                                        newSelection = newValue.selection.toK3TextRange(),
                                        newSurrounding = newValue.getSurroundingText(80, 16),
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(showKeyboardOnFocus = null),
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(color = primaryText, fontSize = 13.sp),
                    )
                }
                if (promptEditor.value.text.isNotEmpty()) {
                    MetroIconAction(
                        onClick = {
                            promptEditor.value = TextFieldValue()
                            scope.launch { embeddedInputMethod.updateState { resetContent() } }
                        },
                        tint = secondaryText,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Limpiar",
                            tint = secondaryText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .background(accent, RectangleShape)
                        .clickable(onClick = { triggerCompose() })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Generar",
                        tint = onAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            CompositionLocalProvider(LocalImeController provides embeddedInputMethod) {
                ImeKeyboardBox()
            }
        }
        return
    }

    val statusLabel = when {
        isIncognito -> "Offline"
        !hasGeminiKey -> "Local"
        activeTab == AssistTab.STYLE_GRAMMAR && rewriteResult != null && !rewriteResult!!.usedAi -> "Offline"
        activeTab == AssistTab.TRANSLATE && translationOutput != null && !translationOutput!!.usedAi -> "Estándar"
        else -> "Gemini"
    }
    val statusColor = if (statusLabel == "Gemini") accent else secondaryText

    SnyggColumn(
        elementName = FlorisImeUi.Media.elementName,
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight())
            .background(canvasColor),
    ) {
        // Top WP 8.1 tab header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MetroIconAction(
                onClick = {
                    imeController.updateStateBlocking {
                        emitDescriptor(ImeActions.ShowTextPanel)
                    }
                },
                tint = primaryText,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp),
                )
            }
            AssistTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .clickable { activeTab = tab }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) accent else secondaryText,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .background(if (selected) accent else Color.Transparent, RectangleShape)
                            .then(Modifier.size(width = 28.dp, height = 2.dp)),
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 6.dp),
            ) {
                if (statusLabel == "Gemini") {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.size(3.dp))
                }
                Text(
                    text = statusLabel,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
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
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (activeTab) {
                AssistTab.STYLE_GRAMMAR -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WritingTone.entries.forEach { tone ->
                            MetroChip(
                                label = tone.label,
                                selected = tone == selectedTone,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                onClick = { selectedTone = tone },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .border(1.dp, subtleBorder, RectangleShape)
                            .padding(8.dp),
                    ) {
                        val previewText = when {
                            activeSourceText.isBlank() -> "Escribe o selecciona texto para corregir ortografía o cambiar el estilo."
                            isRewriting -> "Procesando con Gemini..."
                            else -> rewriteResult?.rewritten.orEmpty()
                        }
                        Text(
                            text = previewText,
                            color = if (activeSourceText.isBlank() || isRewriting) secondaryText else primaryText,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }

                    val output = rewriteResult?.rewritten.orEmpty()
                    val canApply = activeSourceText.isNotBlank() && !isRewriting && output.isNotBlank()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetroActionButton(
                            label = "Reemplazar",
                            enabled = canApply,
                            filled = true,
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                imeController.updateStateBlocking {
                                    replaceActiveText(output)
                                    emitDescriptor(ImeActions.ShowTextPanel)
                                }
                            },
                        )
                        MetroActionButton(
                            label = "Insertar",
                            enabled = canApply,
                            filled = false,
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                imeController.updateStateBlocking {
                                    emitText(" $output".asK3String())
                                    emitDescriptor(ImeActions.ShowTextPanel)
                                }
                            },
                        )
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .border(1.dp, subtleBorder, RectangleShape)
                                .clickable(enabled = activeSourceText.isNotBlank() && !isRewriting) {
                                    rewriteNonce++
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Regenerar",
                                tint = if (activeSourceText.isNotBlank() && !isRewriting) primaryText else secondaryText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                AssistTab.TRANSLATE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetroChip(
                            label = "De: ${sourceLang.label}",
                            selected = true,
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            onClick = {
                                sourceLang = when (sourceLang) {
                                    TranslateLang.AUTO -> TranslateLang.SPANISH
                                    TranslateLang.SPANISH -> TranslateLang.ENGLISH
                                    TranslateLang.ENGLISH -> TranslateLang.FRENCH
                                    TranslateLang.FRENCH -> TranslateLang.PORTUGUESE
                                    TranslateLang.PORTUGUESE -> TranslateLang.GERMAN
                                    TranslateLang.GERMAN -> TranslateLang.ITALIAN
                                    TranslateLang.ITALIAN -> TranslateLang.AUTO
                                }
                            },
                        )
                        Box(
                            modifier = Modifier
                                .border(1.dp, subtleBorder, RectangleShape)
                                .clickable {
                                    val currentTarget = targetLang
                                    val resolvedSrc = translationOutput?.resolvedSource
                                    targetLang = TranslateLang.entries.firstOrNull { it.code == resolvedSrc }
                                        ?: if (sourceLang == TranslateLang.AUTO) TranslateLang.SPANISH else sourceLang
                                    sourceLang = currentTarget
                                }
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = "Invertir idiomas",
                                tint = primaryText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        TargetLanguages.forEach { lang ->
                            MetroChip(
                                label = lang.label,
                                selected = lang == targetLang,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                onClick = { targetLang = lang },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .border(1.dp, subtleBorder, RectangleShape)
                            .padding(8.dp),
                    ) {
                        val previewText = when {
                            activeSourceText.isBlank() -> "Escribe o selecciona texto para traducir."
                            isTranslating -> "Traduciendo con Gemini..."
                            else -> translationOutput?.translatedText.orEmpty()
                        }
                        Text(
                            text = previewText,
                            color = if (activeSourceText.isBlank() || isTranslating) secondaryText else primaryText,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }

                    val translated = translationOutput?.translatedText.orEmpty()
                    val canApply = translated.isNotBlank() && !isTranslating
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetroActionButton(
                            label = "Reemplazar",
                            enabled = canApply,
                            filled = true,
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                imeController.updateStateBlocking {
                                    replaceActiveText(translated)
                                    emitDescriptor(ImeActions.ShowTextPanel)
                                }
                            },
                        )
                        MetroActionButton(
                            label = "Insertar",
                            enabled = canApply,
                            filled = false,
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                imeController.updateStateBlocking {
                                    emitText(" $translated".asK3String())
                                    emitDescriptor(ImeActions.ShowTextPanel)
                                }
                            },
                        )
                    }
                }

                AssistTab.COMPOSE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accent, RectangleShape)
                            .clickable { isEditingPrompt = true }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Editar instrucción",
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = promptEditor.value.text.ifBlank { "Toca aquí para indicar qué mensaje redactar..." },
                            color = if (promptEditor.value.text.isBlank()) secondaryText else primaryText,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ComposeTones.forEach { tone ->
                            MetroChip(
                                label = tone.label,
                                selected = tone == composeTone,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                onClick = { composeTone = tone },
                            )
                        }
                        ComposeLength.entries.forEach { len ->
                            MetroChip(
                                label = len.label,
                                selected = len == composeLength,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                onClick = { composeLength = len },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .border(1.dp, subtleBorder, RectangleShape)
                            .padding(8.dp),
                    ) {
                        val message = when {
                            isComposing -> "Redactando con Gemini..."
                            composeError != null -> composeError!!
                            composeResult != null -> composeResult!!.rewritten
                            isIncognito -> "Desactiva el modo incógnito para redactar con Gemini."
                            else -> "Toca Generar para crear el mensaje según tu idea, tono y extensión."
                        }
                        Text(
                            text = message,
                            color = if (isComposing || composeResult == null) secondaryText else primaryText,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }

                    val drafted = composeResult?.rewritten.orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MetroActionButton(
                            label = if (isComposing) "Generando..." else "Generar",
                            enabled = !isComposing,
                            filled = drafted.isBlank(),
                            accent = accent,
                            onAccent = onAccent,
                            textColor = primaryText,
                            borderColor = subtleBorder,
                            modifier = Modifier.weight(1f),
                            onClick = { triggerCompose() },
                        )
                        if (drafted.isNotBlank() && !isComposing) {
                            MetroActionButton(
                                label = "Insertar",
                                enabled = true,
                                filled = true,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    interactionController.performFeedback(InteractionKind.KeyPress)
                                    imeController.updateStateBlocking {
                                        emitText(drafted.asK3String())
                                        emitDescriptor(ImeActions.ShowTextPanel)
                                    }
                                },
                            )
                            MetroActionButton(
                                label = "Reemplazar",
                                enabled = true,
                                filled = false,
                                accent = accent,
                                onAccent = onAccent,
                                textColor = primaryText,
                                borderColor = subtleBorder,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    interactionController.performFeedback(InteractionKind.KeyPress)
                                    imeController.updateStateBlocking {
                                        replaceActiveText(drafted)
                                        emitDescriptor(ImeActions.ShowTextPanel)
                                    }
                                },
                            )
                        }
                    }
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
private fun MetroIconAction(
    onClick: () -> Unit,
    tint: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint, content = content)
    }
}

@Composable
private fun MetroChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onAccent: Color,
    textColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .background(if (selected) accent else Color.Transparent, RectangleShape)
            .border(1.dp, if (selected) accent else borderColor, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) onAccent else textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun MetroActionButton(
    label: String,
    enabled: Boolean,
    filled: Boolean,
    accent: Color,
    onAccent: Color,
    textColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Color.Transparent
        filled -> accent
        else -> Color.Transparent
    }
    val border = when {
        !enabled -> borderColor
        filled -> accent
        else -> textColor
    }
    val fg = when {
        !enabled -> borderColor
        filled -> onAccent
        else -> textColor
    }
    Box(
        modifier = modifier
            .height(36.dp)
            .background(bg, RectangleShape)
            .border(1.dp, border, RectangleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
