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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import dev.patrickgold.florisboard.ime.keyboard3.interaction.showShortToast
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.stickerPackStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.stringRes

private const val SECTION_RECENTS = "__recents__"
private const val SECTION_FAVORITES = "__favorites__"

/**
 * Standalone Stickers panel (`ImeUiMode.STICKERS`) styled in authentic Windows Phone 8.1 Metro.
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
                val file = when {
                    sticker.isCustomFile -> stickerStore.resolveStickerFile(sticker)
                    sticker.isBundledAsset -> StickerRenderer.ensureAssetStickerFile(context, sticker)
                    else -> StickerRenderer.renderToWebpFile(context, sticker)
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

    val sendRemoteSticker: (RemoteStickerResult) -> Unit = { remote ->
        interactionController.performFeedback(InteractionKind.KeyPress)
        val acceptedMimes = imeState.editor.info.contentMimeTypes
        val acceptsWebp = acceptedMimes.any { ClipDescription.compareMimeTypes("image/webp", it) }
        val acceptsPng = acceptedMimes.any { ClipDescription.compareMimeTypes("image/png", it) }
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                val (file, mime) = OnlineStickerSearchClient.prepareRemoteStickerFile(
                    context = context,
                    item = remote,
                    isIncognito = isIncognito,
                ) ?: return@withContext null
                val pngTwin = if (!remote.isAnimated && mime == "image/webp" && !acceptsWebp && acceptsPng) {
                    StickerRenderer.ensurePngTwinForFile(context, file, remote.id)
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
                            description = remote.label,
                            mimeTypes = listOf(mime),
                            fallbackPngFile = pngTwin,
                            fallbackText = remote.label,
                        )
                    }
                }
            }
        }
    }

    val saveRemoteSticker: (RemoteStickerResult) -> Unit = { remote ->
        interactionController.performFeedback(InteractionKind.KeyPress)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val (file, _) = OnlineStickerSearchClient.prepareRemoteStickerFile(
                    context = context,
                    item = remote,
                    isIncognito = isIncognito,
                ) ?: return@withContext null
                val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
                stickerStore.saveRawStickerToSavedPack(
                    bytes = bytes,
                    originalName = "${remote.packName}_${remote.id}",
                    label = remote.label,
                    keywords = listOf(remote.packName, remote.source.displayName),
                )
            }
            if (saved != null) {
                interactionController.showShortToast("Sticker guardado en Guardados")
            }
        }
    }

    if (isStickerSearch) {
        StickerSearchLayout(
            onSelectSticker = { sticker ->
                sendSticker(sticker)
                isStickerSearch = false
            },
            onSelectRemoteSticker = { remote ->
                sendRemoteSticker(remote)
                isStickerSearch = false
            },
            onSaveRemoteSticker = saveRemoteSticker,
            onClose = { isStickerSearch = false },
        )
        return
    }

    val allPacks = remember(libraryState) { stickerStore.allPacks(libraryState) }
    val recents = remember(libraryState) { stickerStore.recentStickers(libraryState) }
    val favorites = remember(libraryState) { stickerStore.favoriteStickers(libraryState) }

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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight())
            .background(canvasColor),
    ) {
        // WP 8.1 Pivot pack bar + pinned Studio '+' button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (recents.isNotEmpty()) {
                    StickerPivotTab(
                        isSelected = resolvedSection == SECTION_RECENTS,
                        accent = accent,
                        onClick = { selectedSection = SECTION_RECENTS },
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = stringRes(R.string.sticker_studio__recents),
                            tint = if (resolvedSection == SECTION_RECENTS) primaryText else mutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (favorites.isNotEmpty()) {
                    StickerPivotTab(
                        isSelected = resolvedSection == SECTION_FAVORITES,
                        accent = accent,
                        onClick = { selectedSection = SECTION_FAVORITES },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = stringRes(R.string.sticker_studio__favorites),
                            tint = if (resolvedSection == SECTION_FAVORITES) primaryText else mutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                allPacks.forEach { pack ->
                    val isSelected = resolvedSection == pack.id
                    StickerPivotTab(
                        isSelected = isSelected,
                        accent = accent,
                        onClick = { selectedSection = pack.id },
                    ) {
                        Text(
                            text = pack.name,
                            color = if (isSelected) primaryText else mutedText,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(dividerColor, RectangleShape),
            )
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight()
                    .clickable { FlorisImeService.launchStickerStudio() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringRes(R.string.sticker_studio__title),
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor, RectangleShape),
        )

        if (visibleStickers.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Sin stickers en este paquete",
                    color = mutedText,
                    fontSize = 13.sp,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visibleStickers, key = { it.id }) { sticker ->
                    val isFav = sticker.id in libraryState.favoriteIds
                    if (sticker.isCustomFile || sticker.isBundledAsset) {
                        val imageModel: Any? = remember(sticker.filePath, sticker.assetPath) {
                            when {
                                sticker.isCustomFile -> stickerStore.resolveStickerFile(sticker)
                                sticker.isBundledAsset -> "file:///android_asset/${sticker.assetPath}"
                                else -> null
                            }
                        }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .combinedClickable(
                                    onClick = { sendSticker(sticker) },
                                    onLongClick = {
                                        interactionController.performFeedback(InteractionKind.KeyPress)
                                        scope.launch { stickerStore.toggleFavorite(sticker.id) }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (imageModel != null) {
                                AsyncImage(
                                    model = imageModel,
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
                                    color = onAccent,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(accent, RectangleShape)
                                        .padding(horizontal = 3.dp, vertical = 1.dp),
                                )
                            }
                            if (isFav) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(12.dp),
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RectangleShape)
                                .background(surfaceColor)
                                .combinedClickable(
                                    onClick = { sendSticker(sticker) },
                                    onLongClick = {
                                        interactionController.performFeedback(InteractionKind.KeyPress)
                                        scope.launch { stickerStore.toggleFavorite(sticker.id) }
                                    },
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isFav) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(12.dp),
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = sticker.glyph,
                                    fontSize = 26.sp,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = sticker.badgeText.uppercase(),
                                    color = if (isFav) accent else mutedText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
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
                .height(FlorisImeSizing.keyboardRowBaseHeight * 0.8f)
                .background(canvasColor),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ImeKeyButton(
                elementName = FlorisImeUi.MediaBottomRowButton.elementName,
                output = ImeActions.ShowTextPanel,
                modifier = Modifier.fillMaxHeight(),
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable { isStickerSearch = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Buscar stickers",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp),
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

@Composable
private fun StickerPivotTab(
    isSelected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.weight(1f))
        Box(contentAlignment = Alignment.Center) {
            content()
        }
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (isSelected) accent else Color.Transparent, RectangleShape),
        )
    }
}
