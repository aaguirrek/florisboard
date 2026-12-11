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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import dev.patrickgold.florisboard.ime.theme.FlorisImeUi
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
}

@SuppressLint("MutableCollectionMutableState")
@Composable
fun MediaInputLayout(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imeController = LocalImeController.current
    val interactionController = LocalInteractionController.current

    var emojiLayoutDataMap by remember { mutableStateOf(EmojiData.Fallback) }
    var emoticonData by remember { mutableStateOf<EmoticonLayoutData?>(null) }
    LaunchedEffect(Unit) {
        emojiLayoutDataMap = EmojiData.get(context, "ime/media/emoji/root.txt")
        emoticonData = EmoticonLayoutData.loadFromAssets(context)
    }

    var activeTab by remember { mutableStateOf(MediaTab.EMOJI) }
    var isEmojiSearch by remember { mutableStateOf(false) }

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
                SnyggButton(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .align(Alignment.CenterVertically),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    onClick = { activeTab = MediaTab.EMOJI },
                ) {
                    SnyggText(
                        text = if (activeTab == MediaTab.EMOJI) "[😀]" else "😀",
                    )
                }
                SnyggButton(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .align(Alignment.CenterVertically),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    onClick = { activeTab = MediaTab.KAOMOJI },
                ) {
                    SnyggText(
                        text = if (activeTab == MediaTab.KAOMOJI) "[:-)]" else ":-)",
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                SnyggButton(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .align(Alignment.CenterVertically),
                    onClick = { isEmojiSearch = true },
                ) {
                    SnyggIcon(
                        imageVector = Icons.Default.Search,
                    )
                    SnyggText(
                        text = "Search",
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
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
