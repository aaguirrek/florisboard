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

import kotlinx.serialization.Serializable

@Serializable
data class StickerItem(
    val id: String,
    val label: String,
    val glyph: String,
    val badgeText: String,
    val bgHex: Long,
    val accentHex: Long,
    val keywords: List<String> = emptyList(),
    val filePath: String? = null,
    val assetPath: String? = null,
    val mimeType: String = "image/webp",
    val isAnimated: Boolean = false,
    val createdAtMs: Long = 0L,
) {
    val isCustomFile: Boolean
        get() = !filePath.isNullOrBlank()

    val isBundledAsset: Boolean
        get() = !assetPath.isNullOrBlank()
}

@Serializable
data class StickerPack(
    val id: String,
    val name: String,
    val icon: String,
    val stickers: List<StickerItem>,
    val isCustom: Boolean = false,
    val source: String = "builtin",
    val createdAtMs: Long = 0L,
)

@Serializable
data class StickerLibraryState(
    val version: Int = 1,
    val customPacks: List<StickerPack> = emptyList(),
    val favoriteIds: List<String> = emptyList(),
    val recentIds: List<String> = emptyList(),
)
