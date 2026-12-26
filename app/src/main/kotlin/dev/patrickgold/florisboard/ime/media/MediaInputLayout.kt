/*
 * Copyright (C) 2022-2026 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.ime.media

import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TagFaces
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import dev.patrickgold.florisboard.ime.media.emoji.EmojiData
import dev.patrickgold.florisboard.ime.media.emoji.EmojiPaletteView
import dev.patrickgold.florisboard.ime.media.emoji.EmojiSearchLayout
import dev.patrickgold.florisboard.ime.media.emoticon.EmoticonKeyData
import dev.patrickgold.florisboard.ime.media.emoticon.EmoticonLayoutData
import dev.patrickgold.florisboard.ime.media.gif.GifItem
import dev.patrickgold.florisboard.ime.media.gif.GifSearchClient
import dev.patrickgold.florisboard.ime.media.sticker.StickerItem
import dev.patrickgold.florisboard.ime.media.sticker.StickerLibraryState
import dev.patrickgold.florisboard.ime.media.sticker.StickerPack
import dev.patrickgold.florisboard.ime.media.sticker.StickerPackStore
import dev.patrickgold.florisboard.ime.media.sticker.StickerRenderer
import dev.patrickgold.florisboard.ime.media.sticker.StickerSearchLayout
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
import org.k3lp.lib.text.asK3String

enum class MediaTab {
    EMOJI,
    KAOMOJI,
    STICKERS,
    GIFS,
}

private const val SECTION_RECENTS = "__recents__"
private const val SECTION_FAVORITES = "__favorites__"

private val GifQuickMoods = listOf("Trending", "Risa", "Amor", "Aplausos", "Fuego", "Café", "OK")

@SuppressLint("MutableCollectionMutableState")
@Composable
fun MediaInputLayout(
    modifier: Modifier = Modifier,
    initialTab: MediaTab = MediaTab.EMOJI,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val scope = rememberCoroutineScope()
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode
    val stickerStore = remember(context) { context.stickerPackStore().value }
    val stickerLibrary by stickerStore.libraryState.collectAsState()

    var emojiLayoutDataMap by remember { mutableStateOf(EmojiData.Fallback) }
    var emoticonData by remember { mutableStateOf<EmoticonLayoutData?>(null) }
    LaunchedEffect(Unit) {
        emojiLayoutDataMap = EmojiData.get(context, "ime/media/emoji/root.txt")
        emoticonData = EmoticonLayoutData.loadFromAssets(context)
    }

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var isEmojiSearch by remember { mutableStateOf(false) }
    var isStickerSearch by remember { mutableStateOf(false) }

    LaunchedEffect(initialTab) {
        activeTab = initialTab
        isEmojiSearch = false
        isStickerSearch = false
    }

    var selectedStickerSection by remember { mutableStateOf<String?>(null) }
    var gifMood by remember { mutableStateOf("Trending") }
    var gifResults by remember { mutableStateOf(GifSearchClient.BuiltInReactions) }
    var gifIsOnline by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab, gifMood, isIncognito) {
        when (activeTab) {
            MediaTab.GIFS -> {
                val (results, online) = GifSearchClient.search(gifMood, isIncognito)
                gifResults = results
                gifIsOnline = online
            }
            MediaTab.STICKERS -> {
                stickerStore.ensureLoaded()
            }
            else -> Unit
        }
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

    when {
        isEmojiSearch -> {
            EmojiSearchLayout(
                onClose = { isEmojiSearch = false },
            )
        }
        isStickerSearch -> {
            StickerSearchLayout(
                onSelectSticker = { sticker ->
                    sendSticker(sticker)
                    isStickerSearch = false
                },
                onClose = { isStickerSearch = false },
            )
        }
        else -> {
            SnyggColumn(
                elementName = FlorisImeUi.Media.elementName,
                modifier = modifier
                    .fillMaxWidth()
                    .height(FlorisImeSizing.imeUiHeight()),
            ) {
                when (activeTab) {
                    MediaTab.EMOJI -> {
                        EmojiPaletteView(
                            modifier = Modifier.weight(1f),
                            fullEmojiMappings = emojiLayoutDataMap,
                        )
                    }
                    MediaTab.KAOMOJI -> {
                        val items = remember(emoticonData) {
                            emoticonData?.arrangement?.flatten().orEmpty()
                        }
                        KaomojiGridView(
                            items = items,
                            onSelect = { emoticon ->
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                imeController.updateStateBlocking {
                                    emitText(emoticon.icon.asK3String())
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MediaTab.STICKERS -> {
                        StickersTabView(
                            stickerStore = stickerStore,
                            libraryState = stickerLibrary,
                            selectedSection = selectedStickerSection,
                            onSelectSection = { selectedStickerSection = it },
                            onOpenStudio = { FlorisImeService.launchStickerStudio() },
                            onSelectSticker = sendSticker,
                            onToggleFavorite = { sticker ->
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                scope.launch { stickerStore.toggleFavorite(sticker.id) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MediaTab.GIFS -> {
                        GifsTabView(
                            selectedMood = gifMood,
                            items = gifResults,
                            isIncognito = isIncognito,
                            isOnline = gifIsOnline,
                            onSelectMood = { gifMood = it },
                            onSelectGif = { gif ->
                                interactionController.performFeedback(InteractionKind.KeyPress)
                                scope.launch {
                                    val (file, mimeType) = withContext(Dispatchers.IO) {
                                        GifSearchClient.prepareMediaFile(context, gif, isIncognito)
                                    }
                                    withContext(Dispatchers.Main) {
                                        imeController.updateState {
                                            emitMediaFile(
                                                file = file,
                                                description = gif.title,
                                                mimeType = mimeType,
                                                fallbackText = "${gif.fallbackEmoji} ${gif.title}",
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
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
                    MediaTabIconButton(
                        icon = Icons.Default.SentimentSatisfiedAlt,
                        contentDescription = stringRes(R.string.quick_action__ime_ui_mode_media),
                        selected = activeTab == MediaTab.EMOJI,
                        onClick = { activeTab = MediaTab.EMOJI },
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    MediaTabIconButton(
                        icon = Icons.Outlined.TagFaces,
                        contentDescription = "Kaomoji",
                        selected = activeTab == MediaTab.KAOMOJI,
                        onClick = { activeTab = MediaTab.KAOMOJI },
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    MediaTabIconButton(
                        icon = Icons.Outlined.StickyNote2,
                        contentDescription = stringRes(R.string.quick_action__ime_ui_mode_stickers),
                        selected = activeTab == MediaTab.STICKERS,
                        onClick = { activeTab = MediaTab.STICKERS },
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    MediaTabIconButton(
                        icon = Icons.Outlined.GifBox,
                        contentDescription = "GIF",
                        selected = activeTab == MediaTab.GIFS,
                        onClick = { activeTab = MediaTab.GIFS },
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    SnyggButton(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .align(Alignment.CenterVertically),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            if (activeTab == MediaTab.STICKERS) {
                                isStickerSearch = true
                            } else {
                                isEmojiSearch = true
                            }
                        },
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
    }
}

@Composable
private fun MediaTabIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val accentColor = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }
    Column(
        modifier = modifier
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SnyggBox(
            elementName = FlorisImeUi.Key.elementName,
            selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
            clickAndSemanticsModifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            SnyggIcon(
                elementName = FlorisImeUi.Key.elementName,
                selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(2.dp)
                .background(if (selected) accentColor else Color.Transparent),
        )
    }
}

@Composable
private fun KaomojiGridView(
    items: List<EmoticonKeyData>,
    onSelect: (EmoticonKeyData) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        SnyggBox(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            SnyggText(text = "No kaomoji loaded")
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 84.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(items) { item ->
            SnyggButton(
                elementName = FlorisImeUi.Key.elementName,
                onClick = { onSelect(item) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                SnyggText(text = item.icon)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StickersTabView(
    stickerStore: StickerPackStore,
    libraryState: StickerLibraryState,
    selectedSection: String?,
    onSelectSection: (String) -> Unit,
    onOpenStudio: () -> Unit,
    onSelectSticker: (StickerItem) -> Unit,
    onToggleFavorite: (StickerItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val allPacks: List<StickerPack> = remember(libraryState) {
        stickerStore.allPacks(libraryState)
    }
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

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Launch Sticker Studio (+)
            Box(
                modifier = Modifier
                    .clip(RectangleShape)
                    .background(accentColor)
                    .clickable(onClick = onOpenStudio)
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
                        .clickable { onSelectSection(SECTION_RECENTS) }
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
                        .clickable { onSelectSection(SECTION_FAVORITES) }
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
                        .clickable { onSelectSection(pack.id) }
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
                                onClick = { onSelectSticker(sticker) },
                                onLongClick = { onToggleFavorite(sticker) },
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
                                onClick = { onSelectSticker(sticker) },
                                onLongClick = { onToggleFavorite(sticker) },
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
    }
}

@Composable
private fun GifsTabView(
    selectedMood: String,
    items: List<GifItem>,
    isIncognito: Boolean,
    isOnline: Boolean,
    onSelectMood: (String) -> Unit,
    onSelectGif: (GifItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isIncognito) {
                SnyggText(text = "Offline")
                Spacer(modifier = Modifier.width(2.dp))
            } else if (isOnline) {
                SnyggText(text = "Live")
                Spacer(modifier = Modifier.width(2.dp))
            }
            GifQuickMoods.forEach { mood ->
                val isSelected = mood == selectedMood
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { onSelectMood(mood) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    SnyggText(
                        elementName = FlorisImeUi.Key.elementName,
                        selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                        text = mood,
                    )
                }
            }
        }

        val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
        val gifBorderColor = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(items, key = { it.id }) { gif ->
                Box(
                    modifier = Modifier
                        .height(74.dp)
                        .clip(RectangleShape)
                        .background(Color(0xFF141822))
                        .border(1.dp, gifBorderColor, RectangleShape)
                        .clickable { onSelectGif(gif) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!isIncognito && gif.previewUrl.isNotEmpty()) {
                        AsyncImage(
                            model = gif.previewUrl,
                            contentDescription = gif.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = gif.fallbackEmoji,
                                fontSize = 24.sp,
                            )
                            Text(
                                text = gif.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
