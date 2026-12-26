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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import dev.patrickgold.florisboard.ime.media.sticker.StickerCatalog
import dev.patrickgold.florisboard.ime.media.sticker.StickerItem
import dev.patrickgold.florisboard.ime.media.sticker.StickerRenderer
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.florisboard.lib.snygg.SnyggSelector
import org.florisboard.lib.snygg.ui.SnyggBox
import org.florisboard.lib.snygg.ui.SnyggButton
import org.florisboard.lib.snygg.ui.SnyggColumn
import org.florisboard.lib.snygg.ui.SnyggIcon
import org.florisboard.lib.snygg.ui.SnyggRow
import org.florisboard.lib.snygg.ui.SnyggText
import org.k3lp.lib.text.asK3String

private enum class MediaTab {
    EMOJI,
    KAOMOJI,
    STICKERS,
    GIFS,
}

private val GifQuickMoods = listOf("Trending", "Risa", "Amor", "Aplausos", "Fuego", "Café", "OK")

@SuppressLint("MutableCollectionMutableState")
@Composable
fun MediaInputLayout(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val scope = rememberCoroutineScope()
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode

    var emojiLayoutDataMap by remember { mutableStateOf(EmojiData.Fallback) }
    var emoticonData by remember { mutableStateOf<EmoticonLayoutData?>(null) }
    LaunchedEffect(Unit) {
        emojiLayoutDataMap = EmojiData.get(context, "ime/media/emoji/root.txt")
        emoticonData = EmoticonLayoutData.loadFromAssets(context)
    }

    var activeTab by remember { mutableStateOf(MediaTab.EMOJI) }
    var isEmojiSearch by remember { mutableStateOf(false) }

    var selectedPackIndex by remember { mutableIntStateOf(0) }
    var gifMood by remember { mutableStateOf("Trending") }
    var gifResults by remember { mutableStateOf(GifSearchClient.BuiltInReactions) }
    var gifIsOnline by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab, gifMood, isIncognito) {
        if (activeTab == MediaTab.GIFS) {
            val (results, online) = GifSearchClient.search(gifMood, isIncognito)
            gifResults = results
            gifIsOnline = online
        }
    }

    if (isEmojiSearch) {
        EmojiSearchLayout(
            onClose = { isEmojiSearch = false },
        )
    } else {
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
                        selectedPackIndex = selectedPackIndex,
                        onSelectPack = { selectedPackIndex = it },
                        onSelectSticker = { sticker ->
                            interactionController.performFeedback(InteractionKind.KeyPress)
                            scope.launch(Dispatchers.IO) {
                                val file = StickerRenderer.renderToPngFile(context, sticker)
                                imeController.updateState {
                                    emitMediaFile(
                                        file = file,
                                        description = sticker.label,
                                        mimeType = "image/png",
                                        fallbackText = "${sticker.glyph} ${sticker.badgeText}",
                                    )
                                }
                            }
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
                            scope.launch(Dispatchers.IO) {
                                val (file, mimeType) = GifSearchClient.prepareMediaFile(context, gif, isIncognito)
                                imeController.updateState {
                                    emitMediaFile(
                                        file = file,
                                        description = gif.title,
                                        mimeType = mimeType,
                                        fallbackText = "${gif.fallbackEmoji} ${gif.title}",
                                    )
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
                MediaTabButton(
                    label = "😀",
                    selected = activeTab == MediaTab.EMOJI,
                    onClick = { activeTab = MediaTab.EMOJI },
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                MediaTabButton(
                    label = ":-)",
                    selected = activeTab == MediaTab.KAOMOJI,
                    onClick = { activeTab = MediaTab.KAOMOJI },
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                MediaTabButton(
                    label = "STK",
                    selected = activeTab == MediaTab.STICKERS,
                    onClick = { activeTab = MediaTab.STICKERS },
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                MediaTabButton(
                    label = "GIF",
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
                    onClick = { isEmojiSearch = true },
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

@Composable
private fun MediaTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SnyggBox(
        elementName = FlorisImeUi.Key.elementName,
        selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
        modifier = modifier.padding(horizontal = 2.dp),
        clickAndSemanticsModifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnyggText(
            elementName = FlorisImeUi.Key.elementName,
            selector = if (selected) SnyggSelector.PRESSED else SnyggSelector.NONE,
            text = label,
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

@Composable
private fun StickersTabView(
    selectedPackIndex: Int,
    onSelectPack: (Int) -> Unit,
    onSelectSticker: (StickerItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val packs = StickerCatalog.BuiltInPacks
    val activePack = packs.getOrElse(selectedPackIndex) { packs.first() }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            packs.forEachIndexed { index, pack ->
                val isSelected = index == selectedPackIndex
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { onSelectPack(index) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    SnyggText(
                        elementName = FlorisImeUi.Key.elementName,
                        selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                        text = "${pack.icon} ${pack.name}",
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
            items(activePack.stickers, key = { it.id }) { sticker ->
                val bgColor = Color(sticker.bgHex.toInt())
                val accentColor = Color(sticker.accentHex.toInt())
                Box(
                    modifier = Modifier
                        .clip(RectangleShape)
                        .background(bgColor)
                        .border(1.5.dp, accentColor, RectangleShape)
                        .clickable { onSelectSticker(sticker) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = sticker.glyph,
                            fontSize = 26.sp,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .clip(RectangleShape)
                                .background(accentColor)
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
                SnyggText(text = "🕶️ Offline")
                Spacer(modifier = Modifier.width(2.dp))
            } else if (isOnline) {
                SnyggText(text = "🌐 Live")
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
