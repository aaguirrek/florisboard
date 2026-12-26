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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.patrickgold.florisboard.R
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
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.stickerPackStore
import kotlinx.coroutines.launch
import org.florisboard.lib.compose.stringRes
import org.florisboard.lib.snygg.ui.SnyggButton
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggText
import org.k3lp.runtime.K3TextRange
import java.lang.ref.WeakReference

/**
 * In-IME sticker search panel mirroring [dev.patrickgold.florisboard.ime.media.emoji.EmojiSearchLayout]
 * so the user can type using FlorisBoard's own keyboard inside the IME window.
 */
@Composable
fun StickerSearchLayout(
    onSelectSticker: (StickerItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val storageController = LocalStorageController.current
    val imeState by imeController.activeState.collectAsState()
    val stickerStore = remember(context) { context.stickerPackStore().value }
    val libraryState by stickerStore.libraryState.collectAsState()
    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val effectiveThemeName by LocalThemeController.current.effectiveThemeName.collectAsState()
    val isLightTheme = remember(effectiveThemeName) {
        val id = effectiveThemeName.componentId
        id.contains("light", ignoreCase = true) || id.contains("day", ignoreCase = true)
    }
    val inputTextColor = if (isLightTheme) Color.Black else Color.White
    val accent = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }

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
        ImeController(storageController, imeController.clipboardManager, ImeState(editor = editor), imeController.touchModelCache)
    }

    LaunchedEffect(imeState.model) {
        inputMethod.updateState {
            switchModel(imeState.model)
        }
    }

    val searchQuery = editor.value.text
    val searchResults = remember(libraryState, searchQuery) {
        stickerStore.searchAll(searchQuery, libraryState).take(24)
    }

    SnyggColumn(
        elementName = FlorisImeUi.Media.elementName,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SnyggButton(onClick = onClose) {
                SnyggText(text = "←")
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = stringRes(R.string.sticker_studio__search_hint),
                        color = Color.Gray,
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
                    textStyle = TextStyle(color = inputTextColor, fontSize = 14.sp),
                )
            }
            if (searchQuery.isNotEmpty()) {
                SnyggButton(
                    onClick = {
                        editor.value = TextFieldValue()
                        scope.launch {
                            inputMethod.updateState {
                                resetContent()
                            }
                        }
                    },
                ) {
                    SnyggText(text = "✕")
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchResults.isEmpty()) {
                Text(
                    text = stringRes(R.string.sticker_studio__no_results),
                    color = Color.Gray,
                    fontSize = 13.sp,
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
                    items(searchResults, key = { it.id }) { sticker ->
                        val file = remember(sticker.filePath) { stickerStore.resolveStickerFile(sticker) }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RectangleShape)
                                .background(if (file != null) Color(0xFF161616) else Color(sticker.bgHex.toInt()))
                                .border(1.dp, if (file != null) accent else Color(sticker.accentHex.toInt()), RectangleShape)
                                .clickable { onSelectSticker(sticker) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (file != null) {
                                AsyncImage(
                                    model = file,
                                    contentDescription = sticker.label,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(2.dp),
                                )
                            } else {
                                Text(
                                    text = sticker.glyph,
                                    fontSize = 22.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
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
        CompositionLocalProvider(LocalImeController provides inputMethod) {
            ImeKeyboardBox()
        }
    }
}
