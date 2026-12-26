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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Search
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
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val GifQuickMoods = listOf(
    "Tendencias" to "Trending",
    "Risa" to "Risa",
    "Amor" to "Amor",
    "Aplausos" to "Aplausos",
    "Fuego" to "Fuego",
    "Café" to "Café",
    "OK" to "OK",
)

/**
 * Standalone GIFs panel (`ImeUiMode.GIFS`) styled in authentic Windows Phone 8.1 Metro.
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

    val effectiveAccentColor by LocalThemeController.current.effectiveAccentColor.collectAsState()
    val effectiveThemeName by LocalThemeController.current.effectiveThemeName.collectAsState()
    val isLightTheme = remember(effectiveThemeName) {
        val id = effectiveThemeName.componentId
        id.contains("light", ignoreCase = true) || id.contains("day", ignoreCase = true)
    }
    val accent = effectiveAccentColor.takeOrElse { Color(0xFF0050EF) }
    val canvasColor = if (isLightTheme) Color.White else Color.Black
    val surfaceColor = if (isLightTheme) Color(0xFFF0F0F0) else Color(0xFF1A1A1A)
    val primaryText = if (isLightTheme) Color.Black else Color.White
    val mutedText = if (isLightTheme) Color(0xFF666666) else Color(0xFF9A9A9A)
    val dividerColor = if (isLightTheme) Color(0xFFE0E0E0) else Color(0xFF262626)

    var isGifSearch by remember { mutableStateOf(false) }
    var selectedMoodLabel by remember { mutableStateOf(GifQuickMoods.first().first) }
    val selectedMoodQuery = remember(selectedMoodLabel) {
        GifQuickMoods.firstOrNull { it.first == selectedMoodLabel }?.second ?: "Trending"
    }
    var items by remember { mutableStateOf<List<GifItem>>(emptyList()) }
    var isOnline by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(selectedMoodQuery, isIncognito) {
        isLoading = true
        val (results, online) = GifSearchClient.search(selectedMoodQuery, isIncognito)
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(FlorisImeSizing.imeUiHeight())
            .background(canvasColor),
    ) {
        // WP 8.1 Pivot mood bar + subtle right-pinned source label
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
                GifQuickMoods.forEach { (label, _) ->
                    val isSelected = label == selectedMoodLabel
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .fillMaxHeight()
                            .clickable { selectedMoodLabel = label }
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = label,
                            color = if (isSelected) primaryText else mutedText,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (isSelected) accent else Color.Transparent, RectangleShape),
                        )
                    }
                }
            }
            val sourceLabel = when {
                isIncognito -> "Offline"
                isOnline -> "GIPHY"
                else -> null
            }
            if (sourceLabel != null) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(dividerColor, RectangleShape),
                )
                Text(
                    text = sourceLabel,
                    color = mutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor, RectangleShape),
        )

        when {
            isLoading && items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Cargando GIFs...",
                        color = mutedText,
                        fontSize = 13.sp,
                    )
                }
            }
            items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No se encontraron GIFs",
                        color = mutedText,
                        fontSize = 13.sp,
                    )
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(items, key = { it.id }) { gif ->
                        val showRemoteImage = !isIncognito && gif.previewUrl.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .height(96.dp)
                                .clip(RectangleShape)
                                .background(surfaceColor)
                                .then(
                                    if (!showRemoteImage) {
                                        Modifier.border(1.dp, dividerColor, RectangleShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { sendGif(gif) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (showRemoteImage) {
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
                                        color = primaryText,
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
                    .clickable { isGifSearch = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Buscar GIFs",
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
