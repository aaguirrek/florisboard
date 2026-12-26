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

import android.content.ClipDescription
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.interaction.InteractionKind
import dev.patrickgold.florisboard.ime.keyboard3.interaction.LocalInteractionController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.stickerPackStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.stringRes
import org.florisboard.lib.snygg.SnyggSelector
import org.florisboard.lib.snygg.ui.SnyggBox
import org.florisboard.lib.snygg.ui.SnyggButton
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggIcon
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText

private const val SECTION_RECENTS = "__recents__"
private const val SECTION_FAVORITES = "__favorites__"

/**
 * Standalone Stickers panel (`ImeUiMode.STICKERS`), completely independent from Emojis and GIFs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickersInputLayout(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val scope = rememberCoroutineScope()
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode
    val stickerStore = remember(context) { context.stickerPackStore().value }
    val libraryState by stickerStore.libraryState.collectAsState()

    var isStickerSearch by remember { mutableStateOf(false) }
    var selectedSection by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        stickerStore.ensureLoaded()
    }

    val sendSticker: (StickerItem) -> Unit = { sticker ->
        interactionController.performFeedback(InteractionKind.KeyPress)
        val acceptedMimes = imeState.editor.info.contentMimeTypes
        val acceptsWebp = acceptedMimes.any { ClipDescription.compareMimeTypes("image/webp", it) }
        val acceptsPng = acceptedMimes.any { ClipDescription.compareMimeTypes("image/png", it) }
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                val file = if (sticker.isCustomFile) {
                    stickerStore.resolveStickerFile(sticker)
                } else {
                    StickerRenderer.renderToWebpFile(context, sticker)
                } ?: return@withContext null
                val mime = sticker.mimeType.ifBlank { "image/webp" }
                val pngTwin = if (!sticker.isAnimated && mime == "image/webp" && !acceptsWebp && acceptsPng) {
                    StickerRenderer.ensurePngTwinForFile(context, file, sticker.id)
                } else {
                    null
                }
                Triple(file, mime, pngTwin)
            }
            if (prepared != null) {
                val (file, mime, pngTwin) = prepared
                withContext(Dispatchers.Main) {
                    imeController.updateState {
                        emitMediaFile(
                            file = file,
                            description = sticker.label,
                            mimeTypes = listOf(mime),
                            fallbackPngFile = pngTwin,
                            fallbackText = "${sticker.glyph} ${sticker.badgeText}",
                        )
                    }
                }
                stickerStore.recordRecent(sticker.id, isIncognito)
            }
        }
    }

    if (isStickerSearch) {
        StickerSearchLayout(
            onSelectSticker = { sticker ->
                sendSticker(sticker)
                isStickerSearch = false
            },
            onClose = { isStickerSearch = false },
        )
        return
    }

    val allPacks = remember(libraryState) { stickerStore.allPacks(libraryState) }
    val recents = remember(libraryState) { stickerStore.recentStickers(libraryState) }
    val favorites = remember(libraryState) { stickerStore.favoriteStickers(libraryState) }
    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val accentColor = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }

    val resolvedSection = when {
        selectedSection == SECTION_RECENTS && recents.isNotEmpty() -> SECTION_RECENTS
        selectedSection == SECTION_FAVORITES && favorites.isNotEmpty() -> SECTION_FAVORITES
        selectedSection != null && allPacks.any { it.id == selectedSection } -> selectedSection
        favorites.isNotEmpty() -> SECTION_FAVORITES
        else -> allPacks.firstOrNull()?.id ?: ""
    }

    val visibleStickers = remember(resolvedSection, recents, favorites, allPacks) {
        when (resolvedSection) {
            SECTION_RECENTS -> recents
            SECTION_FAVORITES -> favorites
            else -> allPacks.firstOrNull { it.id == resolvedSection }?.stickers.orEmpty()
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
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RectangleShape)
                    .background(accentColor)
                    .clickable { FlorisImeService.launchStickerStudio() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringRes(R.string.sticker_studio__title),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (recents.isNotEmpty()) {
                val isSelected = resolvedSection == SECTION_RECENTS
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { selectedSection = SECTION_RECENTS }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SnyggIcon(
                        elementName = FlorisImeUi.Key.elementName,
                        selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                        imageVector = Icons.Default.History,
                        contentDescription = stringRes(R.string.sticker_studio__recents),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (favorites.isNotEmpty()) {
                val isSelected = resolvedSection == SECTION_FAVORITES
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { selectedSection = SECTION_FAVORITES }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SnyggIcon(
                        elementName = FlorisImeUi.Key.elementName,
                        selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                        imageVector = Icons.Default.Star,
                        contentDescription = stringRes(R.string.sticker_studio__favorites),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            allPacks.forEach { pack ->
                val isSelected = resolvedSection == pack.id
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { selectedSection = pack.id }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    SnyggText(
                        elementName = FlorisImeUi.Key.elementName,
                        selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                        text = pack.name,
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(visibleStickers, key = { it.id }) { sticker ->
                val isFav = sticker.id in libraryState.favoriteIds
                if (sticker.isCustomFile) {
                    val file = remember(sticker.filePath) { stickerStore.resolveStickerFile(sticker) }
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RectangleShape)
                            .background(Color(0xFF141414))
                            .border(1.dp, if (isFav) accentColor else Color(0xFF333333), RectangleShape)
                            .combinedClickable(
                                onClick = { sendSticker(sticker) },
                                onLongClick = {
                                    interactionController.performFeedback(InteractionKind.KeyPress)
                                    scope.launch { stickerStore.toggleFavorite(sticker.id) }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (file != null) {
                            AsyncImage(
                                model = file,
                                contentDescription = sticker.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                            )
                        }
                        if (sticker.isAnimated) {
                            Text(
                                text = stringRes(R.string.sticker_studio__animated_badge),
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .background(accentColor)
                                    .padding(horizontal = 3.dp, vertical = 1.dp),
                            )
                        }
                        if (isFav) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .size(13.dp),
                            )
                        }
                    }
                } else {
                    val bgColor = Color(sticker.bgHex.toInt())
                    val itemAccent = Color(sticker.accentHex.toInt())
                    Box(
                        modifier = Modifier
                            .clip(RectangleShape)
                            .background(bgColor)
                            .border(1.5.dp, if (isFav) accentColor else itemAccent, RectangleShape)
                            .combinedClickable(
                                onClick = { sendSticker(sticker) },
                                onLongClick = {
                                    interactionController.performFeedback(InteractionKind.KeyPress)
                                    scope.launch { stickerStore.toggleFavorite(sticker.id) }
                                },
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isFav) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(12.dp),
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = sticker.glyph,
                                fontSize = 26.sp,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RectangleShape)
                                    .background(itemAccent)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = sticker.badgeText,
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
            SnyggButton(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .align(Alignment.CenterVertically),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                onClick = { isStickerSearch = true },
            ) {
                SnyggIcon(
                    imageVector = Icons.Default.Search,
                )
            }
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.Backspace,
                modifier = Modifier.fillMaxHeight(),
            )
        }
    }
}
