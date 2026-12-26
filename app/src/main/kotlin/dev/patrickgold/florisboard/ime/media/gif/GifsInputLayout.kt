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

package dev.patrickgold.florisboard.ime.media.gif

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.keyboard.FlorisImeSizing
import dev.patrickgold.florisboard.ime.keyboard3.ImeActions
import dev.patrickgold.florisboard.ime.keyboard3.LocalImeController
import dev.patrickgold.florisboard.ime.keyboard3.interaction.InteractionKind
import dev.patrickgold.florisboard.ime.keyboard3.interaction.LocalInteractionController
import dev.patrickgold.florisboard.ime.keyboard3.ui.ImeKeyButton
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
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

private val GifQuickMoods = listOf("Trending", "Risa", "Amor", "Aplausos", "Fuego", "Café", "OK")

/**
 * Standalone GIFs panel (`ImeUiMode.GIFS`), completely independent from Emojis and Stickers.
 */
@Composable
fun GifsInputLayout(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current
    val scope = rememberCoroutineScope()
    val imeState by imeController.activeState.collectAsState()
    val isIncognito = imeState.flags.isIncognitoMode

    var isGifSearch by remember { mutableStateOf(false) }
    var selectedMood by remember { mutableStateOf("Trending") }
    var items by remember { mutableStateOf<List<GifItem>>(emptyList()) }
    var isOnline by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(selectedMood, isIncognito) {
        isLoading = true
        val (results, online) = GifSearchClient.search(selectedMood, isIncognito)
        items = results
        isOnline = online
        isLoading = false
    }

    val sendGif: (GifItem) -> Unit = { gif ->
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
    }

    if (isGifSearch) {
        GifSearchLayout(
            onSelectGif = { gif ->
                sendGif(gif)
                isGifSearch = false
            },
            onClose = { isGifSearch = false },
        )
        return
    }

    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val gifBorderColor = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }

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
            if (isIncognito) {
                SnyggText(text = "Offline")
                Spacer(modifier = Modifier.width(2.dp))
            } else if (isOnline) {
                SnyggText(text = "GIPHY")
                Spacer(modifier = Modifier.width(2.dp))
            }
            GifQuickMoods.forEach { mood ->
                val isSelected = mood == selectedMood
                SnyggBox(
                    elementName = FlorisImeUi.Key.elementName,
                    selector = if (isSelected) SnyggSelector.PRESSED else SnyggSelector.NONE,
                    clickAndSemanticsModifier = Modifier
                        .clickable { selectedMood = mood }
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

        if (isLoading && items.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SnyggText(text = stringRes(R.string.gif_search__loading))
            }
        } else {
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
                            .clickable { sendGif(gif) },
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
                onClick = { isGifSearch = true },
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
