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

package dev.patrickgold.florisboard.ime.media.sticker

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.patrickgold.florisboard.ime.editor.FlorisEditorInfo
import dev.patrickgold.florisboard.ime.io.LocalStorageController
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.ImeController
import dev.patrickgold.florisboard.ime.keyboard3.ImeEditor
import dev.patrickgold.florisboard.ime.keyboard3.ImeState
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyboardBox
import dev.patrickgold.florisboard.ime.media.emoji.getSurroundingText
import dev.patrickgold.florisboard.ime.media.emoji.toK3TextRange
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.stickerPackStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.k3lp.runtime.K3TextRange
import java.io.File
import java.lang.ref.WeakReference

/**
 * In-IME sticker search combining local/bundled packs (including preloaded Pikachu)
 * with live dual-source search across GetSticker (`GS`) and WiStickers (`WS`),
 * styled in authentic Windows Phone 8.1 Metro.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerSearchLayout(
    onSelectSticker: (StickerItem) -> Unit,
    onSelectRemoteSticker: (RemoteStickerResult) -> Unit,
    onSaveRemoteSticker: (RemoteStickerResult) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val storageController = LocalStorageController.current
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode
    val stickerStore = remember(context) { context.stickerPackStore().value }
    val libraryState by stickerStore.libraryState.collectAsState()

    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val effectiveThemeName by LocalThemeController.current.effectiveThemeName.collectAsState()
    val isLightTheme = remember(effectiveThemeName) {
        val id = effectiveThemeName.componentId
        id.contains("light", ignoreCase = true) || id.contains("day", ignoreCase = true)
    }
    val accent = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }
    val onAccent = if (accent.luminance() > 0.55f) Color.Black else Color.White
    val canvasColor = if (isLightTheme) Color.White else Color.Black
    val surfaceColor = if (isLightTheme) Color(0xFFF0F0F0) else Color(0xFF1A1A1A)
    val primaryText = if (isLightTheme) Color.Black else Color.White
    val mutedText = if (isLightTheme) Color(0xFF666666) else Color(0xFF9A9A9A)
    val dividerColor = if (isLightTheme) Color(0xFFE0E0E0) else Color(0xFF262626)

    LaunchedEffect(Unit) {
        stickerStore.ensureLoaded()
    }

    val scope = rememberCoroutineScope()
    val editor = remember {
        object : ImeEditor(WeakReference(null), FlorisEditorInfo.Unspecified) {
            var value by mutableStateOf(TextFieldValue())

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
    val inputMethod = remember {
        ImeController(
            storageController,
            imeController.clipboardManager,
            ImeState(editor = editor),
            imeController.touchModelCache,
        )
    }

    LaunchedEffect(imeState.model) {
        inputMethod.updateState {
            switchModel(imeState.model)
        }
    }

    val searchQuery = editor.value.text
    val localResults = remember(libraryState, searchQuery) {
        stickerStore.searchAll(searchQuery, libraryState).take(24)
    }
    var remoteResults by remember { mutableStateOf<List<RemoteStickerResult>>(emptyList()) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    LaunchedEffect(searchQuery, isIncognito) {
        val trimmed = searchQuery.trim()
        if (isIncognito || trimmed.length < 2) {
            remoteResults = emptyList()
            isSearchingOnline = false
            return@LaunchedEffect
        }
        isSearchingOnline = true
        delay(380)
        remoteResults = OnlineStickerSearchClient.searchBothSources(
            context = context,
            query = trimmed,
            isIncognito = false,
        )
        isSearchingOnline = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(canvasColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = if (isIncognito) {
                                "Buscar en tus stickers..."
                            } else {
                                "Buscar (Local, GetSticker, WiStickers)..."
                            },
                            color = mutedText,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = editor.value,
                        singleLine = true,
                        onValueChange = { newValue ->
                            scope.launch {
                                inputMethod.updateState {
                                    editor.value = newValue
                                    resetContent(
                                        newSelection = newValue.selection.toK3TextRange(),
                                        newSurrounding = newValue.getSurroundingText(50, 10),
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            showKeyboardOnFocus = null,
                        ),
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(color = primaryText, fontSize = 14.sp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(accent, RectangleShape),
                )
            }
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable {
                            editor.value = TextFieldValue()
                            scope.launch {
                                inputMethod.updateState {
                                    resetContent()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Limpiar",
                        tint = mutedText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor, RectangleShape),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (localResults.isEmpty() && remoteResults.isEmpty()) {
                val statusMsg = when {
                    isSearchingOnline -> "Buscando en GetSticker y WiStickers..."
                    isIncognito && searchQuery.isNotBlank() -> "Modo incógnito: sin resultados locales"
                    searchQuery.trim().length < 2 -> "Escribe para buscar en tus packs, GetSticker y WiStickers"
                    else -> "Sin stickers encontrados"
                }
                Text(
                    text = statusMsg,
                    color = mutedText,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
            } else {
                LazyRow(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(localResults, key = { "loc_${it.id}" }) { sticker ->
                        val customFile = remember(sticker.filePath) { stickerStore.resolveStickerFile(sticker) }
                        val imageModel: Any? = when {
                            customFile != null -> customFile
                            sticker.isBundledAsset -> "file:///android_asset/${sticker.assetPath}"
                            else -> null
                        }
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .then(
                                    if (imageModel == null) {
                                        Modifier
                                            .clip(RectangleShape)
                                            .background(surfaceColor)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelectSticker(sticker) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (imageModel != null) {
                                AsyncImage(
                                    model = imageModel,
                                    contentDescription = sticker.label,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(3.dp),
                                )
                            } else {
                                Text(
                                    text = sticker.glyph,
                                    fontSize = 26.sp,
                                )
                            }
                        }
                    }
                    items(remoteResults, key = { it.id }) { remote ->
                        val model: Any = remember(remote.localFilePath, remote.previewUrl) {
                            remote.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
                                ?: remote.previewUrl
                        }
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .combinedClickable(
                                    onClick = { onSelectRemoteSticker(remote) },
                                    onLongClick = { onSaveRemoteSticker(remote) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = model,
                                contentDescription = remote.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(3.dp),
                            )
                            Text(
                                text = remote.source.badge,
                                color = onAccent,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .background(accent, RectangleShape)
                                    .padding(horizontal = 3.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (isSearchingOnline) {
                        item(key = "online_loading") {
                            Box(
                                modifier = Modifier
                                    .height(64.dp)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "GS / WS...",
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            ImeKeyButton(
                output = ImeActions.Backspace,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor, RectangleShape),
        )
        CompositionLocalProvider(LocalImeController provides inputMethod) {
            ImeKeyboardBox()
        }
    }
}
